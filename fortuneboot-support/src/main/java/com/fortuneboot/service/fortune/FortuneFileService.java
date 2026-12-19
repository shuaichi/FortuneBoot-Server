package com.fortuneboot.service.fortune;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fortuneboot.common.constant.Constants;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.entity.fortune.FortuneFileEntity;
import com.fortuneboot.factory.fortune.factory.FortuneFileFactory;
import com.fortuneboot.factory.fortune.model.FortuneFileModel;
import com.fortuneboot.repository.fortune.FortuneFileRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Objects;

/**
 * @author zhangchi118
 * @date 2025/2/27 16:55
 **/
@Slf4j
@Service
@RequiredArgsConstructor
public class FortuneFileService {

    private final FortuneFileRepo fortuneFileRepo;

    /**
     * 单个账单或归物条目允许挂载的最大附件数量（保护 BLOB 持久化与列表内联 Base64 响应内存边界）
     */
    public static final int MAX_FILES_PER_OWNER = 10;

    /**
     * 单次批量上传附件总字节上限（20MB）
     */
    public static final long MAX_BATCH_TOTAL_BYTES = 20 * Constants.MB;

    private final FortuneFileFactory fortuneFileFactory;

    @Transactional(rollbackFor = Exception.class)
    public void batchAdd(Long billId, List<MultipartFile> fileList) {
        if (CollectionUtils.isEmpty(fileList)) {
            return;
        }
        List<MultipartFile> nonNullFiles = fileList.stream().filter(Objects::nonNull).toList();
        if (nonNullFiles.isEmpty()) {
            return;
        }
        long existingCount = billId == null ? 0L : fortuneFileRepo.count(
                new LambdaQueryWrapper<FortuneFileEntity>().eq(FortuneFileEntity::getBillId, billId));
        validateAttachmentQuota(existingCount, nonNullFiles);
        List<FortuneFileModel> modelList = fortuneFileFactory.createByMultipartFileList(billId, nonNullFiles);
        if (modelList.isEmpty()) {
            return;
        }
        List<FortuneFileEntity> entities = modelList.stream()
                .map(m -> (FortuneFileEntity) m)
                .toList();
        fortuneFileRepo.saveBatch(entities, 50);
        log.info("[附件服务] 账单附件批量入库成功, billId={}, fileCount={}", billId, entities.size());
    }

    @Transactional(rollbackFor = Exception.class)
    public void batchAddForGoodsKeeper(Long goodsKeeperId, List<MultipartFile> fileList) {
        if (CollectionUtils.isEmpty(fileList)) {
            return;
        }
        List<MultipartFile> nonNullFiles = fileList.stream().filter(Objects::nonNull).toList();
        if (nonNullFiles.isEmpty()) {
            return;
        }
        long existingCount = goodsKeeperId == null ? 0L : fortuneFileRepo.count(
                new LambdaQueryWrapper<FortuneFileEntity>().eq(FortuneFileEntity::getGoodsKeeperId, goodsKeeperId));
        validateAttachmentQuota(existingCount, nonNullFiles);
        List<FortuneFileModel> modelList = fortuneFileFactory.createByGoodsKeeperMultipartFileList(goodsKeeperId, nonNullFiles);
        if (modelList.isEmpty()) {
            return;
        }
        List<FortuneFileEntity> entities = modelList.stream()
                .map(m -> (FortuneFileEntity) m)
                .toList();
        fortuneFileRepo.saveBatch(entities, 50);
        log.info("[附件服务] 归物附件批量入库成功, goodsKeeperId={}, fileCount={}", goodsKeeperId, entities.size());
    }

    /**
     * 批量删除账单附件
     */
    public void phyRemoveByBillId(Long billId) {
        fortuneFileRepo.phyRemoveByBillId(billId);
    }

    /**
     * 批量物理删除归物附件
     */
    public void phyRemoveByGoodsKeeperId(Long goodsKeeperId) {
        fortuneFileRepo.phyRemoveByGoodsKeeperId(goodsKeeperId);
    }

    private void validateAttachmentQuota(long existingCount, List<MultipartFile> incomingFiles) {
        if (existingCount + incomingFiles.size() > MAX_FILES_PER_OWNER) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                    "单个账单或归物最多允许上传 " + MAX_FILES_PER_OWNER + " 个附件");
        }
        long batchBytes = 0L;
        for (MultipartFile file : incomingFiles) {
            batchBytes += Math.max(file.getSize(), 0L);
            if (batchBytes > MAX_BATCH_TOTAL_BYTES) {
                throw new ApiException(ErrorCode.Business.UPLOAD_FILE_SIZE_EXCEED_MAX_SIZE,
                        MAX_BATCH_TOTAL_BYTES / Constants.MB);
            }
        }
    }

}
