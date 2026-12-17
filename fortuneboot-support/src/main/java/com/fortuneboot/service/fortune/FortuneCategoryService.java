package com.fortuneboot.service.fortune;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.tree.AbstractTreeNode;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryModifyCommand;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryEntity;
import com.fortuneboot.domain.query.fortune.FortuneCategoryQuery;
import com.fortuneboot.domain.vo.fortune.FortuneCategoryVo;
import com.fortuneboot.factory.fortune.factory.FortuneCategoryFactory;
import com.fortuneboot.factory.fortune.model.FortuneCategoryModel;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fortuneboot.domain.entity.fortune.FortuneBillExtraEntity;
import com.fortuneboot.repository.fortune.FortuneBillExtraRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRelationRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * @author zhangchi118
 * @date 2025/1/10 18:33
 **/
@Slf4j
@Service
@RequiredArgsConstructor
public class FortuneCategoryService {

    private final FortuneCategoryRepo fortuneCategoryRepo;

    private final FortuneCategoryFactory fortuneCategoryFactory;

    private final FortuneCategoryRelationRepo fortuneCategoryRelationRepository;

    private final FortuneBillExtraRepo fortuneBillExtraRepo;
    public PageDTO<FortuneCategoryVo> getPage(FortuneCategoryQuery query) {
        // 根据是否条件查询选择不同处理逻辑
        if (!query.conditionQuery()) {
            // 无查询条件时直接获取根节点
            // 优化点：复用分页参数，避免重复创建
            IPage<FortuneCategoryEntity> page = fortuneCategoryRepo.page(
                    query.toPage(),
                    query.addQueryCondition()
                            .eq(FortuneCategoryEntity::getParentId, -1L)  // 根节点条件
            );

            // 转换实体为VO对象
            List<FortuneCategoryVo> records = page.getRecords()
                    .stream()
                    .map(FortuneCategoryVo::new)
                    .collect(Collectors.toList());

            // 递归填充子节点
            this.fillChildrenWithCache(records);

            return new PageDTO<>(records, page.getTotal());
        } else {
            // 有查询条件时需要关联查找完整树结构
            // 获取所有符合条件的节点（包括非根节点）
            List<FortuneCategoryEntity> list = fortuneCategoryRepo.list(
                    query.addQueryCondition(Boolean.TRUE)
            );

            // 收集所有命中节点及其沿途祖先节点，避免三级节点命中但二级父节点未命中时建树丢节点
            Map<Long, FortuneCategoryEntity> allNodesById = new LinkedHashMap<>();
            list.forEach(item -> allNodesById.put(item.getCategoryId(), item));

            // 递归查找所有关联的根节点ID（优化点：批量查询代替逐级递归）
            Set<Long> rootIdSet = this.findRootIdsEfficiently(list, allNodesById);

            // 无匹配节点时直接返回空结果，避免 MyBatis-Plus 生成非法的 category_id IN () 条件
            if (CollectionUtils.isEmpty(rootIdSet)) {
                return PageDTO.empty();
            }

            // 根据根节点ID进行分页查询
            Page<FortuneCategoryEntity> result = fortuneCategoryRepo.page(
                    query.toPage(),
                    query.addQueryCondition()
                            .in(FortuneCategoryEntity::getCategoryId, rootIdSet)
            );

            // 构建树形结构（包含命中节点与路径上的中间父节点）
            List<FortuneCategoryVo> forest = this.buildForestWithCache(
                    result.getRecords(),
                    new ArrayList<>(allNodesById.values())
            );

            return new PageDTO<>(forest, result.getTotal());
        }
    }

