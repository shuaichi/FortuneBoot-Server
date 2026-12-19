package com.fortuneboot.runner;

import com.fortuneboot.service.fortune.FortuneCurrencyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 货币模板Runner
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/17 00:35
 **/
@Slf4j
@Component
@RequiredArgsConstructor
public class CurrencyTemplateRunner implements ApplicationRunner {

    private final FortuneCurrencyService fortuneCurrencyService;

    @Value("${fortuneboot.currency.auto-refresh-enabled:true}")
    private boolean autoRefreshEnabled = true;

    @Override
    public void run(ApplicationArguments args) {
        fortuneCurrencyService.loadCurrencyTemplate();
        if (autoRefreshEnabled) {
            fortuneCurrencyService.scheduleDailyTask();
            fortuneCurrencyService.refreshCurrencyAsync();
            log.info("[启动初始化] 货币汇率定时调度与首次异步刷新已启用");
        } else {
            log.info("[启动初始化] 已按配置关闭货币汇率外网自动刷新（auto-refresh-enabled=false）");
        }
    }
}
