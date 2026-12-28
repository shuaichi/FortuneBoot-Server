package com.fortuneboot.service.fortune;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.bo.fortune.*;
import com.fortuneboot.domain.bo.fortune.tenplate.BookTemplateBo;
import com.fortuneboot.domain.bo.fortune.tenplate.CategoryTemplateBo;
import com.fortuneboot.domain.bo.fortune.tenplate.PayeeTemplateBo;
import com.fortuneboot.domain.bo.fortune.tenplate.TagTemplateBo;
import com.fortuneboot.domain.command.fortune.*;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGoodsKeeperEntity;
import com.fortuneboot.domain.query.fortune.FortuneBookQuery;
import com.fortuneboot.domain.vo.fortune.FortuneBookVo;
import com.fortuneboot.factory.fortune.factory.FortuneBookFactory;
import com.fortuneboot.factory.fortune.factory.FortuneGroupFactory;
import com.fortuneboot.factory.fortune.model.FortuneBookModel;
import com.fortuneboot.factory.fortune.model.FortuneCategoryModel;
import com.fortuneboot.factory.fortune.model.FortuneGroupModel;
import com.fortuneboot.factory.fortune.model.FortuneTagModel;
import com.fortuneboot.repository.fortune.*;
import com.fortuneboot.service.fortune.order.FinanceOrderReferenceGuard;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 账本service
 *
 * @author zhangchi118
 * @date 2024/11/29 15:50
 **/
@Slf4j
@Service
@RequiredArgsConstructor
public class FortuneBookService {

    private final FortuneBookFactory fortuneBookFactory;

    private final FortuneBookRepo fortuneBookRepo;

    private final FortuneGroupFactory fortuneGroupFactory;

    private final ApplicationScopeBo applicationScopeBo;

    private final FortuneTagService fortuneTagService;

    private final FortuneTagRepo fortuneTagRepo;

    private final FortuneCategoryService fortuneCategoryService;

    private final FortunePayeeService fortunePayeeService;

    private final FortuneCategoryRepo fortuneCategoryRepo;

    private final FortunePayeeRepo fortunePayeeRepo;

    private final FortuneBillService fortuneBillService;

    private final FortuneBillRepo fortuneBillRepo;

    private final FortuneAccountRepo fortuneAccountRepo;

    private final FinanceOrderReferenceGuard financeOrderReferenceGuard;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.fortuneboot.service.fortune.deposit.DepositReferenceGuard depositReferenceGuard;
    private final TransactionTemplate transactionTemplate;

    private final FortuneMemberRepo fortuneMemberRepo;

    private final FortuneGoodsKeeperRepo fortuneGoodsKeeperRepo;

    private final FortuneFileRepo fortuneFileRepo;

    private final FortuneRecurringBillService fortuneRecurringBillService;

    public PageDTO<FortuneBookVo> getPage(FortuneBookQuery query) {
        IPage<FortuneBookEntity> page = fortuneBookRepo.page(query.toPage(), query.addQueryCondition());

        List<Long> accountIds = page.getRecords().stream()
                .flatMap(vo -> Stream.of(
                        vo.getDefaultExpenseAccountId(),
                        vo.getDefaultIncomeAccountId(),
                        vo.getDefaultTransferOutAccountId(),
                        vo.getDefaultTransferInAccountId()
                ))
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        // 如果没有设置账户，直接返回
        if (CollectionUtils.isEmpty(accountIds)) {
            return new PageDTO<>(
                    page.getRecords().stream().map(FortuneBookVo::new).toList(),
                    page.getTotal()
            );
        }

        // 补充账户信息
        List<FortuneAccountEntity> accountList = fortuneAccountRepo.getByIds(accountIds);
        Map<Long, FortuneAccountEntity> accountMap = accountList.stream()
                .collect(Collectors.toMap(FortuneAccountEntity::getAccountId, Function.identity()));
        List<FortuneBookVo> records = page.getRecords().stream()
                .map(item -> new FortuneBookVo(item, accountMap)).toList();
        return new PageDTO<>(records, page.getTotal());
    }

