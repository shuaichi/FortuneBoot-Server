package com.fortuneboot.audit;

import cn.hutool.core.codec.Base64;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.asymmetric.KeyType;
import com.fortuneboot.common.config.LocalSecretBootstrap;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("原子单元测试：零配置自托管密钥自动生成与持久化引导器")
class LocalSecretBootstrapUnitTest {

    @Test
    @DisplayName("首次零配置启动自动生成并持久化密钥文件，二次重启读取同一密钥且 RSA 公私钥可正常加解密")
    void resolveOrGenerate_persistsAndReloadsIdenticalKeys(@TempDir Path tempDir) {
        Path secretFile = tempDir.resolve("data/.fortuneboot-secrets.properties");

        LocalSecretBootstrap.SecretBundle first = LocalSecretBootstrap.resolveOrGenerate(
                secretFile.toString(), null, true);
        assertThat(first.persisted()).isTrue();
        assertThat(Files.isRegularFile(secretFile)).isTrue();
        assertThat(first.tokenSecret()).hasSizeGreaterThanOrEqualTo(64);
        assertThat(first.rsaPrivateKey()).isNotBlank();
        assertThat(first.rsaPublicKey()).isNotBlank();

        // 验证生成的 2048 位 RSA 公私钥对可完成加密->解密闭环
        String cipher = SecureUtil.rsa(null, first.rsaPublicKey())
                .encryptBase64("FortuneBoot#2026", KeyType.PublicKey);
        byte[] plainBytes = SecureUtil.rsa(first.rsaPrivateKey(), null)
                .decrypt(Base64.decode(cipher), KeyType.PrivateKey);
        assertThat(new String(plainBytes, StandardCharsets.UTF_8)).isEqualTo("FortuneBoot#2026");

        // 模拟容器重启后再次加载，必须返回完全一致的 JWT 密钥与 RSA 密钥对
        LocalSecretBootstrap.SecretBundle second = LocalSecretBootstrap.resolveOrGenerate(
                secretFile.toString(), null, true);
        assertThat(second.persisted()).isTrue();
        assertThat(second.tokenSecret()).isEqualTo(first.tokenSecret());
        assertThat(second.rsaPrivateKey()).isEqualTo(first.rsaPrivateKey());
        assertThat(second.rsaPublicKey()).isEqualTo(first.rsaPublicKey());
    }

    @Test
    @DisplayName("关闭持久化（测试环境）时生成内存随机密钥且不写磁盘文件")
    void resolveOrGenerate_whenPersistDisabled_generatesInMemoryOnly(@TempDir Path tempDir) {
        Path secretFile = tempDir.resolve("should-not-exist.properties");
        LocalSecretBootstrap.SecretBundle bundle = LocalSecretBootstrap.resolveOrGenerate(
                secretFile.toString(), null, false);
        assertThat(bundle.tokenSecret()).isNotBlank();
        assertThat(bundle.rsaPrivateKey()).isNotBlank();
        assertThat(bundle.rsaPublicKey()).isNotBlank();
        assertThat(Files.exists(secretFile)).isFalse();
    }
}
