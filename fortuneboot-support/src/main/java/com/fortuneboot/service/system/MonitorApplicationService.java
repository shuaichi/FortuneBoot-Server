package com.fortuneboot.service.system;

import cn.hutool.core.util.StrUtil;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.domain.dto.monitor.OnlineUserDTO;
import com.fortuneboot.domain.dto.monitor.ServerInfo;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.entity.system.SysLoginTokenEntity;
import com.fortuneboot.infrastructure.user.AuthenticationUtils;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.repository.system.SysLoginTokenRepo;
import com.fortuneboot.service.cache.CacheService;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * @author valarchie
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class MonitorApplicationService {

    private final SysLoginTokenRepo loginTokenRepo;
    private final CacheService cacheService;

    private static final int MAX_ONLINE_USER_SCAN_ROWS = 1000;

    public List<OnlineUserDTO> getOnlineUserList(String username, String ipAddress) {
        List<SysLoginTokenEntity> tokens = loginTokenRepo.listValidTokens(username, ipAddress, MAX_ONLINE_USER_SCAN_ROWS);

        return tokens.stream()
                .map(token -> {
                    try {
                        SystemLoginUser loginUser = JacksonUtil.from(token.getLoginUserJson(), SystemLoginUser.class);
                        return loginUser != null ? new OnlineUserDTO(token.getId(), loginUser) : null;
                    } catch (Exception e) {
                        log.warn("解析登录用户信息失败, tokenId: {}", token.getId(), e);
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .filter(o -> StrUtil.isEmpty(username) || username.equals(o.getUsername()))
                .filter(o -> StrUtil.isEmpty(ipAddress) || ipAddress.equals(o.getIpAddress()))
                .collect(Collectors.toList());
    }

    public void forceLogout(String sessionId) {
        if (StrUtil.isBlank(sessionId)) {
            return;
        }
        Long id;
        try {
            id = Long.parseLong(sessionId.trim());
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "无效的会话编号");
        }
        SysLoginTokenEntity tokenEntity = loginTokenRepo.getById(id);
        if (tokenEntity == null) {
            return;
        }
        SystemLoginUser current = AuthenticationUtils.getSystemLoginUser();
        if (!current.isAdmin()) {
            SystemLoginUser target = JacksonUtil.from(tokenEntity.getLoginUserJson(), SystemLoginUser.class);
            if (target != null && target.isAdmin()) {
                throw new ApiException(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);
            }
        }
        cacheService.removeLoginUser(tokenEntity.getTokenKey());
        log.info("[会话监控] 强制下线用户成功, operatorUserId={}, sessionId={}, targetUserId={}",
                current.getUserId(), id, tokenEntity.getUserId());
    }

    public ServerInfo getServerInfo() {
        return ServerInfo.fillInfo();
    }

}