    public List<FortuneBookEntity> getEnableBookList(Long groupId) {
        return fortuneBookRepo.getEnableBookList(groupId);
    }

    private void validateDefaultAccountsBelongToGroup(Long groupId, Long... accountIds) {
        for (Long accountId : accountIds) {
            if (Objects.isNull(accountId)) {
                continue;
            }
            FortuneAccountEntity account = fortuneAccountRepo.getById(accountId);
            if (account == null || !Objects.equals(account.getGroupId(), groupId)) {
                throw new ApiException(ErrorCode.Business.ACCOUNT_NOT_MATCH_GROUP);
            }
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public FortuneBookModel add(FortuneBookAddCommand bookAddCommand) {
        bookAddCommand.setDefaultCurrency(
                FortuneCurrencyValidator.normalizeAndValidate(bookAddCommand.getDefaultCurrency(), applicationScopeBo));
        this.validateDefaultAccountsBelongToGroup(
                bookAddCommand.getGroupId(),
                bookAddCommand.getDefaultExpenseAccountId(),
                bookAddCommand.getDefaultIncomeAccountId(),
                bookAddCommand.getDefaultTransferOutAccountId(),
                bookAddCommand.getDefaultTransferInAccountId()
        );
        // 创建账本模型并插入
        FortuneBookModel fortuneBookModel = fortuneBookFactory.create();
        fortuneBookModel.loadAddCommand(bookAddCommand);
        fortuneBookModel.setEnable(Boolean.TRUE);

        // 校验是否使用模板
        if (Objects.isNull(bookAddCommand.getBookTemplate())) {
            fortuneBookModel.insert();
            log.info("[账本管理] 新增空白账本成功, groupId={}, bookId={}, bookName={}, currency={}",
                    fortuneBookModel.getGroupId(), fortuneBookModel.getBookId(),
                    fortuneBookModel.getBookName(), fortuneBookModel.getDefaultCurrency());
            return fortuneBookModel;
        }
        // 获取模板并提前处理备注
        BookTemplateBo bookTemplateBo = getBookTemplate(bookAddCommand);
        if (Objects.nonNull(bookTemplateBo) && StringUtils.isBlank(fortuneBookModel.getRemark())) {
            fortuneBookModel.setRemark(bookTemplateBo.getRemark());
        }
        fortuneBookModel.insert();

        // 处理模板数据（当模板存在时）
        if (Objects.nonNull(bookTemplateBo)) {
            processTagTemplates(fortuneBookModel, bookTemplateBo.getTagList());
            processCategoryTemplates(fortuneBookModel, bookTemplateBo.getCategoryList());
            processPayeeTemplates(fortuneBookModel, bookTemplateBo.getPayeeList());
            log.info("[账本管理] 基于模板新增账本成功, groupId={}, bookId={}, bookName={}, templateId={}, currency={}",
                    fortuneBookModel.getGroupId(), fortuneBookModel.getBookId(),
                    fortuneBookModel.getBookName(), bookAddCommand.getBookTemplate(),
                    fortuneBookModel.getDefaultCurrency());
        } else {
            log.warn("[账本管理] 未匹配到指定账本模板，仅创建基础账本, groupId={}, bookId={}, requestedTemplateId={}",
                    fortuneBookModel.getGroupId(), fortuneBookModel.getBookId(), bookAddCommand.getBookTemplate());
        }

        return fortuneBookModel;
    }

    private BookTemplateBo getBookTemplate(FortuneBookAddCommand command) {
        return applicationScopeBo.getBookTemplateBoList().stream()
                .filter(item -> Objects.equals(item.getBookTemplateId(), command.getBookTemplate()))
                .findFirst()
                .orElse(null);
    }

    private void processTagTemplates(FortuneBookModel book, List<TagTemplateBo> tagTemplates) {
        Map<String, Long> nameToIdMap = new HashMap<>();
        tagTemplates.forEach(template -> {
            FortuneTagAddCommand command = new FortuneTagAddCommand();
            BeanUtil.copyProperties(template, command);
            command.setEnable(Boolean.TRUE);
            command.setBookId(book.getBookId());
            resolveParentId(command, template.getParentId(), nameToIdMap,
                    id -> getTagNameById(tagTemplates, id));

            FortuneTagModel model = fortuneTagService.add(command);
            nameToIdMap.put(template.getTagName(), model.getTagId());
        });
    }

    private void processCategoryTemplates(FortuneBookModel book, List<CategoryTemplateBo> categoryTemplates) {
        Map<String, Long> nameToIdMap = new HashMap<>();
        categoryTemplates.forEach(template -> {
            FortuneCategoryAddCommand command = new FortuneCategoryAddCommand();
            BeanUtil.copyProperties(template, command);
            command.setEnable(Boolean.TRUE);
            command.setBookId(book.getBookId());
            resolveParentId(command, template.getParentId(), nameToIdMap,
                    id -> getCategoryNameById(categoryTemplates, id));

            FortuneCategoryModel model = fortuneCategoryService.add(command);
            nameToIdMap.put(template.getCategoryName(), model.getCategoryId());
        });
    }

    private void processPayeeTemplates(FortuneBookModel book, List<PayeeTemplateBo> payeeTemplates) {
        payeeTemplates.forEach(template -> {
            FortunePayeeAddCommand command = new FortunePayeeAddCommand();
            BeanUtil.copyProperties(template, command);
            command.setEnable(Boolean.TRUE);
            command.setBookId(book.getBookId());
            fortunePayeeService.add(command);
        });
    }

    private void resolveParentId(Object command, Long originalParentId,
                                 Map<String, Long> nameToIdMap,
                                 Function<Long, String> nameResolver) {
        try {
            if (Objects.isNull(originalParentId)) {
                command.getClass().getMethod("setParentId", Long.class).invoke(command, -1L);
            } else {
                String parentName = nameResolver.apply(originalParentId);
                Long newParentId = nameToIdMap.getOrDefault(parentName, -1L);
                command.getClass().getMethod("setParentId", Long.class).invoke(command, newParentId);
            }
        } catch (Exception e) {
            throw new RuntimeException("Error setting parent ID", e);
        }
    }

    private String getTagNameById(List<TagTemplateBo> tags, Long id) {
        return tags.stream()
                .filter(t -> Objects.equals(t.getTagId(), id))
                .findFirst()
                .map(TagTemplateBo::getTagName)
                .orElse(null);
    }

    private String getCategoryNameById(List<CategoryTemplateBo> categories, Long id) {
        return categories.stream()
                .filter(c -> Objects.equals(c.getCategoryId(), id))
                .findFirst()
                .map(CategoryTemplateBo::getCategoryName)
                .orElse(null);
    }

    @Transactional(rollbackFor = Exception.class)
    public void modify(FortuneBookModifyCommand bookModifyCommand) {
        bookModifyCommand.setDefaultCurrency(
                FortuneCurrencyValidator.normalizeAndValidate(bookModifyCommand.getDefaultCurrency(), applicationScopeBo));
        // 事务首条 SQL 先锁分组，避免 MySQL REPEATABLE READ 提前生成旧 ReadView 导致漏判并发新增账单/单据
        financeOrderReferenceGuard.lockGroupScope(bookModifyCommand.getGroupId());
        FortuneBookModel fortuneBookModel = fortuneBookFactory.loadById(bookModifyCommand.getBookId());
        fortuneBookModel.checkGroupId(bookModifyCommand.getGroupId());
        if (StringUtils.isNotBlank(bookModifyCommand.getDefaultCurrency())
                && !StringUtils.equalsIgnoreCase(fortuneBookModel.getDefaultCurrency(), bookModifyCommand.getDefaultCurrency())) {
            financeOrderReferenceGuard.ensureBookHasNoOrderHistory(bookModifyCommand.getBookId());
            if (depositReferenceGuard != null) {
                depositReferenceGuard.ensureBookHasNoDepositHistory(bookModifyCommand.getBookId());
            }
            boolean hasBills = fortuneBillRepo.exists(new LambdaQueryWrapper<FortuneBillEntity>()
                    .eq(FortuneBillEntity::getBookId, bookModifyCommand.getBookId()));
            if (hasBills) {
                throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION);
            }
        }
        this.validateDefaultAccountsBelongToGroup(
                fortuneBookModel.getGroupId(),
                bookModifyCommand.getDefaultExpenseAccountId(),
                bookModifyCommand.getDefaultIncomeAccountId(),
                bookModifyCommand.getDefaultTransferOutAccountId(),
                bookModifyCommand.getDefaultTransferInAccountId()
        );
        fortuneBookModel.loadModifyCommand(bookModifyCommand);
        fortuneBookModel.checkNotInRecycleBin();
        fortuneBookModel.updateById();
        if (Objects.isNull(fortuneBookModel.getDefaultExpenseAccountId())
                || Objects.isNull(fortuneBookModel.getDefaultIncomeAccountId())
                || Objects.isNull(fortuneBookModel.getDefaultTransferOutAccountId())
                || Objects.isNull(fortuneBookModel.getDefaultTransferInAccountId())
                || Objects.isNull(fortuneBookModel.getSort())
                || Objects.isNull(fortuneBookModel.getRemark())) {
            fortuneBookRepo.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<FortuneBookEntity>()
                    .eq(FortuneBookEntity::getBookId, fortuneBookModel.getBookId())
                    .set(Objects.isNull(fortuneBookModel.getDefaultExpenseAccountId()), FortuneBookEntity::getDefaultExpenseAccountId, null)
                    .set(Objects.isNull(fortuneBookModel.getDefaultIncomeAccountId()), FortuneBookEntity::getDefaultIncomeAccountId, null)
                    .set(Objects.isNull(fortuneBookModel.getDefaultTransferOutAccountId()), FortuneBookEntity::getDefaultTransferOutAccountId, null)
                    .set(Objects.isNull(fortuneBookModel.getDefaultTransferInAccountId()), FortuneBookEntity::getDefaultTransferInAccountId, null)
                    .set(Objects.isNull(fortuneBookModel.getSort()), FortuneBookEntity::getSort, null)
                    .set(Objects.isNull(fortuneBookModel.getRemark()), FortuneBookEntity::getRemark, ""));
        }
    }

