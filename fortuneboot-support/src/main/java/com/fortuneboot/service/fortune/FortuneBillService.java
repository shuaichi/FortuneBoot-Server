package com.fortuneboot.service.fortune;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderReconciliationStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.dao.fortune.FortuneBillRequestMapper;
import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.domain.bo.fortune.FortuneBillBo;
import com.fortuneboot.domain.bo.fortune.tenplate.CurrencyTemplateBo;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillRefundCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryRelationAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneTagRelationAddCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderEntryMutation;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.*;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.vo.fortune.bill.BillCategoryAmountVo;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillImportExcelVo;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillVo;
import com.fortuneboot.domain.vo.fortune.include.*;
import com.fortuneboot.factory.fortune.factory.*;
import com.fortuneboot.factory.fortune.model.*;
import com.fortuneboot.infrastructure.user.app.AppLoginUser;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.repository.fortune.*;
import com.fortuneboot.service.fortune.exporter.FortuneBillImportExcelExporter;
import com.fortuneboot.service.fortune.idempotency.FortuneBillRequestHasher;
import com.fortuneboot.service.fortune.migration.BookMigrationQuarantineRegistry;
import com.fortuneboot.service.fortune.order.FinanceOrderScopeLock;
import com.fortuneboot.service.fortune.order.FortuneBillOrderPipelineAdapter;
import com.fortuneboot.strategy.bill.BillProcessStrategy;
import com.fortuneboot.strategy.bill.BillStrategyContext;
import com.fortuneboot.strategy.bill.BillStrategyFactory;
import com.fortuneboot.telemetry.ServerEcosystemTelemetryCounters;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Year;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * 账单service
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2025/1/12 22:42
 **/
@Slf4j
@Service
@RequiredArgsConstructor
public class FortuneBillService {

    public static final String HEADER_IDEMPOTENT_REPLAYED = "X-Fortune-Idempotent-Replayed";
    public static final String HEADER_BILL_LIFECYCLE = "X-Fortune-Bill-Lifecycle";
    public static final String LIFECYCLE_ACTIVE = "ACTIVE";
    public static final String LIFECYCLE_RECYCLED = "RECYCLED";
    public static final String LIFECYCLE_DELETED = "DELETED";

    public static final String REFUND_STATUS_NONE = "NONE";
    public static final String REFUND_STATUS_PARTIAL = "PARTIAL";
    public static final String REFUND_STATUS_FULL = "FULL";
    public static final String OVER_REFUND_ERROR_MESSAGE = "累计退款金额不能超过原支出账单可退余额";
    public static final String DANGLING_REFUND_ERROR_MESSAGE = "该支出账单存在关联退款记录，请先处理关联退款";
    private static final BigDecimal REFUND_TOLERANCE = new BigDecimal("0.0001");
    private static final int MAX_BILL_TITLE_LENGTH = 50;

    private static final int BILL_TX_TIMEOUT_SECONDS = 30;
    private static final int MYSQL_LOCK_WAIT_TIMEOUT_SECONDS = 15;
    private static final int SNAPSHOT_READ_MAX_RETRIES = 2;
    private static final int IDEMPOTENCY_RECEIPT_TTL_DAYS = 90;
    private static final Pattern REQUEST_ID_PATTERN = Pattern.compile("^[A-Za-z0-9._:-]{1,64}$");
    private static final DateTimeFormatter CURSOR_DATETIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final FortuneBillRepo fortuneBillRepo;

    private final FortuneFinanceOrderRepo fortuneFinanceOrderRepo;

    private final FortuneBillFactory fortuneBillFactory;

    private final FortuneAccountFactory fortuneAccountFactory;

    private final FortuneTagRelationService fortuneTagRelationService;

    private final FortunePayeeFactory fortunePayeeFactory;

    private final FortuneCategoryRepo fortuneCategoryRepo;

    private final FortuneCategoryRelationService fortuneCategoryRelationService;

    private final FortunePayeeRepo fortunePayeeRepo;

    private final FortuneBookRepo fortuneBookRepo;

    private final FortuneAccountRepo fortuneAccountRepo;

    private final FortuneCategoryRelationRepo fortuneCategoryRelationRepo;

    private final FortuneTagRelationRepo fortuneTagRelationRepo;

    private final FortuneTagRepo fortuneTagRepo;

    private final FortuneFileService fortuneFileService;

    private final FortuneFileRepo fortuneFileRepo;

    private final FortuneTagFactory fortuneTagFactory;

    private final FortuneCategoryFactory fortuneCategoryFactory;

    private final FortuneBookFactory fortuneBookFactory;

    private final BillStrategyFactory strategyFactory;

    private final FortuneMemberRelationRepo fortuneMemberRelationRepo;
    private final FortuneMemberRepo fortuneMemberRepo;
    private final FortuneMemberRelationService fortuneMemberRelationService;
    private final FortuneMemberFactory fortuneMemberFactory;
    private final FortuneBillExtraService fortuneBillExtraService;
    private final FortuneBillExtraRepo fortuneBillExtraRepo;
    private final FortuneBillExtraCategoryValidator extraCategoryValidator;
    private final FortuneBillOrderPipelineAdapter orderPipelineAdapter;

    private final TransactionTemplate transactionTemplate;
    private final FortuneBillImportExcelExporter importExcelExporter;

    /**
     * 【工程陷阱说明 / 防误报】：
     * 1. 采用非 final @Autowired(required = false) 字段注入，以保持 @RequiredArgsConstructor 构造参数列表向后兼容既有纯单测；
     * 2. 普通账单单笔增删改故意不在同步事务内实时重算全窗口每日余额快照（FortuneBalanceSnapshotService），
     *    而是统一交由每日定时任务重算，避免高频记账触发数千行快照重算放大长事务锁竞争；切勿误判为漏调快照重算。
     */
    @Autowired(required = false)
    private FinanceOrderScopeLock financeOrderScopeLock;

    @Autowired(required = false)
    private BookMigrationQuarantineRegistry bookMigrationQuarantineRegistry;

    @Autowired(required = false)
    private PlatformTransactionManager platformTransactionManager;

    @Autowired(required = false)
    private DataSource dataSource;

    @Autowired(required = false)
    private FortuneBootConfig fortuneBootConfig;

    @Autowired(required = false)
    private FortuneBillRequestMapper fortuneBillRequestMapper;

    @Autowired(required = false)
    private FortuneBillRequestHasher fortuneBillRequestHasher;

    @Autowired(required = false)
    private FortuneGoodsKeeperRepo fortuneGoodsKeeperRepo;

    @Autowired(required = false)
    private com.fortuneboot.service.fortune.deposit.DepositBillPipelineAdapter depositBillPipelineAdapter;

    @Autowired(required = false)
    private ApplicationScopeBo applicationScopeBo;

    @Autowired(required = false)
    private ServerEcosystemTelemetryCounters telemetryCounters;

    private volatile TransactionTemplate cachedWriteTxTemplate;
    private volatile TransactionTemplate cachedReadOnlyTxTemplate;
    private volatile Boolean cachedIsMysql;

    private final DateTimeFormatter DAY_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private final DateTimeFormatter MONTH_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM");
    private final DateTimeFormatter YEAR_FORMATTER = DateTimeFormatter.ofPattern("yyyy");

    private record SnapshotAttemptResult(
            PageDTO<FortuneBillBo> page,
            Long revisionBefore,
            Long revisionAfter,
            boolean consistent
    ) {
    }

    private record IdempotentWriteAttempt(
            Long billId,
            FortuneBillRequestEntity replayedReceipt,
            boolean replayed
    ) {
    }

    private Long preResolveGroupId(Long bookId) {
        return bookId == null ? null : fortuneBookFactory.loadById(bookId).getGroupId();
    }

    private void lockGroupIfPresent(Long groupId) {
        if (financeOrderScopeLock != null && groupId != null) {
            financeOrderScopeLock.lockGroup(groupId);
        }
    }

    private void incrementBookBillRevision(Long bookId) {
        if (fortuneBookRepo != null && bookId != null) {
            fortuneBookRepo.incrementBillRevision(bookId);
        }
    }

    private ZoneId resolveServerZone() {
        String zone = fortuneBootConfig != null
                ? fortuneBootConfig.resolveEffectiveTimezone()
                : FortuneBootConfig.DEFAULT_SERVER_TIMEZONE;
        return ZoneId.of(zone);
    }

    private LocalDateTime resolveCurrentServerSecond() {
        return LocalDateTime.now(resolveServerZone()).withNano(0);
    }

    private FortuneBillRequestHasher resolveRequestHasher() {
        if (fortuneBillRequestHasher == null) {
            fortuneBillRequestHasher = new FortuneBillRequestHasher();
        }
        return fortuneBillRequestHasher;
    }

    private TransactionTemplate resolveOrdinaryBillWriteTxTemplate() {
        if (platformTransactionManager == null) {
            return this.transactionTemplate;
        }
        TransactionTemplate local = cachedWriteTxTemplate;
        if (local == null) {
            synchronized (this) {
                local = cachedWriteTxTemplate;
                if (local == null) {
                    TransactionTemplate tpl = new TransactionTemplate(platformTransactionManager);
                    tpl.setTimeout(BILL_TX_TIMEOUT_SECONDS);
                    cachedWriteTxTemplate = tpl;
                    local = tpl;
                }
            }
        }
        return local;
    }

    private TransactionTemplate resolveReadOnlySnapshotTxTemplate() {
        if (platformTransactionManager == null) {
            return null;
        }
        TransactionTemplate local = cachedReadOnlyTxTemplate;
        if (local == null) {
            synchronized (this) {
                local = cachedReadOnlyTxTemplate;
                if (local == null) {
                    TransactionTemplate tpl = new TransactionTemplate(platformTransactionManager);
                    tpl.setReadOnly(true);
                    tpl.setTimeout(BILL_TX_TIMEOUT_SECONDS);
                    cachedReadOnlyTxTemplate = tpl;
                    local = tpl;
                }
            }
        }
        return local;
    }

    private <T> T executeOrdinaryBillWriteTx(Supplier<T> action) {
        TransactionTemplate tx = resolveOrdinaryBillWriteTxTemplate();
        if (tx == null) {
            return action.get();
        }
        return tx.execute(status -> action.get());
    }

    private void executeOrdinaryBillWriteTxVoid(Runnable action) {
        TransactionTemplate tx = resolveOrdinaryBillWriteTxTemplate();
        if (tx == null) {
            action.run();
            return;
        }
        tx.executeWithoutResult(status -> action.run());
    }

