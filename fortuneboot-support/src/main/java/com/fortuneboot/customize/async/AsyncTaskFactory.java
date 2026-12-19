package com.fortuneboot.customize.async;

import cn.hutool.core.date.DateUtil;
import cn.hutool.extra.servlet.JakartaServletUtil;
import cn.hutool.extra.spring.SpringUtil;
import cn.hutool.http.useragent.UserAgent;
import cn.hutool.http.useragent.UserAgentUtil;
import com.fortuneboot.common.utils.ServletHolderUtil;
import com.fortuneboot.common.utils.ip.IpRegionUtil;
import com.fortuneboot.common.enums.common.LoginStatusEnum;
import com.fortuneboot.domain.entity.system.SysLoginInfoEntity;
import com.fortuneboot.domain.entity.system.SysOperationLogEntity;
import com.fortuneboot.repository.system.SysLoginInfoRepo;
import com.fortuneboot.repository.system.SysOperationLogRepo;
import lombok.extern.slf4j.Slf4j;

/**
 * 异步工厂（产生任务用）
 *
 * @author ruoyi
 */
@Slf4j
public class AsyncTaskFactory {

    private AsyncTaskFactory() {
    }

    /**
     * 记录登录信息
     *
     * @param username        用户名
     * @param loginStatusEnum 状态
     * @param message         消息
     * @return 任务task
     */
    public static Runnable loginInfoTask(final String username, final LoginStatusEnum loginStatusEnum, final String message) {
        jakarta.servlet.http.HttpServletRequest request = ServletHolderUtil.getRequest();
        final UserAgent userAgent = UserAgentUtil.parse(
                request != null ? request.getHeader("User-Agent") : "");
        final String browser = (userAgent != null && userAgent.getBrowser() != null)
                ? userAgent.getBrowser().getName() : "Unknown";
        final String ip = request != null ? JakartaServletUtil.getClientIP(request) : "127.0.0.1";
        final String address = IpRegionUtil.getBriefLocationByIp(ip);
        final String os = (userAgent != null && userAgent.getOs() != null)
                ? userAgent.getOs().getName() : "Unknown";

        log.info("ip: {}, address: {}, username: {}, loginStatusEnum: {}, message: {}", ip, address, username,
            loginStatusEnum, message);
        return () -> {
            // 封装对象
            SysLoginInfoEntity loginInfo = new SysLoginInfoEntity();
            loginInfo.setUsername(username);
            loginInfo.setIpAddress(ip);
            loginInfo.setLoginLocation(address);
            loginInfo.setBrowser(browser);
            loginInfo.setOperationSystem(os);
            loginInfo.setMsg(message);
            loginInfo.setLoginTime(DateUtil.date());
            loginInfo.setStatus(loginStatusEnum.getValue());
            // 插入数据
            SpringUtil.getBean(SysLoginInfoRepo.class).save(loginInfo);
        };
    }

    /**
     * 操作日志记录
     *
     * @param operationLog 操作日志信息
     * @return 任务task
     */
    public static Runnable recordOperationLog(final SysOperationLogEntity operationLog) {
        return () -> {
            // 远程查询操作地点
            operationLog.setOperatorLocation(IpRegionUtil.getBriefLocationByIp(operationLog.getOperatorIp()));
            SpringUtil.getBean(SysOperationLogRepo.class).save(operationLog);
        };
    }

}
