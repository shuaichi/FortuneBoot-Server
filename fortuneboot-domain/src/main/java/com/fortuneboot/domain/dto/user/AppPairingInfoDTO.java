package com.fortuneboot.domain.dto.user;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 已登录用户获取移动端 App 连接与自签 TLS 证书 64 位安全指纹配对信息
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "移动端 App 连接与 TLS 证书配对信息")
public class AppPairingInfoDTO {

    @Schema(description = "服务端是否激活内置 TLS 或已注入证书指纹")
    private boolean tlsActive;

    @Schema(description = "服务端监听端口")
    private Integer serverPort;

    @Schema(description = "指纹提取来源（JVM_KEYSTORE / JVM_PEM_CERT / ENV_SHA256 / NONE）")
    private String fingerprintSource;

    @Schema(description = "64 位小写十六进制 SHA-256(cert.der) 证书指纹")
    private String certSha256Fingerprint;

    @Schema(description = "末尾 8 位大写只读视觉复核码（TLS-OOB-8）")
    private String oob8;

    @Schema(description = "标准配对 URI 基础串")
    private String pairingUri;
}
