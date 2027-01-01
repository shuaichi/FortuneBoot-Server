package com.fortuneboot.service.fortune;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneTagAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneTagModifyCommand;
import com.fortuneboot.domain.entity.fortune.FortuneGoodsKeeperEntity;
import com.fortuneboot.domain.entity.fortune.FortuneTagEntity;
import com.fortuneboot.domain.query.fortune.FortuneTagQuery;
import com.fortuneboot.domain.vo.fortune.FortuneTagVo;
import com.fortuneboot.factory.fortune.factory.FortuneTagFactory;
import com.fortuneboot.factory.fortune.model.FortuneTagModel;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneGoodsKeeperRepo;
import com.fortuneboot.repository.fortune.FortuneTagRelationRepo;
import com.fortuneboot.repository.fortune.FortuneTagRepo;
import com.fortuneboot.service.fortune.order.FinanceOrderReferenceGuard;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillReferenceGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * 账本标签服务
 *
 * @author zhangchi118
 * @date 2024/12/11 16:13
 **/
@Slf4j
@Service
@RequiredArgsConstructor
public class FortuneTagService {

    private final FortuneTagRepo fortuneTagRepo;

    private final FortuneTagFactory fortuneTagFactory;

    private final FortuneTagRelationRepo fortuneTagRelationRepo;

    private final FortuneGoodsKeeperRepo fortuneGoodsKeeperRepo;

    private final FortuneRecurringBillReferenceGuard recurringBillReferenceGuard;

    @Autowired(required = false)
    private FortuneBookRepo fortuneBookRepo;

    @Autowired(required = false)
    private FinanceOrderReferenceGuard financeOrderReferenceGuard;

    @Autowired(required = false)
    private TransactionTemplate transactionTemplate;