    public void remove(Long bookId) {
        // 【工程陷阱说明 / 防误报】：事务外预读 groupId，进入写事务后首条 SQL 即执行 lockGroupScope，避免 MySQL RR 陈旧快照读
        Long preGroupId = fortuneBookFactory.loadById(bookId).getGroupId();
        transactionTemplate.executeWithoutResult(status -> {
            financeOrderReferenceGuard.lockGroupScope(preGroupId);
            FortuneBookModel fortuneBookModel = fortuneBookFactory.loadById(bookId);
            fortuneBookModel.checkGroupId(preGroupId);
            fortuneBookModel.checkRemoveDefault(fortuneGroupFactory.loadById(fortuneBookModel.getGroupId()));
            financeOrderReferenceGuard.ensureBookHasNoOrderHistory(bookId);
            if (depositReferenceGuard != null) {
                depositReferenceGuard.ensureBookHasNoDepositHistory(bookId);
            }
            // 先删除并回滚账单余额（需在删除账本前完成，以便回滚上下文加载账本）
            fortuneBillService.removeByBookId(bookId);
            fortuneBookModel.deleteById();
            fortuneTagRepo.removeByBookId(bookId);
            fortuneCategoryRepo.removeByBookId(bookId);
            fortunePayeeRepo.removeByBookId(bookId);
            fortuneMemberRepo.removeByBookId(bookId);
            removeGoodsKeepersAndAttachmentsByBookIds(List.of(bookId));
            fortuneRecurringBillService.removeByBookIds(List.of(bookId));
            log.info("[账本管理] 账本及关联档案已完整删除, groupId={}, bookId={}", fortuneBookModel.getGroupId(), bookId);
        });
    }

