package com.fortuneboot.service.fortune;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.constant.DepositConstants;
import com.fortuneboot.common.enums.fortune.DepositInstallmentStatusEnum;
import com.fortuneboot.common.enums.fortune.DepositStatusEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderReconciliationStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.domain.bo.fortune.FortuneBillBo;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillModifyCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderEntryMutation;
import com.fortuneboot.domain.command.fortune.FortuneCategoryRelationAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneTagRelationAddCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.*;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.vo.fortune.bill.BillCategoryAmountVo;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillVo;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillImportExcelVo;
import com.fortuneboot.domain.vo.fortune.include.*;
import com.fortuneboot.factory.fortune.factory.*;
import com.fortuneboot.factory.fortune.model.*;
import com.fortuneboot.repository.fortune.*;
import com.fortuneboot.service.fortune.exporter.FortuneBillImportExcelExporter;
import com.fortuneboot.service.fortune.order.FinanceOrderScopeLock;
import com.fortuneboot.service.fortune.order.FortuneBillOrderPipelineAdapter;
import org.springframework.beans.factory.annotation.Autowired;
import com.fortuneboot.strategy.bill.BillProcessStrategy;
import com.fortuneboot.strategy.bill.BillStrategyContext;
import com.fortuneboot.strategy.bill.BillStrategyFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Year;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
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

    // C 段：存单派生单编辑回填（依赖 repo，避免与存单服务循环依赖）
    private final com.fortuneboot.repository.fortune.deposit.FortuneDepositInstallmentRepo depositInstallmentRepo;
    private final com.fortuneboot.repository.fortune.deposit.FortuneDepositExtraRepo depositExtraRepo;
    private final com.fortuneboot.repository.fortune.deposit.FortuneDepositRepo depositRepo;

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

    private Long preResolveGroupId(Long bookId) {
        return bookId == null ? null : fortuneBookFactory.loadById(bookId).getGroupId();
    }

    private void lockGroupIfPresent(Long groupId) {
        if (financeOrderScopeLock != null && groupId != null) {
            financeOrderScopeLock.lockGroup(groupId);
        }
    }

    private final DateTimeFormatter DAY_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private final DateTimeFormatter MONTH_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM");
    private final DateTimeFormatter YEAR_FORMATTER = DateTimeFormatter.ofPattern("yyyy");


    /**
     * 查询账单并转换为与导入模板同构的Excel行，用于「可回导」导出。
     * 展示用导出仍走 FortuneBillDownloadVo，两种格式互不影响。
     */
    public List<FortuneBillImportExcelVo> listImportExcelRows(FortuneBillQuery query) {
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
            return billBo.getOrderId() == null;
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
        IPage<FortuneBillEntity> page = fortuneBillRepo.getPage(query.toPage(), query.toQueryWrapper());
        List<FortuneBillBo> list = page.getRecords().stream().map(FortuneBillBo::new).toList();
        if (CollectionUtils.isEmpty(list)) {
            return new PageDTO<>(Collections.emptyList());
        }
        this.fillAccount(list);
        this.fillBook(list);
        this.fillCategory(list);
        this.fillTag(list);
        this.fillMember(list);
        this.fillPayee(list);
        this.fillOrder(list);
        // 批量填充是否存在附件，避免N+1
        this.fillHasFiles(list);
        // 批量填充附加费用（手续费/优惠）
        this.fillExtras(list);
        return new PageDTO<>(list, page.getTotal());
    }

    /**
     * P1-1：按一批 billId 批量装配完整 FortuneBillVo（复用 getPage 的 fill* 链路，零 N+1）。
     * 供存单详情把派生流水完整回传给前端账单编辑弹窗使用。
     */
    public Map<Long, FortuneBillVo> assembleVoMap(java.util.Collection<Long> billIds) {
        if (CollectionUtils.isEmpty(billIds)) return java.util.Map.of();
        List<FortuneBillEntity> entities = fortuneBillRepo.listByIds(billIds);
        if (CollectionUtils.isEmpty(entities)) return java.util.Map.of();
        List<FortuneBillBo> bos = entities.stream().map(FortuneBillBo::new).toList();
        this.fillAccount(bos);
        this.fillBook(bos);
        this.fillCategory(bos);
        this.fillTag(bos);
        this.fillMember(bos);
        this.fillPayee(bos);
        this.fillOrder(bos);
        this.fillHasFiles(bos);
        this.fillExtras(bos);
        return bos.stream().collect(java.util.stream.Collectors.toMap(
                FortuneBillBo::getBillId, FortuneBillVo::new, (a, b) -> a));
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
                billBo.getMemberList().add(memberMap.get(relation.getMemberId()));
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
                billBo.getTagList().add(categoryMap.get(relation.getTagId()));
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
        List<Long> accountIdList = new ArrayList<>(list.stream().map(FortuneBillBo::getAccountId).toList());
        List<Long> toAccountIdList = list.stream().map(FortuneBillBo::getToAccountId).toList();
        accountIdList.addAll(toAccountIdList);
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

    public Long add(FortuneBillAddCommand addCommand) {
        // 单据管道在外部路由，避免外层 @Transactional 破坏 FinanceOrderRequestService 的并发幂等重放
        if (orderPipelineAdapter.isOrderEntry(addCommand)) {
            return orderPipelineAdapter.mutate(FinanceOrderEntryMutation.Operation.ADD, addCommand, null);
        }
        // 事务外预读 groupId，写事务首行获取分组锁，与删账本/删账户/改币种严格互斥（锁序：group -> bill -> account）
        Long preGroupId = preResolveGroupId(addCommand.getBookId());
        return transactionTemplate.execute(status -> {
            this.lockGroupIfPresent(preGroupId);
            this.validatePublicBillType(addCommand.getBillType());
            return this.addInternal(addCommand);
        });
    }

    public Long addAdjustBill(FortuneBillAddCommand addCommand) {
        if (!Objects.equals(addCommand.getBillType(), BillTypeEnum.ADJUST.getValue())) {
            throw new ApiException(ErrorCode.Business.BILL_TYPE_ILLEGAL, String.valueOf(addCommand.getBillType()));
        }
        Long preGroupId = preResolveGroupId(addCommand.getBookId());
        return transactionTemplate.execute(status -> {
            this.lockGroupIfPresent(preGroupId);
            return this.addInternal(addCommand);
        });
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
        // 构建新增command
        List<FortuneTagRelationAddCommand> commands = tagIds.stream()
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
        List<com.fortuneboot.domain.command.fortune.FortuneMemberRelationAddCommand> commands = memberIds.stream()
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

    public void modify(FortuneBillModifyCommand modifyCommand) {
        FortuneBillModel preCheckBill = fortuneBillFactory.loadById(modifyCommand.getBillId());
        if (orderPipelineAdapter.isOrderEntry(preCheckBill, modifyCommand)) {
            orderPipelineAdapter.mutate(FinanceOrderEntryMutation.Operation.MODIFY, modifyCommand,
                    modifyCommand.getBillId());
            return;
        }
        Long preGroupId = preResolveGroupId(preCheckBill.getBookId());
        transactionTemplate.executeWithoutResult(status -> modifyNonOrderBill(modifyCommand, preGroupId));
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
        this.validatePublicBillType(originalBill.getBillType());

        // C-1：存单派生单只允许改金额/时间/备注/附件，其余字段锁定（33011）
        Long derivedDepositId = originalBill.getDepositId();
        if (derivedDepositId != null) {
            validateDepositBillLocked(originalBill, modifyCommand);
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

        // 3. 更新账单主体信息
        originalBill.loadModifyCommand(modifyCommand);
        strategy = strategyFactory.getStrategy(originalBill.getBillType());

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

        // C-2/C-3：存单派生单金额/时间回填到原存单期次/额外利息
        if (derivedDepositId != null) {
            backfillDepositBill(modifyCommand.getBillId(), incomingAmount, previousAmount,
                    modifyCommand.getTradeTime());
        }
        if (Objects.isNull(originalBill.getAccountId())
                || Objects.isNull(originalBill.getToAccountId())
                || Objects.isNull(originalBill.getPayeeId())
                || Objects.isNull(originalBill.getRemark())) {
            LambdaUpdateWrapper<FortuneBillEntity> clearWrapper = new LambdaUpdateWrapper<FortuneBillEntity>()
                    .eq(FortuneBillEntity::getBillId, originalBill.getBillId())
                    .set(Objects.isNull(originalBill.getAccountId()), FortuneBillEntity::getAccountId, null)
                    .set(Objects.isNull(originalBill.getToAccountId()), FortuneBillEntity::getToAccountId, null)
                    .set(Objects.isNull(originalBill.getPayeeId()), FortuneBillEntity::getPayeeId, null)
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

        log.info("[账单流水] 修改流水成功, bookId={}, billId={}, billType={}, amount={}, convertedAmount={}, bookConvertedAmount={}, accountId={}, toAccountId={}, confirm={}, include={}, moneyFactorChanged={}",
                originalBill.getBookId(), originalBill.getBillId(), originalBill.getBillType(),
                originalBill.getAmount(), originalBill.getConvertedAmount(),
                originalBill.getBookConvertedAmount(), originalBill.getAccountId(),
                originalBill.getToAccountId(), originalBill.getConfirm(), originalBill.getInclude(),
                moneyFactorChanged);
    }

    // ---------------------------------------------------------------------
    // C 段：存单派生单编辑约束与回填
    // ---------------------------------------------------------------------
    /** C-1：派生单只允许改金额/时间/备注/附件，其余字段变更一律 33011。 */
    private void validateDepositBillLocked(FortuneBillModel original, FortuneBillModifyCommand cmd) {
        boolean locked =
                !Objects.equals(original.getBillType(), cmd.getBillType())
                        || !Objects.equals(original.getAccountId(), cmd.getAccountId())
                        || !Objects.equals(original.getToAccountId(), cmd.getToAccountId())
                        // P2-1：标题也锁定（C-1 只允许改金额/时间/备注/附件）。
                        // 否则改标题可绕过 33016 的角色判定，或把利息单伪装成建单转账单。
                        || !Objects.equals(original.getTitle(), cmd.getTitle());
        if (!locked && CollectionUtils.isNotEmpty(cmd.getCategoryAmountPair())) {
            java.util.Set<Long> oldIds = fortuneCategoryRelationRepo.getByBillId(original.getBillId())
                    .stream().map(com.fortuneboot.domain.entity.fortune.FortuneCategoryRelationEntity::getCategoryId)
                    .collect(java.util.stream.Collectors.toSet());
            java.util.Set<Long> newIds = cmd.getCategoryAmountPair().stream()
                    .map(com.fortuneboot.domain.dto.fortune.CategoryAmountDTO::getCategoryId)
                    .filter(Objects::nonNull)
                    .collect(java.util.stream.Collectors.toSet());
            locked = !oldIds.equals(newIds);
        }
        if (locked) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_BILL_LOCKED);
        }
    }

    /**
     * QG-1/C-3：派生流水改时间回填到原存单；金额不回填（实际金额从账单读，计划值保持不变）。
     * 本金类（末期本金/建单转账/提前支取/冲回）金额仍锁定；时间一律回填。
     */
    private void backfillDepositBill(Long billId, BigDecimal newAmount, BigDecimal originalAmount,
                                     java.time.LocalDateTime newTradeTime) {
        // 期次利息单：只回填确认时间；计划利息 interest_amount 保持建单值不动（QG-1）
        var interestRow = depositInstallmentRepo.listByBillId(billId);
        if (!interestRow.isEmpty()) {
            if (interestRow.size() > 1) {
                throw new IllegalStateException("派生利息单关联了多个期次，billId=" + billId);
            }
            var row = interestRow.get(0);
            if (newTradeTime != null) {
                row.setConfirmDate(newTradeTime);
                depositInstallmentRepo.updateById(row);
            }
            return;
        }
        // 额外利息单：只回填到账时间；金额以账单为准（QG-1）
        var extra = depositExtraRepo.getByBillId(billId);
        if (extra != null) {
            if (newTradeTime != null) {
                extra.setReceivedDate(newTradeTime);
                depositExtraRepo.updateById(extra);
            }
            return;
        }
        // 本金类：金额锁定（C-2），改金额则 33011；时间仍回填到 confirm_date
        boolean amountChanged = newAmount != null && (originalAmount == null
                || newAmount.compareTo(originalAmount) != 0);
        var principalRows = depositInstallmentRepo.listPrincipalByBillId(billId);
        if (!principalRows.isEmpty()) {
            if (principalRows.size() > 1) {
                throw new IllegalStateException("本金流水关联了多个期次，billId=" + billId);
            }
            if (amountChanged) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_BILL_LOCKED);
            }
            if (newTradeTime != null) {
                var row = principalRows.get(0);
                row.setConfirmDate(newTradeTime);
                depositInstallmentRepo.updateById(row);
            }
            return;
        }
        // 建单转账 / 提前支取 / 收益冲回：按标题前缀识别（前缀走常量，禁裸写）
        String title = "";
        var billOpt = fortuneBillRepo.getById(billId);
        if (billOpt != null) title = String.valueOf(billOpt.getTitle());
        boolean principalByTitle =
                title.startsWith(com.fortuneboot.common.constant.DepositConstants.BILL_TITLE_CREATE_PREFIX)
                        || title.startsWith(com.fortuneboot.common.constant.DepositConstants.BILL_TITLE_EARLY_WITHDRAW_PREFIX)
                        || title.startsWith(com.fortuneboot.common.constant.DepositConstants.BILL_TITLE_REVERSE_PREFIX);
        if (principalByTitle && amountChanged) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_BILL_LOCKED);
        }
    }

    /**
     * 账单页删除入口校验：存单派生单里，只有"期次利息单/末期本金单/额外利息单"可删，
     * 建单转账/提前支取/收益冲回不允许删除（33016）；已提前支取的存单整单不可再删派生单（33002）。
     * <p>
     * 角色判定按**关联字段**（interest_bill_id / principal_bill_id / extra.bill_id），不按 title——
     * 否则改标题即可绕过 33016 或把利息单伪装成建单转账单（P2-1）。
     * 仅由账单页 Rest 调用；存单作废/支取内部撤销不经过此处，避免误伤。
     */
    public void assertDepositBillDeletable(Long billId) {
        FortuneBillEntity bill = fortuneBillRepo.getById(billId);
        if (bill == null || bill.getDepositId() == null) {
            return; // 非存单派生单，走普通删除
        }
        boolean deletable = !depositInstallmentRepo.listByBillId(billId).isEmpty()
                || !depositInstallmentRepo.listPrincipalByBillId(billId).isEmpty()
                || depositExtraRepo.getByBillId(billId) != null;
        if (!deletable) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_BILL_NOT_DELETABLE);
        }
        var dep = depositRepo.getById(bill.getDepositId());
        if (dep != null && DepositStatusEnum.EARLY_WITHDRAWN.getValue().equals(dep.getStatus())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_STATUS_INVALID, bill.getDepositId());
        }
    }

    public void remove(Long bookId, Long billId) {
        FortuneBillModel preCheck = fortuneBillFactory.loadById(billId);
        preCheck.checkBookId(bookId);
        if (orderPipelineAdapter.isManagedOrderBill(preCheck)) {
            orderPipelineAdapter.mutateState(preCheck, FinanceOrderEntryMutation.Operation.VOID);
            return;
        }
        Long preGroupId = preResolveGroupId(bookId);
        transactionTemplate.executeWithoutResult(status -> removeNonOrderBill(bookId, billId, preGroupId, true));
    }

    /** 2 参 wrapper：存单作废/支取等内部撤销路径（分组已在外层锁定，preGroupId 传 null）。 */
    private void removeNonOrderBill(Long bookId, Long billId) {
        removeNonOrderBill(bookId, billId, null, true);
    }

    /**
     * @param cascade 是否触发存单派生流水状态回退。删"兄弟流水"时传 false，避免递归回退。
     */
    private void removeNonOrderBill(Long bookId, Long billId, Long preGroupId, boolean cascade) {
        this.lockGroupIfPresent(preGroupId);
        this.lockBillOrThrow(billId);
        FortuneBillModel fortuneBillModel = fortuneBillFactory.loadById(billId);
        fortuneBillModel.checkBookId(bookId);
        fortuneBookFactory.loadById(bookId).checkUsable();
        if (orderPipelineAdapter.isOrderBill(fortuneBillModel)) {
            throw new ApiException(ErrorCode.Business.ORDER_ENTRY_IMMUTABLE);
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
        // 存单派生流水删除后的状态回退（与账单页/存单详情共用同一入口）
        if (cascade) {
            revertDerivedBillOnRemoved(fortuneBillModel);
        }
        log.info("[账单流水] 删除流水并回滚余额成功, bookId={}, billId={}, billType={}, amount={}, wasConfirmed={}",
                bookId, billId, fortuneBillModel.getBillType(), fortuneBillModel.getAmount(),
                fortuneBillModel.getConfirm());
    }

    /**
     * 存单派生流水被删除后的状态回退（同事务）。
     * <p>
     * 幂等：字段已被清空或状态已回滚时再次调用无副作用。
     * 一期两张流水（利息单 + 末期本金单）"要么都在、要么都不在"：账单页删其中一张时，
     * 把兄弟那张也走同一删除路径（退款/关联/附件）删掉，避免账与单不一致。
     * 只处理"期次利息单 / 末期本金单 / 额外利息单"；建单转账、提前支取、收益冲回、
     * 调整流水不在此回退（作废/支取内部撤销会走到这里，不能误伤）。
     * 账单页对不可删派生单的 33016 拦截在 Rest 入口完成。
     */
    private void revertDerivedBillOnRemoved(FortuneBillEntity bill) {
        if (bill == null || bill.getDepositId() == null || bill.getBillId() == null) {
            return;
        }
        Long billId = bill.getBillId();
        Long depositId = bill.getDepositId();

        // 1) 期次利息单：按 interest_bill_id 反查
        var interestRows = depositInstallmentRepo.listByBillId(billId);
        if (!interestRows.isEmpty()) {
            var row = interestRows.get(0);
            // 先算兄弟（本金单），删兄弟时不递归；用 cascade=false 避免回头再回退
            Long sibling = row.getPrincipalBillId();
            removeSiblingBill(bill.getBookId(), sibling, billId);
            revertInstallmentConfirm(row);
            if (isMatured(depositId)) {
                revertDepositToActive(depositId);
            }
            return;
        }

        // 2) 末期本金转账单：按 principal_bill_id 反查
        var principalRows = depositInstallmentRepo.listPrincipalByBillId(billId);
        if (!principalRows.isEmpty()) {
            var row = principalRows.get(0);
            Long sibling = row.getInterestBillId();
            removeSiblingBill(bill.getBookId(), sibling, billId);
            revertInstallmentConfirm(row);
            if (isMatured(depositId)) {
                revertDepositToActive(depositId);
            }
            return;
        }

        // 3) 额外利息单：按 extra.bill_id 反查，删掉 extra 行
        var extra = depositExtraRepo.getByBillId(billId);
        if (extra != null) {
            depositExtraRepo.removeById(extra.getExtraId());
        }
    }

    /** 删除兄弟流水（同一账本、同事务、完整退款与关联清理），不触发回退钩子防递归。已删/不存在则跳过。 */
    private void removeSiblingBill(Long bookId, Long siblingBillId, Long currentBillId) {
        if (siblingBillId == null || siblingBillId.equals(currentBillId)) {
            return;
        }
        if (fortuneBillRepo.getById(siblingBillId) == null) {
            return; // 兄弟已被删（如存单详情入口两张一起删）→ 幂等跳过
        }
        // 外层 remove() 已 preResolveGroupId 锁过分组；兄弟流水传 null 不再锁，cascade=false 防递归
        removeNonOrderBill(bookId, siblingBillId, null, false);
    }

    /** 期次 CONFIRMED → PENDING，清空派生流水 id 与确认时间（用 wrapper 显式写 null，updateById 会忽略 null）。 */
    private void revertInstallmentConfirm(com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity row) {
        if (row == null || !DepositInstallmentStatusEnum.CONFIRMED.getValue().equals(row.getStatus())) {
            return;
        }
        LambdaUpdateWrapper<com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity> uw =
                new LambdaUpdateWrapper<>();
        uw.eq(com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity::getInstallmentId,
                        row.getInstallmentId())
                .eq(com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity::getStatus,
                        DepositInstallmentStatusEnum.CONFIRMED.getValue())
                .set(com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity::getStatus,
                        DepositInstallmentStatusEnum.PENDING.getValue())
                .set(com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity::getConfirmDate, null)
                .set(com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity::getInterestBillId, null)
                .set(com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity::getPrincipalBillId, null);
        depositInstallmentRepo.update(uw);
    }

    private boolean isMatured(Long depositId) {
        var dep = depositRepo.getById(depositId);
        return dep != null && DepositStatusEnum.MATURED.getValue().equals(dep.getStatus());
    }

    private void revertDepositToActive(Long depositId) {
        var dep = depositRepo.getById(depositId);
        if (dep != null && DepositStatusEnum.MATURED.getValue().equals(dep.getStatus())) {
            dep.setStatus(DepositStatusEnum.ACTIVE.getValue());
            depositRepo.updateById(dep);
        }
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
        // 验证退款基本条件
        if (!(Boolean.TRUE.equals(bill.getConfirm()) && Objects.nonNull(bill.getAccountId()) && Objects.nonNull(bill.getAmount()))) {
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
                    && Objects.nonNull(latest.getAccountId())
                    && Objects.nonNull(latest.getAmount())) {
                this.refundBalance(new FortuneBillModel(latest, fortuneBillRepo));
            }
            lockedBillIds.add(latest.getBillId());
        }
        if (CollectionUtils.isNotEmpty(lockedBillIds)) {
            this.cascadeRemoveBills(lockedBillIds);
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
        transactionTemplate.executeWithoutResult(status -> confirmNonOrderBill(bookId, billId, preGroupId));
    }

    private void confirmNonOrderBill(Long bookId, Long billId, Long preGroupId) {
        this.lockGroupIfPresent(preGroupId);
        this.lockBillOrThrow(billId);
        FortuneBillModel fortuneBillModel = fortuneBillFactory.loadById(billId);
        fortuneBillModel.checkBookId(bookId);
        if (orderPipelineAdapter.isOrderBill(fortuneBillModel)) {
            throw new ApiException(ErrorCode.Business.ORDER_ENTRY_IMMUTABLE);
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
    }

    public void unConfirm(Long bookId, Long billId) {
        FortuneBillModel preCheck = fortuneBillFactory.loadById(billId);
        preCheck.checkBookId(bookId);
        if (orderPipelineAdapter.isManagedOrderBill(preCheck)) {
            orderPipelineAdapter.mutateState(preCheck, FinanceOrderEntryMutation.Operation.UNCONFIRM);
            return;
        }
        Long preGroupId = preResolveGroupId(bookId);
        transactionTemplate.executeWithoutResult(status -> unConfirmNonOrderBill(bookId, billId, preGroupId));
    }

    private void unConfirmNonOrderBill(Long bookId, Long billId, Long preGroupId) {
        this.lockGroupIfPresent(preGroupId);
        this.lockBillOrThrow(billId);
        FortuneBillModel fortuneBillModel = fortuneBillFactory.loadById(billId);
        fortuneBillModel.checkBookId(bookId);
        fortuneBookFactory.loadById(bookId).checkUsable();
        if (orderPipelineAdapter.isOrderBill(fortuneBillModel)) {
            throw new ApiException(ErrorCode.Business.ORDER_ENTRY_IMMUTABLE);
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
    }

    public void include(Long bookId, Long billId) {
        FortuneBillModel fortuneBillModel = fortuneBillFactory.loadById(billId);
        fortuneBillModel.checkBookId(bookId);
        if (orderPipelineAdapter.isManagedOrderBill(fortuneBillModel)) {
            orderPipelineAdapter.legacyInclude(bookId, billId, true);
            return;
        }
        fortuneBookFactory.loadById(bookId).checkUsable();
        if (orderPipelineAdapter.isOrderBill(fortuneBillModel)) {
            throw new ApiException(ErrorCode.Business.ORDER_ENTRY_IMMUTABLE);
        }
        fortuneBillModel.checkBillTypeConfirmAndInclude();
        fortuneBillRepo.update(null, new LambdaUpdateWrapper<FortuneBillEntity>()
                .eq(FortuneBillEntity::getBillId, billId)
                .eq(FortuneBillEntity::getBookId, bookId)
                .set(FortuneBillEntity::getInclude, Boolean.TRUE));
    }

    public void exclude(Long bookId, Long billId) {
        FortuneBillModel fortuneBillModel = fortuneBillFactory.loadById(billId);
        fortuneBillModel.checkBookId(bookId);
        if (orderPipelineAdapter.isManagedOrderBill(fortuneBillModel)) {
            orderPipelineAdapter.legacyInclude(bookId, billId, false);
            return;
        }
        fortuneBookFactory.loadById(bookId).checkUsable();
        if (orderPipelineAdapter.isOrderBill(fortuneBillModel)) {
            throw new ApiException(ErrorCode.Business.ORDER_ENTRY_IMMUTABLE);
        }
        fortuneBillModel.checkBillTypeConfirmAndInclude();
        fortuneBillRepo.update(null, new LambdaUpdateWrapper<FortuneBillEntity>()
                .eq(FortuneBillEntity::getBillId, billId)
                .eq(FortuneBillEntity::getBookId, bookId)
                .set(FortuneBillEntity::getInclude, Boolean.FALSE));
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
                .collect(Collectors.toMap(FortuneLineVo::getName, Function.identity()));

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
