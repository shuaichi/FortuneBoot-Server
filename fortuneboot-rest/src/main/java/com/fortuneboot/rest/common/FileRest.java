package com.fortuneboot.rest.common;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.io.FileUtil;
import cn.hutool.core.io.file.FileNameUtil;
import com.fortuneboot.common.constant.Constants.UploadSubDir;
import com.fortuneboot.common.core.dto.ResponseDTO;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.exception.error.ErrorCode.Business;
import com.fortuneboot.common.utils.ServletHolderUtil;
import com.fortuneboot.common.utils.file.FileUploadUtils;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.domain.common.dto.UploadDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.fortuneboot.infrastructure.annotations.ratelimit.RateLimit;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.multipart.MultipartFile;

/**
 * 通用请求处理
 * TODO 需要重构
 * @author valarchie
 */
@Tag(name = "上传API", description = "上传相关接口")
@RestController
@RequestMapping("/file")
@Slf4j
public class FileRest {


    /**
     * 通用下载请求
     * download接口  其实不是很有必要
     * @param fileName 文件名称
     */
    @Operation(summary = "下载文件")
    @PreAuthorize("@permission.has('*:*:*')")
    @GetMapping("/download")
    public ResponseEntity<byte[]> fileDownload(String fileName, HttpServletResponse response) {
        try {
            if (!FileUploadUtils.isAllowDownload(fileName)) {
                ResponseDTO<Object> fail = ResponseDTO.fail(
                        new ApiException(Business.COMMON_FILE_NOT_ALLOWED_TO_DOWNLOAD, fileName));
                HttpHeaders jsonHeaders = new HttpHeaders();
                jsonHeaders.setContentType(MediaType.APPLICATION_JSON);
                return new ResponseEntity<>(JacksonUtil.to(fail).getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        jsonHeaders, HttpStatus.FORBIDDEN);
            }

            Path baseDir = FileUploadUtils.getNormalizedBaseDir();
            String cleanName = fileName.startsWith("/") ? fileName.substring(1) : fileName;
            String resourcePrefix = com.fortuneboot.common.constant.Constants.RESOURCE_PREFIX + "/";
            if (cleanName.startsWith(resourcePrefix)) {
                cleanName = cleanName.substring(resourcePrefix.length());
            }
            Path directCandidate = baseDir.resolve(cleanName).normalize();
            Path downloadCandidate = baseDir.resolve(UploadSubDir.DOWNLOAD_PATH).resolve(cleanName).normalize();
            Path uploadCandidate = baseDir.resolve(UploadSubDir.UPLOAD_PATH).resolve(cleanName).normalize();
            Path targetPath = isSafeRegularFile(baseDir, directCandidate)
                    ? directCandidate
                    : (isSafeRegularFile(baseDir, downloadCandidate) ? downloadCandidate : uploadCandidate);

            if (!isSafeRegularFile(baseDir, targetPath)) {
                log.warn("[文件下载] 目标文件不存在或路径不安全, fileName={}", fileName);
                ResponseDTO<Object> notFound = ResponseDTO.fail(
                        new ApiException(Business.COMMON_OBJECT_NOT_FOUND, fileName, "文件"));
                HttpHeaders jsonHeaders = new HttpHeaders();
                jsonHeaders.setContentType(MediaType.APPLICATION_JSON);
                return new ResponseEntity<>(JacksonUtil.to(notFound).getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        jsonHeaders, HttpStatus.NOT_FOUND);
            }

            long fileSize = Files.size(targetPath);
            if (fileSize > FileUploadUtils.MAX_FILE_SIZE) {
                log.warn("[文件下载] 目标文件超出最大下载限制, fileName={}, size={}", cleanName, fileSize);
                ResponseDTO<Object> tooLarge = ResponseDTO.fail(
                        new ApiException(Business.UPLOAD_FILE_SIZE_EXCEED_MAX_SIZE,
                                FileUploadUtils.MAX_FILE_SIZE / com.fortuneboot.common.constant.Constants.MB));
                HttpHeaders jsonHeaders = new HttpHeaders();
                jsonHeaders.setContentType(MediaType.APPLICATION_JSON);
                return new ResponseEntity<>(JacksonUtil.to(tooLarge).getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        jsonHeaders, HttpStatus.PAYLOAD_TOO_LARGE);
            }

            HttpHeaders downloadHeader = FileUploadUtils.getDownloadHeader(FileNameUtil.getName(cleanName));
            downloadHeader.setContentType(MediaType.APPLICATION_OCTET_STREAM);
            if (response != null) {
                response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
            }
            byte[] bytes = FileUtil.readBytes(targetPath.toFile());
            log.info("[文件下载] 下载成功, fileName={}, bytes={}", cleanName, bytes.length);
            return new ResponseEntity<>(bytes, downloadHeader, HttpStatus.OK);
        } catch (Exception e) {
            log.error("[文件下载] 下载文件失败, fileName={}", fileName, e);
            ResponseDTO<Object> errorDto = ResponseDTO.fail(
                    new ApiException(ErrorCode.Internal.INTERNAL_ERROR, "文件读取失败"));
            HttpHeaders jsonHeaders = new HttpHeaders();
            jsonHeaders.setContentType(MediaType.APPLICATION_JSON);
            return new ResponseEntity<>(JacksonUtil.to(errorDto).getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    jsonHeaders, HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    private static boolean isSafeRegularFile(Path baseDir, Path candidate) {
        return candidate != null
                && candidate.startsWith(baseDir)
                && !Files.isSymbolicLink(candidate)
                && Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS)
                && FileUploadUtils.isRealPathWithinBaseDir(baseDir, candidate);
    }

    /**
     * 通用上传请求（单个）
     */
    @Operation(summary = "单个上传文件")
    @PreAuthorize("@permission.has('*:*:*')")
    @RateLimit(key = "file_upload:", time = 60, maxCount = 30, limitType = RateLimit.LimitType.SYSTEM_USER)
    @PostMapping("/upload")
    public ResponseDTO<UploadDTO> uploadFile(MultipartFile file) {
        if (file == null) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_IS_EMPTY);
        }

        // 上传并返回新文件名称
        String fileName = FileUploadUtils.upload(UploadSubDir.UPLOAD_PATH, file);

        String url = ServletHolderUtil.getContextUrl() + fileName;

        UploadDTO uploadDTO = UploadDTO.builder()
            // 全路径
            .url(url)
            // 相对路径
            .fileName(fileName)
            // 新生成的文件名
            .newFileName(FileNameUtil.getName(fileName))
            // 原始的文件名
            .originalFilename(file.getOriginalFilename()).build();

        return ResponseDTO.ok(uploadDTO);
    }

    /**
     * 通用上传请求（多个）
     */
    @Operation(summary = "多个上传文件")
    @PreAuthorize("@permission.has('*:*:*')")
    @RateLimit(key = "file_uploads:", time = 60, maxCount = 15, limitType = RateLimit.LimitType.SYSTEM_USER)
    @PostMapping("/uploads")
    public ResponseDTO<List<UploadDTO>> uploadFiles(List<MultipartFile> files) {
        if (CollUtil.isEmpty(files)) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_IS_EMPTY);
        }

        List<UploadDTO> uploads = new ArrayList<>();

        for (MultipartFile file : files) {
            if (file != null) {
                // 上传并返回新文件名称
                String fileName = FileUploadUtils.upload(UploadSubDir.UPLOAD_PATH, file);
                String url = ServletHolderUtil.getContextUrl() + fileName;
                UploadDTO uploadDTO = UploadDTO.builder()
                    .url(url)
                    .fileName(fileName)
                    .newFileName(FileNameUtil.getName(fileName))
                    .originalFilename(file.getOriginalFilename()).build();

                uploads.add(uploadDTO);

            }
        }
        return ResponseDTO.ok(uploads);
    }

}
