package com.fortuneboot.domain.command.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author valarchie
 */
@Data
public class UpdateProfileCommand {

    private Long userId;

    private Integer sex;

    @Size(max = 32, message = "用户昵称长度不能超过32个字符")
    private String nickname;

    @Size(max = 18, message = "手机号码长度不能超过18个字符")
    private String phoneNumber;

    @Email(message = "邮箱格式不正确")
    @Size(max = 128, message = "邮箱长度不能超过128个字符")
    private String email;

}
