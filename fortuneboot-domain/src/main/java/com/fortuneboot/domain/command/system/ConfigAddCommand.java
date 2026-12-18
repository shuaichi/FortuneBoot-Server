package com.fortuneboot.domain.command.system;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @Author: wch
 * @CreateTime: 2025-07-04
 * @Description: 参数新增对象
 * @Version: 1.0
 */
@Data
@Schema(name = "ConfigAddCommand", description = "参数新增对象")
public class ConfigAddCommand {

    @NotBlank(message = "参数名称不能为空")
    @Size(max = 128, message = "参数名称长度不能超过128个字符")
    private String configName;

    @NotBlank(message = "参数键名不能为空")
    @Size(max = 128, message = "参数键名长度不能超过128个字符")
    private String configKey;

    @NotBlank(message = "参数键值不能为空")
    @Size(max = 128, message = "参数键值长度不能超过128个字符")
    private String configValue;

    @Size(max = 256, message = "参数可选项长度不能超过256个字符")
    private String configOptions;

    @NotNull(message = "是否允许修改不能为空")
    private Boolean isAllowChange;

    @Size(max = 512, message = "备注长度不能超过512个字符")
    private String remark;

}
