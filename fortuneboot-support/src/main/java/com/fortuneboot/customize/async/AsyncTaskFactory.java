package com.fortuneboot.customize.async;

import cn.hutool.core.date.DateUtil;
import cn.hutool.extra.spring.SpringUtil;
import cn.hutool.http.useragent.UserAgent;
import cn.hutool.http.useragent.UserAgentUtil;
import com.fortuneboot.common.utils.ServletHolderUtil;
import com.fortuneboot.common.utils.ip.IpRegionUtil;
import com.fortuneboot.common.utils.ip.IpUtil;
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
     * 【工程陷阱说明 / 防误报】：
     * 仅在后台异步线程池工作线程（async-pool-*）内才允许按配置执行可能回退在线查询的 {@link IpRegionUtil#getBriefLocationByIp(String)}；
     * 若极端洪峰下线程池队列满并触发 {@code CallerRunsPolicy} 回落到 Web 请求线程执行，自动降级为纯本地离线解析
     * {@link IpRegionUtil#getBriefLocationByIpOffline(String)}，彻底杜绝外部网络 I/O 反噬阻塞 Tomcat 请求线程。
     */
    private static String resolveLocationSafely(String ip) {
        String threadName = Thread.currentThread().getName();
        if (threadName != null && threadName.startsWith("async-pool-")) {
            return IpRegionUtil.getBriefLocationByIp(ip);
        }
        return IpRegionUtil.getBriefLocationByIpOffline(ip);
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
        final String ip = IpUtil.getSafeClientIp(request);
        final String os = (userAgent != null && userAgent.getOs() != null)
                ? userAgent.getOs().getName() : "Unknown";

        return () -> {
            String address = resolveLocationSafely(ip);
            log.info("ip: {}, address: {}, username: {}, loginStatusEnum: {}, message: {}", ip, address, username,
                    loginStatusEnum, message);
            SysLoginInfoEntity loginInfo = new SysLoginInfoEntity();
            loginInfo.setUsername(username);
            loginInfo.setIpAddress(ip);
            loginInfo.setLoginLocation(address);
            loginInfo.setBrowser(browser);
            loginInfo.setOperationSystem(os);
            loginInfo.setMsg(message);
            loginInfo.setLoginTime(DateUtil.date());
            loginInfo.setStatus(loginStatusEnum.getValue());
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
            operationLog.setOperatorLocation(resolveLocationSafely(operationLog.getOperatorIp()));
            SpringUtil.getBean(SysOperationLogRepo.class).save(operationLog);
        };
    }

}