    private void removeGoodsKeepersAndAttachmentsByBookIds(List<Long> bookIds) {
        if (CollectionUtils.isEmpty(bookIds)) {
            return;
        }
        List<FortuneGoodsKeeperEntity> keepers = new java.util.ArrayList<>();
        for (int start = 0; start < bookIds.size(); start += 500) {
            List<Long> chunk = bookIds.subList(start, Math.min(start + 500, bookIds.size()));
            keepers.addAll(fortuneGoodsKeeperRepo.list(
                    new LambdaQueryWrapper<FortuneGoodsKeeperEntity>()
                            .select(FortuneGoodsKeeperEntity::getGoodsKeeperId)
                            .in(FortuneGoodsKeeperEntity::getBookId, chunk)));
        }
        if (CollectionUtils.isNotEmpty(keepers)) {
            List<Long> keeperIds = keepers.stream()
                    .map(FortuneGoodsKeeperEntity::getGoodsKeeperId)
                    .filter(Objects::nonNull)
                    .toList();
            fortuneFileRepo.removeByGoodsKeeperIds(keeperIds);
            for (int start = 0; start < keeperIds.size(); start += 500) {
                fortuneGoodsKeeperRepo.removeBatchByIds(
                        keeperIds.subList(start, Math.min(start + 500, keeperIds.size())));
            }
        }
    }

