package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.constant.DepositConstants;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositInstallmentStatusEnum;
import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositReminderTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositStatusEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneAccountAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.deposit.DepositScheduleCommand;
import com.fortuneboot.domain.command.fortune.deposit.DepositPreviewScheduleCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositConfirmCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositExtraCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositEarlyWithdrawCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositRemoveInstallmentCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositRemoveExtraCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.dto.fortune.deposit.EarlyWithdrawCalculation;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.domain.query.fortune.deposit.FortuneDepositQuery;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositEntity;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositExtraEntity;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity;
import com.fortuneboot.domain.vo.fortune.deposit.DepositScheduleInstallment;
import com.fortuneboot.domain.vo.fortune.deposit.DepositSchedulePreviewVo;
import com.fortuneboot.domain.vo.fortune.deposit.DepositSchedulePlan;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositDetailVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositListVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositExportVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositMachineExportVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositConfirmVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositReminderVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositExtraVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositEarlyWithdrawPreviewVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositEarlyWithdrawVo;
import com.fortuneboot.factory.fortune.factory.FortuneAccountFactory;
import com.fortuneboot.factory.fortune.factory.FortuneBookFactory;
import com.fortuneboot.factory.fortune.model.FortuneAccountModel;
import com.fortuneboot.factory.fortune.model.FortuneBookModel;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositExtraRepo;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositInstallmentRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneFileRepo;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositRepo;
import com.fortuneboot.service.fortune.FortuneBillService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 存单服务：建单、查询、确认、额外利息、提前支取、作废、提醒。
 *
 * @author fortuneboot
 */
@Service
@RequiredArgsConstructor
public class FortuneDepositService {

    private final FortuneDepositRepo depositRepo;
    private final FortuneDepositInstallmentRepo installmentRepo;
    private final FortuneDepositExtraRepo extraRepo;
    private final FortuneAccountFactory accountFactory;
    private final FortuneBookFactory bookFactory;
    private final FortuneBillService billService;
    private final FortuneBillRepo fortuneBillRepo;
    private final FortuneFileRepo fortuneFileRepo;
    /** 无状态纯函数内核，直接实例化，不进 Spring 容器。 */
    private final DepositScheduleCalculator calculator = new DepositScheduleCalculator();
    private final DepositEarlyWithdrawCalculator earlyWithdrawCalculator = new DepositEarlyWithdrawCalculator();
    private final DepositInterestCategoryResolver interestCategoryResolver;
    private final Clock clock;

    /** 今天（统一走可注入时钟，业务代码禁止散落 LocalDate.now()）。 */
    private LocalDate today() {
        return LocalDate.now(clock);
    }

    /** 当前时间到秒（统一走可注入时钟）。 */
    private LocalDateTime nowAtSecond() {
        return LocalDateTime.now(clock).withNano(0);
    }

    // =====================================================================
    // 建单（T-03）
    // =====================================================================
    @Transactional(rollbackFor = Exception.class)
    public FortuneDepositDetailVo add(FortuneDepositAddCommand command) {
        // 幂等：同 requestId 直接返回原单
        FortuneDepositEntity existing = depositRepo.getByRequestId(command.getBookId(), command.getRequestId());
        if (existing != null) {
            return detail(command.getBookId(), existing.getDepositId());
        }

        FortuneBookModel book = bookFactory.loadById(command.getBookId());
        FortuneBookEntity bookEntity = unwrapBook(book);
        Long groupId = bookEntity.getGroupId();
        String currency = bookEntity.getDefaultCurrency();

        // 银行卡账户校验：存在、启用、可转出、同组
        FortuneAccountModel bankAccount = loadBankAccount(command.getBankAccountId(), groupId);

        // 默认存单名
        String depositName = (command.getDepositName() == null || command.getDepositName().isBlank())
                ? DepositConstants.DEFAULT_DEPOSIT_NAME_PREFIX + command.getStartDate()
                : command.getDepositName();

        // 计息计划
        DepositScheduleCommand scheduleCommand = DepositScheduleCommand.builder()
                .principal(command.getPrincipal())
                .annualRate(command.getAnnualRate())
                .startDate(command.getStartDate())
                .termMonths(command.getTermMonths())
                .interestType(command.getInterestType())
                .payFrequency(command.getPayFrequency())
                .payDay(command.getPayDay())
                .build();
        DepositSchedulePlan plan = calculator.calculate(scheduleCommand);

        // 1) 建存单账户（固定存款）
        Long depositAccountId = createDepositAccount(depositName, currency, groupId);

        // 2) 插存单主表
        FortuneDepositEntity deposit = new FortuneDepositEntity();
        deposit.setBookId(command.getBookId());
        deposit.setGroupId(groupId);
        deposit.setDepositName(depositName);
        deposit.setRequestId(blankToNull(command.getRequestId()));
        deposit.setAccountId(depositAccountId);
        deposit.setBankAccountId(command.getBankAccountId());
        deposit.setPrincipal(command.getPrincipal());
        deposit.setAnnualRate(command.getAnnualRate());
        deposit.setStartDate(command.getStartDate());
        deposit.setMaturityDate(plan.getMaturityDate());
        deposit.setTermMonths(command.getTermMonths());
        deposit.setInterestType(command.getInterestType());
        deposit.setPayFrequency(command.getPayFrequency());
        deposit.setPayDay(command.getPayDay());
        deposit.setStatus(DepositStatusEnum.ACTIVE.getValue());
        deposit.setInstallmentCount(plan.getInstallments().size());
        deposit.setTotalInterest(plan.getTotalInterest());
        deposit.setCurrencyCode(currency);
        deposit.setRemark(command.getRemark());
        depositRepo.save(deposit);
        Long depositId = deposit.getDepositId();

        // 3) 插所有期次（待收）
        for (DepositScheduleInstallment item : plan.getInstallments()) {
            FortuneDepositInstallmentEntity row = new FortuneDepositInstallmentEntity();
            row.setDepositId(depositId);
            row.setBookId(command.getBookId());
            row.setSeq(item.getSeq());
            row.setPeriodStart(item.getPeriodStart());
            row.setDueDate(item.getDueDate());
            row.setDays(item.getDays());
            row.setInterestAmount(item.getInterestAmount());
            row.setPrincipalAmount(item.getPrincipalAmount());
            row.setStatus(DepositInstallmentStatusEnum.PENDING.getValue());
            installmentRepo.save(row);
        }

        // 4) 建单转账流水：银行卡 → 存单账户，金额=本金，交易日=起存日
        createTransferBill(command.getBookId(), command.getBankAccountId(), depositAccountId,
                command.getPrincipal(), command.getStartDate().atStartOfDay(),
                String.format(DepositConstants.BILL_TITLE_CREATE, depositName), depositId);

        return detail(command.getBookId(), depositId);
    }

