package com.fortuneboot.service.fortune;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.enums.fortune.GoodsKeeperStatusEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.bo.fortune.FortuneGoodsKeeperCostAggBo;
import com.fortuneboot.domain.command.fortune.FortuneGoodsKeeperAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGoodsKeeperModifyCommand;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFileEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGoodsKeeperEntity;
import com.fortuneboot.domain.entity.fortune.FortuneTagEntity;
import com.fortuneboot.domain.query.fortune.FortuneGoodsKeeperQuery;
import com.fortuneboot.domain.vo.fortune.FortuneFileVo;
import com.fortuneboot.domain.vo.fortune.FortuneGoodsKeeperOptionVo;
import com.fortuneboot.domain.vo.fortune.FortuneGoodsKeeperStatisticsVo;
import com.fortuneboot.domain.vo.fortune.FortuneGoodsKeeperUsageIncrementVo;
import com.fortuneboot.domain.vo.fortune.FortuneGoodsKeeperVo;
import com.fortuneboot.factory.fortune.factory.FortuneBookFactory;
import com.fortuneboot.factory.fortune.factory.FortuneGoodsKeeperFactory;
import com.fortuneboot.factory.fortune.model.FortuneGoodsKeeperModel;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRepo;
import com.fortuneboot.repository.fortune.FortuneFileRepo;
import com.fortuneboot.repository.fortune.FortuneGoodsKeeperRepo;
import com.fortuneboot.repository.fortune.FortuneTagRepo;
import com.fortuneboot.service.fortune.order.FinanceOrderReferenceGuard;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * 归物服务（无状态实时索引聚合关联净投入 accumulatedCost，零物理冗余列漂移）
 *
 * @author zhangchi118
 * @date 2025/5/6 10:58
 **/
@Slf4j
@Service
public class FortuneGoodsKeeperService {

    private final FortuneGoodsKeeperFactory fortuneGoodsKeeperFactory;
    private final FortuneGoodsKeeperRepo fortuneGoodsKeeperRepo;
    private final FortuneCategoryRepo fortuneCategoryRepo;
    private final FortuneTagRepo fortuneTagRepo;
    private final FortuneBookFactory fortuneBookFactory;
    private final FortuneFileService fortuneFileService;
    private final FortuneFileRepo fortuneFileRepo;

    @Autowired(required = false)
    private FortuneBookRepo fortuneBookRepo;

    @Autowired(required = false)
    private FortuneBillRepo fortuneBillRepo;

    @Autowired(required = false)
    private FinanceOrderReferenceGuard financeOrderReferenceGuard;

    @Autowired(required = false)
    private TransactionTemplate transactionTemplate;

    public FortuneGoodsKeeperService(FortuneGoodsKeeperFactory fortuneGoodsKeeperFactory,
                                     FortuneGoodsKeeperRepo fortuneGoodsKeeperRepo,
                                     FortuneCategoryRepo fortuneCategoryRepo,
                                     FortuneTagRepo fortuneTagRepo) {
        this(fortuneGoodsKeeperFactory, fortuneGoodsKeeperRepo, fortuneCategoryRepo, fortuneTagRepo,
                null, null, null);
    }

    @Autowired
    public FortuneGoodsKeeperService(FortuneGoodsKeeperFactory fortuneGoodsKeeperFactory,
                                     FortuneGoodsKeeperRepo fortuneGoodsKeeperRepo,
                                     FortuneCategoryRepo fortuneCategoryRepo,
                                     FortuneTagRepo fortuneTagRepo,
                                     FortuneBookFactory fortuneBookFactory,
                                     FortuneFileService fortuneFileService,
                                     FortuneFileRepo fortuneFileRepo) {
        this.fortuneGoodsKeeperFactory = fortuneGoodsKeeperFactory;
        this.fortuneGoodsKeeperRepo = fortuneGoodsKeeperRepo;
        this.fortuneCategoryRepo = fortuneCategoryRepo;
        this.fortuneTagRepo = fortuneTagRepo;
        this.fortuneBookFactory = fortuneBookFactory;
        this.fortuneFileService = fortuneFileService;
        this.fortuneFileRepo = fortuneFileRepo;
    }

