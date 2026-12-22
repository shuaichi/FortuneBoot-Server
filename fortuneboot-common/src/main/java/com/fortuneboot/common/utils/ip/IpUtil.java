package com.fortuneboot.common.utils.ip;

import cn.hutool.core.lang.Validator;
import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.servlet.JakartaServletUtil;
import jakarta.servlet.http.HttpServletRequest;

import java.net.InetAddress;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;

/**
 * ip校验与可信客户端IP提取工具
 *
 * @author valarchie
 */
@Slf4j
public class IpUtil {

    public static final String INNER_IP_REGEX = "^((127\\.0\\.0\\.\\d{1,3})|(localhost)|(10\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3})|(172\\.((1[6-9])|(2\\d)|(3[01]))\\.\\d{1,3}\\.\\d{1,3})|(192\\.168\\.\\d{1,3}\\.\\d{1,3}))$";
    public static final Pattern INNER_IP_PATTERN = Pattern.compile(INNER_IP_REGEX);

    private IpUtil() {
    }

    /**
     * 安全提取客户端 IP：
     * 仅当直接连接对端（{@code request.getRemoteAddr()}）属于本机回环或内网反向代理时，才采信代理转发头（如 {@code X-Forwarded-For}）
     * 且严格校验提取出的字符串为合法 IPv4/IPv6 字面量；若公网直连客户端伪造转发头或注入非 IP 载荷，一律回退至真实 {@code remoteAddr}。
     */
    public static String getSafeClientIp(HttpServletRequest request) {
        if (request == null) {
            return "127.0.0.1";
        }
        String remoteAddr = StrUtil.trim(request.getRemoteAddr());
        if (StrUtil.isBlank(remoteAddr)) {
            return "127.0.0.1";
        }
        if (!isInnerIp(remoteAddr)) {
            return remoteAddr;
        }
        String forwarded = stripIpv6Brackets(StrUtil.trim(JakartaServletUtil.getClientIP(request)));
        if (StrUtil.isNotBlank(forwarded) && (isValidIpv4(forwarded) || isValidIpv6(forwarded))) {
            return forwarded;
        }
        return remoteAddr;
    }

    public static boolean isInnerIp(String ip) {
        if (StrUtil.isBlank(ip)) {
            return false;
        }
        String trimmed = ip.trim();
        return INNER_IP_PATTERN.matcher(trimmed).matches() || isLocalHost(trimmed);
    }

    /**
     * 【工程陷阱说明 / 防误报】：
     * 严禁将未经字面量校验的字符串（如攻击者伪造的 X-Forwarded-For 域名或畸形冒号串 a:b）传入 {@link InetAddress#getByName(String)}，
     * 否则会退化为同步阻塞 DNS 解析。此处对精确 "localhost" 内存短路返回 true，其余统一使用 JDK 22+ 标准 API
     * {@link InetAddress#ofLiteral(String)} 仅在内存中解析合法 IPv4/IPv6 数字字面量（非字面量直接抛 IllegalArgumentException，绝对零网络 DNS IO）。
     */
    public static boolean isLocalHost(String ipAddress) {
        if (StrUtil.isBlank(ipAddress)) {
            return false;
        }
        String candidate = stripIpv6Brackets(ipAddress.trim());
        if ("localhost".equalsIgnoreCase(candidate)) {
            return true;
        }
        try {
            InetAddress ia = InetAddress.ofLiteral(candidate);
            return ia.isSiteLocalAddress() || ia.isLoopbackAddress();
        } catch (IllegalArgumentException e) {
            log.debug("非合法IP字面量，跳过本地地址判定: {}", candidate);
            return false;
        }
    }

    private static String stripIpv6Brackets(String value) {
        if (value != null && value.length() > 2 && value.charAt(0) == '[' && value.charAt(value.length() - 1) == ']') {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    public static boolean isValidIpv4(String inetAddress) {
        return StrUtil.isNotBlank(inetAddress) && Validator.isIpv4(inetAddress);
    }

    public static boolean isValidIpv6(String inetAddress) {
        return StrUtil.isNotBlank(inetAddress) && Validator.isIpv6(inetAddress);
    }

}
