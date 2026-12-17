package com.fortuneboot.domain.dto.monitor;

import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import lombok.Data;

/**
 * 当前在线会话
 *
 * @author ruoyi
 */
@Data
public class OnlineUserDTO {

    /**
     * 会话编号
     */
    private String tokenId;

    /**
     * 用户名称
     */
    private String username;

    /**
     * 登录IP地址
     */
    private String ipAddress;

    /**
     * 登录地址
     */
    private String loginLocation;

    /**
     * 浏览器类型
     */
    private String browser;

    /**
     * 操作系统
     */
    private String operationSystem;

    /**
     * 登录时间
     */
    private Long loginTime;


    public OnlineUserDTO(SystemLoginUser user) {
        this(null, user);
    }

    public OnlineUserDTO(Long sessionId, SystemLoginUser user) {
        if (user == null) {
            return;
        }
        // 仅暴露脱敏会话主键，禁止将用于 JWT 认证缓存的 cachedKey 直接返回给前端
        this.tokenId = sessionId != null ? String.valueOf(sessionId) : null;
        this.username = user.getUsername();
        this.ipAddress = user.getLoginInfo().getIpAddress();
        this.loginLocation = user.getLoginInfo().getLocation();
        this.browser = user.getLoginInfo().getBrowser();
        this.operationSystem = user.getLoginInfo().getOperationSystem();
        this.loginTime = user.getLoginInfo().getLoginTime();
    }

}