    private <T> T executeWithBookGroupLock(Long bookId, Supplier<T> action) {
        FortuneBookEntity preBook = (fortuneBookRepo != null && bookId != null) ? fortuneBookRepo.getById(bookId) : null;
        Long preGroupId = preBook == null ? null : preBook.getGroupId();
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

    public PageDTO<FortuneTagVo> getPage(FortuneTagQuery query) {
        if (Boolean.TRUE.equals(query.getRecycleBin())) {
            return this.getRecycleBinPage(query);
        }
        if (!query.conditionQuery()) {
            IPage<FortuneTagEntity> page = fortuneTagRepo.page(
                    query.toPage(),
                    query.addQueryCondition().eq(FortuneTagEntity::getParentId, -1L)
            );

            List<FortuneTagVo> records = page.getRecords()
                    .stream()
                    .map(FortuneTagVo::new)
                    .collect(Collectors.toList());

            this.fillChildrenWithCache(records, false);

            return new PageDTO<>(records, page.getTotal());
        } else {
            List<FortuneTagEntity> list = fortuneTagRepo.list(query.addQueryCondition(Boolean.TRUE));

            Map<Long, FortuneTagEntity> allNodesById = new LinkedHashMap<>();
            list.forEach(item -> allNodesById.put(item.getTagId(), item));

            Set<Long> rootIdSet = this.findRootIdsEfficiently(list, allNodesById);

            if (CollectionUtils.isEmpty(rootIdSet)) {
                return PageDTO.empty();
            }

            IPage<FortuneTagEntity> result = pageByCandidateTagIds(
                    query.toPage(), query.addQueryCondition(), rootIdSet);

            List<FortuneTagVo> forest = this.buildForestWithCache(result.getRecords(), new ArrayList<>(allNodesById.values()));

            return new PageDTO<>(forest, result.getTotal());
        }
    }

    private Set<Long> findRootIdsEfficiently(List<FortuneTagEntity> children,
                                             Map<Long, FortuneTagEntity> allNodesById) {
        Set<Long> rootIds = new HashSet<>();
        Set<Long> pendingParentIds = new HashSet<>();

        children.forEach(entity -> {
            if (entity.getParentId() == -1L) {
                rootIds.add(entity.getTagId());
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
            List<FortuneTagEntity> parents = fortuneTagRepo.getByIds(new ArrayList<>(pendingParentIds));
            pendingParentIds.clear();

            parents.forEach(parent -> {
                allNodesById.putIfAbsent(parent.getTagId(), parent);
                if (parent.getParentId() == -1L) {
                    rootIds.add(parent.getTagId());
                } else {
                    pendingParentIds.add(parent.getParentId());
                }
            });
        }

        return rootIds;
    }

    private PageDTO<FortuneTagVo> getRecycleBinPage(FortuneTagQuery query) {
        List<FortuneTagEntity> allRecycled = fortuneTagRepo.list(query.addQueryCondition(Boolean.FALSE));
        if (CollectionUtils.isEmpty(allRecycled)) {
            return PageDTO.empty();
        }
        Map<Long, FortuneTagEntity> recycledById = allRecycled.stream()
                .collect(Collectors.toMap(FortuneTagEntity::getTagId, e -> e, (a, b) -> a, LinkedHashMap::new));

        Map<Long, FortuneTagEntity> visibleNodesById;
        Set<Long> topRecycledRootIds;
        if (Boolean.TRUE.equals(query.conditionQuery())) {
            List<FortuneTagEntity> matched = fortuneTagRepo.list(query.addQueryCondition(Boolean.TRUE));
            if (CollectionUtils.isEmpty(matched)) {
                return PageDTO.empty();
            }
            visibleNodesById = new LinkedHashMap<>();
            topRecycledRootIds = new LinkedHashSet<>();
            for (FortuneTagEntity item : matched) {
                visibleNodesById.put(item.getTagId(), item);
                FortuneTagEntity cursor = item;
                Set<Long> visited = new HashSet<>();
                while (cursor.getParentId() != null
                        && cursor.getParentId() != -1L
                        && recycledById.containsKey(cursor.getParentId())
                        && visited.add(cursor.getTagId())) {
                    FortuneTagEntity parent = recycledById.get(cursor.getParentId());
                    visibleNodesById.putIfAbsent(parent.getTagId(), parent);
                    cursor = parent;
                }
                topRecycledRootIds.add(cursor.getTagId());
            }
        } else {
            visibleNodesById = recycledById;
            topRecycledRootIds = allRecycled.stream()
                    .filter(e -> e.getParentId() == null
                            || e.getParentId() == -1L
                            || !recycledById.containsKey(e.getParentId()))
                    .map(FortuneTagEntity::getTagId)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        }

        if (CollectionUtils.isEmpty(topRecycledRootIds)) {
            return PageDTO.empty();
        }

        IPage<FortuneTagEntity> rootPage = pageByCandidateTagIds(
                query.toPage(), query.addQueryCondition(Boolean.FALSE), topRecycledRootIds);
        List<FortuneTagVo> forest = this.buildForestWithCache(
                rootPage.getRecords(),
                new ArrayList<>(visibleNodesById.values())
        );
        return new PageDTO<>(forest, rootPage.getTotal());
    }

    private List<FortuneTagVo> buildForestWithCache(List<FortuneTagEntity> rootEntities, List<FortuneTagEntity> allEntities) {
        Map<Long, List<FortuneTagEntity>> childrenCache = allEntities.stream()
                .collect(Collectors.groupingBy(e -> Objects.requireNonNullElse(e.getParentId(), -1L)));

        return rootEntities.stream()
                .map(root -> buildTree(new FortuneTagVo(root), childrenCache))
                .collect(Collectors.toList());
    }

    private FortuneTagVo buildTree(FortuneTagVo nodeVo, Map<Long, List<FortuneTagEntity>> childrenCache) {
        List<FortuneTagEntity> childrenEntities = childrenCache.getOrDefault(
                nodeVo.getTagId(),
                Collections.emptyList()
        );

        childrenEntities.forEach(childEntity -> {
            FortuneTagVo childVo = new FortuneTagVo(childEntity);
            nodeVo.addChild(childVo);
            buildTree(childVo, childrenCache);
        });

        return nodeVo;
    }

    private void fillChildrenWithCache(List<FortuneTagVo> parentVos, boolean recycleBin) {
        if (CollectionUtils.isEmpty(parentVos)) {
            return;
        }
        List<Long> parentIds = parentVos.stream()
                .map(FortuneTagVo::getTagId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (parentIds.isEmpty()) {
            return;
        }
        Map<Long, List<FortuneTagEntity>> childrenMap = fortuneTagRepo.getByParentIds(parentIds);
        List<FortuneTagVo> nextLevel = new ArrayList<>();
        for (FortuneTagVo parentVo : parentVos) {
            List<FortuneTagEntity> childrenEntities = childrenMap.getOrDefault(
                    parentVo.getTagId(),
                    Collections.emptyList()
            );
            List<FortuneTagVo> childrenVos = childrenEntities.stream()
                    .filter(e -> Objects.equals(e.getBookId(), parentVo.getBookId()))
                    .filter(e -> Objects.equals(Boolean.TRUE.equals(e.getRecycleBin()), recycleBin))
                    .map(FortuneTagVo::new)
                    .toList();
            childrenVos.forEach(parentVo::addChild);
            nextLevel.addAll(childrenVos);
        }
        if (!nextLevel.isEmpty()) {
            this.fillChildrenWithCache(nextLevel, recycleBin);
        }
    }

    public List<FortuneTagEntity> getList(FortuneTagQuery query) {
        return fortuneTagRepo.list(query.addQueryCondition());
    }

    public IPage<FortuneTagEntity> getListPage(FortuneTagQuery query) {
        return fortuneTagRepo.page(query.toPage(), query.addQueryCondition());
    }

    public List<FortuneTagEntity> getEnableList(Long bookId, Integer billType) {
        if (billType == null) {
            return fortuneTagRepo.getEnableTagList(bookId, null);
        }
        BillTypeEnum billTypeEnum = BillTypeEnum.getByValue(billType);
        if (billTypeEnum == null) {
            return Collections.emptyList();
        }
        return switch (billTypeEnum) {
            case EXPENSE, LOSS, ADVANCE, LOAN_OUT, LOAN_REPAY, REFUND ->
                    fortuneTagRepo.getEnableTagList(bookId, BillTypeEnum.EXPENSE.getValue());
            case INCOME, PROFIT, REIMBURSE, LOAN_RECOVER, LOAN_IN ->
                    fortuneTagRepo.getEnableTagList(bookId, BillTypeEnum.INCOME.getValue());
            case TRANSFER ->
                    fortuneTagRepo.getEnableTagList(bookId, BillTypeEnum.TRANSFER.getValue());
            default -> Collections.emptyList();
        };
    }

    public FortuneTagModel add(FortuneTagAddCommand addCommand) {
        return executeWithBookGroupLock(addCommand.getBookId(), () -> {
            FortuneTagModel fortuneTagModel = fortuneTagFactory.create();
            fortuneTagModel.loadAddCommand(addCommand);
            fortuneTagModel.checkTagExist();
            fortuneTagModel.checkHeight();
            if (!Boolean.FALSE.equals(fortuneTagModel.getEnable())) {
                fortuneTagModel.checkParentDisabled();
            }
            fortuneTagModel.insert();
            return fortuneTagModel;
        });
    }

    public void modify(FortuneTagModifyCommand modifyCommand) {
        executeWithBookGroupLock(modifyCommand.getBookId(), () -> {
            FortuneTagModel fortuneTagModel = fortuneTagFactory.loadById(modifyCommand.getTagId());
            fortuneTagModel.checkBookId(modifyCommand.getBookId());
            fortuneTagModel.checkParentId(modifyCommand.getParentId());
            Boolean previousEnable = fortuneTagModel.getEnable();
            if (Boolean.TRUE.equals(modifyCommand.getEnable())
                    && (!Boolean.TRUE.equals(previousEnable) || !Boolean.TRUE.equals(fortuneTagModel.getRecycleBin()))) {
                fortuneTagModel.checkParentInRecycleBin();
                fortuneTagModel.checkParentDisabled();
            }
            fortuneTagModel.loadModifyCommand(modifyCommand);
            fortuneTagModel.checkTagExist();
            fortuneTagModel.updateById();
            if (Objects.isNull(fortuneTagModel.getIcon())
                    || Objects.isNull(fortuneTagModel.getSort())
                    || Objects.isNull(fortuneTagModel.getRemark())) {
                fortuneTagRepo.update(null, new LambdaUpdateWrapper<FortuneTagEntity>()
                        .eq(FortuneTagEntity::getTagId, fortuneTagModel.getTagId())
                        .set(Objects.isNull(fortuneTagModel.getIcon()), FortuneTagEntity::getIcon, null)
                        .set(Objects.isNull(fortuneTagModel.getSort()), FortuneTagEntity::getSort, null)
                        .set(Objects.isNull(fortuneTagModel.getRemark()), FortuneTagEntity::getRemark, null));
            }
            if (Boolean.FALSE.equals(modifyCommand.getEnable()) && !Boolean.FALSE.equals(previousEnable)) {
                List<Long> cascadeIds = collectSameBookSubtreeIds(
                        fortuneTagModel.getBookId(), fortuneTagModel.getTagId());
                updateTagEnableInBatches(fortuneTagModel.getBookId(), cascadeIds, Boolean.FALSE);
            }
            return null;
        });
    }

    public void moveToRecycleBin(Long bookId, Long tagId) {
        executeWithBookGroupLock(bookId, () -> {
            FortuneTagModel fortuneTagModel = fortuneTagFactory.loadById(tagId);
            fortuneTagModel.checkBookId(bookId);
            List<Long> cascadeIds = collectSameBookSubtreeIds(bookId, tagId);
            for (int start = 0; start < cascadeIds.size(); start += 500) {
                List<Long> chunk = cascadeIds.subList(start, Math.min(start + 500, cascadeIds.size()));
                fortuneTagRepo.update(null, new LambdaUpdateWrapper<FortuneTagEntity>()
                        .eq(FortuneTagEntity::getBookId, bookId)
                        .in(FortuneTagEntity::getTagId, chunk)
                        .set(FortuneTagEntity::getRecycleBin, Boolean.TRUE));
            }
            log.info("[标签管理] 标签移入回收站（含子孙级联）, bookId={}, rootTagId={}, cascadedIds={}",
                    bookId, tagId, cascadeIds);
            return null;
        });
    }

    private List<Long> collectSameBookSubtreeIds(Long bookId, Long rootTagId) {
        Set<Long> visited = new LinkedHashSet<>();
        visited.add(rootTagId);
        List<Long> frontier = List.of(rootTagId);
        while (!frontier.isEmpty()) {
            Map<Long, List<FortuneTagEntity>> childrenMap = fortuneTagRepo.getByParentIds(frontier);
            List<Long> nextFrontier = new ArrayList<>();
            for (List<FortuneTagEntity> children : childrenMap.values()) {
                for (FortuneTagEntity child : children) {
                    if (Objects.equals(child.getBookId(), bookId) && visited.add(child.getTagId())) {
                        nextFrontier.add(child.getTagId());
                    }
                }
            }
            frontier = nextFrontier;
        }
        return new ArrayList<>(visited);
    }

    public void remove(Long bookId, Long tagId) {
        // 事务外预读 groupId，写事务首条 SQL 先锁分组，消除与并发记账/归物绑定标签之间的引用悬空竞态
        executeWithBookGroupLock(bookId, () -> {
            removeSubtreeLocked(bookId, tagId);
            return null;
        });
    }

    private void removeSubtreeLocked(Long bookId, Long tagId) {
        FortuneTagModel fortuneTagModel = fortuneTagFactory.loadById(tagId);
        fortuneTagModel.checkBookId(bookId);
        Boolean used = fortuneTagRelationRepo.existByTagId(tagId);
        boolean usedInGoodsKeeper = fortuneGoodsKeeperRepo.exists(
                new LambdaQueryWrapper<FortuneGoodsKeeperEntity>()
                        .eq(FortuneGoodsKeeperEntity::getTagId, tagId)
        );
        if (Boolean.TRUE.equals(used) || usedInGoodsKeeper) {
            throw new ApiException(ErrorCode.Business.TAG_ALREADY_USED);
        }
        recurringBillReferenceGuard.ensureTagNotReferenced(bookId, tagId);
        fortuneTagModel.deleteById();
        List<FortuneTagEntity> children = fortuneTagRepo.getByParentId(tagId);
        for (FortuneTagEntity child : children) {
            if (Objects.equals(child.getBookId(), bookId)) {
                this.removeSubtreeLocked(bookId, child.getTagId());
            }
        }
    }

    public void putBack(Long bookId, Long tagId) {
        executeWithBookGroupLock(bookId, () -> {
            FortuneTagModel fortuneTagModel = fortuneTagFactory.loadById(tagId);
            fortuneTagModel.checkBookId(bookId);
            fortuneTagModel.checkParentInRecycleBin();
            fortuneTagModel.setRecycleBin(Boolean.FALSE);
            fortuneTagModel.updateById();
            log.info("[标签管理] 标签移出回收站, bookId={}, tagId={}", bookId, tagId);
            return null;
        });
    }

    public void canExpense(Long bookId, Long tagId) {
        executeWithBookGroupLock(bookId, () -> {
            FortuneTagModel fortuneTagModel = fortuneTagFactory.loadById(tagId);
            fortuneTagModel.checkBookId(bookId);
            fortuneTagModel.setCanExpense(Boolean.TRUE);
            fortuneTagModel.updateById();
            return null;
        });
    }

    public void cannotExpense(Long bookId, Long tagId) {
        executeWithBookGroupLock(bookId, () -> {
            FortuneTagModel fortuneTagModel = fortuneTagFactory.loadById(tagId);
            fortuneTagModel.checkBookId(bookId);
            fortuneTagModel.setCanExpense(Boolean.FALSE);
            fortuneTagModel.updateById();
            return null;
        });
    }

    public void canIncome(Long bookId, Long tagId) {
        executeWithBookGroupLock(bookId, () -> {
            FortuneTagModel fortuneTagModel = fortuneTagFactory.loadById(tagId);
            fortuneTagModel.checkBookId(bookId);
            fortuneTagModel.setCanIncome(Boolean.TRUE);
            fortuneTagModel.updateById();
            return null;
        });
    }

    public void cannotIncome(Long bookId, Long tagId) {
        executeWithBookGroupLock(bookId, () -> {
            FortuneTagModel fortuneTagModel = fortuneTagFactory.loadById(tagId);
            fortuneTagModel.checkBookId(bookId);
            fortuneTagModel.setCanIncome(Boolean.FALSE);
            fortuneTagModel.updateById();
            return null;
        });
    }

    public void canTransfer(Long bookId, Long tagId) {
        executeWithBookGroupLock(bookId, () -> {
            FortuneTagModel fortuneTagModel = fortuneTagFactory.loadById(tagId);
            fortuneTagModel.checkBookId(bookId);
            fortuneTagModel.setCanTransfer(Boolean.TRUE);
            fortuneTagModel.updateById();
            return null;
        });
    }

    public void cannotTransfer(Long bookId, Long tagId) {
        executeWithBookGroupLock(bookId, () -> {
            FortuneTagModel fortuneTagModel = fortuneTagFactory.loadById(tagId);
            fortuneTagModel.checkBookId(bookId);
            fortuneTagModel.setCanTransfer(Boolean.FALSE);
            fortuneTagModel.updateById();
            return null;
        });
    }

    public void enable(Long bookId, Long tagId) {
        executeWithBookGroupLock(bookId, () -> {
            FortuneTagModel fortuneTagModel = fortuneTagFactory.loadById(tagId);
            fortuneTagModel.checkBookId(bookId);
            fortuneTagModel.checkParentInRecycleBin();
            fortuneTagModel.checkParentDisabled();
            fortuneTagModel.setEnable(Boolean.TRUE);
            fortuneTagModel.updateById();
            log.info("[标签管理] 启用标签, bookId={}, tagId={}", bookId, tagId);
            return null;
        });
    }

    public void disable(Long bookId, Long tagId) {
        executeWithBookGroupLock(bookId, () -> {
            FortuneTagModel fortuneTagModel = fortuneTagFactory.loadById(tagId);
            fortuneTagModel.checkBookId(bookId);
            List<Long> cascadeIds = collectSameBookSubtreeIds(bookId, tagId);
            updateTagEnableInBatches(bookId, cascadeIds, Boolean.FALSE);
            log.info("[标签管理] 停用标签（含子孙级联）, bookId={}, rootTagId={}, cascadedIds={}",
                    bookId, tagId, cascadeIds);
            return null;
        });
    }

    private void updateTagEnableInBatches(Long bookId, List<Long> tagIds, Boolean enable) {
        for (int start = 0; start < tagIds.size(); start += 500) {
            List<Long> chunk = tagIds.subList(start, Math.min(start + 500, tagIds.size()));
            fortuneTagRepo.update(null, new LambdaUpdateWrapper<FortuneTagEntity>()
                    .eq(FortuneTagEntity::getBookId, bookId)
                    .in(FortuneTagEntity::getTagId, chunk)
                    .set(FortuneTagEntity::getEnable, enable));
        }
    }

    private IPage<FortuneTagEntity> pageByCandidateTagIds(com.baomidou.mybatisplus.extension.plugins.pagination.Page<FortuneTagEntity> page,
                                                          LambdaQueryWrapper<FortuneTagEntity> baseQuery,
                                                          Set<Long> candidateIds) {
        if (candidateIds.size() <= 500) {
            return fortuneTagRepo.page(page, baseQuery.in(FortuneTagEntity::getTagId, candidateIds));
        }
        List<FortuneTagEntity> matched = fortuneTagRepo.list(baseQuery).stream()
                .filter(item -> candidateIds.contains(item.getTagId()))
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
