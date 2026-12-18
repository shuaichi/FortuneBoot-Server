package com.fortuneboot.factory.fortune.model;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.io.file.FileNameUtil;
import com.fortuneboot.common.constant.Constants;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneFileAddCommand;
import com.fortuneboot.domain.entity.fortune.FortuneFileEntity;
import com.fortuneboot.repository.fortune.FortuneFileRepo;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * @author zhangchi118
 * @date 2025/2/27 16:56
 **/
@Data
@EqualsAndHashCode(callSuper = true)
public class FortuneFileModel extends FortuneFileEntity {

    private FortuneFileRepo fortuneFileRepo;

    /**
     * 默认的文件名最大长度 127
     */
    public static final int MAX_FILE_NAME_LENGTH = 127;

    /**
     * 文件大小限制
     */
    public static final long MAX_FILE_SIZE = 5 * Constants.MB;

    private static final Set<String> ALLOWED_ATTACHMENT_EXTENSIONS = Set.of(
            "jpg", "jpeg", "png", "gif", "bmp", "webp", "pdf"
    );

    private static final Set<String> ALLOWED_ATTACHMENT_MIME_TYPES = Set.of(
            "image/jpeg", "image/jpg", "image/png", "image/gif", "image/bmp", "image/webp",
            "application/pdf", "application/octet-stream"
    );

    public static void validateAttachment(MultipartFile file) {
        if (file == null || file.getSize() <= 0) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_IS_EMPTY);
        }
        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null || originalFilename.isBlank()) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_TYPE_NOT_ALLOWED, String.join(",", ALLOWED_ATTACHMENT_EXTENSIONS));
        }
        if (originalFilename.length() > MAX_FILE_NAME_LENGTH) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_NAME_EXCEED_MAX_LENGTH, MAX_FILE_NAME_LENGTH);
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_SIZE_EXCEED_MAX_SIZE, MAX_FILE_SIZE / Constants.MB);
        }
        String ext = FileNameUtil.getSuffix(originalFilename);
        if (ext == null || !ALLOWED_ATTACHMENT_EXTENSIONS.contains(ext.toLowerCase(Locale.ROOT))) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_TYPE_NOT_ALLOWED, String.join(",", ALLOWED_ATTACHMENT_EXTENSIONS));
        }
        String contentType = file.getContentType();
        if (contentType != null && !contentType.isBlank()) {
            String normalizedMime = contentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
            if (!ALLOWED_ATTACHMENT_MIME_TYPES.contains(normalizedMime)) {
                throw new ApiException(ErrorCode.Business.UPLOAD_FILE_TYPE_NOT_ALLOWED, String.join(",", ALLOWED_ATTACHMENT_EXTENSIONS));
            }
        }
    }

    public FortuneFileModel(FortuneFileRepo fortuneFileRepo) {
        this.fortuneFileRepo = fortuneFileRepo;
    }

    public FortuneFileModel(FortuneFileEntity entity, FortuneFileRepo fortuneFileRepo) {
        if (Objects.nonNull(entity)) {
            BeanUtil.copyProperties(entity, this);
        }
        this.fortuneFileRepo = fortuneFileRepo;
    }

    public void loadAddCommand(FortuneFileAddCommand command) {
        if (Objects.nonNull(command)) {
            BeanUtil.copyProperties(command, this, "categoryId");
        }
    }

    public void loadByMultipartFile(Long billId, MultipartFile file) {
        if (Objects.nonNull(file)) {
            populateMultipartBytes(file);
            this.setBillId(billId);
        }
    }

    public void loadByGoodsKeeperMultipartFile(Long goodsKeeperId, MultipartFile file) {
        if (Objects.nonNull(file)) {
            populateMultipartBytes(file);
            this.setGoodsKeeperId(goodsKeeperId);
        }
    }

    private void populateMultipartBytes(MultipartFile file) {
        validateAttachment(file);
        this.setOriginalName(file.getOriginalFilename());
        this.setContentType(file.getContentType());
        this.setSize(file.getSize());
        try {
            this.setFileData(file.getBytes());
        } catch (IOException e) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_FAILED, e.getMessage());
        }
    }
}
