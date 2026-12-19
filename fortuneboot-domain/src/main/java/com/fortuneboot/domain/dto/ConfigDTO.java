package com.fortuneboot.domain.dto;

import cn.hutool.core.collection.ListUtil;
import cn.hutool.core.convert.Convert;
import cn.hutool.core.util.StrUtil;
import com.fortuneboot.common.enums.BasicEnumUtil;
import com.fortuneboot.common.enums.common.YesOrNoEnum;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.domain.entity.system.SysConfigEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;

/**
 * @author valarchie
 */
@Slf4j
@Data
@Schema(name = "ConfigDTO", description = "配置信息")
public class ConfigDTO {

    public ConfigDTO(SysConfigEntity entity) {
        if (entity != null) {
            configId = entity.getConfigId() + "";
            configName = entity.getConfigName();
            configKey = entity.getConfigKey();
            configValue = entity.getConfigValue();
            configOptions = parseConfigOptionsSafely(entity.getConfigKey(), entity.getConfigOptions());
            isAllowChange = Convert.toInt(entity.getIsAllowChange());
            isAllowChangeStr = BasicEnumUtil.getDescriptionByBool(YesOrNoEnum.class, entity.getIsAllowChange());
            remark = entity.getRemark();
            createTime = entity.getCreateTime();
        }
    }

    private static List<String> parseConfigOptionsSafely(String configKey, String rawOptions) {
        if (StrUtil.isBlank(rawOptions)) {
            return ListUtil.empty();
        }
        String trimmed = rawOptions.trim();
        if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) {
            log.warn("[系统参数] 读取到非数组格式 configOptions，已降级为空列表, configKey={}", configKey);
            return ListUtil.empty();
        }
        try {
            List<String> parsed = JacksonUtil.fromList(trimmed, String.class);
            return parsed == null ? ListUtil.empty() : parsed;
        } catch (Exception e) {
            log.warn("[系统参数] 解析 configOptions JSON 失败，已降级为空列表, configKey={}", configKey);
            return ListUtil.empty();
        }
    }

    private String configId;
    private String configName;
    private String configKey;
    private String configValue;
    private List<String> configOptions;
    private Integer isAllowChange;
    private String isAllowChangeStr;
    private String remark;
    private LocalDateTime createTime;

}
