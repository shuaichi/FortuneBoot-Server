package com.fortuneboot.domain.command.user;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author valarchie
 */
@Data
public class UpdateUserPasswordCommand {

    private Long userId;

    @NotBlank(message = "新密码不能为空")
    @Size(max = 1024, message = "新密码参数长度超限")
    private String newPassword;

    @NotBlank(message = "旧密码不能为空")
    @Size(max = 1024, message = "旧密码参数长度超限")
    private String oldPassword;

    @Schema(description = "新旧密码是否采用RSA公钥加密传输（默认false保持向后兼容）")
    private Boolean rsaEncrypted;

    @JsonIgnore
    @AssertTrue(message = "新密码长度必须在6到50个字符之间")
    public boolean isPlainNewPasswordLengthValid() {
        if (Boolean.TRUE.equals(rsaEncrypted)) {
            return true;
        }
        return newPassword != null && newPassword.length() >= 6 && newPassword.length() <= 50;
    }

}