    public PageDTO<FortuneGoodsKeeperVo> getPage(FortuneGoodsKeeperQuery query) {
        IPage<FortuneGoodsKeeperEntity> page = fortuneGoodsKeeperRepo.page(query.toPage(), query.addQueryCondition());
        List<FortuneGoodsKeeperVo> records = page.getRecords().stream().map(FortuneGoodsKeeperVo::new).toList();
        this.fillCostAggregation(records);
        this.fillCategory(records);
        this.fillTag(records);
        this.fillHasFiles(records);
        return new PageDTO<>(records, page.getTotal());
    }

    private void fillCostAggregation(List<FortuneGoodsKeeperVo> dataList) {
        if (CollectionUtils.isEmpty(dataList)) {
            return;
        }
        Map<Long, List<FortuneGoodsKeeperVo>> byBook = dataList.stream()
                .filter(vo -> Objects.nonNull(vo) && Objects.nonNull(vo.getBookId()) && Objects.nonNull(vo.getGoodsKeeperId()))
                .collect(Collectors.groupingBy(FortuneGoodsKeeperVo::getBookId));
        for (Map.Entry<Long, List<FortuneGoodsKeeperVo>> entry : byBook.entrySet()) {
            Long bookId = entry.getKey();
            List<Long> keeperIds = entry.getValue().stream()
                    .map(FortuneGoodsKeeperVo::getGoodsKeeperId)
                    .distinct()
                    .toList();
            Map<Long, FortuneGoodsKeeperCostAggBo> aggMap =
                    fortuneGoodsKeeperRepo.aggregateCostMapByKeeperIds(bookId, keeperIds);
            for (FortuneGoodsKeeperVo vo : entry.getValue()) {
                FortuneGoodsKeeperCostAggBo agg = aggMap.get(vo.getGoodsKeeperId());
                if (agg != null) {
                    vo.applyCostAggregation(agg.getAccumulatedCost(), agg.getLinkedBillCount(), agg.getLinkedIncomeCount());
                } else {
                    vo.applyCostAggregation(BigDecimal.ZERO, 0L, 0L);
                }
            }
        }
    }

    /**
     * 查询指定账本下的归物下拉选项（实时批量附带多币种折算后的 accumulatedCost 与 netTotalCost）
     */
    public List<FortuneGoodsKeeperOptionVo> getOptions(Long bookId) {
        if (bookId == null) {
            return Collections.emptyList();
        }
        List<FortuneGoodsKeeperEntity> list = fortuneGoodsKeeperRepo.lambdaQuery()
                .eq(FortuneGoodsKeeperEntity::getBookId, bookId)
                .orderByAsc(FortuneGoodsKeeperEntity::getStatus)
                .orderByDesc(FortuneGoodsKeeperEntity::getGoodsKeeperId)
                .list();
        if (CollectionUtils.isEmpty(list)) {
            return Collections.emptyList();
        }
        List<Long> keeperIds = list.stream()
                .map(FortuneGoodsKeeperEntity::getGoodsKeeperId)
                .filter(Objects::nonNull)
                .toList();
        Map<Long, FortuneGoodsKeeperCostAggBo> aggMap =
                fortuneGoodsKeeperRepo.aggregateCostMapByKeeperIds(bookId, keeperIds);
        return list.stream()
                .map(entity -> {
                    FortuneGoodsKeeperCostAggBo agg = aggMap.get(entity.getGoodsKeeperId());
                    return new FortuneGoodsKeeperOptionVo(
                            entity, agg != null ? agg.getAccumulatedCost() : BigDecimal.ZERO);
                })
                .toList();
    }

    /**
     * 校验指定归物存在且归属于目标账本（防止跨账本越权读取关联流水）
     */
    public void ensureKeeperBelongsToBook(Long bookId, Long goodsKeeperId) {
        FortuneGoodsKeeperModel model = fortuneGoodsKeeperFactory.loadById(goodsKeeperId);
        model.checkBookId(bookId);
    }

