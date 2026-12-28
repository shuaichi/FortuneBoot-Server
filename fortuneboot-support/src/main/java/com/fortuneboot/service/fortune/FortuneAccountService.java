package com.fortuneboot.service.fortune;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneAccountAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneAccountAdjustCommand;
import com.fortuneboot.domain.command.fortune.FortuneAccountModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.query.fortune.FortuneAccountQuery;
import com.fortuneboot.domain.vo.fortune.include.AccountTypeAssetsVo;
import com.fortuneboot.domain.vo.fortune.include.CreditCardVo;
import com.fortuneboot.domain.vo.fortune.include.FortuneAssetsLiabilitiesVo;
import com.fortuneboot.domain.vo.fortune.include.FortunePieVo;
import com.fortuneboot.factory.fortune.factory.FortuneAccountFactory;
import com.fortuneboot.factory.fortune.factory.FortuneBookFactory;
import com.fortuneboot.factory.fortune.factory.FortuneGroupFactory;
import com.fortuneboot.factory.fortune.model.FortuneBookModel;
import com.fortuneboot.factory.fortune.model.FortuneAccountModel;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.service.fortune.order.FinanceOrderReferenceGuard;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillReferenceGuard;
import org.apache.commons.lang3.StringUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.domain.bo.fortune.tenplate.CurrencyTemplateBo;

/**
 * @Author work.chi.zhang@gmail.com
 * @Date 2025/1/10 22:48
 **/
@Slf4j
@Service
public class FortuneAccountService {

    private final FortuneAccountRepo fortuneAccountRepo;

    private final FortuneAccountFactory fortuneAccountFactory;

    private final FortuneBillRepo fortuneBillRepo;

    private final FinanceOrderReferenceGuard financeOrderReferenceGuard;

    private final FortuneBillService fortuneBillService;

    private final FortuneGroupFactory fortuneGroupFactory;

    private final FortuneBookFactory fortuneBookFactory;

    private final ApplicationScopeBo applicationScopeBo;

    private final FortuneRecurringBillReferenceGuard recurringBillReferenceGuard;

    @Autowired(required = false)
    private org.springframework.transaction.support.TransactionTemplate transactionTemplate;

    @Autowired(required = false)
    private com.fortuneboot.repository.fortune.FortuneBalanceSnapshotRepo fortuneBalanceSnapshotRepo;

    @Autowired(required = false)
    private com.fortuneboot.repository.fortune.FortuneBookRepo fortuneBookRepo;

    @Autowired(required = false)
    private com.fortuneboot.service.fortune.deposit.DepositReferenceGuard depositReferenceGuard;

    public FortuneAccountService(FortuneAccountRepo fortuneAccountRepo,
                                 FortuneAccountFactory fortuneAccountFactory,
                                 FortuneBillRepo fortuneBillRepo,
                                 FinanceOrderReferenceGuard financeOrderReferenceGuard,
                                 FortuneBillService fortuneBillService,
                                 FortuneGroupFactory fortuneGroupFactory,
                                 FortuneBookFactory fortuneBookFactory,
                                 ApplicationScopeBo applicationScopeBo) {
        this(fortuneAccountRepo, fortuneAccountFactory, fortuneBillRepo, financeOrderReferenceGuard,
                fortuneBillService, fortuneGroupFactory, fortuneBookFactory, applicationScopeBo, null);
    }

    @Autowired
    public FortuneAccountService(FortuneAccountRepo fortuneAccountRepo,
                                 FortuneAccountFactory fortuneAccountFactory,
                                 FortuneBillRepo fortuneBillRepo,
                                 FinanceOrderReferenceGuard financeOrderReferenceGuard,
                                 FortuneBillService fortuneBillService,
                                 FortuneGroupFactory fortuneGroupFactory,
                                 FortuneBookFactory fortuneBookFactory,
                                 ApplicationScopeBo applicationScopeBo,
                                 FortuneRecurringBillReferenceGuard recurringBillReferenceGuard) {
        this.fortuneAccountRepo = fortuneAccountRepo;
        this.fortuneAccountFactory = fortuneAccountFactory;
        this.fortuneBillRepo = fortuneBillRepo;
        this.financeOrderReferenceGuard = financeOrderReferenceGuard;
        this.fortuneBillService = fortuneBillService;
        this.fortuneGroupFactory = fortuneGroupFactory;
        this.fortuneBookFactory = fortuneBookFactory;
        this.applicationScopeBo = applicationScopeBo;
        this.recurringBillReferenceGuard = recurringBillReferenceGuard;
    }

