package com.fortuneboot.service.fortune;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryModifyCommand;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryEntity;
import com.fortuneboot.domain.query.fortune.FortuneCategoryQuery;
import com.fortuneboot.domain.vo.fortune.FortuneCategoryVo;
import com.fortuneboot.factory.fortune.factory.FortuneCategoryFactory;
import com.fortuneboot.factory.fortune.model.FortuneCategoryModel;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fortuneboot.domain.entity.fortune.FortuneBillExtraEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGoodsKeeperEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.repository.fortune.FortuneBillExtraRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRelationRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRepo;
import com.fortuneboot.repository.fortune.FortuneGoodsKeeperRepo;
import com.fortuneboot.service.fortune.order.FinanceOrderReferenceGuard;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillReferenceGuard;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.stream.Collectors;

/**
 * @author zhangchi118
 * @date 2025/1/10 18:33
 **/
@Slf4j
@Service
public class FortuneCategoryService {

    private final FortuneCategoryRepo fortuneCategoryRepo;

    private final FortuneCategoryFactory fortuneCategoryFactory;

    private final FortuneCategoryRelationRepo fortuneCategoryRelationRepository;

    private final FortuneBillExtraRepo fortuneBillExtraRepo;

    private final FortuneGoodsKeeperRepo fortuneGoodsKeeperRepo;

    private final FortuneRecurringBillReferenceGuard recurringBillReferenceGuard;

    @Autowired(required = false)
    private FortuneBookRepo fortuneBookRepo;

    @Autowired(required = false)
    private FinanceOrderReferenceGuard financeOrderReferenceGuard;

    @Autowired(required = false)
    private TransactionTemplate transactionTemplate;

    public FortuneCategoryService(FortuneCategoryRepo fortuneCategoryRepo,
                                  FortuneCategoryFactory fortuneCategoryFactory,
                                  FortuneCategoryRelationRepo fortuneCategoryRelationRepository,
                                  FortuneBillExtraRepo fortuneBillExtraRepo) {
        this(fortuneCategoryRepo, fortuneCategoryFactory, fortuneCategoryRelationRepository,
                fortuneBillExtraRepo, null, null);
    }

    @Autowired
    public FortuneCategoryService(FortuneCategoryRepo fortuneCategoryRepo,
                                  FortuneCategoryFactory fortuneCategoryFactory,
                                  FortuneCategoryRelationRepo fortuneCategoryRelationRepository,
                                  FortuneBillExtraRepo fortuneBillExtraRepo,
                                  FortuneGoodsKeeperRepo fortuneGoodsKeeperRepo,
                                  FortuneRecurringBillReferenceGuard recurringBillReferenceGuard) {
        this.fortuneCategoryRepo = fortuneCategoryRepo;
        this.fortuneCategoryFactory = fortuneCategoryFactory;
        this.fortuneCategoryRelationRepository = fortuneCategoryRelationRepository;
        this.fortuneBillExtraRepo = fortuneBillExtraRepo;
        this.fortuneGoodsKeeperRepo = fortuneGoodsKeeperRepo;
        this.recurringBillReferenceGuard = recurringBillReferenceGuard;
    }

    public PageDTO<FortuneCategoryVo> getPage(FortuneCategoryQuery query) {
        if (Boolean.TRUE.equals(query.getRecycleBin())) {
            return this.getRecycleBinPage(query);
        }
        // 根据是否条件查询选择不同处理逻辑
        if (!query.conditionQuery()) {
            IPage<FortuneCategoryEntity> page = fortuneCategoryRepo.page(
                    query.toPage(),
                    query.addQueryCondition()
                            .eq(FortuneCategoryEntity::getParentId, -1L)
            );

            List<FortuneCategoryVo> records = page.getRecords()
                    .stream()
                    .map(FortuneCategoryVo::new)
                    .collect(Collectors.toList());

            this.fillChildrenWithCache(records, false);

            return new PageDTO<>(records, page.getTotal());
        } else {
            List<FortuneCategoryEntity> list = fortuneCategoryRepo.list(
                    query.addQueryCondition(Boolean.TRUE)
            );

            Map<Long, FortuneCategoryEntity> allNodesById = new LinkedHashMap<>();
            list.forEach(item -> allNodesById.put(item.getCategoryId(), item));

            Set<Long> rootIdSet = this.findRootIdsEfficiently(list, allNodesById);

            if (CollectionUtils.isEmpty(rootIdSet)) {
                return PageDTO.empty();
            }

            IPage<FortuneCategoryEntity> result = pageByCandidateCategoryIds(
                    query.toPage(), query.addQueryCondition(), rootIdSet);

            List<FortuneCategoryVo> forest = this.buildForestWithCache(
                    result.getRecords(),
                    new ArrayList<>(allNodesById.values())
            );

            return new PageDTO<>(forest, result.getTotal());
        }
    }

