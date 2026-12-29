package com.fortuneboot.service.system;

import cn.hutool.core.date.DatePattern;
import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.constant.Constants;
import com.fortuneboot.common.enums.common.AvatarStorageModeEnum;
import com.fortuneboot.common.enums.common.ConfigKeyEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.file.FileUploadUtils;
import com.fortuneboot.dao.system.SysUserAvatarMapper;
import com.fortuneboot.domain.command.system.AvatarStorageConfigUpdateCommand;
import com.fortuneboot.domain.command.user.UpdateUserAvatarCommand;
import com.fortuneboot.domain.dto.system.AvatarStorageConfigDTO;
import com.fortuneboot.domain.dto.system.AvatarStorageMigrateResultDTO;
import com.fortuneboot.domain.entity.system.SysConfigEntity;
import com.fortuneboot.domain.entity.system.SysUserAvatarEntity;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.repository.system.SysConfigRepo;
import com.fortuneboot.repository.system.SysUserRepo;
import com.fortuneboot.service.cache.CacheCenter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FilenameUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 用户头像「数据库 BLOB / 安全沙箱磁盘」双模动态存储、三级零 404 回退与超管迁移服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AvatarStorageService {

    public static final String AVATAR_URL_PREFIX = "/" + Constants.RESOURCE_PREFIX + "/avatar/";
    public static final String DEFAULT_DISK_SUB_DIR = "attachment/avatar";
    public static final String DEFAULT_SEED_AVATAR_FILE =
            "20230725164110_blob_6b7a989b1cdd4dd396665d2cfd2addc5.png";

    private static final Pattern SAFE_FILE_NAME_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]{1,255}$");
    private static final Pattern SAFE_SUB_DIR_PATTERN =
            Pattern.compile("^[a-zA-Z0-9_-]+(?:/[a-zA-Z0-9_-]+)*$");
    private static final Set<String> FORBIDDEN_SEGMENTS = Set.of("tls", ".git", "etc", "proc", "sys");

    private static final Map<String, String> SAFE_RASTER_MIME_BY_EXT = Map.of(
            "png", "image/png",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "gif", "image/gif",
            "webp", "image/webp",
            "bmp", "image/bmp"
    );

    private final SysUserAvatarMapper sysUserAvatarMapper;
    private final SysConfigRepo sysConfigRepo;
    private final SysUserRepo sysUserRepo;
    private final UserApplicationService userApplicationService;

    public record AvatarBinaryResource(
            String fileName,
            String contentType,
            byte[] data,
            String sha256Hex,
            String etag
    ) {
    }

    public static void requireSuperAdmin(SystemLoginUser loginUser) {
        if (loginUser == null || !loginUser.isAdmin()) {
            throw new ApiException(ErrorCode.Client.COMMON_NO_AUTHORIZATION, "仅系统超级管理员可执行头像存储策略操作");
        }
    }

    public static String validateAndNormalizeSubDir(String rawSubDir) {
        if (rawSubDir == null) {
            throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION);
        }
        String trimmed = rawSubDir.trim();
        while (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1).trim();
        }
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        if (trimmed.isEmpty() || trimmed.length() > 120 || trimmed.contains("..") || trimmed.contains("\\")) {
            throw new ApiException(ErrorCode.Internal.INVALID_PARAMETER,
                    "非法的头像相对子目录（仅允许字母、数字、下划线、连字符与单斜杠分隔）");
        }
        if (!SAFE_SUB_DIR_PATTERN.matcher(trimmed).matches()) {
            throw new ApiException(ErrorCode.Internal.INVALID_PARAMETER,
                    "非法的头像相对子目录格式: " + rawSubDir);
        }
        for (String seg : trimmed.split("/")) {
            String lower = seg.toLowerCase(Locale.ROOT);
            if (FORBIDDEN_SEGMENTS.contains(lower)) {
                throw new ApiException(ErrorCode.Internal.INVALID_PARAMETER,
                        "禁止使用系统保留安全子目录: " + seg);
            }
        }
        return trimmed;
    }

    public static boolean isValidSafeAvatarFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return false;
        }
        if (!SAFE_FILE_NAME_PATTERN.matcher(fileName).matches()
                || fileName.contains("..")
                || fileName.startsWith(".")
                || fileName.endsWith(".")) {
            return false;
        }
        String ext = FilenameUtils.getExtension(fileName).toLowerCase(Locale.ROOT);
        return SAFE_RASTER_MIME_BY_EXT.containsKey(ext);
    }

    public static String resolveSafeRasterContentType(String fileName) {
        String ext = FilenameUtils.getExtension(Objects.requireNonNullElse(fileName, ""))
                .toLowerCase(Locale.ROOT);
        String mime = SAFE_RASTER_MIME_BY_EXT.get(ext);
        if (mime == null) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_TYPE_NOT_ALLOWED,
                    String.join(",", SAFE_RASTER_MIME_BY_EXT.keySet()));
        }
        return mime;
    }

    public AvatarStorageModeEnum getActiveStorageMode() {
        String raw = getConfigValueCachedOrDb(ConfigKeyEnum.AVATAR_STORAGE_MODE);
        return AvatarStorageModeEnum.resolveOrDefault(raw);
    }

    public String getActiveDiskSubDir() {
        String raw = getConfigValueCachedOrDb(ConfigKeyEnum.AVATAR_DISK_SUB_DIR);
        if (StrUtil.isBlank(raw)) {
            return DEFAULT_DISK_SUB_DIR;
        }
        try {
            return validateAndNormalizeSubDir(raw);
        } catch (Exception e) {
            log.warn("[头像存储] 检测到非法磁盘子目录配置 '{}'，已安全回退至默认值 {}", raw, DEFAULT_DISK_SUB_DIR);
            return DEFAULT_DISK_SUB_DIR;
        }
    }

    public Path getImmutableBaseRootDir() {
        String rawRoot = FortuneBootConfig.getRawRootBaseDir();
        String effectiveRoot = StrUtil.isBlank(rawRoot) ? "./data/fortuneboot" : rawRoot.trim();
        return Paths.get(effectiveRoot).toAbsolutePath().normalize();
    }

    public Path resolveSandboxedDiskDir(String validatedSubDir) {
        Path baseRoot = getImmutableBaseRootDir();
        Path targetDir = baseRoot.resolve(validatedSubDir).normalize();
        if (!targetDir.startsWith(baseRoot) || targetDir.equals(baseRoot)) {
            throw new ApiException(ErrorCode.Internal.INVALID_PARAMETER, "头像存储子目录越出安全根目录边界");
        }
        verifyNoSymlinkEscape(baseRoot, targetDir);
        return targetDir;
    }

    public Path getLegacyAvatarDiskDir() {
        return FileUploadUtils.getNormalizedBaseDir().resolve(Constants.UploadSubDir.AVATAR_PATH).normalize();
    }

    @Transactional(rollbackFor = Exception.class)
    public String uploadAndBindUserAvatar(Long userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ApiException(ErrorCode.Business.USER_UPLOAD_FILE_FAILED);
        }
        String originalFilename = Objects.requireNonNullElse(file.getOriginalFilename(), "");
        if (originalFilename.length() > FileUploadUtils.MAX_FILE_NAME_LENGTH) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_NAME_EXCEED_MAX_LENGTH,
                    FileUploadUtils.MAX_FILE_NAME_LENGTH);
        }
        if (file.getSize() > FileUploadUtils.MAX_AVATAR_FILE_SIZE) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_SIZE_EXCEED_MAX_SIZE,
                    FileUploadUtils.MAX_AVATAR_FILE_SIZE / Constants.MB);
        }

        String ext = extractExtension(file);
        if (!SAFE_RASTER_MIME_BY_EXT.containsKey(ext)) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_TYPE_NOT_ALLOWED,
                    String.join(",", FileUploadUtils.IMAGE_EXTENSIONS));
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_FAILED, e.getMessage());
        }
        if (bytes.length == 0) {
            throw new ApiException(ErrorCode.Business.USER_UPLOAD_FILE_FAILED);
        }
        if (bytes.length > FileUploadUtils.MAX_AVATAR_FILE_SIZE) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_SIZE_EXCEED_MAX_SIZE,
                    FileUploadUtils.MAX_AVATAR_FILE_SIZE / Constants.MB);
        }

        String fileName = generateSafeAvatarFileName(originalFilename, ext);
        String contentType = SAFE_RASTER_MIME_BY_EXT.get(ext);
        String sha256Hex = computeSha256Hex(bytes);

        AvatarStorageModeEnum mode = getActiveStorageMode();
        if (mode == AvatarStorageModeEnum.DATABASE) {
            saveAvatarToDatabase(fileName, userId, contentType, bytes, sha256Hex);
        } else {
            Path diskDir = resolveSandboxedDiskDir(getActiveDiskSubDir());
            saveAvatarToDisk(diskDir, fileName, bytes);
        }

        SysUserEntity existingUser = sysUserRepo.getById(userId);
        String previousAvatar = existingUser != null ? existingUser.getAvatar() : null;
        String avatarUrl = AVATAR_URL_PREFIX + fileName;

        userApplicationService.updateUserAvatar(new UpdateUserAvatarCommand(userId, avatarUrl));
        cleanupReplacedAvatarSafely(userId, previousAvatar, avatarUrl);
        return avatarUrl;
    }

    public AvatarBinaryResource loadAvatarWithFallback(String fileName) {
        if (!isValidSafeAvatarFileName(fileName)) {
            return null;
        }
        String safeContentType = resolveSafeRasterContentType(fileName);
        AvatarStorageModeEnum activeMode = getActiveStorageMode();
        Path configuredDiskDir = null;
        try {
            configuredDiskDir = resolveSandboxedDiskDir(getActiveDiskSubDir());
        } catch (Exception e) {
            log.warn("[头像存储] 解析当前磁盘子目录失败，回退至数据库与历史目录读取: {}", e.getMessage());
        }

        if (activeMode == AvatarStorageModeEnum.DATABASE) {
            AvatarBinaryResource fromDb = readFromDatabase(fileName, safeContentType);
            if (fromDb != null) {
                return fromDb;
            }
            if (configuredDiskDir != null) {
                AvatarBinaryResource fromDisk = readFromDiskDir(getImmutableBaseRootDir(), configuredDiskDir, fileName, safeContentType);
                if (fromDisk != null) {
                    return fromDisk;
                }
            }
        } else {
            if (configuredDiskDir != null) {
                AvatarBinaryResource fromDisk = readFromDiskDir(getImmutableBaseRootDir(), configuredDiskDir, fileName, safeContentType);
                if (fromDisk != null) {
                    return fromDisk;
                }
            }
            AvatarBinaryResource fromDb = readFromDatabase(fileName, safeContentType);
            if (fromDb != null) {
                return fromDb;
            }
        }

        Path legacyBase = FileUploadUtils.getNormalizedBaseDir();
        Path legacyAvatarDir = getLegacyAvatarDiskDir();
        if (configuredDiskDir == null || !legacyAvatarDir.equals(configuredDiskDir)) {
            return readFromDiskDir(legacyBase, legacyAvatarDir, fileName, safeContentType);
        }
        return null;
    }

    public AvatarStorageConfigDTO getStorageConfigForSuperAdmin(SystemLoginUser loginUser) {
        requireSuperAdmin(loginUser);
        AvatarStorageModeEnum mode = getActiveStorageMode();
        String subDir = getActiveDiskSubDir();
        Path baseRoot = getImmutableBaseRootDir();
        Path effectiveDisk = resolveSandboxedDiskDir(subDir);
        Path legacyDisk = getLegacyAvatarDiskDir();

        long dbCount = Objects.requireNonNullElse(sysUserAvatarMapper.selectCount(null), 0L);
        long diskCount = countValidAvatarsInDir(baseRoot, effectiveDisk);
        long legacyCount = effectiveDisk.equals(legacyDisk)
                ? diskCount
                : countValidAvatarsInDir(FileUploadUtils.getNormalizedBaseDir(), legacyDisk);

        return AvatarStorageConfigDTO.builder()
                .storageMode(mode.getValue())
                .baseRootDir(baseRoot.toString())
                .diskSubDir(subDir)
                .effectiveDiskDir(effectiveDisk.toString())
                .legacyDiskDir(legacyDisk.toString())
                .dbAvatarCount(dbCount)
                .diskAvatarCount(diskCount)
                .legacyDiskAvatarCount(legacyCount)
                .build();
    }

    @Transactional(rollbackFor = Exception.class)
    public AvatarStorageConfigDTO updateStorageConfigForSuperAdmin(
            SystemLoginUser loginUser,
            AvatarStorageConfigUpdateCommand command) {
        requireSuperAdmin(loginUser);

        AvatarStorageModeEnum mode;
        try {
            mode = AvatarStorageModeEnum.parseStrict(command.getStorageMode());
        } catch (IllegalArgumentException e) {
            throw new ApiException(ErrorCode.Internal.INVALID_PARAMETER, e.getMessage());
        }
        String cleanSubDir = validateAndNormalizeSubDir(command.getDiskSubDir());
        Path targetDir = resolveSandboxedDiskDir(cleanSubDir);
        if (mode == AvatarStorageModeEnum.LOCAL_DISK) {
            ensureDirectorySafely(getImmutableBaseRootDir(), targetDir);
        }

        upsertSystemConfig(ConfigKeyEnum.AVATAR_STORAGE_MODE, mode.getValue(), loginUser.getUserId());
        upsertSystemConfig(ConfigKeyEnum.AVATAR_DISK_SUB_DIR, cleanSubDir, loginUser.getUserId());

        log.info("[头像存储] 超级管理员({})更新存储策略成功: mode={}, diskSubDir={}, effectiveDir={}",
                loginUser.getUsername(), mode.getValue(), cleanSubDir, targetDir);
        return getStorageConfigForSuperAdmin(loginUser);
    }

    @Transactional(rollbackFor = Exception.class)
    public AvatarStorageMigrateResultDTO migrateAvatarsForSuperAdmin(SystemLoginUser loginUser) {
        requireSuperAdmin(loginUser);

        AvatarStorageModeEnum targetMode = getActiveStorageMode();
        String subDir = getActiveDiskSubDir();
        Path baseRoot = getImmutableBaseRootDir();
        Path targetDiskDir = resolveSandboxedDiskDir(subDir);
        Path legacyBase = FileUploadUtils.getNormalizedBaseDir();
        Path legacyDiskDir = getLegacyAvatarDiskDir();

        Map<String, Long> fileOwnerMap = new LinkedHashMap<>();
        List<SysUserEntity> users = sysUserRepo.list(
                new QueryWrapper<SysUserEntity>().select("user_id", "avatar"));
        for (SysUserEntity u : users) {
            String fn = extractManagedAvatarFileName(u.getAvatar());
            if (fn != null) {
                fileOwnerMap.putIfAbsent(fn, u.getUserId());
            }
        }

        Map<String, String> candidateFiles = new LinkedHashMap<>();
        List<SysUserAvatarEntity> dbMetas = sysUserAvatarMapper.selectList(
                new QueryWrapper<SysUserAvatarEntity>().select("file_name", "user_id"));
        for (SysUserAvatarEntity meta : dbMetas) {
            if (isValidSafeAvatarFileName(meta.getFileName())) {
                candidateFiles.putIfAbsent(meta.getFileName(), "DB");
                if (meta.getUserId() != null) {
                    fileOwnerMap.putIfAbsent(meta.getFileName(), meta.getUserId());
                }
            }
        }
        collectValidFileNamesFromDir(baseRoot, targetDiskDir, candidateFiles, "TARGET_DISK");
        if (!legacyDiskDir.equals(targetDiskDir)) {
            collectValidFileNamesFromDir(legacyBase, legacyDiskDir, candidateFiles, "LEGACY_DISK");
        }

        int scanned = candidateFiles.size();
        int migrated = 0;
        int skipped = 0;
        int failed = 0;

        if (targetMode == AvatarStorageModeEnum.LOCAL_DISK) {
            ensureDirectorySafely(baseRoot, targetDiskDir);
        }

        for (String fileName : candidateFiles.keySet()) {
            try {
                if (targetMode == AvatarStorageModeEnum.DATABASE) {
                    Long exists = sysUserAvatarMapper.selectCount(
                            new QueryWrapper<SysUserAvatarEntity>().eq("file_name", fileName));
                    if (exists != null && exists > 0) {
                        skipped++;
                        continue;
                    }
                    AvatarBinaryResource src = readFromDiskDir(baseRoot, targetDiskDir, fileName,
                            resolveSafeRasterContentType(fileName));
                    if (src == null && !legacyDiskDir.equals(targetDiskDir)) {
                        src = readFromDiskDir(legacyBase, legacyDiskDir, fileName,
                                resolveSafeRasterContentType(fileName));
                    }
                    if (src == null) {
                        failed++;
                        continue;
                    }
                    saveAvatarToDatabase(fileName, fileOwnerMap.get(fileName),
                            src.contentType(), src.data(), src.sha256Hex());
                    migrated++;
                } else {
                    Path destFile = targetDiskDir.resolve(fileName).normalize();
                    if (Files.isRegularFile(destFile, LinkOption.NOFOLLOW_LINKS)) {
                        skipped++;
                        continue;
                    }
                    AvatarBinaryResource src = readFromDatabase(fileName, resolveSafeRasterContentType(fileName));
                    if (src == null && !legacyDiskDir.equals(targetDiskDir)) {
                        src = readFromDiskDir(legacyBase, legacyDiskDir, fileName,
                                resolveSafeRasterContentType(fileName));
                    }
                    if (src == null) {
                        failed++;
                        continue;
                    }
                    saveAvatarToDisk(targetDiskDir, fileName, src.data());
                    migrated++;
                }
            } catch (Exception e) {
                failed++;
                log.warn("[头像迁移] 迁移头像 {} 失败: {}", fileName, e.getMessage());
            }
        }

        String targetLocation = targetMode == AvatarStorageModeEnum.DATABASE
                ? "sys_user_avatar (DATABASE BLOB)"
                : targetDiskDir.toString();
        log.info("[头像迁移] 超管触发存量头像迁移完成: target={}, scanned={}, migrated={}, skipped={}, failed={}",
                targetLocation, scanned, migrated, skipped, failed);

        return AvatarStorageMigrateResultDTO.builder()
                .targetMode(targetMode.getValue())
                .targetLocation(targetLocation)
                .scannedCount(scanned)
                .migratedCount(migrated)
                .skippedExistingCount(skipped)
                .failedCount(failed)
                .build();
    }

    private void cleanupReplacedAvatarSafely(Long userId, String previousAvatarUrl, String newAvatarUrl) {
        if (StrUtil.isBlank(previousAvatarUrl) || Objects.equals(previousAvatarUrl, newAvatarUrl)) {
            return;
        }
        String oldFileName = extractManagedAvatarFileName(previousAvatarUrl);
        if (oldFileName == null || DEFAULT_SEED_AVATAR_FILE.equals(oldFileName)) {
            return;
        }
        long stillReferenced = sysUserRepo.count(new QueryWrapper<SysUserEntity>()
                .eq("avatar", previousAvatarUrl.trim())
                .ne("user_id", userId));
        if (stillReferenced > 0) {
            return;
        }
        try {
            sysUserAvatarMapper.deleteById(oldFileName);
        } catch (Exception e) {
            log.warn("[头像存储] 清理旧数据库头像记录失败(忽略): fileName={}, err={}", oldFileName, e.getMessage());
        }
        try {
            Path configuredDir = resolveSandboxedDiskDir(getActiveDiskSubDir());
            deleteFileSafelyInDir(getImmutableBaseRootDir(), configuredDir, oldFileName);
        } catch (Exception ignored) {
        }
        FileUploadUtils.deleteUploadedFileSafely(Constants.UploadSubDir.AVATAR_PATH, previousAvatarUrl);
    }

    private String extractManagedAvatarFileName(String avatarUrl) {
        if (StrUtil.isBlank(avatarUrl)) {
            return null;
        }
        String trimmed = avatarUrl.trim();
        if (!trimmed.startsWith(AVATAR_URL_PREFIX)) {
            return null;
        }
        String fileName = trimmed.substring(AVATAR_URL_PREFIX.length());
        return isValidSafeAvatarFileName(fileName) ? fileName : null;
    }

    private void saveAvatarToDatabase(String fileName,
                                      Long userId,
                                      String contentType,
                                      byte[] bytes,
                                      String sha256Hex) {
        SysUserAvatarEntity entity = new SysUserAvatarEntity();
        entity.setFileName(fileName);
        entity.setUserId(userId);
        entity.setContentType(contentType);
        entity.setFileSize((long) bytes.length);
        entity.setSha256(sha256Hex);
        entity.setFileData(bytes);
        entity.setCreateTime(LocalDateTime.now());
        if (sysUserAvatarMapper.selectById(fileName) != null) {
            sysUserAvatarMapper.updateById(entity);
        } else {
            sysUserAvatarMapper.insert(entity);
        }
    }

    private void saveAvatarToDisk(Path validatedTargetDir, String fileName, byte[] bytes) {
        Path baseRoot = getImmutableBaseRootDir();
        ensureDirectorySafely(baseRoot, validatedTargetDir);
        Path targetFile = validatedTargetDir.resolve(fileName).normalize();
        if (!targetFile.startsWith(validatedTargetDir)) {
            throw new ApiException(ErrorCode.Internal.INVALID_PARAMETER, "非法的头像写入路径");
        }
        if (Files.exists(targetFile, LinkOption.NOFOLLOW_LINKS) && Files.isSymbolicLink(targetFile)) {
            throw new ApiException(ErrorCode.Internal.INVALID_PARAMETER, "拒绝向软链接目标写入头像文件");
        }
        try {
            Files.write(targetFile, bytes);
        } catch (IOException e) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_FAILED, e.getMessage());
        }
    }

    private AvatarBinaryResource readFromDatabase(String fileName, String safeContentType) {
        SysUserAvatarEntity entity = sysUserAvatarMapper.selectById(fileName);
        if (entity == null || entity.getFileData() == null || entity.getFileData().length == 0) {
            return null;
        }
        String sha256 = StrUtil.isNotBlank(entity.getSha256())
                ? entity.getSha256()
                : computeSha256Hex(entity.getFileData());
        return new AvatarBinaryResource(
                fileName,
                safeContentType,
                entity.getFileData(),
                sha256,
                "\"sha256-" + sha256 + "\""
        );
    }

    private AvatarBinaryResource readFromDiskDir(Path baseRoot,
                                                 Path dir,
                                                 String fileName,
                                                 String safeContentType) {
        try {
            if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(dir)) {
                return null;
            }
            if (!FileUploadUtils.isRealPathWithinBaseDir(baseRoot, dir)) {
                return null;
            }
            Path file = dir.resolve(fileName).normalize();
            if (!file.startsWith(dir)
                    || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                    || Files.isSymbolicLink(file)
                    || !FileUploadUtils.isRealPathWithinBaseDir(baseRoot, file)) {
                return null;
            }
            byte[] bytes = Files.readAllBytes(file);
            if (bytes.length == 0) {
                return null;
            }
            String sha256 = computeSha256Hex(bytes);
            return new AvatarBinaryResource(
                    fileName,
                    safeContentType,
                    bytes,
                    sha256,
                    "\"sha256-" + sha256 + "\""
            );
        } catch (Exception e) {
            log.warn("[头像存储] 从磁盘目录 {} 读取头像 {} 异常: {}", dir, fileName, e.getMessage());
            return null;
        }
    }

    private void ensureDirectorySafely(Path baseRoot, Path targetDir) {
        verifyNoSymlinkEscape(baseRoot, targetDir);
        try {
            if (!Files.exists(baseRoot)) {
                Files.createDirectories(baseRoot);
            }
            if (!Files.exists(targetDir)) {
                Files.createDirectories(targetDir);
            }
            if (Files.isSymbolicLink(targetDir) || !FileUploadUtils.isRealPathWithinBaseDir(baseRoot, targetDir)) {
                throw new ApiException(ErrorCode.Internal.INVALID_PARAMETER, "检测到软链接目录越界逃逸");
            }
        } catch (ApiException e) {
            throw e;
        } catch (IOException e) {
            throw new ApiException(ErrorCode.Business.UPLOAD_FILE_FAILED, "创建头像目录失败: " + e.getMessage());
        }
    }

    private void verifyNoSymlinkEscape(Path baseRoot, Path targetDir) {
        if (Files.isSymbolicLink(baseRoot)) {
            throw new ApiException(ErrorCode.Internal.INVALID_PARAMETER, "安全根目录不得为软链接");
        }
        Path cursor = targetDir;
        while (cursor != null && !cursor.equals(baseRoot)) {
            if (Files.exists(cursor, LinkOption.NOFOLLOW_LINKS) && Files.isSymbolicLink(cursor)) {
                throw new ApiException(ErrorCode.Internal.INVALID_PARAMETER, "头像存储路径中禁止包含软链接节点");
            }
            cursor = cursor.getParent();
        }
        if (Files.exists(baseRoot)) {
            Path probe = targetDir;
            while (probe != null && !Files.exists(probe, LinkOption.NOFOLLOW_LINKS)) {
                probe = probe.getParent();
            }
            if (probe != null && !FileUploadUtils.isRealPathWithinBaseDir(baseRoot, probe)) {
                throw new ApiException(ErrorCode.Internal.INVALID_PARAMETER, "头像存储目录越出安全根目录真实边界");
            }
        }
    }

    private void deleteFileSafelyInDir(Path baseRoot, Path dir, String fileName) {
        try {
            if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)
                    || Files.isSymbolicLink(dir)
                    || !FileUploadUtils.isRealPathWithinBaseDir(baseRoot, dir)) {
                return;
            }
            Path target = dir.resolve(fileName).normalize();
            if (!target.startsWith(dir)
                    || !Files.exists(target, LinkOption.NOFOLLOW_LINKS)
                    || Files.isSymbolicLink(target)
                    || !FileUploadUtils.isRealPathWithinBaseDir(baseRoot, target)) {
                return;
            }
            Files.deleteIfExists(target);
        } catch (IOException ignored) {
        }
    }

    private long countValidAvatarsInDir(Path baseRoot, Path dir) {
        Map<String, String> found = new LinkedHashMap<>();
        collectValidFileNamesFromDir(baseRoot, dir, found, "COUNT");
        return found.size();
    }

    private void collectValidFileNamesFromDir(Path baseRoot,
                                              Path dir,
                                              Map<String, String> collector,
                                              String sourceTag) {
        try {
            if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)
                    || Files.isSymbolicLink(dir)
                    || !FileUploadUtils.isRealPathWithinBaseDir(baseRoot, dir)) {
                return;
            }
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
                for (Path entry : stream) {
                    if (!Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(entry)) {
                        continue;
                    }
                    String fn = entry.getFileName() != null ? entry.getFileName().toString() : "";
                    if (isValidSafeAvatarFileName(fn)) {
                        collector.putIfAbsent(fn, sourceTag);
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private String getConfigValueCachedOrDb(ConfigKeyEnum keyEnum) {
        String key = keyEnum.getValue();
        if (CacheCenter.configCache != null) {
            String cached = CacheCenter.configCache.get(key);
            if (StrUtil.isNotBlank(cached)) {
                return cached;
            }
        }
        String fromDb = sysConfigRepo.getConfigValueByKey(key);
        return StrUtil.isNotBlank(fromDb) ? fromDb : keyEnum.getDefaultValue();
    }

    private void upsertSystemConfig(ConfigKeyEnum keyEnum, String newValue, Long operatorId) {
        SysConfigEntity existing = sysConfigRepo.getOne(
                new QueryWrapper<SysConfigEntity>().eq("config_key", keyEnum.getValue()));
        if (existing != null) {
            existing.setConfigValue(newValue);
            existing.setUpdaterId(operatorId);
            existing.setUpdateTime(LocalDateTime.now());
            sysConfigRepo.updateById(existing);
        } else {
            SysConfigEntity created = new SysConfigEntity();
            created.setConfigName(keyEnum.getDescription());
            created.setConfigKey(keyEnum.getValue());
            created.setConfigOptions(Objects.requireNonNullElse(keyEnum.getOption(), ""));
            created.setConfigValue(newValue);
            created.setIsAllowChange(Boolean.TRUE);
            created.setCreatorId(operatorId);
            created.setCreateTime(LocalDateTime.now());
            created.setRemark(keyEnum.getRemark());
            sysConfigRepo.save(created);
        }
        if (CacheCenter.configCache != null) {
            CacheCenter.configCache.invalidate(keyEnum.getValue());
        }
    }

    private static String extractExtension(MultipartFile file) {
        String ext = FilenameUtils.getExtension(Objects.requireNonNullElse(file.getOriginalFilename(), ""));
        if (StrUtil.isBlank(ext) && StrUtil.isNotBlank(file.getContentType())) {
            String ct = file.getContentType().toLowerCase(Locale.ROOT);
            if (ct.contains("jpeg") || ct.contains("jpg")) return "jpg";
            if (ct.contains("png")) return "png";
            if (ct.contains("gif")) return "gif";
            if (ct.contains("webp")) return "webp";
            if (ct.contains("bmp")) return "bmp";
        }
        return Objects.requireNonNullElse(ext, "").trim().toLowerCase(Locale.ROOT);
    }

    private static String generateSafeAvatarFileName(String originalFilename, String cleanExt) {
        String rawBase = FilenameUtils.getBaseName(Objects.requireNonNullElse(originalFilename, ""));
        String safeBase = rawBase.replaceAll("[^a-zA-Z0-9_-]", "");
        if (safeBase.isBlank()) {
            safeBase = "avatar";
        } else if (safeBase.length() > 40) {
            safeBase = safeBase.substring(0, 40);
        }
        return StrUtil.format("{}_{}_{}.{}",
                DateUtil.format(DateUtil.date(), DatePattern.PURE_DATETIME_PATTERN),
                safeBase,
                IdUtil.simpleUUID(),
                cleanExt);
    }

    public static String computeSha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(data));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to compute SHA-256 digest", e);
        }
    }
}
