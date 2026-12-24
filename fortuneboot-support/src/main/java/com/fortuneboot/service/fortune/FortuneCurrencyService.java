package com.fortuneboot.service.fortune;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.ObjectUtil;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.service.fortune.migration.FortuneM0S5LedgerMigrationService;
import tools.jackson.databind.JsonNode;
import com.fortuneboot.domain.bo.fortune.tenplate.CurrencyTemplateBo;
import com.fortuneboot.domain.entity.fortune.FortuneCurrencyEntity;
import com.fortuneboot.domain.query.fortune.FortuneCurrencyQuery;
import com.fortuneboot.repository.fortune.FortuneCurrencyRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 汇率服务类.
 * @author zhangchi118
 * @date 2025/4/4 20:47
 **/
@Slf4j
@Service
@RequiredArgsConstructor
public class FortuneCurrencyService {

    private final ApplicationScopeBo applicationScopeBo;

    private final FortuneCurrencyRepo fortuneCurrencyRepo;

    private final TaskScheduler taskScheduler;

    /**
     * 【工程约束 / 防误报】使用可选字段注入避免循环构造依赖并保持 @RequiredArgsConstructor 构造参数签名不变。
     */
    @Autowired(required = false)
    private FortuneM0S5LedgerMigrationService fortuneM0S5LedgerMigrationService;

    private ScheduledFuture<?> scheduledFuture;

    private final AtomicBoolean refreshing = new AtomicBoolean(false);

    /**
     * 初始化货币
     */
    public void loadCurrencyTemplate() {
        List<CurrencyTemplateBo> currencyDetailsList = new ArrayList<>();
        try {
            List<FortuneCurrencyEntity> currencyEntityList = fortuneCurrencyRepo.getAll();
            if (CollectionUtils.isEmpty(currencyEntityList)) {
                Resource resource = new ClassPathResource("currency-template.json");
                try (java.io.InputStream in = resource.getInputStream()) {
                    currencyDetailsList = JacksonUtil.fromList(in, CurrencyTemplateBo.class);
                }
                log.info("[汇率服务] 数据库无汇率记录，已从 currency-template.json 加载 {} 种货币默认汇率",
                        currencyDetailsList.size());
            } else {
                currencyDetailsList = currencyEntityList.stream().map(CurrencyTemplateBo::new).toList();
                log.info("[汇率服务] 已从数据库加载 {} 种货币汇率", currencyDetailsList.size());
            }
        } catch (Exception e) {
            log.error("[汇率服务] 初始化货币模板失败，使用内置 USD/CNY 兜底汇率", e);
            currencyDetailsList.add(new CurrencyTemplateBo(1L, "USD", new BigDecimal("1.0")));
            currencyDetailsList.add(new CurrencyTemplateBo(2L, "CNY", new BigDecimal("7.25")));
        }
        applicationScopeBo.setCurrencyTemplateBoList(currencyDetailsList);
    }


    /**
     * 异步触发汇率刷新（避免应用启动阶段被外网请求阻塞）
     */
    public void refreshCurrencyAsync() {
        taskScheduler.schedule(this::refreshCurrency, Instant.now());
    }

    /**
     * 刷新汇率
     */
    public void refreshCurrency() {
        if (!refreshing.compareAndSet(false, true)) {
            log.info("汇率正在刷新中，跳过重复触发");
            return;
        }
        try {
            SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
            requestFactory.setConnectTimeout(Duration.ofSeconds(5));
            requestFactory.setReadTimeout(Duration.ofSeconds(10));
            // 刷新汇率
            String res = RestClient.builder()
                    .requestFactory(requestFactory)
                    .baseUrl("https://api.exchangerate-api.com")
                    .build()
                    .get()
                    .uri("/v4/latest/USD")
                    .retrieve()
                    .body(String.class);
            if (StringUtils.isBlank(res)) {
                log.warn("汇率接口返回空响应，跳过本次刷新");
                return;
            }
            JsonNode root = JacksonUtil.readTree(res);
            JsonNode rates = root != null ? root.get("rates") : null;
            if (rates == null || !rates.isObject()) {
                log.warn("[汇率服务] 汇率接口返回格式异常（缺少 rates 对象），跳过本次刷新");
                return;
            }
            Map<String, BigDecimal> rateMap = new HashMap<>();
            // 转成map，过滤非数字或 <= 0 的非法汇率
            for (Map.Entry<String, JsonNode> property : rates.properties()) {
                String key = property.getKey();
                JsonNode valueNode = property.getValue();
                if (valueNode != null && valueNode.isNumber()) {
                    BigDecimal value = valueNode.decimalValue();
                    if (value != null && value.compareTo(BigDecimal.ZERO) > 0) {
                        rateMap.put(key, value);
                    }
                }
            }
            if (rateMap.isEmpty()) {
                log.warn("汇率接口未返回任何有效正数汇率，跳过本次刷新");
                return;
            }
            List<CurrencyTemplateBo> currentList = applicationScopeBo.getCurrencyTemplateBoList();
            if (CollectionUtils.isEmpty(currentList)) {
                return;
            }
            // 构建新的不可变快照列表并整体替换，避免并发读期间原地修改共享对象
            List<CurrencyTemplateBo> refreshedList = currentList.stream().map(item -> {
                CurrencyTemplateBo copy = new CurrencyTemplateBo();
                copy.setCurrencyId(item.getCurrencyId());
                copy.setCurrencyName(item.getCurrencyName());
                BigDecimal updatedRate = rateMap.get(item.getCurrencyName());
                copy.setRate(updatedRate != null ? updatedRate : item.getRate());
                return copy;
            }).toList();
            // 先持久化到数据库，成功后再切换内存快照，避免 DB 失败导致内存与库不一致
            List<FortuneCurrencyEntity> list = refreshedList.stream().map(FortuneCurrencyEntity::new).toList();
            fortuneCurrencyRepo.saveOrUpdateBatch(list);
            applicationScopeBo.setCurrencyTemplateBoList(refreshedList);
            log.info("[汇率服务] 汇率刷新并持久化完成，共更新 {} 种货币汇率", refreshedList.size());
            if (fortuneM0S5LedgerMigrationService != null) {
                fortuneM0S5LedgerMigrationService.reconcileQuarantinedFxBills();
            }
        } catch (Exception e) {
            log.error("刷新汇率失败: {}", e.getMessage(), e);
        } finally {
            refreshing.set(false);
        }
    }