    private Set<Long> findRootIdsEfficiently(List<FortuneCategoryEntity> children,
                                             Map<Long, FortuneCategoryEntity> allNodesById) {
        Set<Long> rootIds = new HashSet<>();
        Set<Long> pendingParentIds = new HashSet<>();

        children.forEach(entity -> {
            if (entity.getParentId() == -1L) {
                rootIds.add(entity.getCategoryId());
            } else {
                pendingParentIds.add(entity.getParentId());
            }
        });

        Set<Long> visitedParentIds = new HashSet<>();
        while (!pendingParentIds.isEmpty()) {
            pendingParentIds.removeIf(id -> !visitedParentIds.add(id));
            if (pendingParentIds.isEmpty()) {
                break;
            }
            List<FortuneCategoryEntity> parents = fortuneCategoryRepo.getByIds(
                    new ArrayList<>(pendingParentIds)
            );
            pendingParentIds.clear();

            parents.forEach(parent -> {
                allNodesById.putIfAbsent(parent.getCategoryId(), parent);
                if (parent.getParentId() == -1L) {
                    rootIds.add(parent.getCategoryId());
                } else {
                    pendingParentIds.add(parent.getParentId());
                }
            });
        }

        return rootIds;
    }

    private PageDTO<FortuneCategoryVo> getRecycleBinPage(FortuneCategoryQuery query) {
        List<FortuneCategoryEntity> allRecycled = fortuneCategoryRepo.list(query.addQueryCondition(Boolean.FALSE));
        if (CollectionUtils.isEmpty(allRecycled)) {
            return PageDTO.empty();
        }
        Map<Long, FortuneCategoryEntity> recycledById = allRecycled.stream()
                .collect(Collectors.toMap(FortuneCategoryEntity::getCategoryId, e -> e, (a, b) -> a, LinkedHashMap::new));

        Map<Long, FortuneCategoryEntity> visibleNodesById;
        Set<Long> topRecycledRootIds;
        if (Boolean.TRUE.equals(query.conditionQuery())) {
            List<FortuneCategoryEntity> matched = fortuneCategoryRepo.list(query.addQueryCondition(Boolean.TRUE));
            if (CollectionUtils.isEmpty(matched)) {
                return PageDTO.empty();
            }
            visibleNodesById = new LinkedHashMap<>();
            topRecycledRootIds = new LinkedHashSet<>();
            for (FortuneCategoryEntity item : matched) {
                visibleNodesById.put(item.getCategoryId(), item);
                FortuneCategoryEntity cursor = item;
                Set<Long> visited = new HashSet<>();
                while (cursor.getParentId() != null
                        && cursor.getParentId() != -1L
                        && recycledById.containsKey(cursor.getParentId())
                        && visited.add(cursor.getCategoryId())) {
                    FortuneCategoryEntity parent = recycledById.get(cursor.getParentId());
                    visibleNodesById.putIfAbsent(parent.getCategoryId(), parent);
                    cursor = parent;
                }
                topRecycledRootIds.add(cursor.getCategoryId());
            }
        } else {
            visibleNodesById = recycledById;
            topRecycledRootIds = allRecycled.stream()
                    .filter(e -> e.getParentId() == null
                            || e.getParentId() == -1L
                            || !recycledById.containsKey(e.getParentId()))
                    .map(FortuneCategoryEntity::getCategoryId)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        }

        if (CollectionUtils.isEmpty(topRecycledRootIds)) {
            return PageDTO.empty();
        }

        IPage<FortuneCategoryEntity> rootPage = pageByCandidateCategoryIds(
                query.toPage(), query.addQueryCondition(Boolean.FALSE), topRecycledRootIds);
        List<FortuneCategoryVo> forest = this.buildForestWithCache(
                rootPage.getRecords(),
                new ArrayList<>(visibleNodesById.values())
        );
        return new PageDTO<>(forest, rootPage.getTotal());
    }

