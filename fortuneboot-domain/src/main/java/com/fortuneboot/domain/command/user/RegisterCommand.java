package com.fortuneboot.domain.command.user;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户公开注册请求参数（包含图形验证码字段与可选 RSA 加密标识）
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class RegisterCommand extends AddUserCommand {

    @Schema(description = "图形验证码")
    private String captchaCode;

    @Schema(description = "图形验证码缓存Key")
    private String captchaCodeKey;

    @Schema(description = "密码是否采用RSA公钥加密传输（默认false保持向后兼容）")
    private Boolean rsaEncrypted;
}
