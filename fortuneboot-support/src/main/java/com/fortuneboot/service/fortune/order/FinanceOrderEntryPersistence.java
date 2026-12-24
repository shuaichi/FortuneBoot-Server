package com.fortuneboot.service.fortune.order;

import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneBillExtraAddCommand;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderEntryCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortuneBillExtraEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryRelationEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFileEntity;
import com.fortuneboot.factory.fortune.model.FortuneFileModel;
import com.fortuneboot.domain.entity.fortune.FortuneMemberRelationEntity;
import com.fortuneboot.domain.entity.fortune.FortuneTagRelationEntity;
import com.fortuneboot.repository.fortune.FortuneBillExtraRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRelationRepo;
import com.fortuneboot.repository.fortune.FortuneFileRepo;
import com.fortuneboot.repository.fortune.FortuneMemberRelationRepo;
import com.fortuneboot.repository.fortune.FortuneTagRelationRepo;
import lombok.RequiredArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@Component
@RequiredArgsConstructor
public class FinanceOrderEntryPersistence {

    /**
     * 关联关系批量入库大小。
     */
    private static final int RELATION_BATCH_SIZE = 1000;

    /**
     * 附件批量入库大小，避免单批过大。
     */
    private static final int FILE_BATCH_SIZE = 50;


    private final FortuneBillRepo fortuneBillRepo;
    private final FinanceOrderBillFactory billFactory;
    private final FortuneCategoryRelationRepo categoryRelationRepo;
    private final FortuneTagRelationRepo tagRelationRepo;
    private final FortuneMemberRelationRepo memberRelationRepo;
    private final FortuneFileRepo fileRepo;
    private final FortuneBillExtraRepo billExtraRepo;

    @Autowired(required = false)
    private com.fortuneboot.service.fortune.FortuneFileService fortuneFileService;

    /**
     * 【工程约束 / 防误报】使用可选字段注入保持 @RequiredArgsConstructor 构造签名不变，兼容既有单测。
     */
    @Autowired(required = false)
    private FortuneBookRepo fortuneBookRepo;

    @Transactional(rollbackFor = Exception.class)
    public FortuneBillEntity add(FinanceOrderEntryCommand command, List<MultipartFile> files) {
        FortuneBillEntity bill = billFactory.buildAddBill(command);
        fortuneBillRepo.save(bill);
        replaceRelations(bill, command, files);
        incrementBillRevisionIfPresent(bill.getBookId());
        return bill;
    }

    @Transactional(rollbackFor = Exception.class)
    public void modify(FortuneBillEntity bill, FinanceOrderEntryCommand command, List<MultipartFile> files) {
        billFactory.applyModify(bill, command);
        fortuneBillRepo.updateById(bill);
        if (bill.getPayeeId() == null || bill.getRemark() == null) {
            fortuneBillRepo.update(null, new LambdaUpdateWrapper<FortuneBillEntity>()
                    .eq(FortuneBillEntity::getBillId, bill.getBillId())
                    .set(bill.getPayeeId() == null, FortuneBillEntity::getPayeeId, null)
                    .set(bill.getRemark() == null, FortuneBillEntity::getRemark, ""));
        }
        // 【工程陷阱说明 / 防误报】：V2 单据分录修改与 V1 FortuneBillService.modify 遵循同一全量替换契约——
        // 前端编辑保存 multipart 表单时会一并回传保留后的全量附件列表，故此处必须先清空旧关联再按本次提交的 files 重建（传空代表清空附件）。
        categoryRelationRepo.phyRemoveByBillId(bill.getBillId());
        tagRelationRepo.phyRemoveByBillId(bill.getBillId());
        memberRelationRepo.phyRemoveByBillId(bill.getBillId());
        fileRepo.phyRemoveByBillId(bill.getBillId());
        billExtraRepo.phyRemoveByBillId(bill.getBillId());
        replaceRelations(bill, command, files);
        incrementBillRevisionIfPresent(bill.getBookId());
    }

    public void updateState(FortuneBillEntity bill) {
        fortuneBillRepo.updateById(bill);
        incrementBillRevisionIfPresent(bill.getBookId());
    }

    private void incrementBillRevisionIfPresent(Long bookId) {
        if (fortuneBookRepo != null && bookId != null) {
            fortuneBookRepo.incrementBillRevision(bookId);
        }
    }