    private List<FortuneCategoryVo> buildForestWithCache(List<FortuneCategoryEntity> rootEntities, List<FortuneCategoryEntity> allEntities) {
        Map<Long, List<FortuneCategoryEntity>> childrenCache = allEntities.stream()
                .collect(Collectors.groupingBy(e -> Objects.requireNonNullElse(e.getParentId(), -1L)));

        return rootEntities.stream()
                .map(root -> buildTree(new FortuneCategoryVo(root), childrenCache))
                .collect(Collectors.toList());
    }

    private FortuneCategoryVo buildTree(FortuneCategoryVo nodeVo, Map<Long, List<FortuneCategoryEntity>> childrenCache) {
        List<FortuneCategoryEntity> childrenEntities = childrenCache.getOrDefault(
                nodeVo.getCategoryId(),
                Collections.emptyList()
        );

        childrenEntities.forEach(childEntity -> {
            FortuneCategoryVo childVo = new FortuneCategoryVo(childEntity);
            nodeVo.addChild(childVo);
            buildTree(childVo, childrenCache);
        });

        return nodeVo;
    }

    private void fillChildrenWithCache(List<FortuneCategoryVo> parentVos, boolean recycleBin) {
        if (CollectionUtils.isEmpty(parentVos)) {
            return;
        }
        List<Long> parentIds = parentVos.stream()
                .map(FortuneCategoryVo::getCategoryId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (parentIds.isEmpty()) {
            return;
        }
        Map<Long, List<FortuneCategoryEntity>> childrenMap = fortuneCategoryRepo.getByParentIds(parentIds);
        List<FortuneCategoryVo> nextLevel = new ArrayList<>();
        for (FortuneCategoryVo parentVo : parentVos) {
            List<FortuneCategoryEntity> childrenEntities = childrenMap.getOrDefault(
                    parentVo.getCategoryId(),
                    Collections.emptyList()
            );
            List<FortuneCategoryVo> childrenVos = childrenEntities.stream()
                    .filter(e -> Objects.equals(e.getBookId(), parentVo.getBookId()))
                    .filter(e -> Objects.equals(Boolean.TRUE.equals(e.getRecycleBin()), recycleBin))
                    .map(FortuneCategoryVo::new)
                    .toList();
            childrenVos.forEach(parentVo::addChild);
            nextLevel.addAll(childrenVos);
        }
        if (!nextLevel.isEmpty()) {
            this.fillChildrenWithCache(nextLevel, recycleBin);
        }
    }

    public List<FortuneCategoryEntity> getList(FortuneCategoryQuery query) {
        return fortuneCategoryRepo.list(query.addQueryCondition());
    }

    public IPage<FortuneCategoryEntity> getListPageApi(FortuneCategoryQuery query) {
        return fortuneCategoryRepo.page(query.toPage(), query.addQueryCondition());
    }

    public List<FortuneCategoryEntity> getEnableCategoryList(Long bookId, Integer billType) {
        if (billType != null && BillTypeEnum.getByValue(billType) == null) {
            return Collections.emptyList();
        }
        BillTypeEnum billTypeEnum = BillTypeEnum.getByValue(billType);
        if (billTypeEnum != null && billTypeEnum.isLoanType()) {
            return Collections.emptyList();
        }
        CategoryTypeEnum categoryTypeEnum = billTypeEnum == null
                ? null
                : billTypeEnum.getCategoryType();
        switch (categoryTypeEnum) {
            case INCOME, EXPENSE -> {
                return fortuneCategoryRepo.getEnableCategoryList(bookId, categoryTypeEnum.getValue());
            }
            case null -> {
                return billType == null
                        ? fortuneCategoryRepo.getEnableCategoryList(bookId, null)
                        : Collections.emptyList();
            }
            default -> {
                return Collections.emptyList();
            }
        }
    }

    private void validateCategoryTypeValue(Integer categoryType) {
        if (CategoryTypeEnum.getByValue(categoryType) == null) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "无效的分类类型: " + categoryType);
        }
    }

    private void ensureCategoryNotReferenced(Long bookId, Long categoryId) {
        Boolean used = fortuneCategoryRelationRepository.existByCategoryId(categoryId);
        boolean usedInExtra = fortuneBillExtraRepo.exists(
                new LambdaQueryWrapper<FortuneBillExtraEntity>()
                        .eq(FortuneBillExtraEntity::getCategoryId, categoryId)
        );
        boolean usedInGoodsKeeper = Objects.nonNull(fortuneGoodsKeeperRepo) && fortuneGoodsKeeperRepo.exists(
                new LambdaQueryWrapper<FortuneGoodsKeeperEntity>()
                        .eq(FortuneGoodsKeeperEntity::getCategoryId, categoryId)
        );
        if (Boolean.TRUE.equals(used) || usedInExtra || usedInGoodsKeeper) {
            throw new ApiException(ErrorCode.Business.CATEGORY_ALREADY_USED);
        }
        if (Objects.nonNull(recurringBillReferenceGuard)) {
            recurringBillReferenceGuard.ensureCategoryNotReferenced(bookId, categoryId);
        }
    }

    public FortuneCategoryModel add(FortuneCategoryAddCommand addCommand) {
        this.validateCategoryTypeValue(addCommand.getCategoryType());
        FortuneCategoryModel fortuneCategoryModel = fortuneCategoryFactory.create();
        fortuneCategoryModel.loadAddCommand(addCommand);
        fortuneCategoryModel.checkHeight();
        if (!Boolean.FALSE.equals(fortuneCategoryModel.getEnable())) {
            fortuneCategoryModel.checkParentDisabled();
        }
        fortuneCategoryModel.insert();
        log.info("[分类管理] 新增分类成功, bookId={}, categoryId={}, categoryName={}, parentId={}, type={}",
                fortuneCategoryModel.getBookId(), fortuneCategoryModel.getCategoryId(),
                fortuneCategoryModel.getCategoryName(), fortuneCategoryModel.getParentId(),
                fortuneCategoryModel.getCategoryType());
        return fortuneCategoryModel;
    }

    public void modify(FortuneCategoryModifyCommand modifyCommand) {
        Long preGroupId = resolveGroupId(modifyCommand.getBookId());
        executeWithOptionalGroupLock(preGroupId, () -> doModify(modifyCommand));
    }

    private void doModify(FortuneCategoryModifyCommand modifyCommand) {
        FortuneCategoryModel fortuneCategoryModel = fortuneCategoryFactory.loadById(modifyCommand.getCategoryId());
        fortuneCategoryModel.checkBookId(modifyCommand.getBookId());
        fortuneCategoryModel.checkParentId(modifyCommand.getParentId());
        Boolean previousEnable = fortuneCategoryModel.getEnable();
        if (Objects.nonNull(modifyCommand.getCategoryType())) {
            this.validateCategoryTypeValue(modifyCommand.getCategoryType());
            if (!Objects.equals(fortuneCategoryModel.getCategoryType(), modifyCommand.getCategoryType())) {
                if (fortuneCategoryModel.getParentId() != null && fortuneCategoryModel.getParentId() != -1L) {
                    throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                            "子分类不支持修改收支类型，需与父级分类保持一致");
                }
                List<FortuneCategoryEntity> children = fortuneCategoryRepo.getByParentId(fortuneCategoryModel.getCategoryId());
                boolean hasSameBookChild = CollectionUtils.isNotEmpty(children)
                        && children.stream().anyMatch(c -> Objects.equals(c.getBookId(), fortuneCategoryModel.getBookId()));
                if (hasSameBookChild) {
                    throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                            "存在子分类的父级分类不支持修改收支类型");
                }
                this.ensureCategoryNotReferenced(fortuneCategoryModel.getBookId(), fortuneCategoryModel.getCategoryId());
            }
        }
        if (Boolean.TRUE.equals(modifyCommand.getEnable())
                && (!Boolean.TRUE.equals(previousEnable) || !Boolean.TRUE.equals(fortuneCategoryModel.getRecycleBin()))) {
            fortuneCategoryModel.checkParentInRecycleBin();
            fortuneCategoryModel.checkParentDisabled();
        }
        fortuneCategoryModel.loadModifyCommand(modifyCommand);
        fortuneCategoryModel.updateById();
        if (Objects.isNull(fortuneCategoryModel.getIcon())
                || Objects.isNull(fortuneCategoryModel.getSort())
                || Objects.isNull(fortuneCategoryModel.getRemark())) {
            fortuneCategoryRepo.update(null, new LambdaUpdateWrapper<FortuneCategoryEntity>()
                    .eq(FortuneCategoryEntity::getCategoryId, fortuneCategoryModel.getCategoryId())
                    .set(Objects.isNull(fortuneCategoryModel.getIcon()), FortuneCategoryEntity::getIcon, null)
                    .set(Objects.isNull(fortuneCategoryModel.getSort()), FortuneCategoryEntity::getSort, null)
                    .set(Objects.isNull(fortuneCategoryModel.getRemark()), FortuneCategoryEntity::getRemark, ""));
        }
        if (Boolean.FALSE.equals(modifyCommand.getEnable()) && !Boolean.FALSE.equals(previousEnable)) {
            List<Long> cascadeIds = collectSameBookSubtreeIds(
                    fortuneCategoryModel.getBookId(), fortuneCategoryModel.getCategoryId());
            updateCategoryEnableInBatches(fortuneCategoryModel.getBookId(), cascadeIds, Boolean.FALSE);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void moveToRecycleBin(Long bookId, Long categoryId) {
        FortuneCategoryModel fortuneCategoryModel = fortuneCategoryFactory.loadById(categoryId);
        fortuneCategoryModel.checkBookId(bookId);
        List<Long> cascadeIds = collectSameBookSubtreeIds(bookId, categoryId);
        for (int start = 0; start < cascadeIds.size(); start += 500) {
            List<Long> chunk = cascadeIds.subList(start, Math.min(start + 500, cascadeIds.size()));
            fortuneCategoryRepo.update(null, new LambdaUpdateWrapper<FortuneCategoryEntity>()
                    .eq(FortuneCategoryEntity::getBookId, bookId)
                    .in(FortuneCategoryEntity::getCategoryId, chunk)
                    .set(FortuneCategoryEntity::getRecycleBin, Boolean.TRUE));
        }
        log.info("[分类管理] 分类移入回收站（含子孙级联）, bookId={}, rootCategoryId={}, cascadedIds={}",
                bookId, categoryId, cascadeIds);
    }

    private List<Long> collectSameBookSubtreeIds(Long bookId, Long rootCategoryId) {
        Set<Long> visited = new LinkedHashSet<>();
        visited.add(rootCategoryId);
        List<Long> frontier = List.of(rootCategoryId);
        while (!frontier.isEmpty()) {
            Map<Long, List<FortuneCategoryEntity>> childrenMap = fortuneCategoryRepo.getByParentIds(frontier);
            List<Long> nextFrontier = new ArrayList<>();
            for (List<FortuneCategoryEntity> children : childrenMap.values()) {
                for (FortuneCategoryEntity child : children) {
                    if (Objects.equals(child.getBookId(), bookId) && visited.add(child.getCategoryId())) {
                        nextFrontier.add(child.getCategoryId());
                    }
                }
            }
            frontier = nextFrontier;
        }
        return new ArrayList<>(visited);
    }

    public void remove(Long bookId, Long categoryId) {
        // 事务外预读 groupId，写事务首条 SQL 先锁分组，消除与并发记账/归物绑定分类之间的引用悬空竞态
        Long preGroupId = resolveGroupId(bookId);
        executeWithOptionalGroupLock(preGroupId, () -> removeSubtreeLocked(bookId, categoryId));
    }

    private void removeSubtreeLocked(Long bookId, Long categoryId) {
        FortuneCategoryModel fortuneCategoryModel = fortuneCategoryFactory.loadById(categoryId);
        fortuneCategoryModel.checkBookId(bookId);
        this.ensureCategoryNotReferenced(bookId, categoryId);
        fortuneCategoryModel.deleteById();
        List<FortuneCategoryEntity> children = fortuneCategoryRepo.getByParentId(categoryId);
        for (FortuneCategoryEntity child : children) {
            if (Objects.equals(child.getBookId(), bookId)) {
                this.removeSubtreeLocked(bookId, child.getCategoryId());
            }
        }
    }

    private Long resolveGroupId(Long bookId) {
        if (fortuneBookRepo == null || bookId == null) {
            return null;
        }
        FortuneBookEntity book = fortuneBookRepo.getById(bookId);
        return book == null ? null : book.getGroupId();
    }

    private void executeWithOptionalGroupLock(Long preGroupId, Runnable action) {
        Runnable guarded = () -> {
            if (financeOrderReferenceGuard != null && preGroupId != null) {
                financeOrderReferenceGuard.lockGroupScope(preGroupId);
            }
            action.run();
        };
        if (transactionTemplate != null && !TransactionSynchronizationManager.isActualTransactionActive()) {
            transactionTemplate.executeWithoutResult(status -> guarded.run());
        } else {
            guarded.run();
        }
    }

    public void putBack(Long bookId, Long categoryId) {
        FortuneCategoryModel fortuneCategoryModel = fortuneCategoryFactory.loadById(categoryId);
        fortuneCategoryModel.checkBookId(bookId);
        fortuneCategoryModel.checkParentInRecycleBin();
        fortuneCategoryModel.setRecycleBin(Boolean.FALSE);
        fortuneCategoryModel.updateById();
        log.info("[分类管理] 分类移出回收站, bookId={}, categoryId={}", bookId, categoryId);
    }

    public void enable(Long bookId, Long categoryId) {
        FortuneCategoryModel fortuneCategoryModel = fortuneCategoryFactory.loadById(categoryId);
        fortuneCategoryModel.checkBookId(bookId);
        fortuneCategoryModel.checkParentInRecycleBin();
        fortuneCategoryModel.checkParentDisabled();
        fortuneCategoryModel.setEnable(Boolean.TRUE);
        fortuneCategoryModel.updateById();
        log.info("[分类管理] 启用分类, bookId={}, categoryId={}", bookId, categoryId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void disable(Long bookId, Long categoryId) {
        FortuneCategoryModel fortuneCategoryModel = fortuneCategoryFactory.loadById(categoryId);
        fortuneCategoryModel.checkBookId(bookId);
        List<Long> cascadeIds = collectSameBookSubtreeIds(bookId, categoryId);
        updateCategoryEnableInBatches(bookId, cascadeIds, Boolean.FALSE);
        log.info("[分类管理] 停用分类（含子孙级联）, bookId={}, rootCategoryId={}, cascadedIds={}",
                bookId, categoryId, cascadeIds);
    }

    private void updateCategoryEnableInBatches(Long bookId, List<Long> categoryIds, Boolean enable) {
        for (int start = 0; start < categoryIds.size(); start += 500) {
            List<Long> chunk = categoryIds.subList(start, Math.min(start + 500, categoryIds.size()));
            fortuneCategoryRepo.update(null, new LambdaUpdateWrapper<FortuneCategoryEntity>()
                    .eq(FortuneCategoryEntity::getBookId, bookId)
                    .in(FortuneCategoryEntity::getCategoryId, chunk)
                    .set(FortuneCategoryEntity::getEnable, enable));
        }
    }

    private IPage<FortuneCategoryEntity> pageByCandidateCategoryIds(Page<FortuneCategoryEntity> page,
                                                                    LambdaQueryWrapper<FortuneCategoryEntity> baseQuery,
                                                                    Set<Long> candidateIds) {
        if (candidateIds.size() <= 500) {
            return fortuneCategoryRepo.page(page, baseQuery.in(FortuneCategoryEntity::getCategoryId, candidateIds));
        }
        List<FortuneCategoryEntity> matched = fortuneCategoryRepo.list(baseQuery).stream()
                .filter(item -> candidateIds.contains(item.getCategoryId()))
                .toList();
        page.setTotal(matched.size());
        long offset = Math.max(0L, (page.getCurrent() - 1L) * page.getSize());
        if (offset >= matched.size()) {
            page.setRecords(List.of());
            return page;
        }
        int fromIndex = (int) offset;
        int toIndex = (int) Math.min(matched.size(), offset + page.getSize());
        page.setRecords(matched.subList(fromIndex, toIndex));
        return page;
    }
}
