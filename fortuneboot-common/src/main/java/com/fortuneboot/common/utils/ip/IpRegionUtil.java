package com.fortuneboot.common.utils.ip;

import cn.hutool.core.util.StrUtil;

/**
 * IP地理位置工具类
 *
 * @author valarchie
 */
public class IpRegionUtil {

    private IpRegionUtil() {
    }

    /**
     * 纯本地内存解析 IP 地理位置（零外部网络 I/O，适用于同步请求线程如登录会话构建）
     */
    public static IpRegion getIpRegionOffline(String ip) {
        if (StrUtil.isEmpty(ip)) {
            return new IpRegion();
        }

        if (IpUtil.isInnerIp(ip)) {
            return new IpRegion("", "内网IP");
        }

        IpRegion ipRegionOffline = OfflineIpRegionUtil.getIpRegion(ip);
        if (ipRegionOffline != null) {
            return ipRegionOffline;
        }

        return new IpRegion();
    }

    public static String getBriefLocationByIpOffline(String ip) {
        return getIpRegionOffline(ip).briefLocation();
    }

    /**
     * 解析 IP 地理位置（离线库未命中且开启 addressEnabled 时回退在线查询，仅限异步后台任务调用）
     */
    public static IpRegion getIpRegion(String ip) {
        if (StrUtil.isEmpty(ip)) {
            return new IpRegion();
        }

        if (IpUtil.isInnerIp(ip)) {
            return new IpRegion("", "内网IP");
        }

        IpRegion ipRegionOffline = OfflineIpRegionUtil.getIpRegion(ip);
        if (ipRegionOffline != null) {
            return ipRegionOffline;
        }

        IpRegion ipRegionOnline = OnlineIpRegionUtil.getIpRegion(ip);
        if (ipRegionOnline != null) {
            return ipRegionOnline;
        }

        return new IpRegion();
    }

    public static String getBriefLocationByIp(String ip) {
        return getIpRegion(ip).briefLocation();
    }

}