    /**
     * 初始化调度
     */
    public void scheduleDailyTask() {
        // 取消已有任务
        if (Objects.nonNull(scheduledFuture)) {
            scheduledFuture.cancel(Boolean.FALSE);
        }
        // 计算下次执行时间
        Instant nextExecution = this.calculateNextExecutionTime();
        scheduledFuture = taskScheduler.schedule(this::executeTask, nextExecution);
    }

    private void executeTask() {
        try {
            this.refreshCurrency();
            this.loadCurrencyTemplate();
        } finally {
            // 每次执行后重新调度
            this.scheduleDailyTask();
        }
    }

    /**
     * 每天随机时间刷新一次汇率
     *
     * @return
     */

    private Instant calculateNextExecutionTime() {
        ZonedDateTime now = ZonedDateTime.now(ZoneId.systemDefault());
        // 次日零点基准
        ZonedDateTime baseTime = now.toLocalDate()
                .plusDays(1)
                .atStartOfDay(now.getZone());
        // 生成随机分钟偏移（0-1439）
        int randomMinutes = ThreadLocalRandom.current().nextInt(1440);
        return baseTime.plusMinutes(randomMinutes).toInstant();
    }

    public List<CurrencyTemplateBo> getCurrencyTemplateBoList(FortuneCurrencyQuery query) {
        List<CurrencyTemplateBo> rawCurrencies = applicationScopeBo.getCurrencyTemplateBoList();
        List<CurrencyTemplateBo> allCurrencies = CollectionUtils.isEmpty(rawCurrencies)
                ? Collections.emptyList()
                : rawCurrencies.stream()
                        .filter(Objects::nonNull)
                        .filter(item -> item.getRate() != null && item.getRate().compareTo(BigDecimal.ZERO) > 0)
                        .toList();
        // 找到基准汇率
        Optional<CurrencyTemplateBo> baseCurrencyOpt = findBaseCurrency(allCurrencies, query.getBase());
        // 过滤汇率
        List<CurrencyTemplateBo> filteredCurrencies = filterCurrenciesByTarget(allCurrencies, query.getTarget());
        return baseCurrencyOpt.map(baseCurrency -> adjustCurrencyRates(filteredCurrencies, baseCurrency))
                .orElse(filteredCurrencies);
    }

    private Optional<CurrencyTemplateBo> findBaseCurrency(List<CurrencyTemplateBo> currencies, String baseCurrencyName) {
        String finalBaseCurrencyName = StringUtils.isBlank(baseCurrencyName) ? "USD" : baseCurrencyName.trim();
        return currencies.stream()
                .filter(currency -> finalBaseCurrencyName.equalsIgnoreCase(currency.getCurrencyName()))
                .findFirst();
    }

    private List<CurrencyTemplateBo> filterCurrenciesByTarget(List<CurrencyTemplateBo> currencies, String target) {
        if (ObjectUtil.isEmpty(target)) {
            // 返回新列表避免修改原始集合
            return new ArrayList<>(currencies);
        }
        String trimmedTarget = target.trim();
        return currencies.stream()
                .filter(currency -> StringUtils.containsIgnoreCase(currency.getCurrencyName(), trimmedTarget))
                .toList();
    }

    private List<CurrencyTemplateBo> adjustCurrencyRates(List<CurrencyTemplateBo> currencies, CurrencyTemplateBo baseCurrency) {
        return currencies.stream()
                .map(currency -> createAdjustedCurrency(currency, baseCurrency.getRate()))
                .toList();
    }

    private CurrencyTemplateBo createAdjustedCurrency(CurrencyTemplateBo original, BigDecimal baseRate) {
        CurrencyTemplateBo adjustedCurrency = new CurrencyTemplateBo();
        adjustedCurrency.setCurrencyId(original.getCurrencyId());
        adjustedCurrency.setCurrencyName(original.getCurrencyName());
        if (baseRate == null || baseRate.compareTo(BigDecimal.ZERO) <= 0 || original.getRate() == null) {
            adjustedCurrency.setRate(original.getRate());
            return adjustedCurrency;
        }
        BigDecimal newRate = original.getRate().divide(baseRate, 6, RoundingMode.HALF_UP);
        adjustedCurrency.setRate(newRate);
        return adjustedCurrency;
    }
}
