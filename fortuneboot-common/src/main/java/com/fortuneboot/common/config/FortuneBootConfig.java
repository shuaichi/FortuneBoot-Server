package com.fortuneboot.common.config;

import com.fortuneboot.common.constant.Constants;
import java.io.File;
import java.time.ZoneId;
import jakarta.annotation.PostConstruct;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import org.springframework.beans.factory.annotation.Value;

/**
 * 读取项目相关配置
 * TODO 移走  不合适放在这里common包底下
 * @author valarchie
 */
@Slf4j
@Component
@ConfigurationProperties(prefix = "fortuneboot")
@Data
public class FortuneBootConfig {

    public static final String DEFAULT_SERVER_TIMEZONE = "Asia/Shanghai";

    @Value("${db.sqlite.path:./data/fortuneboot.db}")
    private String sqliteDbPath;

    @Value("${fortuneboot.secret-file:}")
    private String secretFile;

    @Value("${fortuneboot.secret-persist-enabled:true}")
    private boolean secretPersistEnabled = true;

    @PostConstruct
    public void initEphemeralRsaKeysIfAbsent() {
        String source;
        if ((rsaPrivateKey == null || rsaPrivateKey.isBlank()) || (rsaPublicKey == null || rsaPublicKey.isBlank())) {
            LocalSecretBootstrap.SecretBundle bundle =
                    LocalSecretBootstrap.resolveOrGenerate(secretFile, sqliteDbPath, secretPersistEnabled);
            rsaPrivateKey = bundle.rsaPrivateKey();
            rsaPublicKey = bundle.rsaPublicKey();
            if (bundle.persisted()) {
                source = "PERSISTED_SECRET_FILE";
                log.info("未显式注入 RSA_PRIVATE_KEY / RSA_PUBLIC_KEY，已加载数据目录持久化的实例专属 RSA 密钥对");
            } else {
                source = "EPHEMERAL_MEMORY";
                log.warn("未配置 RSA_PRIVATE_KEY / RSA_PUBLIC_KEY，已生成本次启动专用的临时 2048 位 RSA 密钥对");
            }
        } else {
            source = "ENV_OR_CONFIG";
        }
        String rsaPublicKeySha256 = LocalSecretBootstrap.computeRsaPublicKeySha256Hex(rsaPublicKey);
        log.info("[RSA-KEY-AUDIT] source={} rsaPublicKeySha256={}", source, rsaPublicKeySha256);
    }

    public static void restoreRawFileBaseDir(String rawFileBaseDir) {
        FortuneBootConfig.fileBaseDir = rawFileBaseDir;
        FortuneBootConfig.rawRootBaseDir = deriveRawRootFromFileBaseDir(rawFileBaseDir);
    }

    private static String deriveRawRootFromFileBaseDir(String dir) {
        if (dir == null || dir.isBlank()) {
            return dir;
        }
        String trimmed = dir.trim();
        String unixSuffix = "/" + Constants.RESOURCE_PREFIX;
        String winSuffix = "\\" + Constants.RESOURCE_PREFIX;
        if (trimmed.endsWith(unixSuffix)) {
            return trimmed.substring(0, trimmed.length() - unixSuffix.length());
        }
        if (trimmed.endsWith(winSuffix)) {
            return trimmed.substring(0, trimmed.length() - winSuffix.length());
        }
        return trimmed;
    }

    /**
     * 项目名称
     */
    private String name;

    /**
     * 版本
     */
    private String version;

    /**
     * 版权年份
     */
    private String copyrightYear;

    /**
     * 实例标准时区（默认 Asia/Shanghai）
     */
    private String timezone = DEFAULT_SERVER_TIMEZONE;

    /**
     * 解析规范化服务端标准时区：空白返回 Asia/Shanghai；非法时区打印 warn 日志并安全回退至 Asia/Shanghai，绝不抛异常阻塞启动。
     */
    public String resolveEffectiveTimezone() {
        if (timezone == null || timezone.isBlank()) {
            return DEFAULT_SERVER_TIMEZONE;
        }
        String candidate = timezone.trim();
        try {
            return ZoneId.of(candidate).getId();
        } catch (Exception e) {
            log.warn("检测到非法的服务端时区配置 fortuneboot.timezone='{}'，已安全回退至默认时区 {}: {}",
                    timezone, DEFAULT_SERVER_TIMEZONE, e.getMessage());
            return DEFAULT_SERVER_TIMEZONE;
        }
    }

    /**
     * 实例演示开关
     */
    private static boolean demoEnabled;

    /**
     * 上传路径（拼接了 /profile 后缀，保持历史接口兼容）
     */
    private static String fileBaseDir;

    /**
     * 原始 FILE_BASE_DIR 安全根目录（不含 /profile 后缀，如 /data/fortuneboot）
     */
    private static String rawRootBaseDir;

    /**
     * 获取地址开关
     */
    private static boolean addressEnabled;

    /**
     * 验证码类型
     */
    private static String captchaType;

    /**
     * rsa private key  静态属性的注入！！ set方法一定不能是static 方法
     */
    private static String rsaPrivateKey;

    /**
     * rsa public key
     */
    private static String rsaPublicKey;

    private static String apiPrefix;

    public static String getFileBaseDir() {
        return fileBaseDir;
    }

    public static String getRawRootBaseDir() {
        if (rawRootBaseDir != null && !rawRootBaseDir.isBlank()) {
            return rawRootBaseDir;
        }
        return deriveRawRootFromFileBaseDir(fileBaseDir);
    }

    public void setFileBaseDir(String fileBaseDir) {
        FortuneBootConfig.rawRootBaseDir = fileBaseDir;
        FortuneBootConfig.fileBaseDir = fileBaseDir + File.separator + Constants.RESOURCE_PREFIX;
    }

    public static String getApiPrefix() {
        return apiPrefix;
    }

    public void setApiPrefix(String apiDocsPathPrefix) {
        FortuneBootConfig.apiPrefix = apiDocsPathPrefix;
    }

    public static boolean isAddressEnabled() {
        return addressEnabled;
    }

    public void setAddressEnabled(boolean addressEnabled) {
        FortuneBootConfig.addressEnabled = addressEnabled;
    }

    public static String getCaptchaType() {
        return captchaType;
    }

    public void setCaptchaType(String captchaType) {
        FortuneBootConfig.captchaType = captchaType;
    }

    public static String getRsaPrivateKey() {
        return rsaPrivateKey;
    }

    public void setRsaPrivateKey(String rsaPrivateKey) {
        FortuneBootConfig.rsaPrivateKey = rsaPrivateKey;
    }

    public static String getRsaPublicKey() {
        return rsaPublicKey;
    }

    public void setRsaPublicKey(String rsaPublicKey) {
        FortuneBootConfig.rsaPublicKey = rsaPublicKey;
    }

    public static boolean isDemoEnabled() {
        return demoEnabled;
    }

    public void setDemoEnabled(boolean demoEnabled) {
        FortuneBootConfig.demoEnabled = demoEnabled;
    }

}
