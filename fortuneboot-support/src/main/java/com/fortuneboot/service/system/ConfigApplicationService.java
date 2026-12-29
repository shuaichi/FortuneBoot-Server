package com.fortuneboot.service.system;

import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.enums.common.AvatarStorageModeEnum;
import com.fortuneboot.common.enums.common.ConfigKeyEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.system.ConfigAddCommand;
import com.fortuneboot.domain.dto.configKeyDTO;
import com.fortuneboot.infrastructure.user.AuthenticationUtils;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.service.cache.CacheCenter;
import com.fortuneboot.domain.command.system.ConfigUpdateCommand;
import com.fortuneboot.domain.dto.ConfigDTO;
import com.fortuneboot.factory.system.model.ConfigModel;
import com.fortuneboot.domain.query.system.ConfigQuery;
import com.fortuneboot.domain.entity.system.SysConfigEntity;
import com.fortuneboot.factory.system.factory.ConfigModelFactory;
import com.fortuneboot.repository.system.SysConfigRepo;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.util.List;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * @author valarchie
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConfigApplicationService {

    private final ConfigModelFactory configModelFactory;

    private final SysConfigRepo configRepository;

    public PageDTO<ConfigDTO> getConfigList(ConfigQuery query) {
        QueryWrapper<SysConfigEntity> wrapper = query.toQueryWrapper();
        if (!isCurrentUserSuperAdmin()) {
            wrapper.notIn("config_key",
                    ConfigKeyEnum.AVATAR_STORAGE_MODE.getValue(),
                    ConfigKeyEnum.AVATAR_DISK_SUB_DIR.getValue());
        }
        Page<SysConfigEntity> page = configRepository.page(query.toPage(), wrapper);
        List<ConfigDTO> records = page.getRecords().stream().map(ConfigDTO::new).collect(Collectors.toList());
        return new PageDTO<>(records, page.getTotal());
    }

    public ConfigDTO getConfigInfo(Long id) {
        SysConfigEntity byId = configRepository.getById(id);
        if (byId != null && ConfigKeyEnum.isSuperAdminAvatarStorageKey(byId.getConfigKey())) {
            requireSuperAdminForAvatarStorageKey();
        }
        return new ConfigDTO(byId);
    }

    public void updateConfig(ConfigUpdateCommand updateCommand) {
        ConfigModel configModel = configModelFactory.loadById(updateCommand.getConfigId());
        if (ConfigKeyEnum.isSuperAdminAvatarStorageKey(configModel.getConfigKey())) {
            requireSuperAdminForAvatarStorageKey();
            validateAvatarStorageConfigValue(configModel.getConfigKey(), updateCommand.getConfigValue());
        }
        configModel.loadUpdateCommand(updateCommand);

        configModel.checkCanBeModify();

        configModel.updateById();

        if (CacheCenter.configCache != null) {
            CacheCenter.configCache.invalidate(configModel.getConfigKey());
        }
        log.info("[系统参数] 更新参数成功并已刷新缓存, configId={}, configKey={}, newValue={}",
                configModel.getConfigId(), configModel.getConfigKey(), configModel.getConfigValue());
    }

    public List<configKeyDTO> getSystemConfigOptions() {
        boolean superAdmin = isCurrentUserSuperAdmin();
        List<ConfigKeyEnum> configKeyDTOS = ConfigKeyEnum.getAllConfigKeys().stream()
                .filter(k -> superAdmin || !ConfigKeyEnum.isSuperAdminAvatarStorageKey(k.getValue()))
                .toList();
        return configKeyDTOS.stream().map(configKeyDTO::new).toList();
    }

    public void addSystemConfig(ConfigAddCommand configAddCommand) {
        if (ConfigKeyEnum.isSuperAdminAvatarStorageKey(configAddCommand.getConfigKey())) {
            requireSuperAdminForAvatarStorageKey();
            validateAvatarStorageConfigValue(configAddCommand.getConfigKey(), configAddCommand.getConfigValue());
        }
        ConfigModel configModel = configModelFactory.create();
        configModel.loadAddCommand(configAddCommand);
        configModel.checkConfigKeyUnique();
        configModel.checkCanBeModify();
        configModel.insert();
        if (CacheCenter.configCache != null) {
            CacheCenter.configCache.invalidate(configModel.getConfigKey());
        }
        log.info("[系统参数] 新增参数成功并已清理负缓存, configId={}, configKey={}, configValue={}",
                configModel.getConfigId(), configModel.getConfigKey(), configModel.getConfigValue());
    }

    public void deleteSystemConfig(Long configId) {
        ConfigModel configModel = configModelFactory.loadById(configId);
        String configKey = configModel.getConfigKey();
        if (ConfigKeyEnum.isSuperAdminAvatarStorageKey(configKey)) {
            requireSuperAdminForAvatarStorageKey();
        }
        configModel.deleteById();
        if (CacheCenter.configCache != null && configKey != null) {
            CacheCenter.configCache.invalidate(configKey);
        }
        log.info("[系统参数] 删除参数成功并已清理缓存, configId={}, configKey={}", configId, configKey);
    }

    private boolean isCurrentUserSuperAdmin() {
        try {
            SystemLoginUser current = AuthenticationUtils.getSystemLoginUser();
            return current != null && current.isAdmin();
        } catch (Exception ignored) {
            return false;
        }
    }

    private void requireSuperAdminForAvatarStorageKey() {
        SystemLoginUser current = null;
        try {
            current = AuthenticationUtils.getSystemLoginUser();
        } catch (Exception ignored) {
        }
        AvatarStorageService.requireSuperAdmin(current);
    }

    private void validateAvatarStorageConfigValue(String key, String rawVal) {
        if (ConfigKeyEnum.AVATAR_STORAGE_MODE.getValue().equals(key)) {
            try {
                AvatarStorageModeEnum.parseStrict(rawVal);
            } catch (IllegalArgumentException e) {
                throw new ApiException(ErrorCode.Internal.INVALID_PARAMETER, e.getMessage());
            }
        } else if (ConfigKeyEnum.AVATAR_DISK_SUB_DIR.getValue().equals(key)) {
            AvatarStorageService.validateAndNormalizeSubDir(rawVal);
        }
    }
}