    private void applyMysqlLockWaitTimeoutIfNeeded() {
        if (dataSource == null) {
            return;
        }
        Boolean mysql = cachedIsMysql;
        Connection conn = DataSourceUtils.getConnection(dataSource);
        try {
            if (mysql == null) {
                String productName = conn.getMetaData().getDatabaseProductName();
                mysql = productName != null && productName.toLowerCase(Locale.ROOT).contains("mysql");
                cachedIsMysql = mysql;
            }
            if (Boolean.TRUE.equals(mysql)) {
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("SET SESSION innodb_lock_wait_timeout = " + MYSQL_LOCK_WAIT_TIMEOUT_SECONDS);
                }
            }
        } catch (Exception ex) {
            log.debug("[M0-S7 超时护栏] 设置 MySQL innodb_lock_wait_timeout 跳过: {}", ex.getMessage());
        } finally {
            DataSourceUtils.releaseConnection(conn, dataSource);
        }
    }

    public List<FortuneBillImportExcelVo> listImportExcelRows(FortuneBillQuery query) {
        query.enableImportExportableFilter();
        PageDTO<FortuneBillBo> page = this.getPage(query);
        List<FortuneBillBo> exportableRows = page.getRows().stream()
                .filter(this::isImportExportableBill)
                .toList();
        return importExcelExporter.toImportExcelRows(exportableRows);
    }

    private boolean isImportExportableBill(FortuneBillBo billBo) {
        if (billBo == null || Boolean.TRUE.equals(billBo.getRecycleBin()) || billBo.getBillType() == null) {
            return false;
        }
        Integer billType = billBo.getBillType();
        if (Objects.equals(BillTypeEnum.EXPENSE.getValue(), billType)
                || Objects.equals(BillTypeEnum.INCOME.getValue(), billType)
                || Objects.equals(BillTypeEnum.TRANSFER.getValue(), billType)) {
            return billBo.getOrderId() == null && billBo.getDepositId() == null;
        }
        if (Objects.equals(BillTypeEnum.ADVANCE.getValue(), billType)
                || Objects.equals(BillTypeEnum.REIMBURSE.getValue(), billType)) {
            return billBo.getOrderId() != null
                    && Objects.equals(FinanceOrderTypeEnum.EXPENSE_CLAIM.getValue(), billBo.getOrderType())
                    && FinanceOrderStatusEnum.isEditableValue(billBo.getOrderStatus())
                    && FinanceOrderReconciliationStatusEnum.isReadyValue(billBo.getOrderReconciliationStatus());
        }
        return false;
    }

    public PageDTO<FortuneBillBo> getPage(FortuneBillQuery query) {
        query.validateAndNormalizePaginationParams();
        TransactionTemplate readOnlyTx = resolveReadOnlySnapshotTxTemplate();
        for (int attempt = 0; attempt <= SNAPSHOT_READ_MAX_RETRIES; attempt++) {
            SnapshotAttemptResult attemptResult = readOnlyTx != null
                    ? Objects.requireNonNull(readOnlyTx.execute(status -> readSinglePageSnapshot(query)))
                    : readSinglePageSnapshot(query);
            if (attemptResult.consistent() || attempt == SNAPSHOT_READ_MAX_RETRIES) {
                return attemptResult.page();
            }
            log.debug("[账单分页] 检测到并发修订水位跃迁 ({} -> {})，启动第 {} 次一致性快照重试, bookId={}",
                    attemptResult.revisionBefore(), attemptResult.revisionAfter(), attempt + 1, query.getBookId());
        }
        return readSinglePageSnapshot(query).page();
    }

    private SnapshotAttemptResult readSinglePageSnapshot(FortuneBillQuery query) {
        Long bookId = query.getBookId();
        Long revisionBefore = bookId != null ? fortuneBookRepo.getBillRevision(bookId) : null;

        boolean keysetEligible = isBookTotalOrderEligible(bookId, query.isAmountOrder());
        String effectiveMode = query.resolveEffectivePaginationMode(keysetEligible);

        final List<FortuneBillEntity> records;
        final long total;
        if (FortuneBillQuery.PAGINATION_MODE_KEYSET.equals(effectiveMode)) {
            int effectivePageSize = query.resolveEffectivePageSize();
            if (query.hasCursor()) {
                Long countedTotal = fortuneBillRepo.countDistinctBills(query.buildFilterOnlyWrapper());
                Page<FortuneBillEntity> cursorPage = new Page<>(1, effectivePageSize, false);
                IPage<FortuneBillEntity> sliceResult = fortuneBillRepo.getPage(cursorPage, query.buildKeysetSliceWrapper());
                records = sliceResult != null && sliceResult.getRecords() != null ? sliceResult.getRecords() : List.of();
                total = countedTotal != null ? countedTotal : (long) records.size();
            } else {
                Page<FortuneBillEntity> firstPage = new Page<>(1, effectivePageSize, true);
                IPage<FortuneBillEntity> pageResult = fortuneBillRepo.getPage(firstPage, query.buildBaseOrderedWrapper());
                records = pageResult != null && pageResult.getRecords() != null ? pageResult.getRecords() : List.of();
                total = pageResult != null ? pageResult.getTotal() : 0L;
            }
        } else {
            IPage<FortuneBillEntity> pageResult = fortuneBillRepo.getPage(query.toPage(), query.buildBaseOrderedWrapper());
            records = pageResult != null && pageResult.getRecords() != null ? pageResult.getRecords() : List.of();
            total = pageResult != null ? pageResult.getTotal() : 0L;
        }

        List<FortuneBillBo> list = records.stream().map(FortuneBillBo::new).toList();
        this.enrichBillBos(list);

        Long revisionAfter = bookId != null ? fortuneBookRepo.getBillRevision(bookId) : null;
        boolean consistent = Objects.equals(revisionBefore, revisionAfter);

        PageDTO<FortuneBillBo> pageDto = new PageDTO<>(
                CollectionUtils.isEmpty(list) ? Collections.emptyList() : list,
                total);
        pageDto.setBookRevision(revisionAfter);
        pageDto.setPaginationMode(effectiveMode);

        if (FortuneBillQuery.PAGINATION_MODE_KEYSET.equals(effectiveMode) && CollectionUtils.isNotEmpty(list)) {
            FortuneBillBo tailRow = list.get(list.size() - 1);
            if (query.isAmountOrder()) {
                pageDto.setNextCursorTradeTime(null);
                pageDto.setNextCursorAmount(tailRow.getBookConvertedAmount());
                pageDto.setNextCursorBillId(tailRow.getBillId());
            } else {
                pageDto.setNextCursorTradeTime(tailRow.getTradeTime() != null
                        ? CURSOR_DATETIME_FORMATTER.format(tailRow.getTradeTime())
                        : null);
                pageDto.setNextCursorAmount(null);
                pageDto.setNextCursorBillId(tailRow.getBillId());
            }
        } else {
            pageDto.setNextCursorTradeTime(null);
            pageDto.setNextCursorAmount(null);
            pageDto.setNextCursorBillId(null);
        }

        return new SnapshotAttemptResult(pageDto, revisionBefore, revisionAfter, consistent);
    }

    private void enrichBillBos(List<FortuneBillBo> list) {
        if (CollectionUtils.isEmpty(list)) {
            return;
        }
        this.fillAccount(list);
        this.fillBook(list);
        this.fillCategory(list);
        this.fillTag(list);
        this.fillMember(list);
        this.fillPayee(list);
        this.fillOrder(list);
        this.fillGoodsKeeper(list);
        this.fillHasFiles(list);
        this.fillExtras(list);
        this.fillRefundMetadata(list);
    }

    private boolean isBookTotalOrderEligible(Long bookId, boolean amountOrder) {
        if (bookId == null) {
            return false;
        }
        if (amountOrder) {
            if (bookMigrationQuarantineRegistry != null
                    && bookMigrationQuarantineRegistry.getFxQuarantinedCount(bookId) > 0) {
                return false;
            }
            return !fortuneBillRepo.existsNullBookConvertedAmount(bookId);
        }
        if (bookMigrationQuarantineRegistry != null
                && bookMigrationQuarantineRegistry.getMissingTradeTimeCount(bookId) > 0) {
            return false;
        }
        return !fortuneBillRepo.existsNullTradeTime(bookId);
    }

    private void fillCategory(List<FortuneBillBo> list) {
        List<Long> billIdList = list.stream().map(FortuneBillBo::getBillId).filter(Objects::nonNull).toList();
        Map<Long, List<FortuneCategoryRelationEntity>> map = fortuneCategoryRelationRepo.getByBillIdList(billIdList);
        List<Long> categoryIdList = map.values().stream().flatMap(List::stream).map(FortuneCategoryRelationEntity::getCategoryId).distinct().toList();
        List<FortuneCategoryEntity> categoryList = fortuneCategoryRepo.getByIds(categoryIdList);
        Map<Long, FortuneCategoryEntity> categoryMap = categoryList.stream().collect(Collectors.toMap(FortuneCategoryEntity::getCategoryId, Function.identity()));
        for (FortuneBillBo billBo : list) {
            List<FortuneCategoryRelationEntity> relationList = map.get(billBo.getBillId());
            if (CollectionUtils.isEmpty(relationList)) {
                continue;
            }
            billBo.setCategoryAmountPair(new ArrayList<>(relationList.size()));
            for (FortuneCategoryRelationEntity relation : relationList) {
                FortuneCategoryEntity fortuneCategoryEntity = categoryMap.get(relation.getCategoryId());
                if (Objects.isNull(fortuneCategoryEntity)) {
                    continue;
                }
                BillCategoryAmountVo vo = new BillCategoryAmountVo();
                vo.setCategoryId(fortuneCategoryEntity.getCategoryId());
                vo.setCategoryName(fortuneCategoryEntity.getCategoryName());
                vo.setIcon(fortuneCategoryEntity.getIcon());
                vo.setAmount(relation.getAmount());
                billBo.getCategoryAmountPair().add(vo);
            }
        }
    }

    private void fillMember(List<FortuneBillBo> list) {
        List<Long> billIdList = list.stream().map(FortuneBillBo::getBillId).filter(Objects::nonNull).toList();
        Map<Long, List<com.fortuneboot.domain.entity.fortune.FortuneMemberRelationEntity>> map = fortuneMemberRelationRepo.getByBillIdList(billIdList);
        if (org.apache.commons.collections4.MapUtils.isEmpty(map)) return;

        List<Long> memberIdList = map.values().stream().flatMap(List::stream).map(com.fortuneboot.domain.entity.fortune.FortuneMemberRelationEntity::getMemberId).distinct().toList();
        List<com.fortuneboot.domain.entity.fortune.FortuneMemberEntity> memberList = fortuneMemberRepo.getByIds(memberIdList);
        Map<Long, com.fortuneboot.domain.entity.fortune.FortuneMemberEntity> memberMap = memberList.stream().collect(Collectors.toMap(com.fortuneboot.domain.entity.fortune.FortuneMemberEntity::getMemberId, Function.identity()));

        for (FortuneBillBo billBo : list) {
            List<com.fortuneboot.domain.entity.fortune.FortuneMemberRelationEntity> relationList = map.get(billBo.getBillId());
            if (org.apache.commons.collections4.CollectionUtils.isEmpty(relationList)) continue;
            billBo.setMemberList(new java.util.ArrayList<>(relationList.size()));
            for (com.fortuneboot.domain.entity.fortune.FortuneMemberRelationEntity relation : relationList) {
                com.fortuneboot.domain.entity.fortune.FortuneMemberEntity memberEntity = memberMap.get(relation.getMemberId());
                if (Objects.nonNull(memberEntity)) {
                    billBo.getMemberList().add(memberEntity);
                }
            }
        }
    }

    private void fillTag(List<FortuneBillBo> list) {
        List<Long> billIdList = list.stream().map(FortuneBillBo::getBillId).filter(Objects::nonNull).toList();
        Map<Long, List<FortuneTagRelationEntity>> map = fortuneTagRelationRepo.getByBillIdList(billIdList);
        if (MapUtils.isEmpty(map)) {
            return;
        }
        List<Long> tagIdList = map.values().stream().flatMap(List::stream).map(FortuneTagRelationEntity::getTagId).distinct().toList();
        List<FortuneTagEntity> categoryList = fortuneTagRepo.getByIds(tagIdList);
        Map<Long, FortuneTagEntity> categoryMap = categoryList.stream().collect(Collectors.toMap(FortuneTagEntity::getTagId, Function.identity()));
        for (FortuneBillBo billBo : list) {
            List<FortuneTagRelationEntity> relationList = map.get(billBo.getBillId());
            if (CollectionUtils.isEmpty(relationList)) {
                continue;
            }
            billBo.setTagList(new ArrayList<>(relationList.size()));
            for (FortuneTagRelationEntity relation : relationList) {
                FortuneTagEntity tagEntity = categoryMap.get(relation.getTagId());
                if (Objects.nonNull(tagEntity)) {
                    billBo.getTagList().add(tagEntity);
                }
            }
        }
    }

    private void fillPayee(List<FortuneBillBo> list) {
        List<Long> payeeIdList = list.stream().map(FortuneBillBo::getPayeeId).filter(Objects::nonNull).toList();
        if (CollectionUtils.isEmpty(payeeIdList)) {
            return;
        }
        List<FortunePayeeEntity> payeeList = fortunePayeeRepo.getByIdList(payeeIdList);
        Map<Long, FortunePayeeEntity> map = payeeList.stream().collect(Collectors.toMap(FortunePayeeEntity::getPayeeId, Function.identity()));
        for (FortuneBillBo billBo : list) {
            FortunePayeeEntity payee = map.get(billBo.getPayeeId());
            if (payee != null) {
                billBo.setPayeeName(payee.getPayeeName());
                billBo.setPayeeIcon(payee.getIcon());
            }
        }
    }

    private void fillBook(List<FortuneBillBo> list) {
        List<Long> bookIdList = list.stream().map(FortuneBillBo::getBookId).toList();
        List<FortuneBookEntity> bookList = fortuneBookRepo.listByIds(bookIdList);
        Map<Long, FortuneBookEntity> map = bookList.stream().collect(Collectors.toMap(FortuneBookEntity::getBookId, Function.identity()));
        for (FortuneBillBo billBo : list) {
            FortuneBookEntity fortuneBookEntity = map.get(billBo.getBookId());
            if (Objects.nonNull(fortuneBookEntity)) {
                billBo.setBookName(fortuneBookEntity.getBookName());
            }
        }
    }

    private void fillAccount(List<FortuneBillBo> list) {
        List<Long> accountIdList = java.util.stream.Stream.concat(
                        list.stream().map(FortuneBillBo::getAccountId),
                        list.stream().map(FortuneBillBo::getToAccountId))
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        List<FortuneAccountEntity> accountList = fortuneAccountRepo.getByIds(accountIdList);
        Map<Long, FortuneAccountEntity> map = accountList.stream().collect(Collectors.toMap(FortuneAccountEntity::getAccountId, Function.identity()));
        for (FortuneBillBo billBo : list) {
            FortuneAccountEntity account = map.get(billBo.getAccountId());
            FortuneAccountEntity toAccount = map.get(billBo.getToAccountId());
            billBo.setAccountName(Optional.ofNullable(account).map(FortuneAccountEntity::getAccountName).orElse(StringUtils.EMPTY));
            billBo.setAccountIcon(Optional.ofNullable(account).map(FortuneAccountEntity::getIcon).orElse(StringUtils.EMPTY));
            billBo.setCurrencyCode(Optional.ofNullable(account).map(FortuneAccountEntity::getCurrencyCode).orElse(StringUtils.EMPTY));
            billBo.setToAccountName(Optional.ofNullable(toAccount).map(FortuneAccountEntity::getAccountName).orElse(StringUtils.EMPTY));
            billBo.setToAccountIcon(Optional.ofNullable(toAccount).map(FortuneAccountEntity::getIcon).orElse(StringUtils.EMPTY));
            billBo.setToCurrencyCode(Optional.ofNullable(toAccount).map(FortuneAccountEntity::getCurrencyCode).orElse(StringUtils.EMPTY));
        }
    }

    private void fillHasFiles(List<FortuneBillBo> list) {
        List<Long> billIdList = list.stream().map(FortuneBillBo::getBillId).filter(Objects::nonNull).toList();
        if (CollectionUtils.isEmpty(billIdList)) {
            return;
        }
        Set<Long> hasFileSet = fortuneFileRepo.findBillIdsWithFiles(billIdList);
        for (FortuneBillBo bo : list) {
            bo.setHasFile(hasFileSet.contains(bo.getBillId()));
        }
    }

    private void fillGoodsKeeper(List<FortuneBillBo> list) {
        if (fortuneGoodsKeeperRepo == null) {
            return;
        }
        List<Long> keeperIds = list.stream()
                .map(FortuneBillBo::getGoodsKeeperId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (CollectionUtils.isEmpty(keeperIds)) {
            return;
        }
        Map<Long, FortuneGoodsKeeperEntity> keeperMap = fortuneGoodsKeeperRepo.listByIds(keeperIds).stream()
                .filter(Objects::nonNull)
                .collect(Collectors.toMap(FortuneGoodsKeeperEntity::getGoodsKeeperId, Function.identity(), (a, b) -> a));
        for (FortuneBillBo billBo : list) {
            FortuneGoodsKeeperEntity keeper = keeperMap.get(billBo.getGoodsKeeperId());
            if (keeper != null) {
                billBo.setGoodsKeeperName(keeper.getGoodsName());
            }
        }
    }

    private void fillRefundMetadata(List<FortuneBillBo> list) {
        Map<Long, String> titleById = new HashMap<>();
        for (FortuneBillBo bo : list) {
            if (bo.getBillId() != null && bo.getTitle() != null) {
                titleById.put(bo.getBillId(), bo.getTitle());
            }
        }
        List<Long> missingParentIds = list.stream()
                .map(FortuneBillBo::getRefundOfBillId)
                .filter(Objects::nonNull)
                .filter(id -> !titleById.containsKey(id))
                .distinct()
                .toList();
        if (CollectionUtils.isNotEmpty(missingParentIds)) {
            List<FortuneBillEntity> parents = fortuneBillRepo.listByIds(missingParentIds);
            if (CollectionUtils.isNotEmpty(parents)) {
                for (FortuneBillEntity parent : parents) {
                    if (parent != null && parent.getBillId() != null) {
                        titleById.put(parent.getBillId(), StringUtils.defaultString(parent.getTitle()));
                    }
                }
            }
        }
        for (FortuneBillBo bo : list) {
            if (bo.getRefundOfBillId() != null) {
                bo.setRefundOfBillTitle(titleById.getOrDefault(bo.getRefundOfBillId(), StringUtils.EMPTY));
            }
            BigDecimal refunded = Objects.requireNonNullElse(bo.getRefundedAmount(), BigDecimal.ZERO)
                    .max(BigDecimal.ZERO);
            bo.setRefundedAmount(refunded);

            boolean isEligibleExpense = Objects.equals(bo.getBillType(), BillTypeEnum.EXPENSE.getValue())
                    && bo.getOrderId() == null
                    && bo.getDepositId() == null
                    && bo.getRefundOfBillId() == null;
            if (!isEligibleExpense) {
                bo.setRefundableRemainingAmount(BigDecimal.ZERO);
                bo.setRefundStatus(REFUND_STATUS_NONE);
                continue;
            }
            BigDecimal billAmt = Objects.requireNonNullElse(bo.getAmount(), BigDecimal.ZERO);
            if (billAmt.compareTo(BigDecimal.ZERO) <= 0) {
                bo.setRefundableRemainingAmount(BigDecimal.ZERO);
                bo.setRefundStatus(REFUND_STATUS_NONE);
                continue;
            }
            BigDecimal remaining = billAmt.subtract(refunded).max(BigDecimal.ZERO);
            if (refunded.compareTo(BigDecimal.ZERO) <= 0) {
                bo.setRefundStatus(REFUND_STATUS_NONE);
                bo.setRefundableRemainingAmount(billAmt);
            } else if (remaining.compareTo(REFUND_TOLERANCE) <= 0) {
                bo.setRefundStatus(REFUND_STATUS_FULL);
                bo.setRefundableRemainingAmount(BigDecimal.ZERO);
            } else {
                bo.setRefundStatus(REFUND_STATUS_PARTIAL);
                bo.setRefundableRemainingAmount(remaining);
            }
        }
    }

    private void validateGoodsKeeperBinding(FortuneBillModel billModel) {
        Long goodsKeeperId = billModel.getGoodsKeeperId();
        if (goodsKeeperId == null) {
            return;
        }
        Integer billType = billModel.getBillType();
        boolean ordinarySupported = (Objects.equals(billType, BillTypeEnum.EXPENSE.getValue())
                || Objects.equals(billType, BillTypeEnum.INCOME.getValue())
                || Objects.equals(billType, BillTypeEnum.REFUND.getValue()))
                && billModel.getOrderId() == null
                && billModel.getDepositId() == null;
        if (!ordinarySupported) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                    "仅普通收入、支出或关联退款账单允许关联归物");
        }
        if (fortuneGoodsKeeperRepo != null) {
            FortuneGoodsKeeperEntity keeper = fortuneGoodsKeeperRepo.getById(goodsKeeperId);
            if (keeper == null) {
                throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, goodsKeeperId, "归物");
            }
            if (!Objects.equals(keeper.getBookId(), billModel.getBookId())) {
                throw new ApiException(ErrorCode.Business.GOODS_KEEPER_BOOK_NOT_MATCH);
            }
        }
    }

    private void fillOrder(List<FortuneBillBo> list) {
        List<Long> orderIds = list.stream()
                .map(FortuneBillBo::getOrderId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (CollectionUtils.isEmpty(orderIds)) {
            return;
        }
        Map<Long, FortuneFinanceOrderEntity> orderMap = fortuneFinanceOrderRepo.listByIds(orderIds).stream()
                .collect(Collectors.toMap(FortuneFinanceOrderEntity::getOrderId, Function.identity()));
        for (FortuneBillBo billBo : list) {
            FortuneFinanceOrderEntity order = orderMap.get(billBo.getOrderId());
            if (order == null) {
                continue;
            }
            billBo.setOrderType(order.getType());
            billBo.setOrderCurrencyCode(order.getCurrencyCode());
            billBo.setOrderStatus(order.getStatus());
            billBo.setOrderReconciliationStatus(order.getReconciliationStatus());
        }
    }

    private void fillExtras(List<FortuneBillBo> list) {
        List<Long> billIdList = list.stream().map(FortuneBillBo::getBillId).filter(Objects::nonNull).toList();
        if (CollectionUtils.isEmpty(billIdList)) {
            return;
        }
        Map<Long, List<FortuneBillExtraEntity>> extrasMap = fortuneBillExtraRepo.getByBillIdList(billIdList);
        for (FortuneBillBo bo : list) {
            List<FortuneBillExtraEntity> extras = extrasMap.get(bo.getBillId());
            if (CollectionUtils.isNotEmpty(extras)) {
                bo.setExtras(extras);
            }
        }
    }

    public Long add(FortuneBillAddCommand addCommand) {
        if (addCommand != null && Objects.equals(addCommand.getBillType(), BillTypeEnum.REFUND.getValue())) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "关联退款账单请调用专用退款接口创建");
        }
        if (orderPipelineAdapter.isOrderEntry(addCommand)) {
            Long orderBillId = orderPipelineAdapter.mutate(FinanceOrderEntryMutation.Operation.ADD, addCommand, null);
            if (orderBillId != null && telemetryCounters != null) {
                telemetryCounters.recordBillCreated();
            }
            return orderBillId;
        }

        boolean idempotent = validateOrdinaryRequestIdIfPresent(addCommand.getRequestId());
        if (!idempotent || fortuneBillRequestMapper == null) {
            Long preGroupId = preResolveGroupId(addCommand.getBookId());
            Long createdId = executeOrdinaryBillWriteTx(() -> {
                this.applyMysqlLockWaitTimeoutIfNeeded();
                this.lockGroupIfPresent(preGroupId);
                this.validatePublicBillType(addCommand.getBillType());
                return this.addInternal(addCommand, null, false);
            });
            if (createdId != null && telemetryCounters != null) {
                telemetryCounters.recordBillCreated();
            }
            return createdId;
        }

        String payloadSha256 = resolveRequestHasher().hashAdd(addCommand);
        Long bookId = addCommand.getBookId();
        Long userId = resolveCurrentOperatorUserId();
        String requestId = addCommand.getRequestId();
        LocalDateTime now = resolveCurrentServerSecond();

        FortuneBillRequestEntity preExisting = fortuneBillRequestMapper.findByKey(bookId, userId, requestId);
        if (isUnexpiredReceipt(preExisting, now)) {
            return replayAddOrThrowConflict(preExisting, payloadSha256);
        }

        Long preGroupId = preResolveGroupId(bookId);
        try {
            IdempotentWriteAttempt attempt = executeOrdinaryBillWriteTx(() -> {
                this.applyMysqlLockWaitTimeoutIfNeeded();
                this.lockGroupIfPresent(preGroupId);
                LocalDateTime txNow = resolveCurrentServerSecond();
                FortuneBillRequestEntity inLockExisting = fortuneBillRequestMapper.findByKey(bookId, userId, requestId);
                if (isUnexpiredReceipt(inLockExisting, txNow)) {
                    return new IdempotentWriteAttempt(inLockExisting.getBillId(), inLockExisting, true);
                }
                if (inLockExisting != null) {
                    fortuneBillRequestMapper.deleteExpiredByKey(bookId, userId, requestId, txNow);
                }
                this.validatePublicBillType(addCommand.getBillType());
                Long newBillId = this.addInternal(addCommand, null, false);
                insertIdempotencyReceipt(bookId, userId, requestId,
                        FortuneBillRequestHasher.ACTION_ADD, payloadSha256, newBillId, txNow);
                return new IdempotentWriteAttempt(newBillId, null, false);
            });
            if (attempt.replayed()) {
                return replayAddOrThrowConflict(attempt.replayedReceipt(), payloadSha256);
            }
            writeIdempotencyResponseHeaders(false, LIFECYCLE_ACTIVE);
            if (telemetryCounters != null) {
                telemetryCounters.recordBillCreated();
            }
            return attempt.billId();
        } catch (DataAccessException ex) {
            FortuneBillRequestEntity concurrentReceipt = fortuneBillRequestMapper.findByKey(bookId, userId, requestId);
            if (isUnexpiredReceipt(concurrentReceipt, resolveCurrentServerSecond())) {
                return replayAddOrThrowConflict(concurrentReceipt, payloadSha256);
            }
            if (ex instanceof DuplicateKeyException
                    && StringUtils.containsIgnoreCase(ex.getMessage(), "fortune_bill_request")) {
                throw new ApiException(ErrorCode.Business.BILL_REQUEST_IDEMPOTENT_CONFLICT);
            }
            throw ex;
        }
    }

    /**
     * 关联原支出账单发起退款（红字冲销引擎）：
     * 支持 1 笔支出分 N 次部分退款、异户退回、保留真实到账时间、行锁防超退校验与请求级幂等重放。
     */
    public Long refund(FortuneBillRefundCommand command) {
        if (command == null || command.getAmount() == null || command.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "退款金额必须大于0");
        }
        Long bookId = command.getBookId();
        boolean idempotent = validateOrdinaryRequestIdIfPresent(command.getRequestId());
        if (!idempotent || fortuneBillRequestMapper == null) {
            Long preGroupId = preResolveGroupId(bookId);
            Long refundBillId = executeOrdinaryBillWriteTx(() -> {
                this.applyMysqlLockWaitTimeoutIfNeeded();
                return this.executeRefundInLockedTx(command, preGroupId);
            });
            if (refundBillId != null && telemetryCounters != null) {
                telemetryCounters.recordRefundCreated();
            }
            return refundBillId;
        }

        String payloadSha256 = resolveRequestHasher().hashRefund(command);
        Long userId = resolveCurrentOperatorUserId();
        String requestId = command.getRequestId();
        LocalDateTime now = resolveCurrentServerSecond();

        FortuneBillRequestEntity preExisting = fortuneBillRequestMapper.findByKey(bookId, userId, requestId);
        if (isUnexpiredReceipt(preExisting, now)) {
            return replayRefundOrThrowConflict(preExisting, payloadSha256);
        }

        Long preGroupId = preResolveGroupId(bookId);
        try {
            IdempotentWriteAttempt attempt = executeOrdinaryBillWriteTx(() -> {
                this.applyMysqlLockWaitTimeoutIfNeeded();
                this.lockGroupIfPresent(preGroupId);
                LocalDateTime txNow = resolveCurrentServerSecond();
                FortuneBillRequestEntity inLockExisting = fortuneBillRequestMapper.findByKey(bookId, userId, requestId);
                if (isUnexpiredReceipt(inLockExisting, txNow)) {
                    return new IdempotentWriteAttempt(inLockExisting.getBillId(), inLockExisting, true);
                }
                if (inLockExisting != null) {
                    fortuneBillRequestMapper.deleteExpiredByKey(bookId, userId, requestId, txNow);
                }
                Long newRefundBillId = this.executeRefundInLockedTx(command, preGroupId);
                insertIdempotencyReceipt(bookId, userId, requestId,
                        FortuneBillRequestHasher.ACTION_REFUND, payloadSha256, newRefundBillId, txNow);
                return new IdempotentWriteAttempt(newRefundBillId, null, false);
            });
            if (attempt.replayed()) {
                return replayRefundOrThrowConflict(attempt.replayedReceipt(), payloadSha256);
            }
            writeIdempotencyResponseHeaders(false, LIFECYCLE_ACTIVE);
            if (telemetryCounters != null) {
                telemetryCounters.recordRefundCreated();
            }
            return attempt.billId();
        } catch (DataAccessException ex) {
            FortuneBillRequestEntity concurrentReceipt = fortuneBillRequestMapper.findByKey(bookId, userId, requestId);
            if (isUnexpiredReceipt(concurrentReceipt, resolveCurrentServerSecond())) {
                return replayRefundOrThrowConflict(concurrentReceipt, payloadSha256);
            }
            if (ex instanceof DuplicateKeyException
                    && StringUtils.containsIgnoreCase(ex.getMessage(), "fortune_bill_request")) {
                throw new ApiException(ErrorCode.Business.BILL_REQUEST_IDEMPOTENT_CONFLICT);
            }
            throw ex;
        }
    }

    private Long executeRefundInLockedTx(FortuneBillRefundCommand command, Long preGroupId) {
        Long bookId = command.getBookId();
        Long originBillId = command.getRefundOfBillId();
        this.lockGroupIfPresent(preGroupId);
        this.lockBillOrThrow(originBillId);
        FortuneBillEntity originRaw = fortuneBillRepo.selectByIdForUpdate(originBillId);
        validateRefundableOriginBill(bookId, originBillId, originRaw);

        FortuneBookModel bookModel = fortuneBookFactory.loadById(bookId);
        bookModel.checkUsable();

        Long targetAccountId = command.getAccountId() != null ? command.getAccountId() : originRaw.getAccountId();
        if (targetAccountId != null) {
            FortuneAccountModel targetAcc = fortuneAccountFactory.loadById(targetAccountId);
            targetAcc.checkGroupId(bookModel.getGroupId());
            targetAcc.checkEnable();
            if (!Objects.equals(targetAccountId, originRaw.getAccountId())
                    && !Boolean.TRUE.equals(targetAcc.getCanIncome())
                    && !Boolean.TRUE.equals(targetAcc.getCanTransferIn())) {
                throw new ApiException(ErrorCode.Business.ACCOUNT_CANNOT_INCOME, targetAcc.getAccountName());
            }
        }

        boolean inheritedCategories = command.getCategoryId() == null;
        List<CategoryAmountDTO> categoryPairs;
        if (!inheritedCategories) {
            categoryPairs = List.of(new CategoryAmountDTO(command.getCategoryId(), command.getAmount()));
        } else {
            Map<Long, List<FortuneCategoryRelationEntity>> relMap =
                    fortuneCategoryRelationRepo.getByBillIdList(List.of(originBillId));
            List<FortuneCategoryRelationEntity> originRels = relMap != null ? relMap.get(originBillId) : null;
            categoryPairs = buildProportionalRefundCategories(originRels, command.getAmount());
        }

        String resolvedTitle = StringUtils.isNotBlank(command.getTitle())
                ? command.getTitle().trim()
                : truncateTitle("退款 · " + StringUtils.defaultString(originRaw.getTitle(), "支出"));

        List<Long> resolvedTagIds;
        if (command.getTagIds() != null) {
            resolvedTagIds = command.getTagIds();
        } else {
            resolvedTagIds = loadActiveEnabledTagIdsOfBill(bookId, originBillId);
        }

        Long resolvedPayeeId = command.getPayeeId();
        if (resolvedPayeeId == null && originRaw.getPayeeId() != null) {
            FortunePayeeEntity originPayee = fortunePayeeRepo.getById(originRaw.getPayeeId());
            if (originPayee != null
                    && Objects.equals(originPayee.getBookId(), bookId)
                    && !Boolean.FALSE.equals(originPayee.getEnable())
                    && !Boolean.TRUE.equals(originPayee.getRecycleBin())) {
                resolvedPayeeId = originPayee.getPayeeId();
            }
        }

        List<Long> resolvedMemberIds = loadActiveEnabledMemberIdsOfBill(bookId, originBillId);

        Long resolvedGoodsKeeperId = null;
        if (originRaw.getGoodsKeeperId() != null && fortuneGoodsKeeperRepo != null) {
            FortuneGoodsKeeperEntity keeper = fortuneGoodsKeeperRepo.getById(originRaw.getGoodsKeeperId());
            if (keeper != null && Objects.equals(keeper.getBookId(), bookId)) {
                resolvedGoodsKeeperId = keeper.getGoodsKeeperId();
            }
        }

        FortuneBillAddCommand internalAdd = new FortuneBillAddCommand();
        internalAdd.setBookId(bookId);
        internalAdd.setBillType(BillTypeEnum.REFUND.getValue());
        internalAdd.setAccountId(targetAccountId);
        internalAdd.setAmount(command.getAmount());
        internalAdd.setConvertedAmount(command.getConvertedAmount());
        internalAdd.setTradeTime(command.getTradeTime());
        internalAdd.setTitle(resolvedTitle);
        internalAdd.setCategoryAmountPair(categoryPairs);
        internalAdd.setTagIdList(resolvedTagIds);
        internalAdd.setMemberIdList(resolvedMemberIds);
        internalAdd.setPayeeId(resolvedPayeeId);
        internalAdd.setGoodsKeeperId(resolvedGoodsKeeperId);
        internalAdd.setConfirm(command.getConfirm() != null ? command.getConfirm() : Boolean.TRUE);
        internalAdd.setInclude(command.getInclude() != null ? command.getInclude() : Boolean.TRUE);
        internalAdd.setRemark(Objects.requireNonNullElse(command.getRemark(), StringUtils.EMPTY));

        Long newRefundBillId = this.addInternal(internalAdd, originBillId, inheritedCategories);
        this.reconcileAndValidateOriginRefundedAmount(originRaw, bookModel);
        return newRefundBillId;
    }

    private void validateRefundableOriginBill(Long bookId, Long originBillId, FortuneBillEntity originRaw) {
        if (originRaw == null || Boolean.TRUE.equals(originRaw.getDeleted())) {
            throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, originBillId, "原支出账单");
        }
        if (!Objects.equals(originRaw.getBookId(), bookId)) {
            throw new ApiException(ErrorCode.Business.BILL_NOT_MATCH_BOOK);
        }
        if (Boolean.TRUE.equals(originRaw.getRecycleBin())) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "回收站中的账单不支持发起关联退款");
        }
        if (originRaw.getRefundOfBillId() != null
                || !Objects.equals(originRaw.getBillType(), BillTypeEnum.EXPENSE.getValue())) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "仅普通支出账单支持发起关联退款，禁止对退款单套娃退款");
        }
        if (originRaw.getOrderId() != null || originRaw.getDepositId() != null) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "单据或存单派生流水不支持直接发起关联退款");
        }
        if (originRaw.getAmount() == null || originRaw.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "原支出账单金额必须大于0才可发起关联退款");
        }
    }

    private List<CategoryAmountDTO> buildProportionalRefundCategories(List<FortuneCategoryRelationEntity> originRels,
                                                                      BigDecimal refundAmount) {
        if (CollectionUtils.isEmpty(originRels)) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "原支出账单缺少有效分类，请显式指定冲销支出分类");
        }
        if (originRels.size() == 1) {
            CategoryAmountDTO single = new CategoryAmountDTO();
            single.setCategoryId(originRels.get(0).getCategoryId());
            single.setAmount(refundAmount);
            return List.of(single);
        }
        BigDecimal totalOrigin = originRels.stream()
                .map(FortuneCategoryRelationEntity::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (totalOrigin.compareTo(BigDecimal.ZERO) <= 0) {
            CategoryAmountDTO fallback = new CategoryAmountDTO();
            fallback.setCategoryId(originRels.get(0).getCategoryId());
            fallback.setAmount(refundAmount);
            return List.of(fallback);
        }
        int targetScale = Math.max(2, Math.min(4, refundAmount.scale()));
        List<CategoryAmountDTO> result = new ArrayList<>(originRels.size());
        BigDecimal allocated = BigDecimal.ZERO;
        for (int i = 0; i < originRels.size(); i++) {
            FortuneCategoryRelationEntity rel = originRels.get(i);
            BigDecimal share;
            if (i == originRels.size() - 1) {
                share = refundAmount.subtract(allocated);
            } else {
                BigDecimal relAmt = Objects.requireNonNullElse(rel.getAmount(), BigDecimal.ZERO);
                share = refundAmount.multiply(relAmt)
                        .divide(totalOrigin, targetScale, RoundingMode.HALF_UP);
                if (share.compareTo(refundAmount.subtract(allocated)) > 0) {
                    share = refundAmount.subtract(allocated);
                }
                allocated = allocated.add(share);
            }
            if (share.compareTo(BigDecimal.ZERO) > 0) {
                CategoryAmountDTO dto = new CategoryAmountDTO();
                dto.setCategoryId(rel.getCategoryId());
                dto.setAmount(share);
                result.add(dto);
            }
        }
        if (result.isEmpty()) {
            CategoryAmountDTO dto = new CategoryAmountDTO();
            dto.setCategoryId(originRels.get(0).getCategoryId());
            dto.setAmount(refundAmount);
            return List.of(dto);
        }
        return result;
    }

    private List<Long> loadActiveEnabledTagIdsOfBill(Long bookId, Long billId) {
        Map<Long, List<FortuneTagRelationEntity>> map = fortuneTagRelationRepo.getByBillIdList(List.of(billId));
        if (MapUtils.isEmpty(map) || CollectionUtils.isEmpty(map.get(billId))) {
            return List.of();
        }
        List<Long> rawTagIds = map.get(billId).stream()
                .map(FortuneTagRelationEntity::getTagId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (rawTagIds.isEmpty()) {
            return List.of();
        }
        return fortuneTagRepo.getByIds(rawTagIds).stream()
                .filter(Objects::nonNull)
                .filter(t -> Objects.equals(t.getBookId(), bookId))
                .filter(t -> !Boolean.FALSE.equals(t.getEnable()) && !Boolean.TRUE.equals(t.getRecycleBin()))
                .map(FortuneTagEntity::getTagId)
                .toList();
    }

    private List<Long> loadActiveEnabledMemberIdsOfBill(Long bookId, Long billId) {
        Map<Long, List<FortuneMemberRelationEntity>> map = fortuneMemberRelationRepo.getByBillIdList(List.of(billId));
        if (MapUtils.isEmpty(map) || CollectionUtils.isEmpty(map.get(billId))) {
            return List.of();
        }
        List<Long> rawMemberIds = map.get(billId).stream()
                .map(FortuneMemberRelationEntity::getMemberId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (rawMemberIds.isEmpty()) {
            return List.of();
        }
        return fortuneMemberRepo.getByIds(rawMemberIds).stream()
                .filter(Objects::nonNull)
                .filter(m -> Objects.equals(m.getBookId(), bookId))
                .filter(m -> !Boolean.FALSE.equals(m.getEnable()) && !Boolean.TRUE.equals(m.getRecycleBin()))
                .map(FortuneMemberEntity::getMemberId)
                .toList();
    }

    private static String truncateTitle(String raw) {
        if (raw == null) {
            return "退款";
        }
        return raw.length() <= MAX_BILL_TITLE_LENGTH ? raw : raw.substring(0, MAX_BILL_TITLE_LENGTH);
    }

    /**
     * 汇总指定原支出单下全部有效（deleted=0 且 recycle_bin=0）子退款单折算回原单币种的金额，
     * 校验不超过原支出单金额（容差 0.0001），并实时写回原单 refunded_amount。
     */
    private void reconcileAndValidateOriginRefundedAmount(FortuneBillEntity originBill, FortuneBookModel bookModel) {
        if (originBill == null || originBill.getBillId() == null) {
            return;
        }
        Long bookId = originBill.getBookId();
        Long originBillId = originBill.getBillId();
        List<FortuneBillEntity> activeRefunds = fortuneBillRepo.listActiveRefundsByOriginBillId(bookId, originBillId);
        if (CollectionUtils.isEmpty(activeRefunds)) {
            fortuneBillRepo.updateRefundedAmount(bookId, originBillId, BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP));
            return;
        }

        Set<Long> accountIds = new HashSet<>();
        if (originBill.getAccountId() != null) {
            accountIds.add(originBill.getAccountId());
        }
        for (FortuneBillEntity child : activeRefunds) {
            if (child.getAccountId() != null) {
                accountIds.add(child.getAccountId());
            }
        }
        Map<Long, String> currencyByAccountId = accountIds.isEmpty()
                ? Collections.emptyMap()
                : fortuneAccountRepo.getByIds(new ArrayList<>(accountIds)).stream()
                .filter(Objects::nonNull)
                .collect(Collectors.toMap(
                        FortuneAccountEntity::getAccountId,
                        a -> StringUtils.defaultIfBlank(a.getCurrencyCode(), bookModel.getDefaultCurrency()),
                        (a, b) -> a));

        String bookCurrency = StringUtils.defaultIfBlank(bookModel.getDefaultCurrency(), "CNY");
        String originCurrency = originBill.getAccountId() != null
                ? currencyByAccountId.getOrDefault(originBill.getAccountId(), bookCurrency)
                : bookCurrency;

        BigDecimal totalRefundedInOriginCurrency = BigDecimal.ZERO;
        for (FortuneBillEntity child : activeRefunds) {
            BigDecimal childAmt = Objects.requireNonNullElse(child.getAmount(), BigDecimal.ZERO);
            if (childAmt.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            String childCurrency = child.getAccountId() != null
                    ? currencyByAccountId.getOrDefault(child.getAccountId(), bookCurrency)
                    : bookCurrency;
            BigDecimal convertedToOrigin = convertChildRefundToOriginCurrency(
                    child, childAmt, childCurrency, originBill, originCurrency, bookCurrency);
            totalRefundedInOriginCurrency = totalRefundedInOriginCurrency.add(convertedToOrigin);
        }

        BigDecimal originAmount = Objects.requireNonNullElse(originBill.getAmount(), BigDecimal.ZERO);
        if (totalRefundedInOriginCurrency.subtract(originAmount).compareTo(REFUND_TOLERANCE) > 0) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, OVER_REFUND_ERROR_MESSAGE);
        }

        BigDecimal clamped = totalRefundedInOriginCurrency
                .min(originAmount.max(BigDecimal.ZERO))
                .max(BigDecimal.ZERO)
                .setScale(4, RoundingMode.HALF_UP);
        fortuneBillRepo.updateRefundedAmount(bookId, originBillId, clamped);
    }

    private BigDecimal convertChildRefundToOriginCurrency(FortuneBillEntity child,
                                                          BigDecimal childAmt,
                                                          String childCurrency,
                                                          FortuneBillEntity originBill,
                                                          String originCurrency,
                                                          String bookCurrency) {
        if (originCurrency.trim().equalsIgnoreCase(childCurrency.trim())) {
            return childAmt;
        }
        if (originCurrency.trim().equalsIgnoreCase(bookCurrency.trim())) {
            BigDecimal bookEquiv = child.getBookConvertedAmount() != null
                    ? child.getBookConvertedAmount()
                    : child.getConvertedAmount();
            if (bookEquiv != null && bookEquiv.compareTo(BigDecimal.ZERO) > 0) {
                return bookEquiv;
            }
        }
        if (childCurrency.trim().equalsIgnoreCase(bookCurrency.trim())
                && originBill.getBookConvertedAmount() != null
                && originBill.getBookConvertedAmount().compareTo(BigDecimal.ZERO) > 0
                && originBill.getAmount() != null) {
            return childAmt.multiply(originBill.getAmount())
                    .divide(originBill.getBookConvertedAmount(), 4, RoundingMode.HALF_UP);
        }
        List<CurrencyTemplateBo> rates = applicationScopeBo != null
                ? applicationScopeBo.getCurrencyTemplateBoList()
                : null;
        if (CollectionUtils.isNotEmpty(rates)) {
            try {
                BigDecimal fxConverted = FortuneCurrencyValidator.convertCurrency(
                        childAmt, childCurrency, originCurrency, rates);
                if (fxConverted != null) {
                    return fxConverted.setScale(4, RoundingMode.HALF_UP);
                }
            } catch (Exception ignored) {
            }
        }
        if (child.getConvertedAmount() != null && child.getConvertedAmount().compareTo(BigDecimal.ZERO) > 0) {
            return child.getConvertedAmount();
        }
        return childAmt;
    }

    /**
     * 查询指定原支出账单下关联的全部有效子退款单列表（按交易时间与ID倒序）。
     */
    public List<FortuneBillVo> listRefundsByOriginBill(Long bookId, Long billId) {
        FortuneBillModel originBill = fortuneBillFactory.loadById(billId);
        originBill.checkBookId(bookId);
        List<FortuneBillEntity> entities = fortuneBillRepo.listActiveRefundsByOriginBillId(bookId, billId);
        if (CollectionUtils.isEmpty(entities)) {
            return List.of();
        }
        List<FortuneBillBo> bos = entities.stream().map(FortuneBillBo::new).toList();
        this.enrichBillBos(bos);
        return bos.stream().map(FortuneBillVo::new).toList();
    }

    /**
     * 将账单移入回收站：对称回滚已确认账户余额、拦截含活跃子退款的原支出单、并重算关联原单已退金额。
     */
    public void moveToRecycleBin(Long bookId, Long billId) {
        FortuneBillModel preCheck = fortuneBillFactory.loadById(billId);
        preCheck.checkBookId(bookId);
        if (orderPipelineAdapter.isManagedOrderBill(preCheck)) {
            throw new ApiException(ErrorCode.Business.ORDER_ENTRY_IMMUTABLE);
        }
        if (depositBillPipelineAdapter != null && depositBillPipelineAdapter.isDepositBill(preCheck)) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_BILL_NOT_DELETABLE);
        }
        Long preGroupId = preResolveGroupId(bookId);
        executeOrdinaryBillWriteTxVoid(() -> {
            this.applyMysqlLockWaitTimeoutIfNeeded();
            this.lockGroupIfPresent(preGroupId);
            Long preOriginId = preCheck.getRefundOfBillId();
            lockBillPairInOrder(billId, preOriginId);
            FortuneBillModel model = fortuneBillFactory.loadById(billId);
            model.checkBookId(bookId);
            FortuneBookModel bookModel = fortuneBookFactory.loadById(bookId);
            bookModel.checkUsable();
            if (Boolean.TRUE.equals(model.getRecycleBin())) {
                return;
            }
            if (fortuneBillRepo.countActiveRefundsByOriginBillId(bookId, billId) > 0) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, DANGLING_REFUND_ERROR_MESSAGE);
            }
            this.refundBalance(model);
            fortuneBillRepo.update(null, new LambdaUpdateWrapper<FortuneBillEntity>()
                    .eq(FortuneBillEntity::getBookId, bookId)
                    .eq(FortuneBillEntity::getBillId, billId)
                    .set(FortuneBillEntity::getRecycleBin, Boolean.TRUE));
            if (Objects.equals(model.getBillType(), BillTypeEnum.REFUND.getValue()) && model.getRefundOfBillId() != null) {
                FortuneBillEntity originLatest = fortuneBillRepo.selectByIdForUpdate(model.getRefundOfBillId());
                if (originLatest != null) {
                    this.reconcileAndValidateOriginRefundedAmount(originLatest, bookModel);
                }
            }
            this.incrementBookBillRevision(bookId);
        });
    }

    /**
     * 从回收站恢复账单：对称恢复已确认账户余额，若为子退款单则校验原支出单有效且未超可退上限并重算原单已退金额。
     */
    public void putBackFromRecycleBin(Long bookId, Long billId) {
        FortuneBillModel preCheck = fortuneBillFactory.loadById(billId);
        preCheck.checkBookId(bookId);
        Long preGroupId = preResolveGroupId(bookId);
        executeOrdinaryBillWriteTxVoid(() -> {
            this.applyMysqlLockWaitTimeoutIfNeeded();
            this.lockGroupIfPresent(preGroupId);
            Long preOriginId = preCheck.getRefundOfBillId();
            lockBillPairInOrder(billId, preOriginId);
            FortuneBillModel model = fortuneBillFactory.loadById(billId);
            model.checkBookId(bookId);
            FortuneBookModel bookModel = fortuneBookFactory.loadById(bookId);
            bookModel.checkUsable();
            if (!Boolean.TRUE.equals(model.getRecycleBin())) {
                return;
            }
            FortuneBillEntity originLatest = null;
            if (Objects.equals(model.getBillType(), BillTypeEnum.REFUND.getValue()) && model.getRefundOfBillId() != null) {
                originLatest = fortuneBillRepo.selectByIdForUpdate(model.getRefundOfBillId());
                validateRefundableOriginBill(bookId, model.getRefundOfBillId(), originLatest);
            }
            fortuneBillRepo.update(null, new LambdaUpdateWrapper<FortuneBillEntity>()
                    .eq(FortuneBillEntity::getBookId, bookId)
                    .eq(FortuneBillEntity::getBillId, billId)
                    .set(FortuneBillEntity::getRecycleBin, Boolean.FALSE));
            model.setRecycleBin(Boolean.FALSE);
            if (Boolean.TRUE.equals(model.getConfirm()) && model.getAccountId() != null && model.getAmount() != null) {
                BillStrategyContext context = this.buildContext(model);
                BillProcessStrategy strategy = strategyFactory.getStrategy(model.getBillType());
                strategy.confirmBalance(context);
            }
            if (originLatest != null) {
                this.reconcileAndValidateOriginRefundedAmount(originLatest, bookModel);
            }
            this.incrementBookBillRevision(bookId);
        });
    }

    private void lockBillPairInOrder(Long firstId, Long secondId) {
        if (secondId == null || Objects.equals(firstId, secondId)) {
            this.lockBillOrThrow(firstId);
            return;
        }
        Long minId = Math.min(firstId, secondId);
        Long maxId = Math.max(firstId, secondId);
        if (Objects.equals(minId, firstId)) {
            this.lockBillOrThrow(firstId);
            fortuneBillRepo.lockBill(secondId);
        } else {
            fortuneBillRepo.lockBill(secondId);
            this.lockBillOrThrow(firstId);
        }
    }

    public Long addAdjustBill(FortuneBillAddCommand addCommand) {
        if (!Objects.equals(addCommand.getBillType(), BillTypeEnum.ADJUST.getValue())) {
            throw new ApiException(ErrorCode.Business.BILL_TYPE_ILLEGAL, String.valueOf(addCommand.getBillType()));
        }
        Long preGroupId = preResolveGroupId(addCommand.getBookId());
        return executeOrdinaryBillWriteTx(() -> {
            this.applyMysqlLockWaitTimeoutIfNeeded();
            this.lockGroupIfPresent(preGroupId);
            return this.addInternal(addCommand, null, false);
        });
    }

    public Long addAdjustBillInLockedGroup(FortuneBillAddCommand addCommand) {
        if (!Objects.equals(addCommand.getBillType(), BillTypeEnum.ADJUST.getValue())) {
            throw new ApiException(ErrorCode.Business.BILL_TYPE_ILLEGAL, String.valueOf(addCommand.getBillType()));
        }
        return this.addInternal(addCommand, null, false);
    }

    public Long addDepositDerivedBillInLockedGroup(FortuneBillAddCommand addCommand) {
        if (addCommand == null || addCommand.getDepositId() == null
                || StringUtils.isBlank(addCommand.getDepositBillRole())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "存单派生流水必须指定存单ID与派生角色");
        }
        return this.addInternal(addCommand, null, false);
    }

    public void removeDepositDerivedBillInLockedGroup(Long bookId, Long billId) {
        if (bookId == null || billId == null) {
            return;
        }
        if (fortuneBillRepo.lockBill(billId) != 1) {
            return;
        }
        FortuneBillEntity latest = fortuneBillRepo.selectByIdForUpdate(billId);
        if (latest == null) {
            return;
        }
        FortuneBillModel model = new FortuneBillModel(latest, fortuneBillRepo);
        model.checkBookId(bookId);
        this.refundBalance(model);
        fortuneTagRelationRepo.removeByBillId(billId);
        fortuneCategoryRelationRepo.removeByBillId(billId);
        fortuneMemberRelationRepo.removeByBillId(billId);
        fortuneBillExtraService.phyRemoveByBillId(billId);
        model.deleteById();
        fortuneFileRepo.removeByBillId(billId);
        this.incrementBookBillRevision(bookId);
    }

    private void validatePublicBillType(Integer billType) {
        BillTypeEnum billTypeEnum = BillTypeEnum.getByValue(billType);
        if (billTypeEnum == null || billTypeEnum == BillTypeEnum.ADJUST || billTypeEnum == BillTypeEnum.LOSS) {
            throw new ApiException(ErrorCode.Business.BILL_TYPE_ILLEGAL, String.valueOf(billType));
        }
    }

    private Long addInternal(FortuneBillAddCommand addCommand, Long refundOfBillId, boolean allowDisabledInheritedCategories) {
        extraCategoryValidator.validate(addCommand);
        extraCategoryValidator.validateCommandSemantics(addCommand);
        FortuneBillModel fortuneBillModel = fortuneBillFactory.create();
        fortuneBillModel.loadAddCommand(addCommand);
        fortuneBillModel.setRefundOfBillId(refundOfBillId);
        fortuneBillModel.setRefundedAmount(BigDecimal.ZERO);
        if (Objects.isNull(fortuneBillModel.getTradeTime())) {
            fortuneBillModel.setTradeTime(resolveCurrentServerSecond());
        }
        this.validateGoodsKeeperBinding(fortuneBillModel);

        if (Objects.nonNull(addCommand.getPayeeId())) {
            FortunePayeeModel payee = fortunePayeeFactory.loadById(addCommand.getPayeeId());
            fortuneBillModel.checkPayeeExist(payee);
            if (!Objects.equals(payee.getBookId(), fortuneBillModel.getBookId())) {
                throw new ApiException(ErrorCode.Business.BILL_PAYEE_NOT_EXIST);
            }
            fortuneBillModel.checkPayeeEnable(payee);
        }

        BillStrategyContext context = this.buildContext(fortuneBillModel);
        context.getBookModel().checkUsable();
        context.setCommand(addCommand);

        BillProcessStrategy strategy = strategyFactory.getStrategy(fortuneBillModel.getBillType());
        strategy.convertRate(context);

        extraCategoryValidator.validateNetAmount(
                addCommand, fortuneBillModel.getAmount(), fortuneBillModel.getConvertedAmount());

        strategy.confirmBalance(context);
        strategy.operateFinanceOrder(context);

        fortuneBillModel.insert();

        this.processTagRelations(addCommand.getTagIdList(), fortuneBillModel);
        this.processCategoryRelations(addCommand.getCategoryAmountPair(), fortuneBillModel, allowDisabledInheritedCategories);
        this.processMemberRelations(addCommand.getMemberIdList(), fortuneBillModel);

        fortuneFileService.batchAdd(fortuneBillModel.getBillId(), addCommand.getFileList());

        this.validateExtraCategories(addCommand.getExtras(), fortuneBillModel);
        fortuneBillExtraService.batchAdd(fortuneBillModel.getBillId(), addCommand.getExtras());

        this.incrementBookBillRevision(fortuneBillModel.getBookId());

        log.info("[账单流水] 新增流水成功, bookId={}, billId={}, billType={}, refundOfBillId={}, amount={}, convertedAmount={}, bookConvertedAmount={}, accountId={}, toAccountId={}, confirm={}, include={}",
                fortuneBillModel.getBookId(), fortuneBillModel.getBillId(), fortuneBillModel.getBillType(),
                fortuneBillModel.getRefundOfBillId(), fortuneBillModel.getAmount(),
                fortuneBillModel.getConvertedAmount(), fortuneBillModel.getBookConvertedAmount(),
                fortuneBillModel.getAccountId(), fortuneBillModel.getToAccountId(),
                fortuneBillModel.getConfirm(), fortuneBillModel.getInclude());
        return fortuneBillModel.getBillId();
    }

    private void processTagRelations(List<Long> tagIds, FortuneBillModel fortuneBillModel) {
        if (CollectionUtils.isEmpty(tagIds)) {
            return;
        }
        List<Long> distinctTagIds = tagIds.stream().distinct().toList();
        List<FortuneTagModel> fortuneTagModels = fortuneTagFactory.loadByIds(distinctTagIds);
        if (fortuneTagModels.size() != distinctTagIds.size()
                || fortuneTagModels.stream().anyMatch(tag -> !Objects.equals(tag.getBookId(), fortuneBillModel.getBookId()))) {
            throw new ApiException(ErrorCode.Business.BILL_TAG_NOT_EXIST);
        }
        fortuneBillModel.checkTagListEnable(fortuneTagModels);
        List<FortuneTagRelationAddCommand> commands = distinctTagIds.stream()
                .map(tagId -> new FortuneTagRelationAddCommand(fortuneBillModel.getBillId(), tagId))
                .collect(Collectors.toList());
        fortuneTagRelationService.batchAdd(commands);
    }

    private void processCategoryRelations(List<CategoryAmountDTO> categories,
                                          FortuneBillModel fortuneBillModel,
                                          boolean allowDisabledInheritedCategories) {
        if (CollectionUtils.isEmpty(categories)) {
            return;
        }
        List<Long> categoryIds = categories.stream()
                .map(CategoryAmountDTO::getCategoryId)
                .toList();
        List<Long> distinctCategoryIds = categoryIds.stream().distinct().toList();
        List<FortuneCategoryModel> fortuneCategoryModels = fortuneCategoryFactory.loadByIds(distinctCategoryIds);
        if (fortuneCategoryModels.size() != distinctCategoryIds.size()
                || fortuneCategoryModels.stream().anyMatch(cat -> !Objects.equals(cat.getBookId(), fortuneBillModel.getBookId()))) {
            throw new ApiException(ErrorCode.Business.BILL_CATEGORY_NOT_EXIST);
        }
        Integer expectedCategoryType = resolveExpectedOrdinaryCategoryType(fortuneBillModel.getBillType());
        if (expectedCategoryType != null
                && fortuneCategoryModels.stream().anyMatch(cat -> !Objects.equals(cat.getCategoryType(), expectedCategoryType))) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "账单分类类型与账单收支类型不匹配");
        }
        if (!allowDisabledInheritedCategories) {
            fortuneBillModel.checkCategoryListEnable(fortuneCategoryModels);
        }
        List<FortuneCategoryRelationAddCommand> commands = categories.stream()
                .map(category -> new FortuneCategoryRelationAddCommand(fortuneBillModel.getBillId(), category.getCategoryId(), category.getAmount()))
                .collect(Collectors.toList());
        fortuneCategoryRelationService.batchAdd(commands);
    }

    private Integer resolveExpectedOrdinaryCategoryType(Integer billType) {
        if (Objects.equals(billType, BillTypeEnum.EXPENSE.getValue())
                || Objects.equals(billType, BillTypeEnum.REFUND.getValue())) {
            return CategoryTypeEnum.EXPENSE.getValue();
        }
        if (Objects.equals(billType, BillTypeEnum.INCOME.getValue())
                || Objects.equals(billType, BillTypeEnum.PROFIT.getValue())) {
            return CategoryTypeEnum.INCOME.getValue();
        }
        return null;
    }

    private void validateExtraCategories(List<com.fortuneboot.domain.command.fortune.FortuneBillExtraAddCommand> extras,
                                         FortuneBillModel fortuneBillModel) {
        if (CollectionUtils.isEmpty(extras)) {
            return;
        }
        List<Long> extraCategoryIds = extras.stream()
                .map(com.fortuneboot.domain.command.fortune.FortuneBillExtraAddCommand::getCategoryId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (CollectionUtils.isEmpty(extraCategoryIds)) {
            return;
        }
        List<FortuneCategoryModel> extraCategories = fortuneCategoryFactory.loadByIds(extraCategoryIds);
        if (extraCategories.size() != extraCategoryIds.size()
                || extraCategories.stream().anyMatch(cat -> !Objects.equals(cat.getBookId(), fortuneBillModel.getBookId()))) {
            throw new ApiException(ErrorCode.Business.BILL_CATEGORY_NOT_EXIST);
        }
        fortuneBillModel.checkCategoryListEnable(extraCategories);
    }

    private void processMemberRelations(List<Long> memberIds, FortuneBillModel fortuneBillModel) {
        if (org.apache.commons.collections4.CollectionUtils.isEmpty(memberIds)) return;
        List<Long> distinctMemberIds = memberIds.stream().distinct().toList();
        List<com.fortuneboot.factory.fortune.model.FortuneMemberModel> memberModels = fortuneMemberFactory.loadByIds(distinctMemberIds);
        if (memberModels.size() != distinctMemberIds.size()
                || memberModels.stream().anyMatch(m -> !Objects.equals(m.getBookId(), fortuneBillModel.getBookId()))) {
            throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, distinctMemberIds, "家庭成员");
        }
        fortuneBillModel.checkMemberListEnable(memberModels);
        List<com.fortuneboot.domain.command.fortune.FortuneMemberRelationAddCommand> commands = distinctMemberIds.stream()
                .map(memberId -> new com.fortuneboot.domain.command.fortune.FortuneMemberRelationAddCommand(fortuneBillModel.getBillId(), memberId))
                .collect(Collectors.toList());
        fortuneMemberRelationService.batchAdd(commands);
    }

    private void lockBillOrThrow(Long billId) {
        if (billId == null || fortuneBillRepo.lockBill(billId) != 1) {
            throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, billId, "账单");
        }
    }

    public void modify(FortuneBillModifyCommand modifyCommand) {
        boolean hasExplicitRequestId = modifyCommand.getRequestId() != null;
        if (hasExplicitRequestId && !BillTypeEnum.isOrderManagedValue(modifyCommand.getBillType())
                && modifyCommand.getOrderId() == null) {
            validateOrdinaryRequestIdIfPresent(modifyCommand.getRequestId());
            if (fortuneBillRequestMapper != null) {
                Long bookId = modifyCommand.getBookId();
                Long userId = resolveCurrentOperatorUserId();
                LocalDateTime now = resolveCurrentServerSecond();
                FortuneBillRequestEntity preExisting = fortuneBillRequestMapper.findByKey(
                        bookId, userId, modifyCommand.getRequestId());
                if (isUnexpiredReceipt(preExisting, now)) {
                    String payloadSha256 = resolveRequestHasher().hashModify(modifyCommand);
                    replayModifyOrThrowConflict(preExisting, payloadSha256);
                    return;
                }
            }
        }

        FortuneBillModel preCheckBill = fortuneBillFactory.loadById(modifyCommand.getBillId());
        if (orderPipelineAdapter.isOrderEntry(preCheckBill, modifyCommand)) {
            orderPipelineAdapter.mutate(FinanceOrderEntryMutation.Operation.MODIFY, modifyCommand,
                    modifyCommand.getBillId());
            return;
        }

        boolean idempotent = validateOrdinaryRequestIdIfPresent(modifyCommand.getRequestId());
        if (!idempotent || fortuneBillRequestMapper == null) {
            Long preGroupId = preResolveGroupId(preCheckBill.getBookId());
            executeOrdinaryBillWriteTxVoid(() -> {
                this.applyMysqlLockWaitTimeoutIfNeeded();
                this.modifyNonOrderBill(modifyCommand, preGroupId, preCheckBill.getRefundOfBillId());
            });
            refreshQuarantineAfterCommitIfNeeded(preCheckBill.getBookId());
            return;
        }

        String payloadSha256 = resolveRequestHasher().hashModify(modifyCommand);
        Long bookId = modifyCommand.getBookId();
        Long userId = resolveCurrentOperatorUserId();
        String requestId = modifyCommand.getRequestId();
        Long preGroupId = preResolveGroupId(preCheckBill.getBookId());

        try {
            IdempotentWriteAttempt attempt = executeOrdinaryBillWriteTx(() -> {
                this.applyMysqlLockWaitTimeoutIfNeeded();
                this.lockGroupIfPresent(preGroupId);
                LocalDateTime txNow = resolveCurrentServerSecond();
                FortuneBillRequestEntity inLockExisting = fortuneBillRequestMapper.findByKey(bookId, userId, requestId);
                if (isUnexpiredReceipt(inLockExisting, txNow)) {
                    return new IdempotentWriteAttempt(inLockExisting.getBillId(), inLockExisting, true);
                }
                if (inLockExisting != null) {
                    fortuneBillRequestMapper.deleteExpiredByKey(bookId, userId, requestId, txNow);
                }
                this.modifyNonOrderBill(modifyCommand, preGroupId, preCheckBill.getRefundOfBillId());
                insertIdempotencyReceipt(bookId, userId, requestId,
                        FortuneBillRequestHasher.ACTION_MODIFY, payloadSha256, modifyCommand.getBillId(), txNow);
                return new IdempotentWriteAttempt(modifyCommand.getBillId(), null, false);
            });
            if (attempt.replayed()) {
                replayModifyOrThrowConflict(attempt.replayedReceipt(), payloadSha256);
                return;
            }
            refreshQuarantineAfterCommitIfNeeded(preCheckBill.getBookId());
            writeIdempotencyResponseHeaders(false, LIFECYCLE_ACTIVE);
        } catch (DataAccessException ex) {
            FortuneBillRequestEntity concurrentReceipt = fortuneBillRequestMapper.findByKey(bookId, userId, requestId);
            if (isUnexpiredReceipt(concurrentReceipt, resolveCurrentServerSecond())) {
                replayModifyOrThrowConflict(concurrentReceipt, payloadSha256);
                return;
            }
            if (ex instanceof DuplicateKeyException
                    && StringUtils.containsIgnoreCase(ex.getMessage(), "fortune_bill_request")) {
                throw new ApiException(ErrorCode.Business.BILL_REQUEST_IDEMPOTENT_CONFLICT);
            }
            throw ex;
        }
    }

    private void modifyNonOrderBill(FortuneBillModifyCommand modifyCommand, Long preGroupId, Long preRefundOfBillId) {
        this.lockGroupIfPresent(preGroupId);
        this.lockBillPairInOrder(modifyCommand.getBillId(), preRefundOfBillId);
        FortuneBillModel originalBill = fortuneBillFactory.loadById(modifyCommand.getBillId());

        boolean wasRefundBill = Objects.equals(originalBill.getBillType(), BillTypeEnum.REFUND.getValue());
        if (wasRefundBill) {
            if (modifyCommand.getBillType() == null) {
                modifyCommand.setBillType(BillTypeEnum.REFUND.getValue());
            } else if (!Objects.equals(modifyCommand.getBillType(), BillTypeEnum.REFUND.getValue())) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "关联退款账单不允许变更为其他流水类型");
            }
            if (CollectionUtils.isEmpty(modifyCommand.getCategoryAmountPair()) && modifyCommand.getAmount() != null) {
                Map<Long, List<FortuneCategoryRelationEntity>> existingMap =
                        fortuneCategoryRelationRepo.getByBillIdList(List.of(originalBill.getBillId()));
                List<FortuneCategoryRelationEntity> existingRels = existingMap != null
                        ? existingMap.get(originalBill.getBillId())
                        : null;
                modifyCommand.setCategoryAmountPair(
                        buildProportionalRefundCategories(existingRels, modifyCommand.getAmount()));
            }
        } else if (Objects.equals(modifyCommand.getBillType(), BillTypeEnum.REFUND.getValue())) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "普通账单不允许直接修改为关联退款类型");
        }

        boolean hasActiveChildRefunds = Objects.equals(originalBill.getBillType(), BillTypeEnum.EXPENSE.getValue())
                && fortuneBillRepo.countActiveRefundsByOriginBillId(originalBill.getBookId(), originalBill.getBillId()) > 0;
        if (hasActiveChildRefunds && !Objects.equals(modifyCommand.getBillType(), BillTypeEnum.EXPENSE.getValue())) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "存在关联退款的支出账单不允许变更为其他流水类型");
        }

        this.validatePublicBillType(modifyCommand.getBillType());
        extraCategoryValidator.validate(modifyCommand);
        extraCategoryValidator.validateCommandSemantics(modifyCommand);
        originalBill.checkBookId(modifyCommand.getBookId());
        originalBill.checkNotInRecycleBin();
        this.validatePublicBillType(originalBill.getBillType());
        if (orderPipelineAdapter.isOrderBill(originalBill)) {
            throw new ApiException(ErrorCode.Business.ORDER_ENTRY_IMMUTABLE);
        }
        if (depositBillPipelineAdapter != null && depositBillPipelineAdapter.isDepositBill(originalBill)) {
            depositBillPipelineAdapter.beforeBillModify(originalBill, modifyCommand);
        }

        BillStrategyContext context = this.buildContext(originalBill);
        context.getBookModel().checkUsable();

        BillProcessStrategy strategy = strategyFactory.getStrategy(originalBill.getBillType());

        if (Boolean.TRUE.equals(originalBill.getConfirm()) && Objects.nonNull(originalBill.getAccountId()) && Objects.nonNull(originalBill.getAmount())) {
            strategy.refuseBalance(context);
        }

        strategy.refuseFinanceOrder(context);

        Integer previousBillType = originalBill.getBillType();
        BigDecimal previousAmount = originalBill.getAmount();
        Long previousAccountId = originalBill.getAccountId();
        Long previousToAccountId = originalBill.getToAccountId();
        BigDecimal previousConvertedAmount = originalBill.getConvertedAmount();

        originalBill.loadModifyCommand(modifyCommand);
        strategy = strategyFactory.getStrategy(originalBill.getBillType());
        this.validateGoodsKeeperBinding(originalBill);

        if (Objects.nonNull(modifyCommand.getPayeeId())) {
            FortunePayeeModel payee = fortunePayeeFactory.loadById(modifyCommand.getPayeeId());
            originalBill.checkPayeeExist(payee);
            if (!Objects.equals(payee.getBookId(), originalBill.getBookId())) {
                throw new ApiException(ErrorCode.Business.BILL_PAYEE_NOT_EXIST);
            }
            originalBill.checkPayeeEnable(payee);
        }
        context = this.buildContext(originalBill);
        context.setCommand(modifyCommand);

        BigDecimal incomingAmount;
        if (Objects.equals(BillTypeEnum.TRANSFER.getValue(), originalBill.getBillType())) {
            incomingAmount = Objects.requireNonNullElse(modifyCommand.getAmount(), BigDecimal.ZERO);
        } else {
            incomingAmount = CollectionUtils.isEmpty(modifyCommand.getCategoryAmountPair())
                    ? BigDecimal.ZERO
                    : modifyCommand.getCategoryAmountPair().stream()
                    .map(CategoryAmountDTO::getAmount)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        boolean explicitConvertedChanged = wasRefundBill
                && modifyCommand.getConvertedAmount() != null
                && (previousConvertedAmount == null || previousConvertedAmount.compareTo(modifyCommand.getConvertedAmount()) != 0);
        boolean moneyFactorChanged = !Objects.equals(previousBillType, originalBill.getBillType())
                || (previousAmount == null ? incomingAmount != null
                    : (incomingAmount == null || previousAmount.compareTo(incomingAmount) != 0))
                || !Objects.equals(previousAccountId, originalBill.getAccountId())
                || !Objects.equals(previousToAccountId, originalBill.getToAccountId())
                || explicitConvertedChanged
                || Objects.isNull(previousConvertedAmount)
                || Objects.isNull(originalBill.getBookConvertedAmount());
        if (moneyFactorChanged) {
            strategy.convertRate(context);
        } else {
            originalBill.setConvertedAmount(previousConvertedAmount);
        }

        extraCategoryValidator.validateNetAmount(
                modifyCommand, originalBill.getAmount(), originalBill.getConvertedAmount());

        strategy.confirmBalance(context);
        strategy.operateFinanceOrder(context);

        originalBill.updateById();
        if (depositBillPipelineAdapter != null && depositBillPipelineAdapter.isDepositBill(originalBill)) {
            depositBillPipelineAdapter.afterBillModified(originalBill);
        }
        if (Objects.isNull(originalBill.getAccountId())
                || Objects.isNull(originalBill.getToAccountId())
                || Objects.isNull(originalBill.getPayeeId())
                || Objects.isNull(originalBill.getGoodsKeeperId())
                || Objects.isNull(originalBill.getRemark())) {
            LambdaUpdateWrapper<FortuneBillEntity> clearWrapper = new LambdaUpdateWrapper<FortuneBillEntity>()
                    .eq(FortuneBillEntity::getBillId, originalBill.getBillId())
                    .set(Objects.isNull(originalBill.getAccountId()), FortuneBillEntity::getAccountId, null)
                    .set(Objects.isNull(originalBill.getToAccountId()), FortuneBillEntity::getToAccountId, null)
                    .set(Objects.isNull(originalBill.getPayeeId()), FortuneBillEntity::getPayeeId, null)
                    .set(Objects.isNull(originalBill.getGoodsKeeperId()), FortuneBillEntity::getGoodsKeeperId, null)
                    .set(Objects.isNull(originalBill.getRemark()), FortuneBillEntity::getRemark, "");
            fortuneBillRepo.update(null, clearWrapper);
        }

        fortuneCategoryRelationRepo.phyRemoveByBillId(modifyCommand.getBillId());
        this.processCategoryRelations(modifyCommand.getCategoryAmountPair(), originalBill, wasRefundBill);

        fortuneTagRelationRepo.phyRemoveByBillId(modifyCommand.getBillId());
        if (CollectionUtils.isNotEmpty(modifyCommand.getTagIdList())) {
            this.processTagRelations(modifyCommand.getTagIdList(), originalBill);
        }

        fortuneMemberRelationRepo.phyRemoveByBillId(modifyCommand.getBillId());
        if (CollectionUtils.isNotEmpty(modifyCommand.getMemberIdList())) {
            this.processMemberRelations(modifyCommand.getMemberIdList(), originalBill);
        }

        fortuneFileService.phyRemoveByBillId(modifyCommand.getBillId());
        fortuneFileService.batchAdd(modifyCommand.getBillId(), modifyCommand.getFileList());

        this.validateExtraCategories(modifyCommand.getExtras(), originalBill);
        fortuneBillExtraService.phyRemoveByBillId(modifyCommand.getBillId());
        fortuneBillExtraService.batchAdd(modifyCommand.getBillId(), modifyCommand.getExtras());

        if (wasRefundBill && originalBill.getRefundOfBillId() != null) {
            FortuneBillEntity originLatest = fortuneBillRepo.selectByIdForUpdate(originalBill.getRefundOfBillId());
            validateRefundableOriginBill(originalBill.getBookId(), originalBill.getRefundOfBillId(), originLatest);
            this.reconcileAndValidateOriginRefundedAmount(originLatest, context.getBookModel());
        } else if (hasActiveChildRefunds) {
            FortuneBillEntity selfLatest = fortuneBillRepo.selectByIdForUpdate(originalBill.getBillId());
            this.reconcileAndValidateOriginRefundedAmount(selfLatest, context.getBookModel());
        }

        this.incrementBookBillRevision(originalBill.getBookId());

        log.info("[账单流水] 修改流水成功, bookId={}, billId={}, billType={}, amount={}, convertedAmount={}, bookConvertedAmount={}, accountId={}, toAccountId={}, confirm={}, include={}, moneyFactorChanged={}",
                originalBill.getBookId(), originalBill.getBillId(), originalBill.getBillType(),
                originalBill.getAmount(), originalBill.getConvertedAmount(),
                originalBill.getBookConvertedAmount(), originalBill.getAccountId(),
                originalBill.getToAccountId(), originalBill.getConfirm(), originalBill.getInclude(),
                moneyFactorChanged);
    }

    private boolean validateOrdinaryRequestIdIfPresent(String requestId) {
        if (requestId == null) {
            return false;
        }
        if (requestId.isBlank() || requestId.length() > 64 || !REQUEST_ID_PATTERN.matcher(requestId).matches()) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "requestId 格式非法");
        }
        return true;
    }

    private Long resolveCurrentOperatorUserId() {
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication == null || authentication.getPrincipal() == null) {
                return 0L;
            }
            Object principal = authentication.getPrincipal();
            if (principal instanceof SystemLoginUser systemLoginUser && systemLoginUser.getUserId() != null) {
                return systemLoginUser.getUserId();
            }
            if (principal instanceof AppLoginUser appLoginUser && appLoginUser.getUserId() != null) {
                return appLoginUser.getUserId();
            }
            return 0L;
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private boolean isUnexpiredReceipt(FortuneBillRequestEntity receipt, LocalDateTime now) {
        return receipt != null
                && receipt.getExpiresAt() != null
                && now != null
                && receipt.getExpiresAt().isAfter(now);
    }

    private void insertIdempotencyReceipt(Long bookId,
                                          Long userId,
                                          String requestId,
                                          String actionType,
                                          String payloadSha256,
                                          Long billId,
                                          LocalDateTime now) {
        FortuneBillRequestEntity receipt = new FortuneBillRequestEntity();
        receipt.setBookId(bookId);
        receipt.setUserId(userId);
        receipt.setRequestId(requestId);
        receipt.setActionType(actionType);
        receipt.setPayloadSha256(payloadSha256);
        receipt.setBillId(billId);
        receipt.setCreatedAt(now);
        receipt.setExpiresAt(now.plusDays(IDEMPOTENCY_RECEIPT_TTL_DAYS));
        fortuneBillRequestMapper.insert(receipt);
    }

    private Long replayAddOrThrowConflict(FortuneBillRequestEntity receipt, String expectedSha256) {
        if (!Objects.equals(FortuneBillRequestHasher.ACTION_ADD, receipt.getActionType())
                || !Objects.equals(expectedSha256, receipt.getPayloadSha256())) {
            log.warn("[M0-S7 普通流水幂等] ADD 请求幂等摘要或动作冲突, bookId={}, userId={}, requestId={}, receiptAction={}",
                    receipt.getBookId(), receipt.getUserId(), receipt.getRequestId(), receipt.getActionType());
            throw new ApiException(ErrorCode.Business.BILL_REQUEST_IDEMPOTENT_CONFLICT);
        }
        String lifecycle = resolveBillLifecycle(receipt.getBillId());
        writeIdempotencyResponseHeaders(true, lifecycle);
        log.info("[M0-S7 普通流水幂等] 命中 ADD 幂等收据无副作用回放, bookId={}, userId={}, requestId={}, billId={}, lifecycle={}",
                receipt.getBookId(), receipt.getUserId(), receipt.getRequestId(), receipt.getBillId(), lifecycle);
        return receipt.getBillId();
    }

    private Long replayRefundOrThrowConflict(FortuneBillRequestEntity receipt, String expectedSha256) {
        if (!Objects.equals(FortuneBillRequestHasher.ACTION_REFUND, receipt.getActionType())
                || !Objects.equals(expectedSha256, receipt.getPayloadSha256())) {
            log.warn("[v1.9.3 关联退款幂等] REFUND 请求幂等摘要或动作冲突, bookId={}, userId={}, requestId={}, receiptAction={}",
                    receipt.getBookId(), receipt.getUserId(), receipt.getRequestId(), receipt.getActionType());
            throw new ApiException(ErrorCode.Business.BILL_REQUEST_IDEMPOTENT_CONFLICT);
        }
        String lifecycle = resolveBillLifecycle(receipt.getBillId());
        writeIdempotencyResponseHeaders(true, lifecycle);
        log.info("[v1.9.3 关联退款幂等] 命中 REFUND 幂等收据无副作用回放, bookId={}, userId={}, requestId={}, billId={}, lifecycle={}",
                receipt.getBookId(), receipt.getUserId(), receipt.getRequestId(), receipt.getBillId(), lifecycle);
        return receipt.getBillId();
    }

    private void replayModifyOrThrowConflict(FortuneBillRequestEntity receipt, String expectedSha256) {
        if (!Objects.equals(FortuneBillRequestHasher.ACTION_MODIFY, receipt.getActionType())
                || !Objects.equals(expectedSha256, receipt.getPayloadSha256())) {
            log.warn("[M0-S7 普通流水幂等] MODIFY 请求幂等摘要或动作冲突, bookId={}, userId={}, requestId={}, receiptAction={}",
                    receipt.getBookId(), receipt.getUserId(), receipt.getRequestId(), receipt.getActionType());
            throw new ApiException(ErrorCode.Business.BILL_REQUEST_IDEMPOTENT_CONFLICT);
        }
        String lifecycle = resolveBillLifecycle(receipt.getBillId());
        writeIdempotencyResponseHeaders(true, lifecycle);
        log.info("[M0-S7 普通流水幂等] 命中 MODIFY 幂等收据无副作用回放, bookId={}, userId={}, requestId={}, billId={}, lifecycle={}",
                receipt.getBookId(), receipt.getUserId(), receipt.getRequestId(), receipt.getBillId(), lifecycle);
    }

    private String resolveBillLifecycle(Long billId) {
        FortuneBillEntity raw = fortuneBillRepo.selectLifecycleByIdIncludeDeleted(billId);
        if (raw == null || Boolean.TRUE.equals(raw.getDeleted())) {
            return LIFECYCLE_DELETED;
        }
        if (Boolean.TRUE.equals(raw.getRecycleBin())) {
            return LIFECYCLE_RECYCLED;
        }
        return LIFECYCLE_ACTIVE;
    }

    private void writeIdempotencyResponseHeaders(boolean replayed, String lifecycle) {
        RequestAttributes requestAttributes = RequestContextHolder.getRequestAttributes();
        if (requestAttributes instanceof ServletRequestAttributes servletAttributes) {
            HttpServletResponse response = servletAttributes.getResponse();
            if (response != null) {
                response.setHeader(HEADER_IDEMPOTENT_REPLAYED, Boolean.toString(replayed));
                response.setHeader(HEADER_BILL_LIFECYCLE, lifecycle);
            }
        }
    }

    public void remove(Long bookId, Long billId) {
        FortuneBillModel preCheck = fortuneBillFactory.loadById(billId);
        preCheck.checkBookId(bookId);
        if (orderPipelineAdapter.isManagedOrderBill(preCheck)) {
            orderPipelineAdapter.mutateState(preCheck, FinanceOrderEntryMutation.Operation.VOID);
            return;
        }
        if (depositBillPipelineAdapter != null && depositBillPipelineAdapter.isDepositBill(preCheck)) {
            depositBillPipelineAdapter.handleBillRemove(bookId, preCheck);
            return;
        }
        Long preGroupId = preResolveGroupId(bookId);
        executeOrdinaryBillWriteTxVoid(() -> {
            this.applyMysqlLockWaitTimeoutIfNeeded();
            removeNonOrderBill(bookId, billId, preGroupId, preCheck.getRefundOfBillId());
        });
        refreshQuarantineAfterCommitIfNeeded(bookId);
    }

    private void removeNonOrderBill(Long bookId, Long billId, Long preGroupId, Long preRefundOfBillId) {
        this.lockGroupIfPresent(preGroupId);
        this.lockBillPairInOrder(billId, preRefundOfBillId);
        FortuneBillModel fortuneBillModel = fortuneBillFactory.loadById(billId);
        fortuneBillModel.checkBookId(bookId);
        FortuneBookModel bookModel = fortuneBookFactory.loadById(bookId);
        bookModel.checkUsable();
        if (orderPipelineAdapter.isOrderBill(fortuneBillModel)) {
            throw new ApiException(ErrorCode.Business.ORDER_ENTRY_IMMUTABLE);
        }
        if (depositBillPipelineAdapter != null && depositBillPipelineAdapter.isDepositBill(fortuneBillModel)) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_BILL_NOT_DELETABLE);
        }
        if (fortuneBillRepo.countActiveRefundsByOriginBillId(bookId, billId) > 0) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, DANGLING_REFUND_ERROR_MESSAGE);
        }

        this.refundBalance(fortuneBillModel);
        this.refuseFinanceOrder(fortuneBillModel);
        fortuneTagRelationRepo.removeByBillId(billId);
        fortuneCategoryRelationRepo.removeByBillId(billId);
        fortuneMemberRelationRepo.removeByBillId(billId);
        fortuneBillExtraService.phyRemoveByBillId(billId);
        if (!fortuneBillModel.deleteById()) {
            throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, billId, "账单");
        }
        fortuneFileRepo.removeByBillId(billId);

        if (Objects.equals(fortuneBillModel.getBillType(), BillTypeEnum.REFUND.getValue())
                && fortuneBillModel.getRefundOfBillId() != null) {
            FortuneBillEntity originLatest = fortuneBillRepo.selectByIdForUpdate(fortuneBillModel.getRefundOfBillId());
            if (originLatest != null) {
                this.reconcileAndValidateOriginRefundedAmount(originLatest, bookModel);
            }
        }

        this.incrementBookBillRevision(bookId);
        log.info("[账单流水] 删除流水并回滚余额成功, bookId={}, billId={}, billType={}, refundOfBillId={}, amount={}, wasConfirmed={}",
                bookId, billId, fortuneBillModel.getBillType(), fortuneBillModel.getRefundOfBillId(),
                fortuneBillModel.getAmount(), fortuneBillModel.getConfirm());
    }

    private BillStrategyContext buildContext(FortuneBillModel bill) {
        BillStrategyContext context = new BillStrategyContext();
        context.setBillModel(bill);

        FortuneBookModel bookModel = fortuneBookFactory.loadById(bill.getBookId());
        context.setBookModel(bookModel);

        if (Objects.nonNull(bill.getAccountId())) {
            FortuneAccountModel fromAccount = fortuneAccountFactory.loadById(bill.getAccountId());
            fromAccount.checkGroupId(bookModel.getGroupId());
            context.setFromAccount(fromAccount);
        }
        if (Objects.nonNull(bill.getToAccountId())) {
            FortuneAccountModel toAccount = fortuneAccountFactory.loadById(bill.getToAccountId());
            toAccount.checkGroupId(bookModel.getGroupId());
            context.setToAccount(toAccount);
        }

        context.setCommand(this.buildOriginalCommand(bill.getBillId()));
        return context;
    }

    private FortuneBillAddCommand buildOriginalCommand(Long billId) {
        FortuneBillAddCommand original = new FortuneBillAddCommand();
        if (Objects.isNull(billId)) {
            return original;
        }
        List<FortuneBillExtraEntity> existing = fortuneBillExtraRepo.getByBillId(billId);
        if (CollectionUtils.isEmpty(existing)) {
            return original;
        }
        List<com.fortuneboot.domain.command.fortune.FortuneBillExtraAddCommand> extras = existing.stream().map(entity -> {
            com.fortuneboot.domain.command.fortune.FortuneBillExtraAddCommand cmd = new com.fortuneboot.domain.command.fortune.FortuneBillExtraAddCommand();
            cmd.setBillId(entity.getBillId());
            cmd.setExtraType(entity.getExtraType());
            cmd.setAmount(entity.getAmount());
            cmd.setAccountSide(entity.getAccountSide());
            cmd.setCategoryId(entity.getCategoryId());
            cmd.setRemark(entity.getRemark());
            return cmd;
        }).toList();
        original.setExtras(extras);
        return original;
    }

    @Transactional(rollbackFor = Exception.class)
    public void refundBalance(FortuneBillModel bill) {
        if (!(Boolean.TRUE.equals(bill.getConfirm()) && !Boolean.TRUE.equals(bill.getRecycleBin()) && Objects.nonNull(bill.getAccountId()) && Objects.nonNull(bill.getAmount()))) {
            log.warn("Invalid refund request for bill: {}", bill.getBillId());
            return;
        }
        BillStrategyContext context = this.buildContext(bill);
        BillProcessStrategy strategy = strategyFactory.getStrategy(bill.getBillType());
        strategy.refuseBalance(context);
    }

    public void refuseFinanceOrder(FortuneBillModel bill) {
        if (!Objects.equals(bill.getBillType(), BillTypeEnum.ADVANCE.getValue()) && !Objects.equals(bill.getBillType(), BillTypeEnum.REIMBURSE.getValue())) {
            return;
        }
        BillStrategyContext context = this.buildContext(bill);
        BillProcessStrategy strategy = strategyFactory.getStrategy(bill.getBillType());
        strategy.refuseFinanceOrder(context);
    }

    @Transactional(rollbackFor = Exception.class)
    public void removeByBookId(Long bookId) {
        List<FortuneBillEntity> billList = fortuneBillRepo.getByBookId(bookId);
        if (CollectionUtils.isEmpty(billList)) {
            return;
        }
        List<Long> lockedBillIds = new ArrayList<>();
        for (FortuneBillEntity item : billList) {
            if (fortuneBillRepo.lockBill(item.getBillId()) != 1) {
                continue;
            }
            FortuneBillEntity latest = fortuneBillRepo.selectByIdForUpdate(item.getBillId());
            if (latest == null) {
                continue;
            }
            if (Boolean.TRUE.equals(latest.getConfirm())
                    && !Boolean.TRUE.equals(latest.getRecycleBin())
                    && Objects.nonNull(latest.getAccountId())
                    && Objects.nonNull(latest.getAmount())) {
                this.refundBalance(new FortuneBillModel(latest, fortuneBillRepo));
            }
            lockedBillIds.add(latest.getBillId());
        }
        if (CollectionUtils.isNotEmpty(lockedBillIds)) {
            this.cascadeRemoveBills(lockedBillIds);
            this.incrementBookBillRevision(bookId);
        }
        if (bookMigrationQuarantineRegistry != null) {
            bookMigrationQuarantineRegistry.updateBookCount(bookId, 0);
            bookMigrationQuarantineRegistry.updateMissingTradeTimeCount(bookId, 0);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void removeByBookIds(List<Long> bookIds) {
        if (CollectionUtils.isEmpty(bookIds)) {
            return;
        }
        List<FortuneBillEntity> billList = fortuneBillRepo.getByBookIds(bookIds);
        if (CollectionUtils.isEmpty(billList)) {
            return;
        }
        List<Long> billIds = billList.stream().map(FortuneBillEntity::getBillId).toList();
        this.cascadeRemoveBills(billIds);
        billList.stream()
                .map(FortuneBillEntity::getBookId)
                .filter(Objects::nonNull)
                .distinct()
                .forEach(this::incrementBookBillRevision);
        if (bookMigrationQuarantineRegistry != null) {
            for (Long id : bookIds) {
                bookMigrationQuarantineRegistry.updateBookCount(id, 0);
                bookMigrationQuarantineRegistry.updateMissingTradeTimeCount(id, 0);
            }
        }
    }

    private static final int CASCADE_DELETE_BATCH_SIZE = 500;

    private void cascadeRemoveBills(List<Long> billIds) {
        if (CollectionUtils.isEmpty(billIds)) {
            return;
        }
        for (int start = 0; start < billIds.size(); start += CASCADE_DELETE_BATCH_SIZE) {
            List<Long> chunk = billIds.subList(start, Math.min(start + CASCADE_DELETE_BATCH_SIZE, billIds.size()));
            fortuneBillRepo.removeBatchByIds(chunk);
            fortuneCategoryRelationRepo.removeByBillIds(chunk);
            fortuneTagRelationRepo.removeByBillIds(chunk);
            fortuneMemberRelationRepo.removeByBillIds(chunk);
            fortuneBillExtraRepo.removeByBillIds(chunk);
            fortuneFileRepo.remove(new LambdaQueryWrapper<FortuneFileEntity>().in(FortuneFileEntity::getBillId, chunk));
        }
    }

    public void confirm(Long bookId, Long billId) {
        FortuneBillModel preCheck = fortuneBillFactory.loadById(billId);
        preCheck.checkBookId(bookId);
        if (orderPipelineAdapter.isManagedOrderBill(preCheck)) {
            orderPipelineAdapter.mutateState(preCheck, FinanceOrderEntryMutation.Operation.CONFIRM);
            return;
        }
        Long preGroupId = preResolveGroupId(bookId);
        executeOrdinaryBillWriteTxVoid(() -> {
            this.applyMysqlLockWaitTimeoutIfNeeded();
            confirmNonOrderBill(bookId, billId, preGroupId, preCheck.getRefundOfBillId());
        });
    }

    private void confirmNonOrderBill(Long bookId, Long billId, Long preGroupId, Long preRefundOfBillId) {
        this.lockGroupIfPresent(preGroupId);
        this.lockBillPairInOrder(billId, preRefundOfBillId);
        FortuneBillModel fortuneBillModel = fortuneBillFactory.loadById(billId);
        fortuneBillModel.checkBookId(bookId);
        fortuneBillModel.checkNotInRecycleBin();
        if (orderPipelineAdapter.isOrderBill(fortuneBillModel)) {
            throw new ApiException(ErrorCode.Business.ORDER_ENTRY_IMMUTABLE);
        }
        if (depositBillPipelineAdapter != null) {
            depositBillPipelineAdapter.beforeBillStateChange(fortuneBillModel);
        }
        fortuneBillModel.checkBillTypeConfirmAndInclude();
        if (Boolean.TRUE.equals(fortuneBillModel.getConfirm())) {
            return;
        }
        if (!fortuneBillRepo.compareAndSetConfirm(bookId, billId, false, true)) {
            return;
        }
        fortuneBillModel.setConfirm(Boolean.TRUE);

        BillStrategyContext context = this.buildContext(fortuneBillModel);
        context.getBookModel().checkUsable();
        BillProcessStrategy strategy = strategyFactory.getStrategy(fortuneBillModel.getBillType());
        strategy.confirmBalance(context);
        if (Objects.equals(fortuneBillModel.getBillType(), BillTypeEnum.REFUND.getValue())
                && fortuneBillModel.getRefundOfBillId() != null) {
            FortuneBillEntity originLatest = fortuneBillRepo.selectByIdForUpdate(fortuneBillModel.getRefundOfBillId());
            if (originLatest != null) {
                this.reconcileAndValidateOriginRefundedAmount(originLatest, context.getBookModel());
            }
        }
        this.incrementBookBillRevision(bookId);
    }

    public void unConfirm(Long bookId, Long billId) {
        FortuneBillModel preCheck = fortuneBillFactory.loadById(billId);
        preCheck.checkBookId(bookId);
        if (orderPipelineAdapter.isManagedOrderBill(preCheck)) {
            orderPipelineAdapter.mutateState(preCheck, FinanceOrderEntryMutation.Operation.UNCONFIRM);
            return;
        }
        Long preGroupId = preResolveGroupId(bookId);
        executeOrdinaryBillWriteTxVoid(() -> {
            this.applyMysqlLockWaitTimeoutIfNeeded();
            unConfirmNonOrderBill(bookId, billId, preGroupId, preCheck.getRefundOfBillId());
        });
    }

    private void unConfirmNonOrderBill(Long bookId, Long billId, Long preGroupId, Long preRefundOfBillId) {
        this.lockGroupIfPresent(preGroupId);
        this.lockBillPairInOrder(billId, preRefundOfBillId);
        FortuneBillModel fortuneBillModel = fortuneBillFactory.loadById(billId);
        fortuneBillModel.checkBookId(bookId);
        fortuneBillModel.checkNotInRecycleBin();
        FortuneBookModel bookModel = fortuneBookFactory.loadById(bookId);
        bookModel.checkUsable();
        if (orderPipelineAdapter.isOrderBill(fortuneBillModel)) {
            throw new ApiException(ErrorCode.Business.ORDER_ENTRY_IMMUTABLE);
        }
        if (depositBillPipelineAdapter != null) {
            depositBillPipelineAdapter.beforeBillStateChange(fortuneBillModel);
        }
        fortuneBillModel.checkBillTypeConfirmAndInclude();
        if (!Boolean.TRUE.equals(fortuneBillModel.getConfirm())) {
            return;
        }
        if (!fortuneBillRepo.compareAndSetConfirm(bookId, billId, true, false)) {
            return;
        }
        this.refundBalance(fortuneBillModel);
        fortuneBillModel.setConfirm(Boolean.FALSE);
        if (Objects.equals(fortuneBillModel.getBillType(), BillTypeEnum.REFUND.getValue())
                && fortuneBillModel.getRefundOfBillId() != null) {
            FortuneBillEntity originLatest = fortuneBillRepo.selectByIdForUpdate(fortuneBillModel.getRefundOfBillId());
            if (originLatest != null) {
                this.reconcileAndValidateOriginRefundedAmount(originLatest, bookModel);
            }
        }
        this.incrementBookBillRevision(bookId);
    }

    public void include(Long bookId, Long billId) {
        FortuneBillModel preCheck = fortuneBillFactory.loadById(billId);
        preCheck.checkBookId(bookId);
        if (orderPipelineAdapter.isManagedOrderBill(preCheck)) {
            orderPipelineAdapter.legacyInclude(bookId, billId, true);
            return;
        }
        Long preGroupId = preResolveGroupId(bookId);
        executeOrdinaryBillWriteTxVoid(() -> {
            this.applyMysqlLockWaitTimeoutIfNeeded();
            updateIncludeNonOrderBill(bookId, billId, preGroupId, Boolean.TRUE);
        });
    }

    public void exclude(Long bookId, Long billId) {
        FortuneBillModel preCheck = fortuneBillFactory.loadById(billId);
        preCheck.checkBookId(bookId);
        if (orderPipelineAdapter.isManagedOrderBill(preCheck)) {
            orderPipelineAdapter.legacyInclude(bookId, billId, false);
            return;
        }
        Long preGroupId = preResolveGroupId(bookId);
        executeOrdinaryBillWriteTxVoid(() -> {
            this.applyMysqlLockWaitTimeoutIfNeeded();
            updateIncludeNonOrderBill(bookId, billId, preGroupId, Boolean.FALSE);
        });
    }

    private void updateIncludeNonOrderBill(Long bookId, Long billId, Long preGroupId, Boolean targetInclude) {
        this.lockGroupIfPresent(preGroupId);
        this.lockBillOrThrow(billId);
        FortuneBillModel fortuneBillModel = fortuneBillFactory.loadById(billId);
        fortuneBillModel.checkBookId(bookId);
        fortuneBillModel.checkNotInRecycleBin();
        fortuneBookFactory.loadById(bookId).checkUsable();
        if (orderPipelineAdapter.isOrderBill(fortuneBillModel)) {
            throw new ApiException(ErrorCode.Business.ORDER_ENTRY_IMMUTABLE);
        }
        if (depositBillPipelineAdapter != null) {
            depositBillPipelineAdapter.beforeBillStateChange(fortuneBillModel);
        }
        fortuneBillModel.checkBillTypeConfirmAndInclude();
        fortuneBillRepo.update(null, new LambdaUpdateWrapper<FortuneBillEntity>()
                .eq(FortuneBillEntity::getBillId, billId)
                .eq(FortuneBillEntity::getBookId, bookId)
                .set(FortuneBillEntity::getInclude, targetInclude));
        this.incrementBookBillRevision(bookId);
    }

    private void refreshQuarantineAfterCommitIfNeeded(Long bookId) {
        if (bookMigrationQuarantineRegistry == null || bookId == null
                || (bookMigrationQuarantineRegistry.getFxQuarantinedCount(bookId) <= 0
                && bookMigrationQuarantineRegistry.getMissingTradeTimeCount(bookId) <= 0)) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    bookMigrationQuarantineRegistry.refreshBook(bookId);
                }
            });
        } else {
            bookMigrationQuarantineRegistry.refreshBook(bookId);
        }
    }

    public BillStatisticsVo getBillStatistics(FortuneBillQuery query) {
        query.setInclude(Boolean.TRUE);
        query.setRecycleBin(Boolean.FALSE);
        BillStatisticsVo statistics = fortuneBillRepo.getBillStatistics(query);
        if (statistics == null) {
            statistics = new BillStatisticsVo();
        }
        statistics.setIncome(Objects.requireNonNullElse(statistics.getIncome(), BigDecimal.ZERO));
        statistics.setExpense(Objects.requireNonNullElse(statistics.getExpense(), BigDecimal.ZERO));
        statistics.setSurplus(Objects.requireNonNullElse(statistics.getSurplus(), BigDecimal.ZERO));
        int quarantinedCount = (bookMigrationQuarantineRegistry != null && query.getBookId() != null)
                ? bookMigrationQuarantineRegistry.getFxQuarantinedCount(query.getBookId())
                : 0;
        statistics.setFxQuarantinedCount(quarantinedCount);
        statistics.setConversionIncomplete(quarantinedCount > 0);
        return statistics;
    }

    public List<FortuneLineVo> getExpenseTrends(BillTrendsQuery billTrendsQuery) {
        if (Objects.isNull(billTrendsQuery.getTimePoint())) {
            billTrendsQuery.setTimePoint(LocalDateTime.now());
        }
        List<FortuneLineVo> originData = fortuneBillRepo.getExpenseTrends(billTrendsQuery);
        return this.completeTimeSeries(originData, billTrendsQuery.getTimeGranularity(), billTrendsQuery.getTimePoint());
    }

    public List<FortuneLineVo> getIncomeTrends(BillTrendsQuery billTrendsQuery) {
        if (Objects.isNull(billTrendsQuery.getTimePoint())) {
            billTrendsQuery.setTimePoint(LocalDateTime.now());
        }
        List<FortuneLineVo> originData = fortuneBillRepo.getIncomeTrends(billTrendsQuery);
        return this.completeTimeSeries(originData, billTrendsQuery.getTimeGranularity(), billTrendsQuery.getTimePoint());
    }

    private List<FortuneLineVo> completeTimeSeries(List<FortuneLineVo> originData, int timeGranularity, LocalDateTime baseTime) {
        if (CollectionUtils.isEmpty(originData)) {
            originData = new ArrayList<>();
        }
        if (Objects.isNull(baseTime)) {
            baseTime = LocalDateTime.now();
        }
        List<String> timeKeys = this.generateTimeKeys(timeGranularity, baseTime, originData);
        Map<String, FortuneLineVo> dataMap = originData.stream()
                .filter(vo -> StringUtils.isNotBlank(vo.getName()))
                .collect(Collectors.toMap(FortuneLineVo::getName, Function.identity(), (left, right) -> right));
        return timeKeys.stream().map(key -> dataMap.containsKey(key) ? dataMap.get(key) : new FortuneLineVo(key, BigDecimal.ZERO)).toList();
    }

    private List<String> generateTimeKeys(int granularity, LocalDateTime baseTime, List<FortuneLineVo> data) {
        LocalDate baseDate = baseTime.toLocalDate();

        switch (granularity) {
            case 1:
                return IntStream.rangeClosed(0, 6).mapToObj(offset -> baseDate.minusDays(6 - offset)).map(DAY_FORMATTER::format).toList();
            case 2:
                return IntStream.rangeClosed(0, 29).mapToObj(offset -> baseDate.minusDays(29 - offset)).map(DAY_FORMATTER::format).toList();
            case 3: {
                YearMonth currentMonth = YearMonth.from(baseTime);
                return IntStream.rangeClosed(0, 11).mapToObj(i -> currentMonth.minusMonths(11 - i)).map(month -> month.format(MONTH_FORMATTER)).toList();
            }
            case 4: {
                int currentYear = Year.now().getValue();
                int minYear = data.stream()
                        .filter(vo -> vo.getName() != null)
                        .mapToInt(vo -> {
                            try {
                                return Year.parse(vo.getName(), YEAR_FORMATTER).getValue();
                            } catch (Exception e) {
                                return currentYear;
                            }
                        }).min()
                        .orElse(currentYear);
                return IntStream.rangeClosed(minYear, currentYear).mapToObj(year -> Year.of(year).format(YEAR_FORMATTER)).toList();
            }
            default:
                throw new IllegalArgumentException("Invalid time granularity: " + granularity);
        }
    }

    public List<FortunePieVo> getCategoryExpense(CategoryIncludeQuery query) {
        return fortuneBillRepo.getCategoryInclude(CategoryTypeEnum.EXPENSE, query);
    }

    public List<FortunePieVo> getCategoryIncome(CategoryIncludeQuery query) {
        return fortuneBillRepo.getCategoryInclude(CategoryTypeEnum.INCOME, query);
    }

    public List<FortuneBarVo> getTagExpense(TagIncludeQuery query) {
        return fortuneBillRepo.getTagInclude(CategoryTypeEnum.EXPENSE, query);
    }

    public List<FortuneBarVo> getTagIncome(TagIncludeQuery query) {
        return fortuneBillRepo.getTagInclude(CategoryTypeEnum.INCOME, query);
    }

    public List<FortunePieVo> getPayeeExpense(PayeeIncludeQuery query) {
        return fortuneBillRepo.getPayeeInclude(CategoryTypeEnum.EXPENSE, query);
    }

    public List<FortunePieVo> getPayeeIncome(PayeeIncludeQuery query) {
        return fortuneBillRepo.getPayeeInclude(CategoryTypeEnum.INCOME, query);
    }

}
