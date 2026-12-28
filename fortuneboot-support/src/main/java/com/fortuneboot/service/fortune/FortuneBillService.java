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
import com.fortuneboot.domain.bo.fortune.FortuneBillBo;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryRelationAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneTagRelationAddCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderEntryMutation;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.*;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.vo.fortune.bill.BillCategoryAmountVo;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillImportExcelVo;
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

    /**
     * 【工程约束 / 防误报】使用非 final @Autowired(required = false) 字段注入，严禁改动 @RequiredArgsConstructor 构造参数签名以免破坏既有单元测试。
     */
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
                    // 【工程约束 / 防误报】使用默认隔离级别（MySQL REPEATABLE READ 一致性 MVCC 快照 / SQLite 一致性读事务）+ readOnly=true；
                    // 严禁硬设 ISOLATION_REPEATABLE_READ，否则 sqlite-jdbc 会因仅支持 SERIALIZABLE/READ_UNCOMMITTED 抛异常。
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

    /**
     * M0-S7 多层超时护栏第 3 层：MySQL 写事务进入时将当前会话 innodb_lock_wait_timeout 收敛至 15 秒；SQLite 零开销跳过（维持既有 busy_timeout=5000ms）。
     */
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

    /**
     * 查询账单并转换为与导入模板同构的Excel行，用于「可回导」导出。
     * 展示用导出仍走 FortuneBillDownloadVo，两种格式互不影响。
     */
    public List<FortuneBillImportExcelVo> listImportExcelRows(FortuneBillQuery query) {
        // 将可回导类型条件直接下推到 SQL 层过滤后再分页，避免前 10000 行夹杂单据/调整流水时截断后续合法普通流水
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

    /**
     * M0-S4 单一一致性快照四象限分页查询：
     * 在只读事务快照内核验 revisionBefore == revisionAfter（遇并发跃迁最多自动重试 2 次），
     * 确保 rows + total + bookRevision + nextCursor* 严格出自同一代账本快照，绝不出现快照撕裂或空页 total 归零。
     */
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
        if (CollectionUtils.isNotEmpty(list)) {
            this.fillAccount(list);
            this.fillBook(list);
            this.fillCategory(list);
            this.fillTag(list);
            this.fillMember(list);
            this.fillPayee(list);
            this.fillOrder(list);
            this.fillGoodsKeeper(list);
            // 批量填充是否存在附件，避免N+1
            this.fillHasFiles(list);
            // 批量填充附加费用（手续费/优惠）
            this.fillExtras(list);
        }

        Long revisionAfter = bookId != null ? fortuneBookRepo.getBillRevision(bookId) : null;
        boolean consistent = Objects.equals(revisionBefore, revisionAfter);

        PageDTO<FortuneBillBo> pageDto = new PageDTO<>(
                CollectionUtils.isEmpty(list) ? Collections.emptyList() : list,
                total);
        pageDto.setBookRevision(revisionAfter);
        pageDto.setPaginationMode(effectiveMode);

        // 四象限游标铁律：仅 KEYSET 且非空页填充对应二元游标；KEYSET 空页与 OFFSET 非空/空页三个游标字段必须全为 null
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

    private void validateGoodsKeeperBinding(FortuneBillModel billModel) {
        Long goodsKeeperId = billModel.getGoodsKeeperId();
        if (goodsKeeperId == null) {
            return;
        }
        Integer billType = billModel.getBillType();
        boolean ordinaryIncomeOrExpense = (Objects.equals(billType, BillTypeEnum.EXPENSE.getValue())
                || Objects.equals(billType, BillTypeEnum.INCOME.getValue()))
                && billModel.getOrderId() == null
                && billModel.getDepositId() == null;
        if (!ordinaryIncomeOrExpense) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                    "仅普通收入或支出账单允许关联归物");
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

    /**
     * 批量填充附加费用（手续费/优惠），避免N+1
     */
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

    /**
     * 【工程约束 / 防误报】：
     * 1. 外层故意不加 @Transactional，确保单据管线（orderPipelineAdapter）独立管理其请求幂等事务边界；
     * 2. 普通流水携带 requestId 时，必须在补齐默认 tradeTime 之前基于原始入参计算双部 SHA-256 摘要，
     *    并在专属 30 秒超时 TransactionTemplate 同一事务内完成「增改流水 + 账户调账 + bill_revision +1 + 写入幂等收据」。
     */
    public Long add(FortuneBillAddCommand addCommand) {
        // 单据管道在外部路由，避免外层 @Transactional 破坏 FinanceOrderRequestService 的并发幂等重放
        if (orderPipelineAdapter.isOrderEntry(addCommand)) {
            return orderPipelineAdapter.mutate(FinanceOrderEntryMutation.Operation.ADD, addCommand, null);
        }

        boolean idempotent = validateOrdinaryRequestIdIfPresent(addCommand.getRequestId());
        if (!idempotent || fortuneBillRequestMapper == null) {
            Long preGroupId = preResolveGroupId(addCommand.getBookId());
            return executeOrdinaryBillWriteTx(() -> {
                this.applyMysqlLockWaitTimeoutIfNeeded();
                this.lockGroupIfPresent(preGroupId);
                this.validatePublicBillType(addCommand.getBillType());
                return this.addInternal(addCommand);
            });
        }

        // M0-S7：严格在自动填充默认 tradeTime 前计算双部规范化 SHA-256 摘要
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
                Long newBillId = this.addInternal(addCommand);
                insertIdempotencyReceipt(bookId, userId, requestId,
                        FortuneBillRequestHasher.ACTION_ADD, payloadSha256, newBillId, txNow);
                return new IdempotentWriteAttempt(newBillId, null, false);
            });
            if (attempt.replayed()) {
                return replayAddOrThrowConflict(attempt.replayedReceipt(), payloadSha256);
            }
            writeIdempotencyResponseHeaders(false, LIFECYCLE_ACTIVE);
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

    public Long addAdjustBill(FortuneBillAddCommand addCommand) {
        if (!Objects.equals(addCommand.getBillType(), BillTypeEnum.ADJUST.getValue())) {
            throw new ApiException(ErrorCode.Business.BILL_TYPE_ILLEGAL, String.valueOf(addCommand.getBillType()));
        }
        Long preGroupId = preResolveGroupId(addCommand.getBookId());
        return executeOrdinaryBillWriteTx(() -> {
            this.applyMysqlLockWaitTimeoutIfNeeded();
            this.lockGroupIfPresent(preGroupId);
            return this.addInternal(addCommand);
        });
    }

    /**
     * 供外层已按全局锁序（group -> account）持有分组排他锁的余额调整事务直接调用，避免重复预读或逆序加锁
     */
    public Long addAdjustBillInLockedGroup(FortuneBillAddCommand addCommand) {
        if (!Objects.equals(addCommand.getBillType(), BillTypeEnum.ADJUST.getValue())) {
            throw new ApiException(ErrorCode.Business.BILL_TYPE_ILLEGAL, String.valueOf(addCommand.getBillType()));
        }
        return this.addInternal(addCommand);
    }

    /**
     * 供外层已按全局锁序（group -> deposit -> bill -> account）持有分组排他锁的存单写事务直接调用。
     */
    public Long addDepositDerivedBillInLockedGroup(FortuneBillAddCommand addCommand) {
        if (addCommand == null || addCommand.getDepositId() == null
                || StringUtils.isBlank(addCommand.getDepositBillRole())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "存单派生流水必须指定存单ID与派生角色");
        }
        return this.addInternal(addCommand);
    }

    /**
     * 供已持有分组排他锁的存单作废/撤销确认/干净重建路径直接删除派生流水并回退账户余额。
     */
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

    private Long addInternal(FortuneBillAddCommand addCommand) {
        extraCategoryValidator.validate(addCommand);
        extraCategoryValidator.validateCommandSemantics(addCommand);
        // 主模型操作
        FortuneBillModel fortuneBillModel = fortuneBillFactory.create();
        fortuneBillModel.loadAddCommand(addCommand);
        // 【工程约束 / 防误报】M0-S4 新增路径空 tradeTime 秒级兜底：
        // 仅在实体模型上补齐服务端有效时区当前整秒，严禁反向回写 addCommand.setTradeTime(...)，确保幂等重放原始命令不被污染。
        if (Objects.isNull(fortuneBillModel.getTradeTime())) {
            fortuneBillModel.setTradeTime(resolveCurrentServerSecond());
        }
        this.validateGoodsKeeperBinding(fortuneBillModel);

        // 收款人校验提前
        if (Objects.nonNull(addCommand.getPayeeId())) {
            FortunePayeeModel payee = fortunePayeeFactory.loadById(addCommand.getPayeeId());
            fortuneBillModel.checkPayeeExist(payee);
            if (!Objects.equals(payee.getBookId(), fortuneBillModel.getBookId())) {
                throw new ApiException(ErrorCode.Business.BILL_PAYEE_NOT_EXIST);
            }
            fortuneBillModel.checkPayeeEnable(payee);
        }

        // 构建策略执行上下文并校验账本/分组可用状态
        BillStrategyContext context = this.buildContext(fortuneBillModel);
        context.getBookModel().checkUsable();

        // 上下文设置command
        context.setCommand(addCommand);

        // 获取对应策略并执行
        BillProcessStrategy strategy = strategyFactory.getStrategy(fortuneBillModel.getBillType());

        // 汇率转换
        strategy.convertRate(context);

        // 校验附加费用净额不翻转（防止超额优惠将支出/转账变为反向印钞）
        extraCategoryValidator.validateNetAmount(
                addCommand, fortuneBillModel.getAmount(), fortuneBillModel.getConvertedAmount());

        // 资金操作
        strategy.confirmBalance(context);

        // 操作单据
        strategy.operateFinanceOrder(context);

        // 持久化主记录
        fortuneBillModel.insert();

        // 批量标签处理
        this.processTagRelations(addCommand.getTagIdList(), fortuneBillModel);

        // 批量分类处理（含分类收支类型与账单类型一致性校验）
        this.processCategoryRelations(addCommand.getCategoryAmountPair(), fortuneBillModel);

        // 批量处理家庭成员
        this.processMemberRelations(addCommand.getMemberIdList(), fortuneBillModel);

        fortuneFileService.batchAdd(fortuneBillModel.getBillId(), addCommand.getFileList());

        // 校验并保存附加费用（手续费/优惠）
        this.validateExtraCategories(addCommand.getExtras(), fortuneBillModel);
        fortuneBillExtraService.batchAdd(fortuneBillModel.getBillId(), addCommand.getExtras());

        // M0-S4：同事务原子自增账本流水修订水位号
        this.incrementBookBillRevision(fortuneBillModel.getBookId());

        log.info("[账单流水] 新增流水成功, bookId={}, billId={}, billType={}, amount={}, convertedAmount={}, bookConvertedAmount={}, accountId={}, toAccountId={}, confirm={}, include={}",
                fortuneBillModel.getBookId(), fortuneBillModel.getBillId(), fortuneBillModel.getBillType(),
                fortuneBillModel.getAmount(), fortuneBillModel.getConvertedAmount(),
                fortuneBillModel.getBookConvertedAmount(), fortuneBillModel.getAccountId(),
                fortuneBillModel.getToAccountId(), fortuneBillModel.getConfirm(), fortuneBillModel.getInclude());
        return fortuneBillModel.getBillId();
    }


    /**
     * 批量处理标签关联
     */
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
        // 校验标签启用
        fortuneBillModel.checkTagListEnable(fortuneTagModels);
        // 构建新增command（使用去重后的 distinctTagIds 防止重复关联落库）
        List<FortuneTagRelationAddCommand> commands = distinctTagIds.stream()
                .map(tagId -> new FortuneTagRelationAddCommand(fortuneBillModel.getBillId(), tagId))
                .collect(Collectors.toList());
        fortuneTagRelationService.batchAdd(commands);
    }

    /**
     * 批量处理分类关联（同时校验分类所属收支类型与普通账单类型匹配，防止支出流水绑定收入分类污染收支分类统计饼图）
     */
    private void processCategoryRelations(List<CategoryAmountDTO> categories, FortuneBillModel fortuneBillModel) {
        if (CollectionUtils.isEmpty(categories)) {
            return;
        }
        List<Long> categoryIds = categories.stream()
                .map(CategoryAmountDTO::getCategoryId)
                .toList();
        List<Long> distinctCategoryIds = categoryIds.stream().distinct().toList();
        // 加载分类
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
        // 校验分类启用
        fortuneBillModel.checkCategoryListEnable(fortuneCategoryModels);
        // 构建分类-账单关系
        List<FortuneCategoryRelationAddCommand> commands = categories.stream()
                .map(category -> new FortuneCategoryRelationAddCommand(fortuneBillModel.getBillId(), category.getCategoryId(), category.getAmount()))
                .collect(Collectors.toList());
        fortuneCategoryRelationService.batchAdd(commands);
    }

    private Integer resolveExpectedOrdinaryCategoryType(Integer billType) {
        if (Objects.equals(billType, BillTypeEnum.EXPENSE.getValue())) {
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


    /**
     * 修改账单 - 真正的更新操作，而不是删除+新增
     */
    private void lockBillOrThrow(Long billId) {
        if (billId == null || fortuneBillRepo.lockBill(billId) != 1) {
            throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, billId, "账单");
        }
    }

    /**
     * 【工程约束 / 防误报】：
     * 1. 外层故意不加 @Transactional，绝不包裹单据管线（orderPipelineAdapter）；
     * 2. 当携带合法 requestId 时，必须在 fortuneBillFactory.loadById 之前先查 fortune_bill_request 未过期幂等收据，
     *    否则原账单后续被软删除（deleted=1）或置入回收站时，超时重放会被 loadById 误判抛 10001 而无法回放三态响应头（DELETED/RECYCLED）。
     */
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
                this.modifyNonOrderBill(modifyCommand, preGroupId);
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
                this.modifyNonOrderBill(modifyCommand, preGroupId);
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

    private void modifyNonOrderBill(FortuneBillModifyCommand modifyCommand, Long preGroupId) {
        // 1. 事务内严格遵循全局锁序（group -> bill -> account）先加排他锁再读取，消除 MySQL RR 旧快照及删账户/改币种竞态
        this.lockGroupIfPresent(preGroupId);
        this.lockBillOrThrow(modifyCommand.getBillId());
        FortuneBillModel originalBill = fortuneBillFactory.loadById(modifyCommand.getBillId());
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

        // 构建策略执行上下文并校验账本/分组可用状态
        BillStrategyContext context = this.buildContext(originalBill);
        context.getBookModel().checkUsable();

        // 获取对应策略并执行
        BillProcessStrategy strategy = strategyFactory.getStrategy(originalBill.getBillType());

        // 2. 如果原账单已确认，需要先回滚账户余额
        if (Boolean.TRUE.equals(originalBill.getConfirm()) && Objects.nonNull(originalBill.getAccountId()) && Objects.nonNull(originalBill.getAmount())) {
            strategy.refuseBalance(context);
        }

        strategy.refuseFinanceOrder(context);

        // 记录变更前的金额/类型/账户及原折算金额，避免修改非资金字段时按实时汇率漂移历史折算额与目标账户余额
        Integer previousBillType = originalBill.getBillType();
        BigDecimal previousAmount = originalBill.getAmount();
        Long previousAccountId = originalBill.getAccountId();
        Long previousToAccountId = originalBill.getToAccountId();
        BigDecimal previousConvertedAmount = originalBill.getConvertedAmount();

        // 3. 更新账单主体信息（M0-S4：modifyCommand.getTradeTime() == null 时保留原账单历史 tradeTime）
        originalBill.loadModifyCommand(modifyCommand);
        strategy = strategyFactory.getStrategy(originalBill.getBillType());
        this.validateGoodsKeeperBinding(originalBill);

        // 4. 交易对象校验
        if (Objects.nonNull(modifyCommand.getPayeeId())) {
            FortunePayeeModel payee = fortunePayeeFactory.loadById(modifyCommand.getPayeeId());
            originalBill.checkPayeeExist(payee);
            if (!Objects.equals(payee.getBookId(), originalBill.getBookId())) {
                throw new ApiException(ErrorCode.Business.BILL_PAYEE_NOT_EXIST);
            }
            originalBill.checkPayeeEnable(payee);
        }
        // 重新构建上下文(上面回滚账户余额后，需要使用新的入参重新操作资金/单据)
        context = this.buildContext(originalBill);

        // 上下文设置command
        context.setCommand(modifyCommand);

        // 注意：loadModifyCommand 排除了 amount，需从 modifyCommand 计算本次目标金额，避免仅修改金额时被误判为未变更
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

        // 仅当金额、类型或关联账户发生变更（或原折算金额缺失）时重算汇率，防止跨币种账单/转账编辑备注等字段导致余额错账
        boolean moneyFactorChanged = !Objects.equals(previousBillType, originalBill.getBillType())
                || (previousAmount == null ? incomingAmount != null
                    : (incomingAmount == null || previousAmount.compareTo(incomingAmount) != 0))
                || !Objects.equals(previousAccountId, originalBill.getAccountId())
                || !Objects.equals(previousToAccountId, originalBill.getToAccountId())
                || Objects.isNull(previousConvertedAmount)
                || Objects.isNull(originalBill.getBookConvertedAmount());
        if (moneyFactorChanged) {
            strategy.convertRate(context);
        } else {
            originalBill.setConvertedAmount(previousConvertedAmount);
        }

        // 校验修改后附加费用净额不翻转（抛异常时由外层 transactionTemplate 完整回滚 refuseBalance）
        extraCategoryValidator.validateNetAmount(
                modifyCommand, originalBill.getAmount(), originalBill.getConvertedAmount());

        // 资金操作
        strategy.confirmBalance(context);

        // 操作单据
        strategy.operateFinanceOrder(context);

        // 7. 更新账单主记录（并显式写回可能被清空为 null 的外键与置空备注字段，避免 MyBatis-Plus 忽略 null 导致旧值残留）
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

        // 8. 更新分类关联（先删除旧的，再添加新的）
        fortuneCategoryRelationRepo.phyRemoveByBillId(modifyCommand.getBillId());
        this.processCategoryRelations(modifyCommand.getCategoryAmountPair(), originalBill);

        // 9. 更新标签关联（先删除旧的(物理删除)，再添加新的）
        fortuneTagRelationRepo.phyRemoveByBillId(modifyCommand.getBillId());
        if (CollectionUtils.isNotEmpty(modifyCommand.getTagIdList())) {
            this.processTagRelations(modifyCommand.getTagIdList(), originalBill);
        }

        // 10. 更新成员关联（先删后加）
        fortuneMemberRelationRepo.phyRemoveByBillId(modifyCommand.getBillId());
        if (CollectionUtils.isNotEmpty(modifyCommand.getMemberIdList())) {
            this.processMemberRelations(modifyCommand.getMemberIdList(), originalBill);
        }

        // 11. 更新文件附件（先删除旧的，再添加新的）
        fortuneFileService.phyRemoveByBillId(modifyCommand.getBillId());
        fortuneFileService.batchAdd(modifyCommand.getBillId(), modifyCommand.getFileList());

        // 12. 校验并更新账单附加费用（先物理删除旧的，再添加新的）
        this.validateExtraCategories(modifyCommand.getExtras(), originalBill);
        fortuneBillExtraService.phyRemoveByBillId(modifyCommand.getBillId());
        fortuneBillExtraService.batchAdd(modifyCommand.getBillId(), modifyCommand.getExtras());

        // M0-S4：同事务原子自增账本流水修订水位号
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
            removeNonOrderBill(bookId, billId, preGroupId);
        });
        refreshQuarantineAfterCommitIfNeeded(bookId);
    }

    private void removeNonOrderBill(Long bookId, Long billId, Long preGroupId) {
        this.lockGroupIfPresent(preGroupId);
        this.lockBillOrThrow(billId);
        FortuneBillModel fortuneBillModel = fortuneBillFactory.loadById(billId);
        fortuneBillModel.checkBookId(bookId);
        fortuneBookFactory.loadById(bookId).checkUsable();
        if (orderPipelineAdapter.isOrderBill(fortuneBillModel)) {
            throw new ApiException(ErrorCode.Business.ORDER_ENTRY_IMMUTABLE);
        }
        if (depositBillPipelineAdapter != null && depositBillPipelineAdapter.isDepositBill(fortuneBillModel)) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_BILL_NOT_DELETABLE);
        }
        // 账户金额回滚
        this.refundBalance(fortuneBillModel);
        // 回滚单据
        this.refuseFinanceOrder(fortuneBillModel);
        // 删除标签
        fortuneTagRelationRepo.removeByBillId(billId);
        // 删除分类
        fortuneCategoryRelationRepo.removeByBillId(billId);
        // 删除成员关联
        fortuneMemberRelationRepo.removeByBillId(billId);
        // 物理删除附加费用（手续费/优惠）
        fortuneBillExtraService.phyRemoveByBillId(billId);
        // 删除账单（校验影响行数，防止并发重复退款）
        if (!fortuneBillModel.deleteById()) {
            throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, billId, "账单");
        }
        // 删除账单附件
        fortuneFileRepo.removeByBillId(billId);
        // M0-S4：同事务原子自增账本流水修订水位号
        this.incrementBookBillRevision(bookId);
        log.info("[账单流水] 删除流水并回滚余额成功, bookId={}, billId={}, billType={}, amount={}, wasConfirmed={}",
                bookId, billId, fortuneBillModel.getBillType(), fortuneBillModel.getAmount(),
                fortuneBillModel.getConfirm());
    }

    private BillStrategyContext buildContext(FortuneBillModel bill) {
        BillStrategyContext context = new BillStrategyContext();

        context.setBillModel(bill);

        // 获取账本信息以确定默认币种
        FortuneBookModel bookModel = fortuneBookFactory.loadById(bill.getBookId());
        context.setBookModel(bookModel);

        // 根据账单类型设置相关账户并校验分组归属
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

        // 回填原始附加费用（手续费/优惠）到 command，便于回滚时使用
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
        // 验证退款基本条件（回收站记录已脱离在用口径，与 removeByBookId 保持对称不重复回退余额）
        if (!(Boolean.TRUE.equals(bill.getConfirm()) && !Boolean.TRUE.equals(bill.getRecycleBin()) && Objects.nonNull(bill.getAccountId()) && Objects.nonNull(bill.getAmount()))) {
            log.warn("Invalid refund request for bill: {}", bill.getBillId());
            return;
        }
        // 构建策略执行上下文
        BillStrategyContext context = this.buildContext(bill);
        // 获取对应策略并执行
        BillProcessStrategy strategy = strategyFactory.getStrategy(bill.getBillType());
        // 回滚金额
        strategy.refuseBalance(context);
    }

    public void refuseFinanceOrder(FortuneBillModel bill) {
        if (!Objects.equals(bill.getBillType(), BillTypeEnum.ADVANCE.getValue()) && !Objects.equals(bill.getBillType(), BillTypeEnum.REIMBURSE.getValue())) {
            return;
        }
        // 构建策略执行上下文
        BillStrategyContext context = this.buildContext(bill);
        // 获取对应策略并执行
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
            // 逐条加行锁再重读最新状态，防止与并发单笔 remove/modify 重复退款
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
        // 分批（每批 500）执行逻辑删除，避免超大账本触发 SQLite 32766 绑定参数上限及单次巨型 IN 语句内存尖峰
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
            confirmNonOrderBill(bookId, billId, preGroupId);
        });
    }

    private void confirmNonOrderBill(Long bookId, Long billId, Long preGroupId) {
        this.lockGroupIfPresent(preGroupId);
        this.lockBillOrThrow(billId);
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

        // 获取对应策略并执行（校验账本与分组处于启用且非回收站状态）
        BillStrategyContext context = this.buildContext(fortuneBillModel);
        context.getBookModel().checkUsable();
        BillProcessStrategy strategy = strategyFactory.getStrategy(fortuneBillModel.getBillType());
        strategy.confirmBalance(context);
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
            unConfirmNonOrderBill(bookId, billId, preGroupId);
        });
    }

    private void unConfirmNonOrderBill(Long bookId, Long billId, Long preGroupId) {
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
        if (!Boolean.TRUE.equals(fortuneBillModel.getConfirm())) {
            return;
        }
        if (!fortuneBillRepo.compareAndSetConfirm(bookId, billId, true, false)) {
            return;
        }
        this.refundBalance(fortuneBillModel);
        fortuneBillModel.setConfirm(Boolean.FALSE);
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

    /**
     * 【工程约束 / 防误报】仅当当前账本存在未解决隔离流水（MISSING_FX_RATE 或 MISSING_TRADE_TIME）时，
     * 在写事务提交后（避免 SQLite 同线程双连接写锁冲突）触发单账本隔离计数收敛；常规无隔离账本零额外 SQL 开销。
     */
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
        // 参数校验
        if (CollectionUtils.isEmpty(originData)) {
            originData = new ArrayList<>();
        }
        if (Objects.isNull(baseTime)) {
            baseTime = LocalDateTime.now();
        }

        // 根据粒度类型生成对应时间序列
        List<String> timeKeys = this.generateTimeKeys(timeGranularity, baseTime, originData);

        // 构建数据映射表
        Map<String, FortuneLineVo> dataMap = originData.stream()
                .filter(vo -> StringUtils.isNotBlank(vo.getName()))
                .collect(Collectors.toMap(FortuneLineVo::getName, Function.identity(), (left, right) -> right));

        // 补全缺失数据
        return timeKeys.stream().map(key -> dataMap.containsKey(key) ? dataMap.get(key) : new FortuneLineVo(key, BigDecimal.ZERO)).toList();
    }

    private List<String> generateTimeKeys(int granularity, LocalDateTime baseTime, List<FortuneLineVo> data) {
        LocalDate baseDate = baseTime.toLocalDate();

        switch (granularity) {
            // 过去7天（包含当天）
            case 1:
                return IntStream.rangeClosed(0, 6).mapToObj(offset -> baseDate.minusDays(6 - offset)).map(DAY_FORMATTER::format).toList();
            // 过去30天
            case 2:
                return IntStream.rangeClosed(0, 29).mapToObj(offset -> baseDate.minusDays(29 - offset)).map(DAY_FORMATTER::format).toList();
            // 过去12个月（自然月）
            case 3: {
                YearMonth currentMonth = YearMonth.from(baseTime);
                return IntStream.rangeClosed(0, 11).mapToObj(i -> currentMonth.minusMonths(11 - i)).map(month -> month.format(MONTH_FORMATTER)).toList();
            }
            // 跨年补全
            case 4: {
                int currentYear = Year.now().getValue();
                int minYear = data.stream()
                        .filter(vo -> vo.getName() != null)
                        .mapToInt(vo -> {
                            try {
                                return Year.parse(vo.getName(), YEAR_FORMATTER).getValue();
                            } catch (Exception e) {
                                // 无效数据按当前年处理
                                return currentYear;
                            }
                        }).min()
                        // 无数据时使用当前年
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