    /**
     * 高效查找根节点ID集合（优化递归为迭代）
     * @param children 初始子节点列表
     * @return 关联的根节点ID集合
     */
    private Set<Long> findRootIdsEfficiently(List<FortuneCategoryEntity> children,
                                             Map<Long, FortuneCategoryEntity> allNodesById) {
        Set<Long> rootIds = new HashSet<>();
        Set<Long> pendingParentIds = new HashSet<>();

        // 初始处理：直接筛选根节点并收集待处理的父ID
        children.forEach(entity -> {
            if (entity.getParentId() == -1L) {
                rootIds.add(entity.getCategoryId());
            } else {
                pendingParentIds.add(entity.getParentId());
            }
        });

        // 迭代处理父节点直到没有新的父ID（增加 visited 防环保护）
        Set<Long> visitedParentIds = new HashSet<>();
        while (!pendingParentIds.isEmpty()) {
            pendingParentIds.removeIf(id -> !visitedParentIds.add(id));
            if (pendingParentIds.isEmpty()) {
                break;
            }
            // 批量查询父节点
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

    /**
     * 带缓存的树结构构建（减少数据库查询次数）
     * @param rootEntities 根节点实体列表
     * @param allEntities 所有相关实体（包含子节点）
     * @return 构建完成的树结构VO列表
     */
    private List<FortuneCategoryVo> buildForestWithCache(List<FortuneCategoryEntity> rootEntities, List<FortuneCategoryEntity> allEntities) {
        // 创建缓存映射：父ID -> 子节点列表
        Map<Long, List<FortuneCategoryEntity>> childrenCache = allEntities.stream()
                .collect(Collectors.groupingBy(FortuneCategoryEntity::getParentId));

        // 转换根节点为VO
        return rootEntities.stream()
                .map(root -> buildTree(new FortuneCategoryVo(root), childrenCache))
                .collect(Collectors.toList());
    }

    /**
     * 递归构建树结构（使用缓存数据）
     * @param nodeVo 当前节点VO
     * @param childrenCache 子节点缓存
     * @return 构建完成的节点VO
     */
    private FortuneCategoryVo buildTree(FortuneCategoryVo nodeVo, Map<Long, List<FortuneCategoryEntity>> childrenCache) {
        List<FortuneCategoryEntity> childrenEntities = childrenCache.getOrDefault(
                nodeVo.getCategoryId(),
                Collections.emptyList()
        );

        childrenEntities.forEach(childEntity -> {
            FortuneCategoryVo childVo = new FortuneCategoryVo(childEntity);
            nodeVo.addChild(childVo);
            buildTree(childVo, childrenCache);  // 递归构建子树
        });

        return nodeVo;
    }

    /**
     * 带缓存的子节点填充（单次数据库查询）
     * @param parentVos 父节点VO列表
     */
    private void fillChildrenWithCache(List<FortuneCategoryVo> parentVos) {
        if (CollectionUtils.isEmpty(parentVos)) {
            return;
        }
        // 收集所有需要查询的父ID（包括所有层级的）
        Set<Long> allParentIds = new HashSet<>();
        Queue<AbstractTreeNode> queue = new LinkedList<>(parentVos);

        while (!queue.isEmpty()) {
            AbstractTreeNode current = queue.poll();
            allParentIds.add(current.getId());
            if (!CollectionUtils.isEmpty(current.getChildren())) {
                queue.addAll(current.getChildren());
            }
        }
        // 单次批量查询所有子节点
        Map<Long, List<FortuneCategoryEntity>> childrenMap = fortuneCategoryRepo.getByParentIds(new ArrayList<>(allParentIds));

        // 递归填充子节点（使用内存数据）
        this.fillChildrenFromCache(parentVos, childrenMap);
    }

    /**
     * 从缓存映射填充子节点
     * @param parentVos 当前层父节点VO列表
     * @param childrenMap 子节点缓存映射
     */
    private void fillChildrenFromCache(List<FortuneCategoryVo> parentVos, Map<Long, List<FortuneCategoryEntity>> childrenMap) {
        for (FortuneCategoryVo parentVo : parentVos) {
            List<FortuneCategoryEntity> childrenEntities = childrenMap.getOrDefault(
                    parentVo.getCategoryId(),
                    Collections.emptyList()
            );

            List<FortuneCategoryVo> childrenVos = childrenEntities.stream()
                    // 按账本隔离并过滤回收站条目，防止跨账本树注入
                    .filter(e -> Objects.equals(e.getBookId(), parentVo.getBookId()))
                    .filter(e -> !Boolean.TRUE.equals(e.getRecycleBin()))
                    .map(FortuneCategoryVo::new)
                    .collect(Collectors.toList());

            childrenVos.forEach(parentVo::addChild);
            // 递归填充子树
            this.fillChildrenFromCache(childrenVos, childrenMap);
            this.fillChildrenWithCache(childrenVos);
        }
    }

    public List<FortuneCategoryEntity> getList(FortuneCategoryQuery query) {
        return fortuneCategoryRepo.list(query.addQueryCondition());
    }

    public IPage<FortuneCategoryEntity> getListPageApi(FortuneCategoryQuery query) {
        return fortuneCategoryRepo.page(query.toPage(), query.addQueryCondition());
    }

    public List<FortuneCategoryEntity> getEnableCategoryList(Long bookId, Integer billType) {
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
                return fortuneCategoryRepo.getEnableCategoryList(bookId, null);
            }
            default -> {
                return Collections.emptyList();
            }
        }
    }