    public IPage<FortuneAccountEntity> getPage(FortuneAccountQuery query) {
        return fortuneAccountRepo.page(query.toPage(), query.addQueryCondition());
    }

    public List<FortuneAccountEntity> getEnableAccountList(Long groupId) {
        return fortuneAccountRepo.getEnableAccountList(groupId);
    }

    public void add(FortuneAccountAddCommand addCommand) {
        if (Objects.equals(AccountTypeEnum.DEPOSIT.getValue(), addCommand.getAccountType())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_ACCOUNT_MANAGED_READONLY);
        }
        addCommand.setCurrencyCode(
                FortuneCurrencyValidator.normalizeAndValidate(addCommand.getCurrencyCode(), applicationScopeBo));
        FortuneAccountModel fortuneAccountModel = fortuneAccountFactory.create();
        fortuneAccountModel.loadAddCommand(addCommand);
        fortuneAccountModel.checkAccountType();
        fortuneAccountModel.insert();
        log.info("[账户管理] 新增账户成功, groupId={}, accountId={}, accountName={}, type={}, currency={}, balance={}, initialBalance={}",
                fortuneAccountModel.getGroupId(), fortuneAccountModel.getAccountId(),
                fortuneAccountModel.getAccountName(), fortuneAccountModel.getAccountType(),
                fortuneAccountModel.getCurrencyCode(), fortuneAccountModel.getBalance(),
                fortuneAccountModel.getInitialBalance());
    }

    @Transactional(rollbackFor = Exception.class)
    public void modify(FortuneAccountModifyCommand modifyCommand) {
        modifyCommand.setCurrencyCode(
                FortuneCurrencyValidator.normalizeAndValidate(modifyCommand.getCurrencyCode(), applicationScopeBo));
        // 【工程陷阱说明 / 防误报】：必须在事务内第一条普通 SELECT（loadById）之前先执行 lockGroupScope（UPDATE 行锁），
        // 避免 MySQL REPEATABLE READ 在加锁前生成陈旧 MVCC ReadView，导致后续 existAnyAccountReferenceIncludeDeleted 漏判并发新提交账单。
        financeOrderReferenceGuard.lockGroupScope(modifyCommand.getGroupId());
        if (Objects.equals(AccountTypeEnum.DEPOSIT.getValue(), modifyCommand.getAccountType())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_ACCOUNT_MANAGED_READONLY);
        }
        FortuneAccountModel fortuneAccountModel = fortuneAccountFactory.loadById(modifyCommand.getAccountId());
        fortuneAccountModel.checkGroupId(modifyCommand.getGroupId());
        if (Objects.equals(AccountTypeEnum.DEPOSIT.getValue(), fortuneAccountModel.getAccountType())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_ACCOUNT_MANAGED_READONLY);
        }
        if (StringUtils.isNotBlank(modifyCommand.getCurrencyCode())
                && !StringUtils.equalsIgnoreCase(fortuneAccountModel.getCurrencyCode(), modifyCommand.getCurrencyCode())) {
            if (Boolean.TRUE.equals(fortuneBillRepo.existAnyAccountReferenceIncludeDeleted(modifyCommand.getAccountId()))) {
                throw new ApiException(ErrorCode.Business.ACCOUNT_USED_CANNOT_REMOVE, fortuneAccountModel.getAccountName());
            }
            if (Objects.nonNull(recurringBillReferenceGuard)) {
                recurringBillReferenceGuard.ensureAccountNotReferenced(
                        modifyCommand.getGroupId(), modifyCommand.getAccountId(), fortuneAccountModel.getAccountName());
            }
            if (Objects.nonNull(depositReferenceGuard)) {
                depositReferenceGuard.ensureAccountNotReferenced(
                        modifyCommand.getGroupId(), modifyCommand.getAccountId(), fortuneAccountModel.getAccountName());
            }
        }
        fortuneAccountModel.loadModifyCommand(modifyCommand);
        fortuneAccountModel.checkAccountType();
        // 显式置空 balance，防止全字段 updateById 将旧余额回写覆盖并发原子更新
        fortuneAccountModel.setBalance(null);
        fortuneAccountModel.updateById();
        if (Objects.isNull(fortuneAccountModel.getCardNo())
                || Objects.isNull(fortuneAccountModel.getIcon())
                || Objects.isNull(fortuneAccountModel.getBillDay())
                || Objects.isNull(fortuneAccountModel.getRepayDay())
                || Objects.isNull(fortuneAccountModel.getCreditLimit())
                || Objects.isNull(fortuneAccountModel.getApr())
                || Objects.isNull(fortuneAccountModel.getSort())
                || Objects.isNull(fortuneAccountModel.getRemark())) {
            fortuneAccountRepo.update(null, new LambdaUpdateWrapper<FortuneAccountEntity>()
                    .eq(FortuneAccountEntity::getAccountId, fortuneAccountModel.getAccountId())
                    .eq(FortuneAccountEntity::getGroupId, fortuneAccountModel.getGroupId())
                    .set(Objects.isNull(fortuneAccountModel.getCardNo()), FortuneAccountEntity::getCardNo, null)
                    .set(Objects.isNull(fortuneAccountModel.getIcon()), FortuneAccountEntity::getIcon, null)
                    .set(Objects.isNull(fortuneAccountModel.getBillDay()), FortuneAccountEntity::getBillDay, null)
                    .set(Objects.isNull(fortuneAccountModel.getRepayDay()), FortuneAccountEntity::getRepayDay, null)
                    .set(Objects.isNull(fortuneAccountModel.getCreditLimit()), FortuneAccountEntity::getCreditLimit, null)
                    .set(Objects.isNull(fortuneAccountModel.getApr()), FortuneAccountEntity::getApr, null)
                    .set(Objects.isNull(fortuneAccountModel.getSort()), FortuneAccountEntity::getSort, null)
                    .set(Objects.isNull(fortuneAccountModel.getRemark()), FortuneAccountEntity::getRemark, ""));
        }
    }

    private <T> void updateAccountField(Long groupId, Long accountId,
                                        SFunction<FortuneAccountEntity, T> column, T value) {
        FortuneAccountModel fortuneAccountModel = fortuneAccountFactory.loadById(accountId);
        fortuneAccountModel.checkGroupId(groupId);
        if (Objects.equals(AccountTypeEnum.DEPOSIT.getValue(), fortuneAccountModel.getAccountType())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_ACCOUNT_MANAGED_READONLY);
        }
        LambdaUpdateWrapper<FortuneAccountEntity> wrapper = new LambdaUpdateWrapper<FortuneAccountEntity>()
                .eq(FortuneAccountEntity::getAccountId, accountId)
                .eq(FortuneAccountEntity::getGroupId, groupId)
                .set(column, value);
        fortuneAccountRepo.update(null, wrapper);
        log.info("[账户管理] 账户状态/开关变更完成, groupId={}, accountId={}, newValue={}", groupId, accountId, value);
    }

    public void moveToRecycleBin(Long groupId, Long accountId) {
        this.updateAccountField(groupId, accountId, FortuneAccountEntity::getRecycleBin, Boolean.TRUE);
    }

    @Transactional(rollbackFor = Exception.class)
    public void remove(Long groupId, Long accountId) {
        // 事务首条 SQL 先锁分组，避免 MySQL REPEATABLE READ 下加锁前普通 SELECT 冻结陈旧 ReadView
        financeOrderReferenceGuard.lockGroupScope(groupId);
        FortuneAccountModel fortuneAccountModel = fortuneAccountFactory.loadById(accountId);
        fortuneAccountModel.checkGroupId(groupId);
        if (Objects.equals(AccountTypeEnum.DEPOSIT.getValue(), fortuneAccountModel.getAccountType())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_ACCOUNT_MANAGED_READONLY);
        }
        Boolean exist = fortuneBillRepo.existAnyAccountReferenceIncludeDeleted(accountId);
        if (exist) {
            throw new ApiException(ErrorCode.Business.ACCOUNT_USED_CANNOT_REMOVE, fortuneAccountModel.getAccountName());
        }
        if (Objects.nonNull(recurringBillReferenceGuard)) {
            recurringBillReferenceGuard.ensureAccountNotReferenced(groupId, accountId, fortuneAccountModel.getAccountName());
        }
        if (Objects.nonNull(depositReferenceGuard)) {
            depositReferenceGuard.ensureAccountNotReferenced(groupId, accountId, fortuneAccountModel.getAccountName());
        }
        clearBookDefaultAccountReferences(groupId, accountId);
        fortuneAccountModel.deleteById();
        if (Objects.nonNull(fortuneBalanceSnapshotRepo)) {
            fortuneBalanceSnapshotRepo.remove(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<com.fortuneboot.domain.entity.fortune.FortuneBalanceSnapshotEntity>()
                            .eq(com.fortuneboot.domain.entity.fortune.FortuneBalanceSnapshotEntity::getAccountId, accountId));
        }
    }

    private void clearBookDefaultAccountReferences(Long groupId, Long accountId) {
        if (Objects.isNull(fortuneBookRepo) || Objects.isNull(groupId) || Objects.isNull(accountId)) {
            return;
        }
        fortuneBookRepo.update(null, new LambdaUpdateWrapper<com.fortuneboot.domain.entity.fortune.FortuneBookEntity>()
                .eq(com.fortuneboot.domain.entity.fortune.FortuneBookEntity::getGroupId, groupId)
                .eq(com.fortuneboot.domain.entity.fortune.FortuneBookEntity::getDefaultExpenseAccountId, accountId)
                .set(com.fortuneboot.domain.entity.fortune.FortuneBookEntity::getDefaultExpenseAccountId, null));
        fortuneBookRepo.update(null, new LambdaUpdateWrapper<com.fortuneboot.domain.entity.fortune.FortuneBookEntity>()
                .eq(com.fortuneboot.domain.entity.fortune.FortuneBookEntity::getGroupId, groupId)
                .eq(com.fortuneboot.domain.entity.fortune.FortuneBookEntity::getDefaultIncomeAccountId, accountId)
                .set(com.fortuneboot.domain.entity.fortune.FortuneBookEntity::getDefaultIncomeAccountId, null));
        fortuneBookRepo.update(null, new LambdaUpdateWrapper<com.fortuneboot.domain.entity.fortune.FortuneBookEntity>()
                .eq(com.fortuneboot.domain.entity.fortune.FortuneBookEntity::getGroupId, groupId)
                .eq(com.fortuneboot.domain.entity.fortune.FortuneBookEntity::getDefaultTransferOutAccountId, accountId)
                .set(com.fortuneboot.domain.entity.fortune.FortuneBookEntity::getDefaultTransferOutAccountId, null));
        fortuneBookRepo.update(null, new LambdaUpdateWrapper<com.fortuneboot.domain.entity.fortune.FortuneBookEntity>()
                .eq(com.fortuneboot.domain.entity.fortune.FortuneBookEntity::getGroupId, groupId)
                .eq(com.fortuneboot.domain.entity.fortune.FortuneBookEntity::getDefaultTransferInAccountId, accountId)
                .set(com.fortuneboot.domain.entity.fortune.FortuneBookEntity::getDefaultTransferInAccountId, null));
    }

    public void putBack(Long groupId, Long accountId) {
        this.updateAccountField(groupId, accountId, FortuneAccountEntity::getRecycleBin, Boolean.FALSE);
    }

    public void canExpense(Long groupId, Long accountId) {
        this.updateAccountField(groupId, accountId, FortuneAccountEntity::getCanExpense, Boolean.TRUE);
    }

    public void cannotExpense(Long groupId, Long accountId) {
        this.updateAccountField(groupId, accountId, FortuneAccountEntity::getCanExpense, Boolean.FALSE);
    }

    public void canIncome(Long groupId, Long accountId) {
        this.updateAccountField(groupId, accountId, FortuneAccountEntity::getCanIncome, Boolean.TRUE);
    }

    public void cannotIncome(Long groupId, Long accountId) {
        this.updateAccountField(groupId, accountId, FortuneAccountEntity::getCanIncome, Boolean.FALSE);
    }

    public void canTransferOut(Long groupId, Long accountId) {
        this.updateAccountField(groupId, accountId, FortuneAccountEntity::getCanTransferOut, Boolean.TRUE);
    }

    public void cannotTransferOut(Long groupId, Long accountId) {
        this.updateAccountField(groupId, accountId, FortuneAccountEntity::getCanTransferOut, Boolean.FALSE);
    }

    public void canTransferIn(Long groupId, Long accountId) {
        this.updateAccountField(groupId, accountId, FortuneAccountEntity::getCanTransferIn, Boolean.TRUE);
    }

    public void cannotTransferIn(Long groupId, Long accountId) {
        this.updateAccountField(groupId, accountId, FortuneAccountEntity::getCanTransferIn, Boolean.FALSE);
    }

    public void includeAccount(Long groupId, Long accountId) {
        this.updateAccountField(groupId, accountId, FortuneAccountEntity::getInclude, Boolean.TRUE);
    }

    public void excludeAccount(Long groupId, Long accountId) {
        this.updateAccountField(groupId, accountId, FortuneAccountEntity::getInclude, Boolean.FALSE);
    }

    public void enable(Long groupId, Long accountId) {
        this.updateAccountField(groupId, accountId, FortuneAccountEntity::getEnable, Boolean.TRUE);
    }

    public void disable(Long groupId, Long accountId) {
        this.updateAccountField(groupId, accountId, FortuneAccountEntity::getEnable, Boolean.FALSE);
    }

    public List<FortunePieVo> getTotalAssets(Long groupId) {
        // 1) 获取分组默认币种
        String defaultCurrency = fortuneGroupFactory.loadById(groupId).getDefaultCurrency();

        // 2) 查询该分组启用账户
        List<FortuneAccountEntity> accounts = fortuneAccountRepo.getEnableAccountList(groupId);

        // 3) 获取汇率模板（以 USD 为基础：1 USD = rate 本币）
        List<CurrencyTemplateBo> rateList = applicationScopeBo.getCurrencyTemplateBoList();

        // 4) 将各账户余额按“账户币种 → USD → 分组默认币种”转换，并累计
        List<FortunePieVo> result = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;

        for (FortuneAccountEntity acc : accounts) {
            if (Boolean.TRUE.equals(acc.getInclude())
                    && acc.getBalance() != null
                    && acc.getBalance().compareTo(BigDecimal.ZERO) > 0) {

                BigDecimal rawConverted = tryConvertCurrencyForInclude(acc, defaultCurrency, rateList);
                if (rawConverted == null) {
                    continue;
                }
                BigDecimal converted = rawConverted.setScale(2, RoundingMode.HALF_UP);

                if (converted.compareTo(BigDecimal.ZERO) > 0) {
                    FortunePieVo vo = new FortunePieVo();
                    vo.setName(acc.getAccountName());
                    vo.setValue(converted);
                    result.add(vo);
                    total = total.add(converted);
                }
            }
        }

        // 5) 计算百分比
        if (total.compareTo(BigDecimal.ZERO) > 0) {
            for (FortunePieVo vo : result) {
                BigDecimal percent = vo.getValue()
                        .divide(total, 10, RoundingMode.HALF_UP)
                        .multiply(new BigDecimal("100"))
                        .setScale(2, RoundingMode.HALF_UP);
                vo.setPercent(percent);
            }
        } else {
            for (FortunePieVo vo : result) {
                vo.setPercent(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            }
        }

        return result;
    }

    /**
     * 货币转换（账本汇率以 USD 为基础：1 USD = rate 本币，大小写不敏感且空值安全）
     */
    private BigDecimal convertCurrency(BigDecimal amount,
                                       String sourceCurrency,
                                       String targetCurrency,
                                       List<CurrencyTemplateBo> rateList) {
        if (StringUtils.isBlank(sourceCurrency) || StringUtils.isBlank(targetCurrency)) {
            return amount;
        }
        return FortuneCurrencyValidator.convertCurrency(amount, sourceCurrency, targetCurrency, rateList);
    }

    /**
     * 【工程约束 / 防误报】仅用于只读统计与仪表盘资产/负债汇总（FortuneIncludeRest / DashboardVo）：
     * 当历史升级库存在暂缺汇率的存量外币账户（APR_NOT_FOUND）时，必须跳过隔离该账户（绝不以原币金额污染本位币净资产，也不抛出 28001 阻断 DashboardVo 透出 fxQuarantinedCount / conversionIncomplete）；
     * 写路径与快照重算（convertToGroupCurrency）仍走 convertCurrency 原样抛出 APR_NOT_FOUND。
     */
    private BigDecimal tryConvertCurrencyForInclude(FortuneAccountEntity account,
                                                    String targetCurrency,
                                                    List<CurrencyTemplateBo> rateList) {
        try {
            return convertCurrency(account.getBalance(), account.getCurrencyCode(), targetCurrency, rateList);
        } catch (ApiException ex) {
            if (Objects.equals(ex.getErrorCode(), ErrorCode.Business.APR_NOT_FOUND)) {
                log.warn("[跨币种资产隔离] 跳过缺失汇率的存量外币账户汇总: groupId={}, accountId={}, currency={}, targetCurrency={}",
                        account.getGroupId(), account.getAccountId(), account.getCurrencyCode(), targetCurrency);
                return null;
            }
            throw ex;
        }
    }


    public List<FortunePieVo> getTotalLiabilities(Long groupId) {
        // 1) 获取分组默认币种
        String defaultCurrency = fortuneGroupFactory.loadById(groupId).getDefaultCurrency();

        // 2) 查询该分组启用账户
        List<FortuneAccountEntity> accounts = fortuneAccountRepo.getEnableAccountList(groupId);

        // 3) 获取汇率模板（以 USD 为基础：1 USD = rate 本币）
        List<CurrencyTemplateBo> rateList = applicationScopeBo.getCurrencyTemplateBoList();

        // 4) 将各账户余额按“账户币种 → USD → 分组默认币种”转换，并累计（负债为负数）
        List<FortunePieVo> result = new ArrayList<>();
        BigDecimal totalNeg = BigDecimal.ZERO;

        for (FortuneAccountEntity acc : accounts) {
            if (Boolean.TRUE.equals(acc.getInclude())
                    && acc.getBalance() != null
                    && acc.getBalance().compareTo(BigDecimal.ZERO) < 0) {

                BigDecimal rawConverted = tryConvertCurrencyForInclude(acc, defaultCurrency, rateList);
                if (rawConverted == null) {
                    continue;
                }
                BigDecimal converted = rawConverted.setScale(2, RoundingMode.HALF_UP);

                if (converted.compareTo(BigDecimal.ZERO) < 0) {
                    FortunePieVo vo = new FortunePieVo();
                    vo.setName(acc.getAccountName());
                    vo.setValue(converted);
                    result.add(vo);
                    totalNeg = totalNeg.add(converted);
                }
            }
        }

        // 5) 计算百分比（负数/负数 → 正百分比）
        if (totalNeg.compareTo(BigDecimal.ZERO) != 0) {
            for (FortunePieVo vo : result) {
                BigDecimal percent = vo.getValue()
                        .divide(totalNeg, 10, RoundingMode.HALF_UP)
                        .multiply(new BigDecimal("100"))
                        .setScale(2, RoundingMode.HALF_UP);
                vo.setPercent(percent);
            }
        } else {
            for (FortunePieVo vo : result) {
                vo.setPercent(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            }
        }

        return result;
    }

    public FortuneAssetsLiabilitiesVo getFortuneAssetsLiabilities(Long groupId) {
        // 1) 获取分组默认币种
        String defaultCurrency = fortuneGroupFactory.loadById(groupId).getDefaultCurrency();

        // 2) 查询该分组启用账户
        List<FortuneAccountEntity> accounts = fortuneAccountRepo.getEnableAccountList(groupId);

        // 3) 获取汇率模板（以 USD 为基础：1 USD = rate 本币）
        List<CurrencyTemplateBo> rateList = applicationScopeBo.getCurrencyTemplateBoList();

        // 4) 累计资产（>0）与负债（<0，先累负数）
        BigDecimal assets = BigDecimal.ZERO;
        BigDecimal liabilitiesNeg = BigDecimal.ZERO;

        for (FortuneAccountEntity acc : accounts) {
            if (!Boolean.TRUE.equals(acc.getInclude())) {
                continue;
            }
            if (acc.getBalance() == null || acc.getBalance().compareTo(BigDecimal.ZERO) == 0) {
                continue;
            }

            BigDecimal converted = tryConvertCurrencyForInclude(acc, defaultCurrency, rateList);
            if (converted == null) {
                continue;
            }

            if (converted.compareTo(BigDecimal.ZERO) > 0) {
                assets = assets.add(converted);
            } else if (converted.compareTo(BigDecimal.ZERO) < 0) {
                liabilitiesNeg = liabilitiesNeg.add(converted); // 累加负数
            }
        }

        // 5) 输出口径与原 SQL 一致：负债取绝对值；净资产 = 总资产 + 负债和(负数) = 总资产 - |负债|
        BigDecimal totalAssets = assets.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalLiabilities = liabilitiesNeg.abs().setScale(2, RoundingMode.HALF_UP);
        BigDecimal netAssets = totalAssets.subtract(totalLiabilities).setScale(2, RoundingMode.HALF_UP);

        FortuneAssetsLiabilitiesVo vo = new FortuneAssetsLiabilitiesVo();
        vo.setTotalAssets(totalAssets);
        vo.setTotalLiabilities(totalLiabilities);
        vo.setNetAssets(netAssets);
        return vo;
    }

    public List<AccountTypeAssetsVo> getAssetsByAccountType(Long groupId) {
        String defaultCurrency = fortuneGroupFactory.loadById(groupId).getDefaultCurrency();
        List<CurrencyTemplateBo> rateList = applicationScopeBo.getCurrencyTemplateBoList();
        Map<Integer, AccountTypeAssetsVo> resultMap = new LinkedHashMap<>();
        for (AccountTypeEnum typeEnum : AccountTypeEnum.values()) {
            AccountTypeAssetsVo vo = new AccountTypeAssetsVo();
            vo.setAccountType(typeEnum.getValue());
            vo.setAccountTypeName(typeEnum.getDescription());
            vo.setAssets(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            vo.setLiabilities(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            vo.setAccountCount(0);
            resultMap.put(typeEnum.getValue(), vo);
        }

        for (FortuneAccountEntity account : fortuneAccountRepo.getEnableAccountList(groupId)) {
            if (!Boolean.TRUE.equals(account.getInclude()) || account.getBalance() == null) {
                continue;
            }
            BigDecimal rawConverted = tryConvertCurrencyForInclude(account, defaultCurrency, rateList);
            if (rawConverted == null) {
                continue;
            }
            AccountTypeAssetsVo vo = resultMap.computeIfAbsent(account.getAccountType(), accountType -> {
                AccountTypeAssetsVo item = new AccountTypeAssetsVo();
                item.setAccountType(accountType);
                item.setAccountTypeName(String.valueOf(accountType));
                item.setAssets(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
                item.setLiabilities(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
                item.setAccountCount(0);
                return item;
            });
            BigDecimal converted = rawConverted.setScale(2, RoundingMode.HALF_UP);
            if (converted.compareTo(BigDecimal.ZERO) >= 0) {
                vo.setAssets(vo.getAssets().add(converted).setScale(2, RoundingMode.HALF_UP));
            } else {
                vo.setLiabilities(vo.getLiabilities().add(converted.abs()).setScale(2, RoundingMode.HALF_UP));
            }
            vo.setAccountCount(vo.getAccountCount() + 1);
        }
        return resultMap.values().stream().filter(vo -> vo.getAccountCount() > 0).toList();
    }

    public List<CreditCardVo> getCreditCardOverview(Long groupId) {
        return fortuneAccountRepo.getEnableAccountList(groupId).stream()
                .filter(account -> Boolean.TRUE.equals(account.getInclude()))
                .filter(account -> AccountTypeEnum.CREDIT.getValue().equals(account.getAccountType()))
                .map(account -> {
                    BigDecimal creditLimit = account.getCreditLimit() == null ? BigDecimal.ZERO : account.getCreditLimit();
                    BigDecimal balance = account.getBalance() == null ? BigDecimal.ZERO : account.getBalance();
                    BigDecimal usedAmount = balance.compareTo(BigDecimal.ZERO) < 0 ? balance.abs() : BigDecimal.ZERO;
                    CreditCardVo vo = new CreditCardVo();
                    vo.setAccountId(account.getAccountId());
                    vo.setAccountName(account.getAccountName());
                    vo.setIcon(account.getIcon());
                    vo.setCreditLimit(creditLimit.setScale(2, RoundingMode.HALF_UP));
                    vo.setUsedAmount(usedAmount.setScale(2, RoundingMode.HALF_UP));
                    vo.setAvailable(creditLimit.subtract(usedAmount).setScale(2, RoundingMode.HALF_UP));
                    vo.setUsageRate(creditLimit.compareTo(BigDecimal.ZERO) == 0 ? BigDecimal.ZERO :
                            usedAmount.divide(creditLimit, 4, RoundingMode.HALF_UP)
                                    .multiply(new BigDecimal("100"))
                                    .setScale(2, RoundingMode.HALF_UP));
                    return vo;
                }).toList();
    }

    public BigDecimal convertToGroupCurrency(Long groupId, FortuneAccountEntity account) {
        return convertToGroupCurrency(groupId, account, account.getBalance());
    }

    public BigDecimal convertToGroupCurrency(Long groupId, FortuneAccountEntity account, BigDecimal balance) {
        if (balance == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        String defaultCurrency = fortuneGroupFactory.loadById(groupId).getDefaultCurrency();
        return convertToGroupCurrency(defaultCurrency, account, balance);
    }

    public BigDecimal convertToGroupCurrency(String groupDefaultCurrency, FortuneAccountEntity account, BigDecimal balance) {
        if (balance == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        List<CurrencyTemplateBo> rateList = applicationScopeBo.getCurrencyTemplateBoList();
        return convertCurrency(balance, account.getCurrencyCode(), groupDefaultCurrency, rateList)
                .setScale(2, RoundingMode.HALF_UP);
    }

    public void balanceAdjust(FortuneAccountAdjustCommand adjustCommand) {
        // 【工程陷阱说明 / 防误报】：
        // 1. 事务外预读 groupId，进入写事务后首条 SQL 立即执行 lockGroupScope，避免 MySQL REPEATABLE READ 在加锁前生成陈旧 ReadView；
        // 2. 严格对齐全仓全局锁序（group -> account），彻底消除并发记账/改账/快照重算与余额调整之间的 AB-BA 死锁。
        Long preGroupId = adjustCommand.getBookId() == null
                ? null : fortuneBookFactory.loadById(adjustCommand.getBookId()).getGroupId();
        Runnable action = () -> {
            if (preGroupId != null) {
                financeOrderReferenceGuard.lockGroupScope(preGroupId);
            }
            if (adjustCommand.getAccountId() == null || fortuneAccountRepo.lockAccount(adjustCommand.getAccountId()) != 1) {
                throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, adjustCommand.getAccountId(), "账户");
            }
            FortuneAccountEntity lockedAccount = fortuneAccountRepo.selectByIdForUpdate(adjustCommand.getAccountId());
            if (lockedAccount == null) {
                throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, adjustCommand.getAccountId(), "账户");
            }
            if (Objects.equals(AccountTypeEnum.DEPOSIT.getValue(), lockedAccount.getAccountType())) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_ACCOUNT_MANAGED_READONLY);
            }
            FortuneBookModel bookModel = fortuneBookFactory.loadById(adjustCommand.getBookId());
            if (preGroupId != null && !Objects.equals(preGroupId, bookModel.getGroupId())) {
                throw new ApiException(ErrorCode.Business.ACCOUNT_NOT_MATCH_GROUP);
            }
            bookModel.checkUsable();
            FortuneAccountModel fortuneAccountModel = new FortuneAccountModel(lockedAccount, fortuneAccountRepo);
            fortuneAccountModel.checkGroupId(bookModel.getGroupId());
            fortuneAccountModel.checkEnable();
            BigDecimal beforeBalance = fortuneAccountModel.getBalance();
            FortuneBillAddCommand fortuneBillAddCommand = fortuneAccountModel.loadAdjustCommand(adjustCommand);
            Long adjustBillId = fortuneBillService.addAdjustBillInLockedGroup(fortuneBillAddCommand);
            fortuneAccountModel.addBalanceAtomic(fortuneBillAddCommand.getAmount());
            log.info("[账户管理] 余额调整完成, groupId={}, bookId={}, accountId={}, beforeBalance={}, targetBalance={}, delta={}, adjustBillId={}",
                    fortuneAccountModel.getGroupId(), adjustCommand.getBookId(), fortuneAccountModel.getAccountId(),
                    beforeBalance, adjustCommand.getBalance(), fortuneBillAddCommand.getAmount(), adjustBillId);
        };
        if (transactionTemplate != null) {
            transactionTemplate.executeWithoutResult(status -> action.run());
        } else {
            action.run();
        }
    }

}