    public void moveToRecycleBin(Long bookId) {
        // 事务外预读 groupId，写事务首条 SQL 锁分组后重读，防止与 setDefaultBook 并发产生“默认账本处于回收站”
        Long preGroupId = fortuneBookFactory.loadById(bookId).getGroupId();
        transactionTemplate.executeWithoutResult(status -> {
            financeOrderReferenceGuard.lockGroupScope(preGroupId);
            FortuneBookModel fortuneBookModel = fortuneBookFactory.loadById(bookId);
            fortuneBookModel.checkGroupId(preGroupId);
            fortuneBookModel.checkRemoveDefault(fortuneGroupFactory.loadById(fortuneBookModel.getGroupId()));
            fortuneBookModel.setRecycleBin(Boolean.TRUE);
            fortuneBookModel.updateById();
        });
    }

    public void putBack(Long bookId) {
        Long preGroupId = fortuneBookFactory.loadById(bookId).getGroupId();
        Runnable action = () -> {
            financeOrderReferenceGuard.lockGroupScope(preGroupId);
            FortuneBookModel fortuneBookModel = fortuneBookFactory.loadById(bookId);
            fortuneBookModel.checkGroupId(preGroupId);
            boolean wasInRecycleBin = Boolean.TRUE.equals(fortuneBookModel.getRecycleBin());
            fortuneBookModel.setRecycleBin(Boolean.FALSE);
            fortuneBookModel.updateById();
            if (wasInRecycleBin && fortuneRecurringBillService != null) {
                fortuneRecurringBillService.advanceRecoveryBaselineByBookIds(List.of(bookId));
            }
        };
        if (transactionTemplate != null) {
            transactionTemplate.executeWithoutResult(status -> action.run());
        } else {
            action.run();
        }
    }

    public List<FortuneBookEntity> getByGroupId(Long groupId) {
        return fortuneBookRepo.getByGroupId(groupId);
    }

    public void enable(Long bookId) {
        Long preGroupId = fortuneBookFactory.loadById(bookId).getGroupId();
        Runnable action = () -> {
            financeOrderReferenceGuard.lockGroupScope(preGroupId);
            FortuneBookModel fortuneBookModel = fortuneBookFactory.loadById(bookId);
            fortuneBookModel.checkGroupId(preGroupId);
            boolean wasDisabled = !Boolean.TRUE.equals(fortuneBookModel.getEnable());
            fortuneBookModel.setEnable(Boolean.TRUE);
            fortuneBookModel.updateById();
            if (wasDisabled && fortuneRecurringBillService != null) {
                fortuneRecurringBillService.advanceRecoveryBaselineByBookIds(List.of(bookId));
            }
        };
        if (transactionTemplate != null) {
            transactionTemplate.executeWithoutResult(status -> action.run());
        } else {
            action.run();
        }
    }

