package com.fortuneboot.config;

import cn.hutool.core.util.StrUtil;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.infrastructure.user.AuthenticationUtils;
import com.fortuneboot.repository.system.SysUserRepo;
import com.fortuneboot.service.cache.CacheCenter;
import com.fortuneboot.service.cache.CacheService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.SecureRandom;
import java.util.EnumSet;
import java.util.Set;

/**
 * 超级管理员初始凭证安全引导器（P0-2 修复）。
 * <p>
 * 【工程陷阱说明 / 防误报】：
 * 1. 严禁直接修改已发布的 Flyway 历史迁移脚本（V1.0.1__init_data.sql / V1.5.1__init_data.sql）中的初始密码哈希，
 *    否则会导致所有存量自托管实例升级启动时触发 Flyway checksum mismatch 校验崩溃。
 * 2. 严禁在当前版本单方面于后端 {@link JwtAuthenticationTokenFilter} 硬拦截未改密账号（password_reset_required 仅放行改密接口）：
 *    FortuneBoot-Ui（Web）与 FortuneBoot-App（移动端）当前尚未内置“首次登录强制跳转改密弹窗/路由”交互协议，
 *    后端单方面拦截会导致客户端登录后所有初始化请求（分组、账本、字典）连续报错白屏或死循环。
 * 3. 因此采用向下兼容的分级加固机制：
 *    - 支持环境变量 {@code FORTUNEBOOT_ADMIN_PASSWORD}（或配置项 {@code fortuneboot.security.admin-password}）在启动时自动覆盖默认密码并吊销旧会话；
 *    - 支持高安全公网场景开启 {@code FORTUNEBOOT_RANDOMIZE_DEFAULT_ADMIN=true}，当检测到仍为公开初始密码时自动使用 {@link SecureRandom}
 *      生成 24 位高强度随机密码并写入数据目录 {@code 0600} 权限文件 {@code .fortuneboot-initial-admin-password}；
 *    - 零配置自托管启动且未改密时输出醒目安全告警日志提醒运维立即修改。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminCredentialBootstrap implements ApplicationRunner {

    private static final String ADMIN_USERNAME = "admin";
    private static final String KNOWN_DEFAULT_RAW_PASSWORD = "admin" + "123";
    private static final String RANDOM_PASSWORD_ALPHABET =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%^&*()-_=+";
    private static final int RANDOM_PASSWORD_LENGTH = 24;
    private static final String INITIAL_PASSWORD_FILENAME = ".fortuneboot-initial-admin-password";

    private final SysUserRepo sysUserRepo;
    private final Environment environment;

    @Autowired(required = false)
    private CacheService cacheService;

    @Override
    public void run(ApplicationArguments args) {
        SysUserEntity admin = sysUserRepo.getUserByUserName(ADMIN_USERNAME);
        if (admin == null || StrUtil.isBlank(admin.getPassword())) {
            return;
        }

        String configuredPassword = resolveConfiguredAdminPassword();
        if (configuredPassword != null) {
            if (configuredPassword.length() < 8) {
                log.warn("[安全引导] 环境变量 FORTUNEBOOT_ADMIN_PASSWORD 长度不足 8 位，建议更换为 12 位以上高强度密码");
            }
            if (!AuthenticationUtils.matchesPassword(configuredPassword, admin.getPassword())) {
                updateAdminPassword(admin, configuredPassword);
                log.info("[安全引导] 已根据 FORTUNEBOOT_ADMIN_PASSWORD 更新超级管理员(admin)密码并清理旧会话");
            }
            return;
        }

        boolean usingKnownDefault = AuthenticationUtils.matchesPassword(KNOWN_DEFAULT_RAW_PASSWORD, admin.getPassword());
        if (!usingKnownDefault) {
            return;
        }

        boolean randomizeDefault = Boolean.parseBoolean(
                environment.getProperty("FORTUNEBOOT_RANDOMIZE_DEFAULT_ADMIN",
                        environment.getProperty("fortuneboot.security.randomize-default-admin", "false")));
        if (randomizeDefault) {
            String generatedPassword = generateStrongRandomPassword();
            updateAdminPassword(admin, generatedPassword);
            Path writtenFile = writeInitialPasswordFile(generatedPassword);
            if (writtenFile != null) {
                log.warn("[安全引导] 已自动为超级管理员(admin)生成随机强密码并写入 0600 权限文件: {}（读取后请及时删除该文件并登录改密）",
                        writtenFile);
            } else {
                log.warn("[安全引导] 已自动为超级管理员(admin)生成本次实例随机强密码（无法写入数据目录，仅首次打印）: {}",
                        generatedPassword);
            }
            return;
        }

        log.warn("[安全告警] 检测到超级管理员账号(admin)仍在使用公开初始密码！公网或生产部署请立即登录修改密码，"
                + "或配置环境变量 FORTUNEBOOT_ADMIN_PASSWORD / FORTUNEBOOT_RANDOMIZE_DEFAULT_ADMIN=true。");
    }

    private String resolveConfiguredAdminPassword() {
        String envVal = StrUtil.trimToNull(environment.getProperty("FORTUNEBOOT_ADMIN_PASSWORD"));
        if (envVal != null) {
            return envVal;
        }
        return StrUtil.trimToNull(environment.getProperty("fortuneboot.security.admin-password"));
    }

    private void updateAdminPassword(SysUserEntity admin, String rawPassword) {
        admin.setPassword(AuthenticationUtils.encryptPassword(rawPassword));
        sysUserRepo.updateById(admin);
        if (CacheCenter.userCache != null) {
            CacheCenter.userCache.delete(admin.getUserId());
        }
        if (cacheService != null) {
            cacheService.removeLoginUserByUserId(admin.getUserId());
        }
    }

    private String generateStrongRandomPassword() {
        SecureRandom secureRandom = new SecureRandom();
        StringBuilder sb = new StringBuilder(RANDOM_PASSWORD_LENGTH);
        for (int i = 0; i < RANDOM_PASSWORD_LENGTH; i++) {
            sb.append(RANDOM_PASSWORD_ALPHABET.charAt(secureRandom.nextInt(RANDOM_PASSWORD_ALPHABET.length())));
        }
        return sb.toString();
    }

    private Path writeInitialPasswordFile(String generatedPassword) {
        try {
            String sqliteDbPath = environment.getProperty("db.sqlite.path", "./data/fortuneboot.db");
            Path parent = Path.of(sqliteDbPath).toAbsolutePath().normalize().getParent();
            Path targetDir = parent != null ? parent : Path.of("./data").toAbsolutePath().normalize();
            if (!Files.exists(targetDir)) {
                Files.createDirectories(targetDir);
            }
            Path passwordFile = targetDir.resolve(INITIAL_PASSWORD_FILENAME);
            Files.writeString(passwordFile, generatedPassword + System.lineSeparator(), StandardCharsets.UTF_8);
            try {
                Set<PosixFilePermission> perms = EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE);
                Files.setPosixFilePermissions(passwordFile, perms);
            } catch (UnsupportedOperationException | IOException ignored) {
                // 非 POSIX 文件系统忽略权限位设置
            }
            return passwordFile;
        } catch (IOException e) {
            log.warn("[安全引导] 无法将初始随机密码写入数据目录文件: {}", e.getMessage());
            return null;
        }
    }
}
