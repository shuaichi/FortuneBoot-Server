package com.fortuneboot.service.fortune;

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

/**
 * @author zhangchi118
 * @date 2025/2/27 16:55
 **/
@Slf4j
@Service
@RequiredArgsConstructor
public class FortuneFileService {

    private final FortuneFileRepo fortuneFileRepo;

    private final FortuneFileFactory fortuneFileFactory;

    @Transactional(rollbackFor = Exception.class)
    public void batchAdd(Long billId, List<MultipartFile> fileList) {
        if (CollectionUtils.isEmpty(fileList)) {
            return;
        }
        List<FortuneFileModel> modelList = fortuneFileFactory.createByMultipartFileList(billId, fileList);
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
        List<FortuneFileModel> modelList = fortuneFileFactory.createByGoodsKeeperMultipartFileList(goodsKeeperId, fileList);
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

}
