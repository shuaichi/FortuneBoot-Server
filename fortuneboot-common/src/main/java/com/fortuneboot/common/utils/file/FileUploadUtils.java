package com.fortuneboot.common.utils.file;

import cn.hutool.core.date.DatePattern;
import cn.hutool.core.date.DateUtil;
import cn.hutool.core.io.file.FileNameUtil;
import cn.hutool.core.util.CharsetUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.core.util.URLUtil;
import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.constant.Constants;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.exception.error.ErrorCode.Business;
import com.fortuneboot.common.exception.error.ErrorCode.Internal;
import org.apache.commons.io.FilenameUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.util.MimeType;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.multipart.MultipartFile;

import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;

/**
 * 文件上传工具类
 *
 * @author valarchie
 */
@Slf4j
public class FileUploadUtils {

    /**
     * 默认大小 50M
     */
    public static final long MAX_FILE_SIZE = 50 * Constants.MB;

    /**
     * 头像单文件最大限制 2M
     */
    public static final long MAX_AVATAR_FILE_SIZE = 2 * Constants.MB;

    /**
     * 默认的文件名最大长度 127
     */
    public static final int MAX_FILE_NAME_LENGTH = 127;

    /**
     * 允许上传和下载的文件类型
     */
    public static final String[] IMAGE_EXTENSIONS = {
            "bmp", "gif", "jpg", "jpeg", "png", "webp"
    };

    private static final String[] ALLOWED_EXTENSIONS = {
            // 图片
            "bmp", "gif", "jpg", "jpeg", "png", "webp",
            // word excel powerpoint
            "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt",
            // 压缩文件
            "rar", "zip", "gz", "bz2",
            // 视频格式
            "mp4", "avi", "rmvb",
            // pdf
            "pdf"};

    private FileUploadUtils() {
    }


    /**
     * 根据文件路径上传
     *
     * @param subDir 相对应用的基目录
     * @param file 上传的文件
     * @return 文件名称
     */
    public static String upload(String subDir, MultipartFile file) {
        try {
            return upload(subDir, file, ALLOWED_EXTENSIONS);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(Business.UPLOAD_FILE_FAILED, e.getMessage());
        }
    }

    public static String uploadImage(String subDir, MultipartFile file) {
        try {
            return upload(subDir, file, IMAGE_EXTENSIONS);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(Business.UPLOAD_FILE_FAILED, e.getMessage());
        }
    }

