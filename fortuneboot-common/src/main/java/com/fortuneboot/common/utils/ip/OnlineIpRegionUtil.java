package com.fortuneboot.common.utils.ip;

import cn.hutool.cache.CacheUtil;
import cn.hutool.cache.impl.LRUCache;
import cn.hutool.core.util.CharsetUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpRequest;
import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import lombok.extern.slf4j.Slf4j;

/**
 * query geography address from ip
 *
 * @author valarchie
 */
@Slf4j
public class OnlineIpRegionUtil {

    private OnlineIpRegionUtil() {
    }

    /**
     * HTTPS endpoint for querying geography address from IP when fortuneboot.addressEnabled=true
     */
    public static final String ADDRESS_QUERY_SITE = "https://whois.pconline.com.cn/ipJson.jsp";

    private static final IpRegion NEGATIVE_SENTINEL = new IpRegion(null, null);
    private static final LRUCache<String, IpRegion> REGION_CACHE = CacheUtil.newLRUCache(1024, 60 * 60 * 1000L);

    public static IpRegion getIpRegion(String ip) {
        if (StrUtil.isBlank(ip) || IpUtil.isValidIpv6(ip) || !IpUtil.isValidIpv4(ip)) {
            return null;
        }

        if (FortuneBootConfig.isAddressEnabled()) {
            String trimmedIp = ip.trim();
            IpRegion cached = REGION_CACHE.get(trimmedIp, false);
            if (cached != null) {
                return cached == NEGATIVE_SENTINEL ? null : cached;
            }
            try {
                String rspStr = HttpRequest.get(ADDRESS_QUERY_SITE + "?ip=" + trimmedIp + "&json=true")
                    .charset(CharsetUtil.CHARSET_GBK)
                    .setConnectionTimeout(1500)
                    .setReadTimeout(2000)
                    .execute()
                    .body();

                if (StrUtil.isEmpty(rspStr)) {
                    log.error("获取地理位置异常 {}", trimmedIp);
                    REGION_CACHE.put(trimmedIp, NEGATIVE_SENTINEL);
                    return null;
                }

                String province = JacksonUtil.getAsString(rspStr, "pro");
                String city = JacksonUtil.getAsString(rspStr, "city");
                IpRegion resolved = new IpRegion(province, city);
                REGION_CACHE.put(trimmedIp, resolved);
                return resolved;
            } catch (Exception e) {
                log.error("获取地理位置异常 {}", trimmedIp);
                REGION_CACHE.put(trimmedIp, NEGATIVE_SENTINEL);
            }
        }
        return null;
    }

}
