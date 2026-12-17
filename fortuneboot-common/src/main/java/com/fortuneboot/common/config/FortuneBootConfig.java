package com.fortuneboot.common.config;

import com.fortuneboot.common.constant.Constants;
import java.io.File;
import jakarta.annotation.PostConstruct;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;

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

    @PostConstruct
    public void initEphemeralRsaKeysIfAbsent() {
        if ((rsaPrivateKey == null || rsaPrivateKey.isBlank()) || (rsaPublicKey == null || rsaPublicKey.isBlank())) {
            try {
                KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
                generator.initialize(2048);
                KeyPair pair = generator.generateKeyPair();
                rsaPrivateKey = Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded());
                rsaPublicKey = Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
                log.warn("未配置 RSA_PRIVATE_KEY / RSA_PUBLIC_KEY，已生成本次启动专用的临时 2048 位 RSA 密钥对（生产环境请通过环境变量配置固定密钥）");
            } catch (Exception e) {
                throw new IllegalStateException("初始化临时 RSA 密钥对失败", e);
            }
        }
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
