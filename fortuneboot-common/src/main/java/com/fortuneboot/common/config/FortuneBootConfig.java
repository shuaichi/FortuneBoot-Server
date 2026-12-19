package com.fortuneboot.common.config;

import com.fortuneboot.common.constant.Constants;
import java.io.File;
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

    @Value("${db.sqlite.path:./data/fortuneboot.db}")
    private String sqliteDbPath;

    @Value("${fortuneboot.secret-file:}")
    private String secretFile;

    @Value("${fortuneboot.secret-persist-enabled:true}")
    private boolean secretPersistEnabled = true;

    @PostConstruct
    public void initEphemeralRsaKeysIfAbsent() {
        if ((rsaPrivateKey == null || rsaPrivateKey.isBlank()) || (rsaPublicKey == null || rsaPublicKey.isBlank())) {
            LocalSecretBootstrap.SecretBundle bundle =
                    LocalSecretBootstrap.resolveOrGenerate(secretFile, sqliteDbPath, secretPersistEnabled);
            rsaPrivateKey = bundle.rsaPrivateKey();
            rsaPublicKey = bundle.rsaPublicKey();
            if (bundle.persisted()) {
                log.info("未显式注入 RSA_PRIVATE_KEY / RSA_PUBLIC_KEY，已加载数据目录持久化的实例专属 RSA 密钥对");
            } else {
                log.warn("未配置 RSA_PRIVATE_KEY / RSA_PUBLIC_KEY，已生成本次启动专用的临时 2048 位 RSA 密钥对");
            }
        }
    }

    public static void restoreRawFileBaseDir(String rawFileBaseDir) {
        FortuneBootConfig.fileBaseDir = rawFileBaseDir;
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
     * 实例演示开关
     */
    private static boolean demoEnabled;

    /**
     * 上传路径
     */
    private static String fileBaseDir;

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

    public void setFileBaseDir(String fileBaseDir) {
        FortuneBootConfig.fileBaseDir = fileBaseDir  + File.separator + Constants.RESOURCE_PREFIX;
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
