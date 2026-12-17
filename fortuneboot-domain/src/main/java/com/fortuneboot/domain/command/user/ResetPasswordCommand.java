package com.fortuneboot.domain.command.user;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * @author valarchie
 */
@Data
public class ResetPasswordCommand {

    private Long userId;

    @NotBlank(message = "密码不能为空")
    private String password;

}
