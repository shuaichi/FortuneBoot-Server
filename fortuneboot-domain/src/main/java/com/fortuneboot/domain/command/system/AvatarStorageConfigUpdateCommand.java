package com.fortuneboot.domain.command.system;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 超管更新头像存储策略命令
 */
@Data
@Schema(description = "超管更新头像存储策略请求")
public class AvatarStorageConfigUpdateCommand {

    @NotBlank(message = "存储模式不能为空")
    @Size(max = 32, message = "存储模式长度不能超过 32 个字符")
    @Schema(description = "存储模式：DATABASE 或 LOCAL_DISK")
    private String storageMode;

    @NotBlank(message = "相对子路径不能为空")
    @Size(max = 120, message = "相对子路径长度不能超过 120 个字符")
    @Schema(description = "相对于 FILE_BASE_DIR 的安全子路径（如 attachment/avatar）")
    private String diskSubDir;
}
