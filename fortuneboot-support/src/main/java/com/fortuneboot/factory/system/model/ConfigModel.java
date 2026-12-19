package com.fortuneboot.factory.system.model;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.ListUtil;
import cn.hutool.core.util.StrUtil;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.domain.command.system.ConfigAddCommand;
import com.fortuneboot.domain.command.system.ConfigUpdateCommand;
import com.fortuneboot.domain.entity.system.SysConfigEntity;
import com.fortuneboot.repository.system.SysConfigRepo;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.extern.slf4j.Slf4j;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * @author valarchie
 */
@Slf4j
@EqualsAndHashCode(callSuper = true)
@Data
public class ConfigModel extends SysConfigEntity {

    private SysConfigRepo configRepository;

    private Set<String> configOptionSet;

    public ConfigModel(SysConfigRepo configRepository) {
        this.configRepository = configRepository;
    }

    public ConfigModel(SysConfigEntity entity, SysConfigRepo configRepository) {
        BeanUtil.copyProperties(entity, this);

        this.configOptionSet = parseConfigOptions(entity.getConfigOptions());

        this.configRepository = configRepository;
    }

    public void loadUpdateCommand(ConfigUpdateCommand updateCommand) {
        this.setConfigValue(updateCommand.getConfigValue());
    }


    public void checkCanBeModify() {
        if (StrUtil.isBlank(getConfigValue())) {
            throw new ApiException(ErrorCode.Business.CONFIG_VALUE_IS_NOT_ALLOW_TO_EMPTY);
        }

        if (!configOptionSet.isEmpty() && !configOptionSet.contains(getConfigValue())) {
            throw new ApiException(ErrorCode.Business.CONFIG_VALUE_IS_NOT_IN_OPTIONS);
        }
    }

    public void loadAddCommand(ConfigAddCommand configAddCommand) {
        if (Objects.nonNull(configAddCommand)) {
            BeanUtil.copyProperties(configAddCommand, this, "configId");
            if (Objects.isNull(this.getConfigOptions())) {
                this.setConfigOptions("");
            }
            validateConfigOptionsOnWrite(this.getConfigOptions());
            this.configOptionSet = parseConfigOptions(this.getConfigOptions());
        }
    }

    private void validateConfigOptionsOnWrite(String rawOptions) {
        if (StrUtil.isBlank(rawOptions)) {
            return;
        }
        String trimmed = rawOptions.trim();
        if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "参数可选项必须为合法的 JSON 字符串数组");
        }
        try {
            List<String> options = JacksonUtil.fromList(trimmed, String.class);
            if (options == null) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "参数可选项必须为合法的 JSON 字符串数组");
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "参数可选项必须为合法的 JSON 字符串数组");
        }
    }

    public void checkConfigKeyUnique() {
        if (configRepository.checkConfigKeyUnique(getConfigKey())) {
            throw new ApiException(ErrorCode.Business.CONFIG_KEY_IS_NOT_UNIQUE, getConfigKey());
        }
    }

    private Set<String> parseConfigOptions(String rawOptions) {
        if (StrUtil.isBlank(rawOptions)) {
            return new HashSet<>();
        }
        String trimmed = rawOptions.trim();
        if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) {
            log.warn("[系统参数] 参数可选项 JSON 非数组格式，已降级为空选项集, configKey={}", this.getConfigKey());
            return new HashSet<>();
        }
        try {
            List<String> options = JacksonUtil.fromList(trimmed, String.class);
            return options == null ? new HashSet<>() : new HashSet<>(options);
        } catch (Exception e) {
            log.warn("[系统参数] 参数可选项 JSON 解析失败，已降级为空选项集, configKey={}", this.getConfigKey());
            return new HashSet<>();
        }
    }
}