    private void replaceRelations(FortuneBillEntity bill, FinanceOrderEntryCommand command,
                                  List<MultipartFile> files) {
        if (CollectionUtils.isNotEmpty(command.getCategoryAmountPair())) {
            List<FortuneCategoryRelationEntity> relations = command.getCategoryAmountPair().stream()
                    .map(category -> relation(bill.getBillId(), category))
                    .toList();
            categoryRelationRepo.saveBatch(relations, RELATION_BATCH_SIZE);
        }
        if (CollectionUtils.isNotEmpty(command.getTagIdList())) {
            List<FortuneTagRelationEntity> relations = command.getTagIdList().stream()
                    .filter(java.util.Objects::nonNull)
                    .distinct()
                    .map(tagId -> tagRelation(bill.getBillId(), tagId))
                    .toList();
            if (!relations.isEmpty()) {
                tagRelationRepo.saveBatch(relations, RELATION_BATCH_SIZE);
            }
        }
        if (CollectionUtils.isNotEmpty(command.getMemberIdList())) {
            List<FortuneMemberRelationEntity> relations = command.getMemberIdList().stream()
                    .filter(java.util.Objects::nonNull)
                    .distinct()
                    .map(memberId -> memberRelation(bill.getBillId(), memberId))
                    .toList();
            if (!relations.isEmpty()) {
                memberRelationRepo.saveBatch(relations, RELATION_BATCH_SIZE);
            }
        }
        if (CollectionUtils.isNotEmpty(command.getExtras())) {
            List<FortuneBillExtraEntity> relations = command.getExtras().stream()
                    .map(extra -> extra(bill.getBillId(), extra))
                    .toList();
            billExtraRepo.saveBatch(relations, RELATION_BATCH_SIZE);
        }
        if (CollectionUtils.isNotEmpty(files)) {
            if (fortuneFileService != null) {
                fortuneFileService.batchAdd(bill.getBillId(), files);
            } else {
                List<MultipartFile> nonNullFiles = files.stream().filter(java.util.Objects::nonNull).toList();
                if (!nonNullFiles.isEmpty()) {
                    if (nonNullFiles.size() > com.fortuneboot.service.fortune.FortuneFileService.MAX_FILES_PER_OWNER) {
                        throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                                "单个账单或归物最多允许上传 "
                                        + com.fortuneboot.service.fortune.FortuneFileService.MAX_FILES_PER_OWNER + " 个附件");
                    }
                    long batchBytes = 0L;
                    for (MultipartFile f : nonNullFiles) {
                        batchBytes += Math.max(f.getSize(), 0L);
                        if (batchBytes > com.fortuneboot.service.fortune.FortuneFileService.MAX_BATCH_TOTAL_BYTES) {
                            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_SIZE_EXCEED_MAX_SIZE,
                                    com.fortuneboot.service.fortune.FortuneFileService.MAX_BATCH_TOTAL_BYTES
                                            / com.fortuneboot.common.constant.Constants.MB);
                        }
                    }
                    List<FortuneFileEntity> relations = nonNullFiles.stream()
                            .map(file -> file(bill.getBillId(), file))
                            .toList();
                    fileRepo.saveBatch(relations, FILE_BATCH_SIZE);
                }
            }
        }
    }

    private FortuneCategoryRelationEntity relation(Long billId, CategoryAmountDTO category) {
        FortuneCategoryRelationEntity relation = new FortuneCategoryRelationEntity();
        relation.setBillId(billId);
        relation.setCategoryId(category.getCategoryId());
        relation.setAmount(category.getAmount());
        relation.setDeleted(false);
        return relation;
    }

    private FortuneTagRelationEntity tagRelation(Long billId, Long tagId) {
        FortuneTagRelationEntity relation = new FortuneTagRelationEntity();
        relation.setBillId(billId);
        relation.setTagId(tagId);
        relation.setDeleted(false);
        return relation;
    }

    private FortuneMemberRelationEntity memberRelation(Long billId, Long memberId) {
        FortuneMemberRelationEntity relation = new FortuneMemberRelationEntity();
        relation.setBillId(billId);
        relation.setMemberId(memberId);
        relation.setDeleted(false);
        return relation;
    }

    private FortuneBillExtraEntity extra(Long billId, FortuneBillExtraAddCommand command) {
        FortuneBillExtraEntity extra = new FortuneBillExtraEntity();
        extra.setBillId(billId);
        extra.setExtraType(command.getExtraType());
        extra.setAmount(command.getAmount());
        extra.setAccountSide(command.getAccountSide());
        extra.setCategoryId(command.getCategoryId());
        extra.setRemark(command.getRemark());
        extra.setDeleted(false);
        return extra;
    }

    private FortuneFileEntity file(Long billId, MultipartFile multipartFile) {
        FortuneFileModel.validateAttachment(multipartFile);
        FortuneFileEntity file = new FortuneFileEntity();
        file.setBillId(billId);
        file.setContentType(multipartFile.getContentType());
        file.setOriginalName(multipartFile.getOriginalFilename());
        try {
            file.setFileData(multipartFile.getBytes());
            file.setSize((long) file.getFileData().length);
        } catch (IOException exception) {
            throw new ApiException(exception, ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, "附件读取失败");
        }
        file.setDeleted(false);
        return file;
    }
}