    private void fillCategory(List<FortuneGoodsKeeperVo> dataList) {
        List<Long> idList = dataList.stream()
                .map(FortuneGoodsKeeperVo::getCategoryId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (CollectionUtils.isEmpty(idList)) {
            return;
        }
        List<FortuneCategoryEntity> categoryEntityList = fortuneCategoryRepo.getByIds(idList);
        Map<Long, String> map = categoryEntityList.stream()
                .filter(cat -> Objects.nonNull(cat) && Objects.nonNull(cat.getCategoryId()) && Objects.nonNull(cat.getCategoryName()))
                .collect(Collectors.toMap(FortuneCategoryEntity::getCategoryId, FortuneCategoryEntity::getCategoryName, (first, second) -> first));
        dataList.forEach(data -> data.setCategoryName(map.get(data.getCategoryId())));
    }

    private void fillTag(List<FortuneGoodsKeeperVo> dataList) {
        List<Long> idList = dataList.stream()
                .map(FortuneGoodsKeeperVo::getTagId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (CollectionUtils.isEmpty(idList)) {
            return;
        }
        List<FortuneTagEntity> tagEntityList = fortuneTagRepo.getByIds(idList);
        Map<Long, String> map = tagEntityList.stream()
                .filter(tag -> Objects.nonNull(tag) && Objects.nonNull(tag.getTagId()) && Objects.nonNull(tag.getTagName()))
                .collect(Collectors.toMap(FortuneTagEntity::getTagId, FortuneTagEntity::getTagName, (first, second) -> first));
        dataList.forEach(data -> data.setTagName(map.get(data.getTagId())));
    }

    private void fillHasFiles(List<FortuneGoodsKeeperVo> dataList) {
        if (CollectionUtils.isEmpty(dataList)) {
            return;
        }
        if (Objects.isNull(fortuneFileRepo)) {
            dataList.forEach(vo -> vo.setHasFile(Boolean.FALSE));
            return;
        }
        List<Long> keeperIds = dataList.stream()
                .map(FortuneGoodsKeeperVo::getGoodsKeeperId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Set<Long> hasFileIds = keeperIds.isEmpty()
                ? Collections.emptySet()
                : fortuneFileRepo.findGoodsKeeperIdsWithFiles(keeperIds);
        dataList.forEach(vo -> vo.setHasFile(hasFileIds.contains(vo.getGoodsKeeperId())));
    }

    private void ensureBookUsable(Long bookId) {
        if (Objects.nonNull(fortuneBookFactory) && Objects.nonNull(bookId)) {
            fortuneBookFactory.loadById(bookId).checkUsable();
        }
    }

    private void validateCategoryAndTagBelongToBook(Long bookId, Long categoryId, Long tagId) {
        if (Objects.nonNull(categoryId)) {
            FortuneCategoryEntity category = fortuneCategoryRepo.getById(categoryId);
            if (category == null || !Objects.equals(category.getBookId(), bookId)) {
                throw new ApiException(ErrorCode.Business.CATEGORY_NOT_MATCH_BOOK);
            }
            if (Boolean.FALSE.equals(category.getEnable()) || Boolean.TRUE.equals(category.getRecycleBin())) {
                throw new ApiException(ErrorCode.Business.BILL_CATEGORY_DISABLE, category.getCategoryName());
            }
        }
        if (Objects.nonNull(tagId)) {
            FortuneTagEntity tag = fortuneTagRepo.getById(tagId);
            if (tag == null || !Objects.equals(tag.getBookId(), bookId)) {
                throw new ApiException(ErrorCode.Business.TAG_NOT_MATCH_BOOK);
            }
            if (Boolean.FALSE.equals(tag.getEnable()) || Boolean.TRUE.equals(tag.getRecycleBin())) {
                throw new ApiException(ErrorCode.Business.BILL_TAG_DISABLE, tag.getTagName());
            }
        }
    }

    private <T> T executeWithBookGroupLock(Long bookId, Supplier<T> action) {
        Long preGroupId = resolveGroupId(bookId);
        Supplier<T> lockedAction = () -> {
            if (financeOrderReferenceGuard != null && preGroupId != null) {
                financeOrderReferenceGuard.lockGroupScope(preGroupId);
            }
            return action.get();
        };
        if (transactionTemplate != null && !TransactionSynchronizationManager.isActualTransactionActive()) {
            return transactionTemplate.execute(status -> lockedAction.get());
        }
        return lockedAction.get();
    }

    public Long add(FortuneGoodsKeeperAddCommand addCommand) {
        return executeWithBookGroupLock(addCommand.getBookId(), () -> doAdd(addCommand));
    }

    private Long doAdd(FortuneGoodsKeeperAddCommand addCommand) {
        this.ensureBookUsable(addCommand.getBookId());
        this.validateCategoryAndTagBelongToBook(addCommand.getBookId(), addCommand.getCategoryId(), addCommand.getTagId());
        FortuneGoodsKeeperModel model = fortuneGoodsKeeperFactory.create();
        model.checkStatus(addCommand.getStatus());
        model.checkRetiredDate(addCommand.getStatus(), addCommand.getRetiredDate());
        model.loadAddCommand(addCommand);
        model.insert();
        if (Objects.nonNull(fortuneFileService)) {
            fortuneFileService.batchAddForGoodsKeeper(model.getGoodsKeeperId(), addCommand.getFileList());
        }
        int fileCount = CollectionUtils.size(addCommand.getFileList());
        log.info("[归物管理] 新增归物成功, bookId={}, goodsKeeperId={}, goodsName={}, price={}, status={}, useByTimes={}, fileCount={}",
                model.getBookId(), model.getGoodsKeeperId(), model.getGoodsName(),
                model.getPrice(), model.getStatus(), model.getUseByTimes(), fileCount);
        return model.getGoodsKeeperId();
    }

    public void modify(FortuneGoodsKeeperModifyCommand modifyCommand) {
        executeWithBookGroupLock(modifyCommand.getBookId(), () -> {
            doModify(modifyCommand);
            return null;
        });
    }

    private Long resolveGroupId(Long bookId) {
        if (fortuneBookRepo == null || bookId == null) {
            return null;
        }
        FortuneBookEntity book = fortuneBookRepo.getById(bookId);
        return book == null ? null : book.getGroupId();
    }

    private void doModify(FortuneGoodsKeeperModifyCommand modifyCommand) {
        this.ensureBookUsable(modifyCommand.getBookId());
        FortuneGoodsKeeperModel model = fortuneGoodsKeeperFactory.loadById(modifyCommand.getGoodsKeeperId());
        model.checkBookId(modifyCommand.getBookId());
        Integer oldStatus = model.getStatus();
        this.validateCategoryAndTagBelongToBook(modifyCommand.getBookId(), modifyCommand.getCategoryId(), modifyCommand.getTagId());
        model.checkStatus(modifyCommand.getStatus());
        model.checkRetiredDate(modifyCommand.getStatus(), modifyCommand.getRetiredDate());
        model.loadModifyCommand(modifyCommand);
        if (Objects.equals(model.getStatus(), GoodsKeeperStatusEnum.ACTIVE.getValue())) {
            model.setRetiredDate(null);
            model.setSoldPrice(null);
        } else if (!Objects.equals(model.getStatus(), GoodsKeeperStatusEnum.SOLD.getValue())) {
            model.setSoldPrice(null);
        }
        model.updateById();
        if (Objects.isNull(model.getTagId())
                || Objects.isNull(model.getWarrantyDate())
                || Objects.isNull(model.getUsageNum())
                || Objects.isNull(model.getRetiredDate())
                || Objects.isNull(model.getSoldPrice())
                || Objects.isNull(model.getRemark())) {
            fortuneGoodsKeeperRepo.update(null, new LambdaUpdateWrapper<FortuneGoodsKeeperEntity>()
                    .eq(FortuneGoodsKeeperEntity::getGoodsKeeperId, model.getGoodsKeeperId())
                    .eq(FortuneGoodsKeeperEntity::getBookId, model.getBookId())
                    .set(Objects.isNull(model.getTagId()), FortuneGoodsKeeperEntity::getTagId, null)
                    .set(Objects.isNull(model.getWarrantyDate()), FortuneGoodsKeeperEntity::getWarrantyDate, null)
                    .set(Objects.isNull(model.getUsageNum()), FortuneGoodsKeeperEntity::getUsageNum, null)
                    .set(Objects.isNull(model.getRetiredDate()), FortuneGoodsKeeperEntity::getRetiredDate, null)
                    .set(Objects.isNull(model.getSoldPrice()), FortuneGoodsKeeperEntity::getSoldPrice, null)
                    .set(Objects.isNull(model.getRemark()), FortuneGoodsKeeperEntity::getRemark, null));
        }
        if (Objects.nonNull(fortuneFileService)) {
            fortuneFileService.phyRemoveByGoodsKeeperId(model.getGoodsKeeperId());
            fortuneFileService.batchAddForGoodsKeeper(model.getGoodsKeeperId(), modifyCommand.getFileList());
        }
        int fileCount = CollectionUtils.size(modifyCommand.getFileList());
        log.info("[归物管理] 修改归物成功, bookId={}, goodsKeeperId={}, oldStatus={}, newStatus={}, price={}, soldPrice={}, fileCount={}",
                model.getBookId(), model.getGoodsKeeperId(), oldStatus, model.getStatus(),
                model.getPrice(), model.getSoldPrice(), fileCount);
    }

    public void remove(Long bookId, Long goodsKeeperId) {
        executeWithBookGroupLock(bookId, () -> {
            this.ensureBookUsable(bookId);
            FortuneGoodsKeeperModel model = fortuneGoodsKeeperFactory.loadById(goodsKeeperId);
            model.checkBookId(bookId);
            model.deleteById();
            if (Objects.nonNull(fortuneFileRepo)) {
                fortuneFileRepo.removeByGoodsKeeperId(goodsKeeperId);
            }
            // 解绑已关联该归物的账单外键，防止后续编辑历史账单时命中悬空归物 ID
            if (Objects.nonNull(fortuneBillRepo)) {
                boolean cleared = fortuneBillRepo.update(null, new LambdaUpdateWrapper<FortuneBillEntity>()
                        .eq(FortuneBillEntity::getBookId, bookId)
                        .eq(FortuneBillEntity::getGoodsKeeperId, goodsKeeperId)
                        .set(FortuneBillEntity::getGoodsKeeperId, null));
                if (cleared && Objects.nonNull(fortuneBookRepo)) {
                    fortuneBookRepo.incrementBillRevision(bookId);
                }
            }
            log.info("[归物管理] 删除归物及关联附件成功, bookId={}, goodsKeeperId={}", bookId, goodsKeeperId);
            return null;
        });
    }

    public List<FortuneFileVo> getFilesByGoodsKeeperId(Long bookId, Long goodsKeeperId) {
        FortuneGoodsKeeperModel model = fortuneGoodsKeeperFactory.loadById(goodsKeeperId);
        if (Objects.nonNull(bookId)) {
            model.checkBookId(bookId);
        }
        if (Objects.isNull(fortuneFileRepo)) {
            return Collections.emptyList();
        }
        List<FortuneFileEntity> files = fortuneFileRepo.getByGoodsKeeperId(goodsKeeperId);
        return files.stream().map(FortuneFileVo::new).toList();
    }

    public FortuneGoodsKeeperStatisticsVo getGoodsKeeperStatistics(Long bookId) {
        return fortuneGoodsKeeperRepo.getGoodsKeeperStatistics(bookId);
    }

    /**
     * 原子递增在役且按次计费归物的使用次数（v1.8.2-compat P3：零触碰附件表，并实时计入关联净投入 accumulatedCost）
     */
    public FortuneGoodsKeeperUsageIncrementVo incrementUsage(Long bookId, Long goodsKeeperId) {
        return executeWithBookGroupLock(bookId, () -> {
            this.ensureBookUsable(bookId);
            int updated = fortuneGoodsKeeperRepo.incrementUsageAtomic(bookId, goodsKeeperId);
            if (updated != 1) {
                FortuneGoodsKeeperEntity existing = fortuneGoodsKeeperRepo.getById(goodsKeeperId);
                if (existing == null) {
                    throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, goodsKeeperId, "归物");
                }
                if (!Objects.equals(existing.getBookId(), bookId)) {
                    throw new ApiException(ErrorCode.Business.GOODS_KEEPER_BOOK_NOT_MATCH);
                }
                throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION, "仅在役且按次计费的归物支持增加使用次数");
            }
            FortuneGoodsKeeperEntity latest = fortuneGoodsKeeperRepo.getById(goodsKeeperId);
            Map<Long, FortuneGoodsKeeperCostAggBo> aggMap =
                    fortuneGoodsKeeperRepo.aggregateCostMapByKeeperIds(bookId, List.of(goodsKeeperId));
            FortuneGoodsKeeperCostAggBo agg = aggMap.get(goodsKeeperId);
            FortuneGoodsKeeperVo vo = new FortuneGoodsKeeperVo(
                    latest,
                    agg != null ? agg.getAccumulatedCost() : BigDecimal.ZERO,
                    agg != null ? agg.getLinkedBillCount() : 0L,
                    agg != null ? agg.getLinkedIncomeCount() : 0L);
            return new FortuneGoodsKeeperUsageIncrementVo(
                    latest.getGoodsKeeperId(), latest.getUsageNum(), vo.getDailyAverageCost());
        });
    }
}