    public FortuneCategoryModel add(FortuneCategoryAddCommand addCommand) {
        FortuneCategoryModel fortuneCategoryModel = fortuneCategoryFactory.create();
        fortuneCategoryModel.loadAddCommand(addCommand);
        fortuneCategoryModel.checkHeight();
        fortuneCategoryModel.insert();
        return fortuneCategoryModel;
    }

    public void modify(FortuneCategoryModifyCommand modifyCommand) {
        FortuneCategoryModel fortuneCategoryModel = fortuneCategoryFactory.loadById(modifyCommand.getCategoryId());
        fortuneCategoryModel.checkBookId(modifyCommand.getBookId());
        fortuneCategoryModel.checkParentId(modifyCommand.getParentId());
        fortuneCategoryModel.loadModifyCommand(modifyCommand);
        fortuneCategoryModel.updateById();
    }

    public void moveToRecycleBin(Long bookId, Long categoryId) {
        FortuneCategoryModel fortuneCategoryModel = fortuneCategoryFactory.loadById(categoryId);
        fortuneCategoryModel.checkBookId(bookId);
        fortuneCategoryModel.setRecycleBin(Boolean.TRUE);
        fortuneCategoryModel.updateById();
    }

    @Transactional(rollbackFor = Exception.class)
    public void remove(Long bookId, Long categoryId) {
        FortuneCategoryModel fortuneCategoryModel = fortuneCategoryFactory.loadById(categoryId);
        fortuneCategoryModel.checkBookId(bookId);
        Boolean used = fortuneCategoryRelationRepository.existByCategoryId(categoryId);
        boolean usedInExtra = fortuneBillExtraRepo.exists(
                new LambdaQueryWrapper<FortuneBillExtraEntity>()
                        .eq(FortuneBillExtraEntity::getCategoryId, categoryId)
        );
        if (Boolean.TRUE.equals(used) || usedInExtra) {
            throw new ApiException(ErrorCode.Business.CATEGORY_ALREADY_USED);
        }
        fortuneCategoryModel.deleteById();
        List<FortuneCategoryEntity> children = fortuneCategoryRepo.getByParentId(categoryId);
        for (FortuneCategoryEntity child : children) {
            if (Objects.equals(child.getBookId(), bookId)) {
                this.remove(bookId, child.getCategoryId());
            }
        }
    }

    public void putBack(Long bookId, Long categoryId) {
        FortuneCategoryModel fortuneCategoryModel = fortuneCategoryFactory.loadById(categoryId);
        fortuneCategoryModel.checkBookId(bookId);
        fortuneCategoryModel.checkParentInRecycleBin();
        fortuneCategoryModel.setRecycleBin(Boolean.FALSE);
        fortuneCategoryModel.updateById();
    }

    public void enable(Long bookId, Long categoryId) {
        FortuneCategoryModel fortuneCategoryModel = fortuneCategoryFactory.loadById(categoryId);
        fortuneCategoryModel.checkBookId(bookId);
        fortuneCategoryModel.setEnable(Boolean.TRUE);
        fortuneCategoryModel.updateById();
    }

    public void disable(Long bookId, Long categoryId) {
        FortuneCategoryModel fortuneCategoryModel = fortuneCategoryFactory.loadById(categoryId);
        fortuneCategoryModel.checkBookId(bookId);
        fortuneCategoryModel.setEnable(Boolean.FALSE);
        fortuneCategoryModel.updateById();
    }
}