    // =====================================================================
    // 存单编辑（G-3）：档1干净单全字段重建；档2已有流水仅名称/备注
    // =====================================================================
    @Transactional(rollbackFor = Exception.class)
    public FortuneDepositDetailVo modify(com.fortuneboot.domain.command.fortune.deposit.FortuneDepositModifyCommand command) {
        FortuneDepositEntity deposit = loadDeposit(command.getBookId(), command.getDepositId());
        if (!deposit.getStatus().equals(DepositStatusEnum.ACTIVE.getValue())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAMS_LOCKED);
        }
        var installments = installmentRepo.listByDepositId(command.getDepositId());
        boolean hasConfirmed = installments.stream()
                .anyMatch(r -> r.getStatus().equals(DepositInstallmentStatusEnum.CONFIRMED.getValue()));
        boolean clean = !hasConfirmed && extraRepo.listByDepositId(command.getDepositId()).isEmpty();
        if (!clean) {
            // 档2：只允许改名称与备注，其余字段变化一律 33015
            // BigDecimal 用 compareTo 比较（DB 读出的 scale 与入参可能不同，equals 会误判）
            boolean principalChanged = command.getPrincipal() == null
                    || deposit.getPrincipal() == null
                    || command.getPrincipal().compareTo(deposit.getPrincipal()) != 0;
            boolean rateChanged = command.getAnnualRate() == null
                    || deposit.getAnnualRate() == null
                    || command.getAnnualRate().compareTo(deposit.getAnnualRate()) != 0;
            boolean otherChanged = !java.util.Objects.equals(command.getBankAccountId(), deposit.getBankAccountId())
                    || principalChanged || rateChanged
                    || !java.util.Objects.equals(command.getStartDate(), deposit.getStartDate())
                    || !java.util.Objects.equals(command.getTermMonths(), deposit.getTermMonths())
                    || !java.util.Objects.equals(command.getInterestType(), deposit.getInterestType())
                    || !java.util.Objects.equals(command.getPayFrequency(), deposit.getPayFrequency())
                    || !java.util.Objects.equals(command.getPayDay(), deposit.getPayDay());
            if (otherChanged) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_PARAMS_LOCKED);
            }
            deposit.setDepositName(command.getDepositName());
            deposit.setRemark(command.getRemark());
            depositRepo.updateById(deposit);
            return detail(command.getBookId(), command.getDepositId());
        }

        // 档1：校验参数（同建单口径）
        validateModifyParams(command);
        FortuneBookModel book = bookFactory.loadById(command.getBookId());
        FortuneBookEntity bookEntity = unwrapBook(book);
        Long groupId = bookEntity.getGroupId();
        String currency = bookEntity.getDefaultCurrency();
        FortuneAccountModel bankAccount;
        try {
            bankAccount = loadBankAccount(command.getBankAccountId(), groupId);
        } catch (ApiException ex) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_BANK_ACCOUNT_INVALID, command.getBankAccountId());
        }
        String depositName = (command.getDepositName() == null || command.getDepositName().isBlank())
                ? DepositConstants.DEFAULT_DEPOSIT_NAME_PREFIX + command.getStartDate()
                : command.getDepositName();
        DepositSchedulePlan plan = calculator.calculate(DepositScheduleCommand.builder()
                .principal(command.getPrincipal()).annualRate(command.getAnnualRate())
                .startDate(command.getStartDate()).termMonths(command.getTermMonths())
                .interestType(command.getInterestType()).payFrequency(command.getPayFrequency())
                .payDay(command.getPayDay()).build());

        // 1) 撤销旧建单转账流水（回滚余额）
        LambdaQueryWrapper<FortuneBillEntity> billWrapper = new LambdaQueryWrapper<>();
        billWrapper.eq(FortuneBillEntity::getDepositId, command.getDepositId())
                .eq(FortuneBillEntity::getBookId, command.getBookId())
                .eq(FortuneBillEntity::getBillType, BillTypeEnum.TRANSFER.getValue());
        for (FortuneBillEntity bill : fortuneBillRepo.list(billWrapper)) {
            billService.remove(command.getBookId(), bill.getBillId());
        }
        // 2) 删除旧期次并重建
        LambdaQueryWrapper<FortuneDepositInstallmentEntity> oldRows = new LambdaQueryWrapper<>();
        oldRows.eq(FortuneDepositInstallmentEntity::getDepositId, command.getDepositId());
        installmentRepo.remove(oldRows);
        for (DepositScheduleInstallment item : plan.getInstallments()) {
            FortuneDepositInstallmentEntity row = new FortuneDepositInstallmentEntity();
            row.setDepositId(command.getDepositId());
            row.setBookId(command.getBookId());
            row.setSeq(item.getSeq());
            row.setPeriodStart(item.getPeriodStart());
            row.setDueDate(item.getDueDate());
            row.setDays(item.getDays());
            row.setInterestAmount(item.getInterestAmount());
            row.setPrincipalAmount(item.getPrincipalAmount());
            row.setStatus(DepositInstallmentStatusEnum.PENDING.getValue());
            installmentRepo.save(row);
        }
        // 3) 同步存单账户名称/币种（余额由下面的建单转账流水驱动，不在这里直接改，避免重复加钱）
        if (deposit.getAccountId() != null) {
            FortuneAccountModel depositAccount = accountFactory.loadById(deposit.getAccountId());
            depositAccount.setAccountName(depositName);
            depositAccount.setCurrencyCode(currency);
            depositAccount.updateById();
        }
        // 4) 重写存单主表（requestId 不变）
        deposit.setDepositName(depositName);
        deposit.setBankAccountId(command.getBankAccountId());
        deposit.setPrincipal(command.getPrincipal());
        deposit.setAnnualRate(command.getAnnualRate());
        deposit.setStartDate(command.getStartDate());
        deposit.setMaturityDate(plan.getMaturityDate());
        deposit.setTermMonths(command.getTermMonths());
        deposit.setInterestType(command.getInterestType());
        deposit.setPayFrequency(command.getPayFrequency());
        deposit.setPayDay(command.getPayDay());
        deposit.setInstallmentCount(plan.getInstallments().size());
        deposit.setTotalInterest(plan.getTotalInterest());
        deposit.setCurrencyCode(currency);
        deposit.setRemark(command.getRemark());
        depositRepo.updateById(deposit);
        // 5) 重建建单转账流水（新本金/起存日/账户）
        createTransferBill(command.getBookId(), command.getBankAccountId(), deposit.getAccountId(),
                command.getPrincipal(), command.getStartDate().atStartOfDay(),
                String.format(DepositConstants.BILL_TITLE_CREATE, depositName), command.getDepositId());
        // 存单账户余额以新本金为准（转账可能带利息/精度差，这里显式对齐）
        if (deposit.getAccountId() != null) {
            FortuneAccountModel depositAccount = accountFactory.loadById(deposit.getAccountId());
            depositAccount.setBalance(command.getPrincipal());
            depositAccount.updateById();
        }
        return detail(command.getBookId(), command.getDepositId());
    }

    private void validateModifyParams(
            com.fortuneboot.domain.command.fortune.deposit.FortuneDepositModifyCommand command) {
        if (command.getPrincipal() == null || command.getPrincipal().compareTo(BigDecimal.ZERO) <= 0
                || command.getPrincipal().scale() > DepositConstants.AMOUNT_SCALE) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "本金非法");
        }
        if (command.getAnnualRate() == null || command.getAnnualRate().compareTo(BigDecimal.ZERO) <= 0
                || command.getAnnualRate().compareTo(new BigDecimal("100")) > 0) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "年利率非法");
        }
        if (command.getTermMonths() == null || command.getTermMonths() < 1 || command.getTermMonths() > 360) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "期限非法");
        }
        if (command.getInterestType() == null) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "付息方式必填");
        }
        if (command.getInterestType().equals(DepositInterestTypeEnum.PERIODIC.getValue())) {
            if (command.getPayFrequency() == null || command.getPayDay() == null
                    || command.getPayDay() < 1 || command.getPayDay() > 31) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "付息频率或付息日非法");
            }
        }
    }

    // =====================================================================
    // 派息计划预览（只读，不落库；与 add 共用同一计息内核）
    // =====================================================================
    /** 预览结果与建单后详情的期次逐字段一致：两者都走 calculator.calculate。 */
    public DepositSchedulePreviewVo previewSchedule(DepositPreviewScheduleCommand command) {
        DepositScheduleCommand schedule = DepositScheduleCommand.builder()
                .principal(command.getPrincipal())
                .annualRate(command.getAnnualRate())
                .startDate(command.getStartDate())
                .termMonths(command.getTermMonths())
                .interestType(command.getInterestType())
                .payFrequency(command.getPayFrequency())
                .payDay(command.getPayDay())
                .build();
        DepositSchedulePlan plan = calculator.calculate(schedule);
        return DepositSchedulePreviewVo.builder()
                .maturityDate(plan.getMaturityDate())
                .installmentCount(plan.getInstallments().size())
                .totalInterest(plan.getTotalInterest())
                .installments(plan.getInstallments().stream()
                        .map(i -> DepositSchedulePreviewVo.InstallmentVo.builder()
                                .seq(i.getSeq())
                                .periodStart(i.getPeriodStart())
                                .dueDate(i.getDueDate())
                                .days(i.getDays())
                                .interestAmount(i.getInterestAmount())
                                .principalAmount(i.getPrincipalAmount())
                                .build())
                        .toList())
                .build();
    }

    // =====================================================================
    // 详情与汇总（T-04）
    // =====================================================================
    public FortuneDepositDetailVo detail(Long bookId, Long depositId) {
        FortuneDepositEntity deposit = loadDeposit(bookId, depositId);
        return assembleDetail(deposit);
    }

    /** 分页列表（T-04）。 */
    public PageDTO<FortuneDepositListVo> getPage(FortuneDepositQuery query) {
        IPage<FortuneDepositEntity> page = depositRepo.page(query.toPage(), query.addQueryCondition());
        List<FortuneDepositListVo> rows = page.getRecords().stream().map(this::toListVo).toList();
        return new PageDTO<>(rows, page.getTotal());
    }

    /** 导出取数：不分页限制在此由 REST 层设置 pageSize。 */
    public List<FortuneDepositDetailVo> listForExport(FortuneDepositQuery query) {
        IPage<FortuneDepositEntity> page = depositRepo.page(query.toPage(), query.addQueryCondition());
        return page.getRecords().stream().map(this::assembleDetail).toList();
    }

    /** 人读导出：转 12 列中文 VO。 */
    public List<FortuneDepositExportVo> toHumanExport(List<FortuneDepositDetailVo> details) {
        return details.stream().map(d -> {
            FortuneDepositExportVo vo = new FortuneDepositExportVo();
            vo.setDepositName(d.getDepositName());
            vo.setPrincipal(d.getPrincipal());
            vo.setAnnualRate(d.getAnnualRate());
            vo.setStartDate(d.getStartDate());
            vo.setTermMonths(d.getTermMonths());
            DepositInterestTypeEnum it = d.getInterestType() == null ? null
                    : DepositInterestTypeEnum.getEnumByValue(d.getInterestType());
            vo.setInterestTypeDesc(it == null ? "" : it.getDescription());
            vo.setPayDay(d.getPayDay());
            vo.setMaturityDate(d.getMaturityDate());
            vo.setReceivedInterest(d.getReceivedInterest());
            vo.setRemainingInstallmentCount(d.getRemainingInstallmentCount());
            vo.setNextDueDate(d.getNextDueDate());
            vo.setStatusDesc(d.getStatusDesc());
            return vo;
        }).toList();
    }

    /** 机读导出：字段名固定英文、枚举原值与名、日期 ISO、金额两位小数字符串。 */
    public List<FortuneDepositMachineExportVo> toMachineExport(List<FortuneDepositDetailVo> details) {
        return details.stream().map(d -> FortuneDepositMachineExportVo.builder()
                .depositId(d.getDepositId())
                .depositName(d.getDepositName())
                .status(d.getStatus())
                .statusName(d.getStatusDesc())
                .currencyCode(d.getCurrencyCode())
                .principal(money(d.getPrincipal()))
                .annualRate(money(d.getAnnualRate()))
                .startDate(iso(d.getStartDate()))
                .maturityDate(iso(d.getMaturityDate()))
                .termMonths(d.getTermMonths())
                .interestType(d.getInterestType())
                .interestTypeName(d.getInterestType() == null ? null
                        : DepositInterestTypeEnum.getEnumByValue(d.getInterestType()).getDescription())
                .payFrequency(d.getPayFrequency())
                .payDay(d.getPayDay())
                .totalInterest(money(d.getTotalInterest()))
                .receivedInterest(money(d.getReceivedInterest()))
                .remainingInstallmentCount(d.getRemainingInstallmentCount())
                .nextDueDate(iso(d.getNextDueDate()))
                .installmentCount(d.getInstallmentCount())
                .installments(d.getInstallments() == null ? List.of() : d.getInstallments().stream()
                        .map(i -> FortuneDepositMachineExportVo.Installment.builder()
                                .seq(i.getSeq())
                                .periodStart(iso(i.getPeriodStart()))
                                .dueDate(iso(i.getDueDate()))
                                .days(i.getDays())
                                .interestAmount(money(i.getInterestAmount()))
                                .actualAmount(i.getActualAmount() == null ? null : money(i.getActualAmount()))
                                .principalAmount(money(i.getPrincipalAmount()))
                                .status(i.getStatus())
                                .statusName(i.getStatusDesc())
                                .accountName(i.getAccountName())
                                .tradeTime(dateTime(i.getTradeTime()))
                                .remark(i.getRemark())
                                .fileNames(i.getFileNames())
                                .build())
                        .toList())
                .build()).toList();
    }

    private static String money(BigDecimal v) {
        return v == null ? "0.00" : v.setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING).toPlainString();
    }

    private static String iso(LocalDate d) {
        return d == null ? null : d.toString();
    }

    /** 机读导出的时间统一为接口同格式 yyyy-MM-dd HH:mm:ss（禁止 toString 带 T/省秒）。 */
    private static final DateTimeFormatter EXPORT_DATETIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static String dateTime(LocalDateTime t) {
        return t == null ? null : t.format(EXPORT_DATETIME_FMT);
    }

    private FortuneDepositListVo toListVo(FortuneDepositEntity d) {
        FortuneDepositDetailVo detail = assembleDetail(d);
        FortuneDepositListVo vo = new FortuneDepositListVo();
        vo.setDepositId(d.getDepositId());
        vo.setDepositName(d.getDepositName());
        vo.setStatus(d.getStatus());
        vo.setStatusDesc(DepositStatusEnum.getEnumByValue(d.getStatus()).getDescription());
        vo.setPrincipal(d.getPrincipal());
        vo.setAnnualRate(d.getAnnualRate());
        vo.setStartDate(d.getStartDate());
        vo.setMaturityDate(d.getMaturityDate());
        vo.setTermMonths(d.getTermMonths());
        vo.setInstallmentCount(d.getInstallmentCount());
        vo.setTotalInterest(d.getTotalInterest());
        vo.setReceivedInterest(detail.getReceivedInterest());
        vo.setRemainingInstallmentCount(detail.getRemainingInstallmentCount());
        vo.setNextDueDate(detail.getNextDueDate());
        return vo;
    }

    private FortuneDepositDetailVo assembleDetail(FortuneDepositEntity deposit) {
        Long depositId = deposit.getDepositId();
        List<FortuneDepositInstallmentEntity> installments = installmentRepo.listByDepositId(depositId);
        List<FortuneDepositExtraEntity> extras = extraRepo.listByDepositId(depositId);
        LocalDate today = today();

        // QG-1：一次批量取所有派生流水（防 N+1），实际金额/账户/时间/备注都从账单读
        java.util.List<Long> billIds = new java.util.ArrayList<>();
        for (var row : installments) {
            if (row.getInterestBillId() != null) billIds.add(row.getInterestBillId());
        }
        for (var extra : extras) {
            if (extra.getBillId() != null) billIds.add(extra.getBillId());
        }
        java.util.Map<Long, com.fortuneboot.domain.entity.fortune.FortuneBillEntity> billMap =
                billIds.isEmpty() ? java.util.Map.of()
                        : fortuneBillRepo.listByIds(billIds).stream().collect(java.util.stream.Collectors.toMap(
                                com.fortuneboot.domain.entity.fortune.FortuneBillEntity::getBillId, b -> b));
        // P1-1/P2-2：一次批量装配完整账单 Vo（含账户名/分类/附件标记）+ 一次批量取附件文件名，零 N+1
        java.util.Map<Long, com.fortuneboot.domain.vo.fortune.bill.FortuneBillVo> billVoMap =
                billService.assembleVoMap(billIds);
        java.util.Map<Long, java.util.List<String>> fileNamesMap =
                fortuneFileRepo.getByBillIdList(billIds).entrySet().stream()
                        .collect(java.util.stream.Collectors.toMap(
                                java.util.Map.Entry::getKey,
                                e -> e.getValue().stream()
                                        .map(com.fortuneboot.domain.entity.fortune.FortuneFileEntity::getOriginalName)
                                        .toList()));

        BigDecimal receivedInterest = BigDecimal.ZERO;
        int remaining = 0;
        LocalDate nextDueDate = null;
        BigDecimal nextInterestAmount = null;
        for (FortuneDepositInstallmentEntity row : installments) {
            if (row.getStatus().equals(DepositInstallmentStatusEnum.CONFIRMED.getValue())) {
                // 实际到账金额：优先派生账单金额，找不到回退计划值
                receivedInterest = receivedInterest.add(actualAmountOf(billMap, row.getInterestBillId(),
                        row.getInterestAmount()));
            } else if (row.getStatus().equals(DepositInstallmentStatusEnum.PENDING.getValue())) {
                remaining++;
                if (nextDueDate == null || row.getDueDate().isBefore(nextDueDate)) {
                    nextDueDate = row.getDueDate();
                    nextInterestAmount = row.getInterestAmount();
                }
            }
        }
        for (FortuneDepositExtraEntity extra : extras) {
            receivedInterest = receivedInterest.add(actualAmountOf(billMap, extra.getBillId(), extra.getAmount()));
        }

        boolean finished = !deposit.getStatus().equals(DepositStatusEnum.ACTIVE.getValue());
        long heldDays = finished
                ? nonNegativeDays(deposit.getStartDate(), deposit.getEarlyWithdrawDate() != null
                        ? deposit.getEarlyWithdrawDate() : deposit.getMaturityDate())
                : nonNegativeDays(deposit.getStartDate(), today);
        long remainingDays = finished ? 0 : nonNegativeDays(today, deposit.getMaturityDate());
        BigDecimal maturityPrincipal = finished ? BigDecimal.ZERO.setScale(DepositConstants.AMOUNT_SCALE)
                : nvl(deposit.getPrincipal());

        FortuneDepositDetailVo vo = new FortuneDepositDetailVo();
        vo.setDepositId(depositId);
        vo.setDepositName(deposit.getDepositName());
        vo.setStatus(deposit.getStatus());
        vo.setStatusDesc(DepositStatusEnum.getEnumByValue(deposit.getStatus()).getDescription());
        vo.setCurrencyCode(deposit.getCurrencyCode());
        vo.setPrincipal(deposit.getPrincipal());
        vo.setAnnualRate(deposit.getAnnualRate());
        vo.setStartDate(deposit.getStartDate());
        vo.setMaturityDate(deposit.getMaturityDate());
        vo.setTermMonths(deposit.getTermMonths());
        vo.setInterestType(deposit.getInterestType());
        vo.setPayFrequency(deposit.getPayFrequency());
        vo.setPayDay(deposit.getPayDay());
        vo.setTotalInterest(deposit.getTotalInterest());
        vo.setInstallmentCount(deposit.getInstallmentCount());
        vo.setBankAccountId(deposit.getBankAccountId());
    vo.setBankAccountName(loadAccountName(deposit.getBankAccountId()));
    vo.setDepositAccountId(deposit.getAccountId());
    vo.setRemark(deposit.getRemark());
        vo.setReceivedInterest(receivedInterest.setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING));
        vo.setRemainingInstallmentCount(remaining);
        vo.setNextDueDate(nextDueDate);
        vo.setNextInterestAmount(nextInterestAmount);
        vo.setMaturityPrincipal(maturityPrincipal);
        vo.setHeldDays(heldDays);
        vo.setRemainingDays(remainingDays);
        vo.setInstallments(installments.stream()
                .map(r -> toInstallmentVo(r, billMap, billVoMap, fileNamesMap)).toList());
        vo.setExtras(extras.stream()
                .map(e -> toExtraVo(e, billMap, billVoMap, fileNamesMap)).toList());
        return vo;
    }

    /** 派生流水实际金额：账单存在取账单金额，否则回退原值。 */
    private BigDecimal actualAmountOf(
            java.util.Map<Long, com.fortuneboot.domain.entity.fortune.FortuneBillEntity> billMap,
            Long billId, BigDecimal fallback) {
        if (billId == null) return nvl(fallback);
        var bill = billMap.get(billId);
        return bill == null || bill.getAmount() == null ? nvl(fallback) : bill.getAmount();
    }

    private FortuneDepositDetailVo.InstallmentVo toInstallmentVo(FortuneDepositInstallmentEntity row,
            java.util.Map<Long, com.fortuneboot.domain.entity.fortune.FortuneBillEntity> billMap,
            java.util.Map<Long, com.fortuneboot.domain.vo.fortune.bill.FortuneBillVo> billVoMap,
            java.util.Map<Long, java.util.List<String>> fileNamesMap) {
        FortuneDepositDetailVo.InstallmentVo vo = new FortuneDepositDetailVo.InstallmentVo();
        vo.setInstallmentId(row.getInstallmentId());
        vo.setSeq(row.getSeq());
        vo.setPeriodStart(row.getPeriodStart());
        vo.setDueDate(row.getDueDate());
        vo.setDays(row.getDays());
        vo.setInterestAmount(row.getInterestAmount()); // 计划值（不变）
        vo.setPrincipalAmount(row.getPrincipalAmount());
        vo.setStatus(row.getStatus());
        vo.setStatusDesc(DepositInstallmentStatusEnum.getEnumByValue(row.getStatus()).getDescription());
        vo.setConfirmDate(row.getConfirmDate());
        vo.setInterestBillId(row.getInterestBillId());
        vo.setPrincipalBillId(row.getPrincipalBillId());
        // 实际金额仅已确认期次有；未确认为 null（前端显示「-」）
        if (row.getStatus().equals(DepositInstallmentStatusEnum.CONFIRMED.getValue())
                && row.getInterestBillId() != null) {
            Long billId = row.getInterestBillId();
            vo.setActualAmount(actualAmountOf(billMap, billId, row.getInterestAmount()));
            var billVo = billVoMap.get(billId);
            vo.setBill(billVo); // P1-1：完整账单，供前端账单编辑弹窗直接回显
            if (billVo != null) {
                vo.setAccountName(billVo.getAccountName());
                vo.setTradeTime(billVo.getTradeTime());
                vo.setRemark(billVo.getRemark());
                vo.setFileNames(fileNamesMap.getOrDefault(billId, java.util.List.of()));
            }
        }
        return vo;
    }

    private FortuneDepositDetailVo.ExtraVo toExtraVo(FortuneDepositExtraEntity row,
            java.util.Map<Long, com.fortuneboot.domain.entity.fortune.FortuneBillEntity> billMap,
            java.util.Map<Long, com.fortuneboot.domain.vo.fortune.bill.FortuneBillVo> billVoMap,
            java.util.Map<Long, java.util.List<String>> fileNamesMap) {
        FortuneDepositDetailVo.ExtraVo vo = new FortuneDepositDetailVo.ExtraVo();
        vo.setExtraId(row.getExtraId());
        vo.setBillId(row.getBillId());
        vo.setAmount(actualAmountOf(billMap, row.getBillId(), row.getAmount())); // 实际金额取账单
        vo.setReceivedDate(row.getReceivedDate());
        vo.setAccountId(row.getAccountId());
        vo.setRemark(row.getRemark());
        if (row.getBillId() != null) {
            var billVo = billVoMap.get(row.getBillId());
            vo.setBill(billVo); // P1-1
            if (billVo != null) {
                vo.setAccountName(billVo.getAccountName());
                vo.setFileNames(fileNamesMap.getOrDefault(row.getBillId(), java.util.List.of()));
            }
        }
        if (vo.getAccountName() == null && row.getAccountId() != null) {
            // 账单查不到账户名时回退到 extra 表记录的账户
            try {
                vo.setAccountName(accountFactory.loadById(row.getAccountId()).getAccountName());
            } catch (ApiException ignored) {
                // 账户已删除不影响详情展示
            }
        }
        return vo;
    }

    // =====================================================================
    // 删除派生流水回退（v1.0.8）
    // =====================================================================

    /**
     * 删除某期已确认的派生流水：利息单 + （末期）本金转账单一并删除，期次回到待收、可重新确认。
     * 账回滚/期次回退/存单 MATURED→ACTIVE 由 billService.remove 的统一回退钩子在同事务完成。
     */
    @Transactional(rollbackFor = Exception.class)
    public FortuneDepositDetailVo removeInstallmentConfirm(FortuneDepositRemoveInstallmentCommand command) {
        FortuneDepositEntity deposit = loadDeposit(command.getBookId(), command.getDepositId());
        if (DepositStatusEnum.EARLY_WITHDRAWN.getValue().equals(deposit.getStatus())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_STATUS_INVALID, deposit.getDepositId());
        }
        FortuneDepositInstallmentEntity row = installmentRepo.getById(command.getInstallmentId());
        if (row == null || !command.getDepositId().equals(row.getDepositId())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_INSTALLMENT_NOT_FOUND, command.getInstallmentId());
        }
        if (!DepositInstallmentStatusEnum.CONFIRMED.getValue().equals(row.getStatus())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_INSTALLMENT_NOT_CONFIRMED, command.getInstallmentId());
        }
        // 回退前先读出两张派生账单 id（回退会清空期次上的引用）
        Long interestBillId = row.getInterestBillId();
        Long principalBillId = row.getPrincipalBillId();
        // 删利息单（钩子回退期次 + 存单状态）；再删末期本金单（钩子幂等，不会二次回退）
        if (interestBillId != null && fortuneBillRepo.getById(interestBillId) != null) {
            billService.remove(command.getBookId(), interestBillId);
        }
        if (principalBillId != null && fortuneBillRepo.getById(principalBillId) != null) {
            billService.remove(command.getBookId(), principalBillId);
        }
        // 兜底：若账单已不存在（历史脏数据）导致钩子未触发，仍保证期次与存单状态回到可确认态
        FortuneDepositInstallmentEntity fresh = installmentRepo.getById(command.getInstallmentId());
        if (fresh != null && DepositInstallmentStatusEnum.CONFIRMED.getValue().equals(fresh.getStatus())) {
            fresh.setStatus(DepositInstallmentStatusEnum.PENDING.getValue());
            fresh.setConfirmDate(null);
            fresh.setInterestBillId(null);
            fresh.setPrincipalBillId(null);
            installmentRepo.updateById(fresh);
            if (DepositStatusEnum.MATURED.getValue().equals(deposit.getStatus())) {
                deposit.setStatus(DepositStatusEnum.ACTIVE.getValue());
                depositRepo.updateById(deposit);
            }
        }
        return detail(command.getBookId(), command.getDepositId());
    }

    /** 删除一笔额外利息：派生账单（含余额回退）+ extra 行一并删除。 */
    @Transactional(rollbackFor = Exception.class)
    public FortuneDepositDetailVo removeExtraInterest(FortuneDepositRemoveExtraCommand command) {
        FortuneDepositEntity deposit = loadDeposit(command.getBookId(), command.getDepositId());
        if (DepositStatusEnum.EARLY_WITHDRAWN.getValue().equals(deposit.getStatus())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_STATUS_INVALID, deposit.getDepositId());
        }
        FortuneDepositExtraEntity extra = extraRepo.getById(command.getExtraId());
        if (extra == null || !command.getDepositId().equals(extra.getDepositId())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_EXTRA_NOT_FOUND, command.getExtraId());
        }
        Long billId = extra.getBillId();
        if (billId != null && fortuneBillRepo.getById(billId) != null) {
            billService.remove(command.getBookId(), billId); // 钩子删 extra 行
        } else {
            extraRepo.removeById(extra.getExtraId()); // 兜底：账单已不存在时直接删行
        }
        return detail(command.getBookId(), command.getDepositId());
    }

    // =====================================================================
    // 确认到账（T-05）
    // =====================================================================
    @Transactional(rollbackFor = Exception.class)
    public FortuneDepositConfirmVo confirmInstallment(FortuneDepositConfirmCommand command) {
        FortuneDepositEntity deposit = loadDeposit(command.getBookId(), command.getDepositId());
        if (!deposit.getStatus().equals(DepositStatusEnum.ACTIVE.getValue())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_STATUS_INVALID,
                    DepositStatusEnum.getEnumByValue(deposit.getStatus()).getDescription());
        }
        FortuneDepositInstallmentEntity installment = installmentRepo.getById(command.getInstallmentId());
        if (installment == null || !installment.getDepositId().equals(deposit.getDepositId())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_INSTALLMENT_NOT_FOUND, command.getInstallmentId());
        }
        if (installment.getStatus().equals(DepositInstallmentStatusEnum.CONFIRMED.getValue())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_INSTALLMENT_ALREADY_CONFIRMED);
        }
        if (installment.getStatus().equals(DepositInstallmentStatusEnum.VOIDED.getValue())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_INSTALLMENT_VOIDED);
        }
        // E：竖护栏 —— 付息日前 7 天起才可确认（含带本金的末期/到期一次）
        int daysToDue = (int) ChronoUnit.DAYS.between(today(), installment.getDueDate());
        if (daysToDue > DepositConstants.CONFIRM_WINDOW_DAYS) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_CONFIRM_TOO_EARLY,
                    installment.getSeq(), daysToDue, DepositConstants.CONFIRM_WINDOW_DAYS);
        }

        LocalDateTime confirmDateTime = command.getConfirmDate() == null
                ? nowAtSecond() : command.getConfirmDate().withNano(0);
        boolean isFinal = nvl(installment.getPrincipalAmount()).compareTo(BigDecimal.ZERO) > 0;

        // 事务内先做条件更新（幂等/并发）：待收 → 已确认
        // 流水与状态在同一事务里，先插流水再条件更新状态；更新失败即回滚流水
        Long interestBillId = createIncomeBill(deposit,
                String.format(DepositConstants.BILL_TITLE_INTEREST, deposit.getDepositName(), installment.getSeq()),
                installment.getInterestAmount(), confirmDateTime);

        Long principalBillId = null;
        if (isFinal) {
            // 最后一期：同事务追加本金转账（存单账户 → 银行卡）
            principalBillId = deposit.getAccountId() == null ? null : createTransferBill(
                    deposit.getBookId(), deposit.getAccountId(), deposit.getBankAccountId(),
                    nvl(installment.getPrincipalAmount()), confirmDateTime,
                    String.format(DepositConstants.BILL_TITLE_MATURITY, deposit.getDepositName()),
                    deposit.getDepositId());
        }

        boolean updated = installmentRepo.updateStatusCas(installment.getInstallmentId(),
                DepositInstallmentStatusEnum.PENDING.getValue(), DepositInstallmentStatusEnum.CONFIRMED.getValue(),
                interestBillId, principalBillId, confirmDateTime);
        if (!updated) {
            // 并发：另一线程已确认 → 抛业务错误，事务回滚本线程的流水
            throw new ApiException(ErrorCode.Business.DEPOSIT_INSTALLMENT_ALREADY_CONFIRMED);
        }

        Integer depositStatus = deposit.getStatus();
        if (isFinal && !depositRepo.updateStatusCas(deposit.getDepositId(),
                DepositStatusEnum.ACTIVE.getValue(), DepositStatusEnum.MATURED.getValue())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_STATUS_INVALID, "结清状态更新失败");
        }
        if (isFinal) {
            depositStatus = DepositStatusEnum.MATURED.getValue();
        }

        return FortuneDepositConfirmVo.builder()
                .interestBillId(interestBillId)
                .principalBillId(principalBillId)
                .depositStatus(depositStatus)
                .build();
    }

    // =====================================================================
    // 作废存单（T-08）：仅建错兜底
    // =====================================================================
    @Transactional(rollbackFor = Exception.class)
    public void voidDeposit(Long bookId, Long depositId) {
        FortuneDepositEntity deposit = loadDeposit(bookId, depositId);
        // 仅当没有任何已确认期次、没有任何额外利息时允许
        List<FortuneDepositInstallmentEntity> installments = installmentRepo.listByDepositId(depositId);
        boolean hasConfirmed = installments.stream()
                .anyMatch(r -> r.getStatus().equals(DepositInstallmentStatusEnum.CONFIRMED.getValue()));
        if (hasConfirmed || !extraRepo.listByDepositId(depositId).isEmpty()) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_CANNOT_VOID);
        }

        // 1) 撤销建单转账流水（回滚银行卡/存单账户余额 + 逻辑删除流水）
        LambdaQueryWrapper<FortuneBillEntity> billWrapper = new LambdaQueryWrapper<>();
        billWrapper.eq(FortuneBillEntity::getDepositId, depositId)
                .eq(FortuneBillEntity::getBookId, bookId)
                .eq(FortuneBillEntity::getBillType, BillTypeEnum.TRANSFER.getValue());
        for (FortuneBillEntity bill : fortuneBillRepo.list(billWrapper)) {
            billService.remove(bookId, bill.getBillId());
        }

        // 2) 期次全部作废
        installmentRepo.voidAllPendingByDepositId(depositId);
        // 3) 存单账户删除（回收站语义：逻辑删除）
        if (deposit.getAccountId() != null) {
            FortuneAccountModel account = accountFactory.loadById(deposit.getAccountId());
            account.deleteById();
        }
        // 4) 存单归档（逻辑删除）
        depositRepo.removeById(depositId);
    }

    // =====================================================================
    // 额外利息（T-06）
    // =====================================================================
    @Transactional(rollbackFor = Exception.class)
    public FortuneDepositExtraVo addExtraInterest(FortuneDepositExtraCommand command) {
        FortuneDepositEntity deposit = loadDeposit(command.getBookId(), command.getDepositId());
        if (!deposit.getStatus().equals(DepositStatusEnum.ACTIVE.getValue())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_STATUS_INVALID,
                    DepositStatusEnum.getEnumByValue(deposit.getStatus()).getDescription());
        }
        BigDecimal amount = command.getAmount();
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0
                || amount.scale() > DepositConstants.AMOUNT_SCALE) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_AMOUNT_INVALID, String.valueOf(amount));
        }
        LocalDateTime receivedDateTime = command.getReceivedDate() == null
                ? nowAtSecond() : command.getReceivedDate().withNano(0);
        Long accountId = command.getAccountId() == null ? deposit.getBankAccountId() : command.getAccountId();
        // B：到账账户必须是当前分组下可用、可收入、启用的账户，否则 33010（统一码，不泄露底层原因）
        Long groupId = unwrapBook(bookFactory.loadById(deposit.getBookId())).getGroupId();
        if (command.getAccountId() != null) {
            try {
                FortuneAccountModel account = accountFactory.loadById(accountId);
                account.checkGroupId(groupId);
                account.checkEnable();
                account.checkCanIncome();
            } catch (ApiException ex) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_EXTRA_ACCOUNT_INVALID, accountId);
            }
        }
        String title = String.format(DepositConstants.BILL_TITLE_EXTRA, deposit.getDepositName());

        Long categoryId = interestCategoryResolver.resolveOrCreate(deposit.getBookId());
        FortuneBillAddCommand bill = new FortuneBillAddCommand();
        bill.setBookId(deposit.getBookId());
        bill.setTitle(title);
        bill.setTradeTime(receivedDateTime);
        bill.setFileList(command.getFileList());
        bill.setAccountId(accountId);
        bill.setAmount(amount);
        bill.setConvertedAmount(amount);
        bill.setBillType(BillTypeEnum.INCOME.getValue());
        bill.setConfirm(Boolean.TRUE);
        bill.setInclude(Boolean.TRUE);
        bill.setDepositId(deposit.getDepositId());
        bill.setCategoryAmountPair(List.of(new CategoryAmountDTO(categoryId, amount)));
        bill.setRemark(command.getRemark());
        Long billId = billService.add(bill);

        FortuneDepositExtraEntity extra = new FortuneDepositExtraEntity();
        extra.setDepositId(deposit.getDepositId());
        extra.setBookId(command.getBookId());
        extra.setAmount(amount);
        extra.setReceivedDate(receivedDateTime);
        extra.setAccountId(accountId);
        extra.setBillId(billId);
        extra.setRemark(command.getRemark());
        extraRepo.save(extra);

        return FortuneDepositExtraVo.builder().extraId(extra.getExtraId()).billId(billId).build();
    }

    // =====================================================================
    // 提前支取（T-07）
    // =====================================================================
    /** 试算：纯计算，不落库。 */
    public FortuneDepositEarlyWithdrawPreviewVo previewEarlyWithdraw(FortuneDepositEarlyWithdrawCommand command) {
        FortuneDepositEntity deposit = loadDeposit(command.getBookId(), command.getDepositId());
        EarlyWithdrawCalculation calc = calcEarlyWithdraw(deposit, command);
        return FortuneDepositEarlyWithdrawPreviewVo.builder()
                .heldDays(calc.getHeldDays())
                .plannedTotalInterest(calc.getPlannedTotalInterest())
                .demandInterest(calc.getDemandInterest())
                .lossInterest(calc.getLossInterest())
                .paidInterest(calc.getPaidInterest())
                .recoverAmount(calc.getRecoverAmount())
                .actualReceipt(calc.getActualReceipt())
                .build();
    }

    @Transactional(rollbackFor = Exception.class)
    public FortuneDepositEarlyWithdrawVo earlyWithdraw(FortuneDepositEarlyWithdrawCommand command) {
        FortuneDepositEntity deposit = loadDeposit(command.getBookId(), command.getDepositId());
        if (!deposit.getStatus().equals(DepositStatusEnum.ACTIVE.getValue())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_STATUS_INVALID,
                    DepositStatusEnum.getEnumByValue(deposit.getStatus()).getDescription());
        }
        EarlyWithdrawCalculation calc = calcEarlyWithdraw(deposit, command);
        boolean recover = Boolean.TRUE.equals(command.getRecoverPaidInterest());
        LocalDate withdrawDate = withdrawDate(deposit, command);
        List<Long> billIds = new ArrayList<>();

        // 1) 本金转账：存单账户 → 银行卡
        billIds.add(createTransferBill(deposit.getBookId(), deposit.getAccountId(), deposit.getBankAccountId(),
                nvl(deposit.getPrincipal()), withdrawDate.atStartOfDay(),
                String.format(DepositConstants.BILL_TITLE_EARLY_WITHDRAW, deposit.getDepositName()),
                deposit.getDepositId()));

        // 2) 收益调整流水
        if (recover) {
            // 差额 D = C − I；D>0 记负收入冲回；D<0 记正收入 |D|；D=0 不生成
            BigDecimal diff = calc.getPaidInterest().subtract(calc.getDemandInterest());
            if (diff.compareTo(BigDecimal.ZERO) > 0) {
                billIds.add(createAdjustIncomeBill(deposit, diff.negate(),
                        String.format(DepositConstants.BILL_TITLE_REVERSE, deposit.getDepositName()), withdrawDate));
            } else if (diff.compareTo(BigDecimal.ZERO) < 0) {
                billIds.add(createIncomeBill(deposit,
                        String.format(DepositConstants.BILL_TITLE_EARLY_WITHDRAW, deposit.getDepositName()),
                        diff.abs(), withdrawDate.atStartOfDay()));
            }
        } else {
            // 不勾：若 I > 0，记一条正收入 I
            if (calc.getDemandInterest().compareTo(BigDecimal.ZERO) > 0) {
                billIds.add(createIncomeBill(deposit,
                        String.format(DepositConstants.BILL_TITLE_EARLY_WITHDRAW, deposit.getDepositName()),
                        calc.getDemandInterest(), withdrawDate.atStartOfDay()));
            }
        }

        // 3) 待收期次全部作废
        installmentRepo.voidAllPendingByDepositId(deposit.getDepositId());
        // 4) 存单状态 → 已提前支取；记录支取信息
        FortuneDepositEntity update = new FortuneDepositEntity();
        update.setDepositId(deposit.getDepositId());
        update.setStatus(DepositStatusEnum.EARLY_WITHDRAWN.getValue());
        update.setEarlyWithdrawDate(withdrawDate);
        update.setEarlyWithdrawRate(demandRateOrDefault(command));
        update.setEarlyInterest(calc.getDemandInterest());
        update.setRecoveredInterest(calc.getRecoverAmount());
        depositRepo.updateById(update);
        // 5) 存单账户停用（余额归零由转账策略完成）
        disableDepositAccount(deposit.getAccountId());

        return FortuneDepositEarlyWithdrawVo.builder()
                .billIds(billIds)
                .depositStatus(DepositStatusEnum.EARLY_WITHDRAWN.getValue())
                .build();
    }

    private EarlyWithdrawCalculation calcEarlyWithdraw(FortuneDepositEntity deposit,
                                                       FortuneDepositEarlyWithdrawCommand command) {
        LocalDate withdrawDate = withdrawDate(deposit, command);
        return earlyWithdrawCalculator.calculate(
                nvl(deposit.getPrincipal()), deposit.getStartDate(), withdrawDate,
                demandRateOrDefault(command), deposit.getTotalInterest(),
                receivedInterestOf(deposit.getDepositId()),
                Boolean.TRUE.equals(command.getRecoverPaidInterest()));
    }

    private LocalDate withdrawDate(FortuneDepositEntity deposit, FortuneDepositEarlyWithdrawCommand command) {
        if (command.getWithdrawDate() != null) {
            return command.getWithdrawDate();
        }
        LocalDate today = today();
        return deposit.getStartDate().isAfter(today) ? deposit.getStartDate() : today;
    }

    private BigDecimal demandRateOrDefault(FortuneDepositEarlyWithdrawCommand command) {
        return command.getDemandAnnualRate() == null
                ? DepositConstants.DEFAULT_DEMAND_RATE : command.getDemandAnnualRate();
    }

    private BigDecimal receivedInterestOf(Long depositId) {
        BigDecimal sum = BigDecimal.ZERO;
        var rows = installmentRepo.listByDepositId(depositId);
        var extras = extraRepo.listByDepositId(depositId);
        // QG-1：批量取账单，已确认期次/额外利息按实际到账金额算
        java.util.List<Long> billIds = new java.util.ArrayList<>();
        for (var r : rows) {
            if (r.getStatus().equals(DepositInstallmentStatusEnum.CONFIRMED.getValue())
                    && r.getInterestBillId() != null) billIds.add(r.getInterestBillId());
        }
        for (var e : extras) if (e.getBillId() != null) billIds.add(e.getBillId());
        java.util.Map<Long, com.fortuneboot.domain.entity.fortune.FortuneBillEntity> billMap =
                billIds.isEmpty() ? java.util.Map.of()
                        : fortuneBillRepo.listByIds(billIds).stream().collect(java.util.stream.Collectors.toMap(
                                com.fortuneboot.domain.entity.fortune.FortuneBillEntity::getBillId, b -> b));
        for (FortuneDepositInstallmentEntity row : rows) {
            if (row.getStatus().equals(DepositInstallmentStatusEnum.CONFIRMED.getValue())) {
                sum = sum.add(actualAmountOf(billMap, row.getInterestBillId(), row.getInterestAmount()));
            }
        }
        for (FortuneDepositExtraEntity extra : extras) {
            sum = sum.add(actualAmountOf(billMap, extra.getBillId(), extra.getAmount()));
        }
        return sum.setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
    }

    private Long createAdjustIncomeBill(FortuneDepositEntity deposit, BigDecimal amount, String title,
                                        LocalDate tradeDate) {
        Long categoryId = interestCategoryResolver.resolveOrCreate(deposit.getBookId());
        FortuneBillAddCommand bill = new FortuneBillAddCommand();
        bill.setBookId(deposit.getBookId());
        bill.setTitle(title);
        bill.setTradeTime(tradeDate.atStartOfDay());
        bill.setAccountId(deposit.getBankAccountId());
        bill.setAmount(amount);
        bill.setConvertedAmount(amount);
        bill.setBillType(BillTypeEnum.INCOME.getValue());
        bill.setConfirm(Boolean.TRUE);
        bill.setInclude(Boolean.TRUE);
        bill.setDepositId(deposit.getDepositId());
        bill.setCategoryAmountPair(List.of(new CategoryAmountDTO(categoryId, amount)));
        return billService.add(bill);
    }

    private void disableDepositAccount(Long accountId) {
        if (accountId == null) {
            return;
        }
        FortuneAccountModel account = accountFactory.loadById(accountId);
        account.setEnable(Boolean.FALSE);
        account.updateById();
    }

    // =====================================================================
    // 待确认清单（T-05）
    // =====================================================================
    public List<FortuneDepositReminderVo> reminders(Long bookId) {
        LocalDate today = today();
        List<FortuneDepositInstallmentEntity> dues = installmentRepo.listDueReminders(bookId, today);
        List<FortuneDepositReminderVo> result = new ArrayList<>();
        for (FortuneDepositInstallmentEntity row : dues) {
            FortuneDepositEntity deposit = depositRepo.getById(row.getDepositId());
            if (deposit == null || !deposit.getStatus().equals(DepositStatusEnum.ACTIVE.getValue())) {
                continue;
            }
            BigDecimal interest = nvl(row.getInterestAmount());
            BigDecimal principal = nvl(row.getPrincipalAmount());
            boolean hasPrincipal = principal.compareTo(BigDecimal.ZERO) > 0;
            DepositReminderTypeEnum type = hasPrincipal
                    ? (deposit.getInstallmentCount() != null && deposit.getInstallmentCount() == 1
                        ? DepositReminderTypeEnum.ONE_TIME : DepositReminderTypeEnum.FINAL)
                    : DepositReminderTypeEnum.INTEREST;
            int overdueDays = Math.max(0, (int) ChronoUnit.DAYS.between(row.getDueDate(), today));
            int earlyDays = (int) ChronoUnit.DAYS.between(today, row.getDueDate());
            if (earlyDays < 0) earlyDays = 0;
            String text;
            if (earlyDays > 0) {
                // 提前到账：每类一条新模板，带距付息日天数
                text = switch (type) {
                    case ONE_TIME -> String.format(DepositConstants.REMINDER_ONE_TIME_EARLY_TEXT,
                            deposit.getDepositName(), earlyDays, principal.toPlainString(), interest.toPlainString());
                    case FINAL -> String.format(DepositConstants.REMINDER_MATURITY_EARLY_TEXT,
                            deposit.getDepositName(), earlyDays, principal.toPlainString(), interest.toPlainString());
                    default -> String.format(DepositConstants.REMINDER_INTEREST_EARLY_TEXT,
                            deposit.getDepositName(), interest.toPlainString(), earlyDays);
                };
            } else {
                text = switch (type) {
                    case ONE_TIME -> String.format(DepositConstants.REMINDER_ONE_TIME_TEXT,
                            deposit.getDepositName(), principal.toPlainString(), interest.toPlainString());
                    case FINAL -> String.format(DepositConstants.REMINDER_MATURITY_TEXT,
                            deposit.getDepositName(), principal.toPlainString(), interest.toPlainString());
                    default -> String.format(DepositConstants.REMINDER_INTEREST_TEXT,
                            deposit.getDepositName(), interest.toPlainString());
                };
            }
            result.add(FortuneDepositReminderVo.builder()
                    .depositId(deposit.getDepositId())
                    .depositName(deposit.getDepositName())
                    .installmentId(row.getInstallmentId())
                    .seq(row.getSeq())
                    .reminderType(type.getValue())
                    .reminderTypeDesc(type.getDescription())
                    .dueDate(row.getDueDate())
                    .overdueDays(overdueDays)
                    .earlyDays(earlyDays)
                    .interestAmount(interest)
                    .principalAmount(principal)
                    .totalAmount(interest.add(principal))
                    .text(text)
                    .build());
        }
        return result;
    }

    // =====================================================================
    // 公共辅助
    // =====================================================================
    private Long createIncomeBill(FortuneDepositEntity deposit, String title, BigDecimal amount,
                                  LocalDateTime tradeTime) {
        Long categoryId = interestCategoryResolver.resolveOrCreate(deposit.getBookId());
        FortuneBillAddCommand bill = new FortuneBillAddCommand();
        bill.setBookId(deposit.getBookId());
        bill.setTitle(title);
        bill.setTradeTime(tradeTime);
        bill.setAccountId(deposit.getBankAccountId());
        bill.setAmount(amount);
        bill.setConvertedAmount(amount);
        bill.setBillType(BillTypeEnum.INCOME.getValue());
        bill.setConfirm(Boolean.TRUE);
        bill.setInclude(Boolean.TRUE);
        bill.setDepositId(deposit.getDepositId());
        bill.setCategoryAmountPair(List.of(new CategoryAmountDTO(categoryId, amount)));
        return billService.add(bill);
    }

    /** 按 bookId + depositId 取存单：跨账本与不存在统一抛 33001，避免泄露 id 归属。 */
    private FortuneDepositEntity loadDeposit(Long bookId, Long depositId) {
        FortuneDepositEntity deposit = depositRepo.getById(depositId);
        if (deposit == null || !Objects.equals(deposit.getBookId(), bookId)) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_NOT_FOUND, depositId);
        }
        return deposit;
    }

    private FortuneBookEntity unwrapBook(FortuneBookModel book) {
        // FortuneBookModel 继承 FortuneBookEntity，直接返回其自身
        return book;
    }

    private FortuneAccountModel loadBankAccount(Long accountId, Long groupId) {
        FortuneAccountModel account = accountFactory.loadById(accountId);
        account.checkEnable();
        account.checkCanTransferOut();
        if (!Objects.equals(account.getGroupId(), groupId)) {
            throw new ApiException(ErrorCode.Business.ACCOUNT_NOT_MATCH_GROUP);
        }
        return account;
    }

    private Long createDepositAccount(String depositName, String currency, Long groupId) {
        FortuneAccountAddCommand command = new FortuneAccountAddCommand();
        command.setAccountName(depositName);
        command.setAccountType(AccountTypeEnum.DEPOSIT.getValue());
        command.setCurrencyCode(currency);
        command.setGroupId(groupId);
        command.setInclude(Boolean.TRUE);
        command.setEnable(Boolean.TRUE);
        command.setCanExpense(Boolean.FALSE);
        command.setCanIncome(Boolean.FALSE);
        command.setCanTransferIn(Boolean.TRUE);
        command.setCanTransferOut(Boolean.TRUE);
        command.setBalance(BigDecimal.ZERO.setScale(DepositConstants.AMOUNT_SCALE));
        command.setInitialBalance(BigDecimal.ZERO.setScale(DepositConstants.AMOUNT_SCALE));

        // 经工厂建账户并回填主键（与 FortuneAccountService.add 同管线）
        FortuneAccountModel account = accountFactory.create();
        account.loadAddCommand(command);
        account.checkAccountType();
        account.insert();
        return account.getAccountId();
    }

    private Long createTransferBill(Long bookId, Long fromAccountId, Long toAccountId, BigDecimal amount,
                                    LocalDateTime tradeTime, String title, Long depositId) {
        FortuneBillAddCommand bill = new FortuneBillAddCommand();
        bill.setBookId(bookId);
        bill.setTitle(title);
        bill.setTradeTime(tradeTime);
        bill.setAccountId(fromAccountId);
        bill.setToAccountId(toAccountId);
        bill.setAmount(amount);
        bill.setConvertedAmount(amount);
        bill.setBillType(BillTypeEnum.TRANSFER.getValue());
        bill.setConfirm(Boolean.TRUE);
        bill.setInclude(Boolean.FALSE);
        bill.setDepositId(depositId);
        return billService.add(bill);
    }

    private String loadAccountName(Long accountId) {
        if (accountId == null) {
            return null;
        }
        FortuneAccountModel account = accountFactory.loadById(accountId);
        return account.getAccountName();
    }

    private static BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static long nonNegativeDays(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            return 0;
        }
        long days = ChronoUnit.DAYS.between(from, to);
        return Math.max(days, 0);
    }
}