    public static String uploadAvatar(String subDir, MultipartFile file) {
        if (file != null && file.getSize() > MAX_AVATAR_FILE_SIZE) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_SIZE_EXCEED_MAX_SIZE,
                    MAX_AVATAR_FILE_SIZE / Constants.MB);
        }
        return uploadImage(subDir, file);
    }

    /**
     * 安全清理已替换的旧上传文件（仅允许删除指定 subDir 下的受管相对 URL 文件，严格防御目录穿越与外部 URL 误删）。
     */
    public static void deleteUploadedFileSafely(String subDir, String relativeFileUrl) {
        if (StrUtil.isBlank(subDir) || StrUtil.isBlank(relativeFileUrl)) {
            return;
        }
        String expectedPrefix = StrUtil.format("/{}/{}/", Constants.RESOURCE_PREFIX, subDir);
        String trimmedUrl = relativeFileUrl.trim();
        if (!trimmedUrl.startsWith(expectedPrefix)) {
            return;
        }
        String fileName = trimmedUrl.substring(expectedPrefix.length());
        if (StrUtil.isBlank(fileName)
                || fileName.contains("/")
                || fileName.contains("\\")
                || fileName.contains("..")) {
            return;
        }
        try {
            Path baseDir = getNormalizedBaseDir();
            if (!Files.exists(baseDir)) {
                return;
            }
            Path allowedSubDir = baseDir.resolve(subDir).normalize();
            Path targetPath = allowedSubDir.resolve(fileName).normalize();
            if (!allowedSubDir.startsWith(baseDir) || !targetPath.startsWith(allowedSubDir)) {
                return;
            }
            // 删除前严格校验子目录与目标文件的真实路径均位于 baseDir 内且目标本身非软链接，防止通过软链接子目录越界删除宿主机文件
            if (!Files.exists(allowedSubDir, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                    || !isRealPathWithinBaseDir(baseDir, allowedSubDir)) {
                return;
            }
            if (!Files.exists(targetPath, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                    || Files.isSymbolicLink(targetPath)
                    || !isRealPathWithinBaseDir(baseDir, targetPath)) {
                return;
            }
            if (Files.deleteIfExists(targetPath)) {
                log.info("[文件存储] 已清理被替换的旧文件, subDir={}, fileName={}", subDir, fileName);
            }
        } catch (IOException e) {
            log.warn("[文件存储] 清理旧文件失败(忽略不影响主流程), subDir={}, url={}, err={}",
                    subDir, relativeFileUrl, e.getMessage());
        }
    }

    /**
     * 文件上传
     *
     * @param subDir 相对应用的子目录
     * @param file 上传的文件
     * @param allowedExtension 上传文件类型
     * @return 返回上传成功的文件名
     * @throws IOException 比如读写文件出错时
     */
    public static String upload(String subDir, MultipartFile file, String[] allowedExtension)
        throws IOException {
        isAllowedUpload(file, allowedExtension);
        String fileName = generateFilename(file);
        saveFileToLocal(file, subDir, fileName);
        return getRelativeFileUrl(subDir, fileName);
    }


    /**
     * 将文件保存到服务器
     *
     * @param file 文件
     * @param subDir 子目录
     * @param fileName 文件名
     */
    static void saveFileToLocal(MultipartFile file, String subDir, String fileName) throws IOException {
        if (StrUtil.isEmpty(subDir) || StrUtil.isEmpty(fileName)) {
            throw new ApiException(Internal.INVALID_PARAMETER, "subDir or fileName");
        }

        Path destinationPath = Paths.get(getFileAbsolutePath(subDir, fileName)).toAbsolutePath().normalize();
        Path baseDir = getNormalizedBaseDir();
        if (!destinationPath.startsWith(baseDir)) {
            throw new ApiException(Internal.INVALID_PARAMETER, "illegal destination path");
        }
        if (Files.isSymbolicLink(baseDir) && !Files.exists(baseDir)) {
            throw new ApiException(Internal.INVALID_PARAMETER, "illegal base directory");
        }
        if (!Files.exists(baseDir)) {
            Files.createDirectories(baseDir);
        }
        Path parent = destinationPath.getParent();
        // 【工程陷阱说明 / 防误报】：必须在调用 Files.createDirectories(parent) 之前向上回溯校验最深已存在祖先目录的真实路径，
        // 否则若 baseDir 下已被植入指向外部目录的软链接，createDirectories 会先跟随软链接在宿主机外部创建子目录。
        if (parent != null && !isExistingAncestorWithinBaseDir(baseDir, parent)) {
            throw new ApiException(Internal.INVALID_PARAMETER, "illegal destination path");
        }
        if (parent != null && !Files.exists(parent)) {
            Files.createDirectories(parent);
        }
        if ((parent != null && !isRealPathWithinBaseDir(baseDir, parent))
                || (Files.exists(destinationPath, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                && (Files.isSymbolicLink(destinationPath) || !isRealPathWithinBaseDir(baseDir, destinationPath)))) {
            throw new ApiException(Internal.INVALID_PARAMETER, "illegal destination path");
        }

        file.transferTo(destinationPath.toFile());
        log.info("[文件存储] 文件保存成功, subDir={}, fileName={}, size={}, targetPath={}",
                subDir, fileName, file.getSize(), destinationPath);
    }

    /**
     * 获取文件的相对地址
     *
     * @param subDir avatar
     * @param fileName test.jpg
     * @return /profile/avatar/test.jpg
     */
    static String getRelativeFileUrl(String subDir, String fileName) {
        // 相对地址用于网络请求  所以不使用File.separate
        return StrUtil.format("/{}/{}/{}", Constants.RESOURCE_PREFIX, subDir, fileName);
    }

    /**
     * 检测文件是否可以上传
     *
     * @param file 文件
     * @param allowedExtension 允许的文件类型列表
     */
    static void isAllowedUpload(MultipartFile file, String[] allowedExtension) {
        int fileNameLength = Objects.requireNonNullElse(file.getOriginalFilename(), "").length();

        if (fileNameLength > MAX_FILE_NAME_LENGTH) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_NAME_EXCEED_MAX_LENGTH, MAX_FILE_NAME_LENGTH);
        }

        long size = file.getSize();
        if (size > MAX_FILE_SIZE) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_SIZE_EXCEED_MAX_SIZE, MAX_FILE_SIZE / Constants.MB);
        }

        String extension = getFileExtension(file);
        if (!isExtensionAllowed(extension, allowedExtension)) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_TYPE_NOT_ALLOWED,
                StrUtil.join(",", (Object[]) allowedExtension));
        }
    }


    /**
     * 检查文件是否可下载
     *
     * @param resource 需要下载的文件
     * @return true 正常 false 非法
     */
    public static boolean isAllowDownload(String resource) {
        if (StrUtil.isBlank(resource) || StrUtil.contains(resource, "..") || StrUtil.contains(resource, "\\")) {
            return false;
        }
        Path baseDir = getNormalizedBaseDir();
        Path resolved = baseDir.resolve(resource.startsWith("/") ? resource.substring(1) : resource).normalize();
        if (!resolved.startsWith(baseDir)) {
            return false;
        }
        if (Files.exists(baseDir) && !isExistingAncestorWithinBaseDir(baseDir, resolved)) {
            return false;
        }
        if (Files.exists(resolved, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                && (Files.isSymbolicLink(resolved) || !isRealPathWithinBaseDir(baseDir, resolved))) {
            return false;
        }
        // 检查允许下载的文件规则
        return isExtensionAllowed(FileNameUtil.getSuffix(resource), ALLOWED_EXTENSIONS);
    }

    private static boolean isExistingAncestorWithinBaseDir(Path baseDir, Path targetPath) {
        Path probe = targetPath;
        while (probe != null && !Files.exists(probe, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            probe = probe.getParent();
        }
        return probe != null && isRealPathWithinBaseDir(baseDir, probe);
    }

    /**
     * 解析软链接后的真实路径包含性校验（纵深防御，阻止 baseDir 内部恶意软链接逃逸至宿主机任意路径）
     */
    public static boolean isRealPathWithinBaseDir(Path baseDir, Path targetPath) {
        try {
            if (!Files.exists(baseDir)) {
                return targetPath.normalize().startsWith(baseDir.normalize());
            }
            Path realBase = baseDir.toRealPath();
            Path realTarget = targetPath.toRealPath();
            return realTarget.startsWith(realBase);
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * 判断MIME类型是否是允许的MIME类型
     */
    static boolean isExtensionAllowed(String extension, String[] allowedExtension) {
        if (allowedExtension == null || allowedExtension.length == 0) {
            return true;
        }
        if (StrUtil.isBlank(extension)) {
            return false;
        }
        for (String allowed : allowedExtension) {
            if (extension.equalsIgnoreCase(allowed)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 获取文件名的后缀
     *
     * @param file 表单文件
     * @return 后缀名
     */
    static String getFileExtension(MultipartFile file) {
        String extension = FilenameUtils.getExtension(file.getOriginalFilename());
        if (StrUtil.isEmpty(extension)) {
            String contentType = file.getContentType();
            if (StrUtil.isBlank(contentType)) {
                return "";
            }
            try {
                MimeType mimeType = MimeTypeUtils.parseMimeType(contentType);
                extension = mimeType.getSubtype();
            } catch (Exception ignored) {
                return "";
            }
        }
        return extension;
    }

    /**
     * 编码文件名
     */
    static String generateFilename(MultipartFile file) {
        String baseName = FilenameUtils.getBaseName(Objects.requireNonNullElse(file.getOriginalFilename(), ""));
        return StrUtil.format("{}_{}_{}.{}",
            DateUtil.format(DateUtil.date(), DatePattern.PURE_DATETIME_PATTERN),
            StrUtil.isBlank(baseName) ? "upload" : baseName,
            IdUtil.simpleUUID(),
            getFileExtension(file));
    }


    /**
     * 下载文件名重新编码
     *
     * @param fileName 真实文件名
     */
    public static HttpHeaders getDownloadHeader(String fileName) {
        String randomFileName = System.currentTimeMillis() + "_" + fileName;
        String fileNameUrlEncoded = URLUtil.encode(randomFileName, CharsetUtil.CHARSET_UTF_8);
        HttpHeaders headers = new HttpHeaders();
        headers.set("Content-Disposition", String.format("attachment;filename=%s", fileNameUrlEncoded));
        return headers;
    }


    public static Path getNormalizedBaseDir() {
        String rawBaseDir = FortuneBootConfig.getFileBaseDir();
        String effectiveBaseDir = StrUtil.isBlank(rawBaseDir) ? "./data/files" : rawBaseDir.trim();
        return Paths.get(effectiveBaseDir).toAbsolutePath().normalize();
    }

    public static String getFileAbsolutePath(String subDir, String fileName) {
        return getNormalizedBaseDir().resolve(subDir).resolve(fileName).normalize().toString();
    }


}