    public void advanceRecurringRecoveryBaselineByGroupId(Long groupId) {
        if (groupId == null || fortuneRecurringBillService == null) {
            return;
        }
        List<Long> bookIds = getByGroupId(groupId).stream()
                .map(FortuneBookEntity::getBookId)
                .filter(Objects::nonNull)
                .toList();
        if (!bookIds.isEmpty()) {
            fortuneRecurringBillService.advanceRecoveryBaselineByBookIds(bookIds);
        }
    }

    public void disable(Long bookId) {
        // 事务外预读 groupId，写事务首条 SQL 锁分组后重读，防止与 setDefaultBook 并发产生“默认账本被停用”
        Long preGroupId = fortuneBookFactory.loadById(bookId).getGroupId();
        transactionTemplate.executeWithoutResult(status -> {
            financeOrderReferenceGuard.lockGroupScope(preGroupId);
            FortuneBookModel fortuneBookModel = fortuneBookFactory.loadById(bookId);
            fortuneBookModel.checkGroupId(preGroupId);
            FortuneGroupModel fortuneGroupModel = fortuneGroupFactory.loadById(fortuneBookModel.getGroupId());
            fortuneBookModel.checkDisableDefault(fortuneGroupModel);
            fortuneBookModel.setEnable(Boolean.FALSE);
            fortuneBookModel.updateById();
        });
    }

    @Transactional(rollbackFor = Exception.class)
    public void removeByGroupId(Long groupId) {
        this.removeBooksByGroupId(groupId, true);
    }

    @Transactional(rollbackFor = Exception.class)
    public void removeByGroupIdForAccountDeletion(Long groupId) {
        this.removeBooksByGroupId(groupId, false);
    }

    private void removeBooksByGroupId(Long groupId, boolean checkOrderHistory) {
        financeOrderReferenceGuard.lockGroupScope(groupId);
        List<FortuneBookEntity> bookList = this.getByGroupId(groupId);
        if (CollectionUtils.isEmpty(bookList)) {
            return;
        }
        List<Long> bookIds = bookList.stream().map(FortuneBookEntity::getBookId).toList();
        if (checkOrderHistory) {
            financeOrderReferenceGuard.ensureBooksHaveNoOrderHistory(bookIds);
            if (depositReferenceGuard != null) {
                depositReferenceGuard.ensureBooksHaveNoDepositHistory(bookIds);
            }
            // 常规按分组清理账本时，需在删除账本前逐账本回滚已确认流水对分组账户余额的影响（与 remove(bookId) 对齐）
            for (Long bookId : bookIds) {
                fortuneBillService.removeByBookId(bookId);
            }
        } else {
            fortuneBillService.removeByBookIds(bookIds);
        }
        for (int start = 0; start < bookIds.size(); start += 500) {
            fortuneBookRepo.removeBatchByIds(bookIds.subList(start, Math.min(start + 500, bookIds.size())));
        }
        fortuneTagRepo.removeByBookIds(bookIds);
        fortuneCategoryRepo.removeByBookIds(bookIds);
        fortunePayeeRepo.removeByBookIds(bookIds);
        fortuneMemberRepo.removeByBookIds(bookIds);
        removeGoodsKeepersAndAttachmentsByBookIds(bookIds);
        fortuneRecurringBillService.removeByBookIds(bookIds);
        log.info("[账本管理] 按分组批量清理账本及关联档案完成, groupId={}, checkOrderHistory={}, bookIds={}",
                groupId, checkOrderHistory, bookIds);
    }

    public FortuneBookEntity getBookById(Long bookId) {
        return fortuneBookRepo.getById(bookId);
    }

}
