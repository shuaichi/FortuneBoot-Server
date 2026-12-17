package com.fortuneboot.common.utils.ip;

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
     * website for query geography address from ip
     */
    public static final String ADDRESS_QUERY_SITE = "http://whois.pconline.com.cn/ipJson.jsp";


    public static IpRegion getIpRegion(String ip) {
        if (StrUtil.isBlank(ip) || IpUtil.isValidIpv6(ip) || !IpUtil.isValidIpv4(ip)) {
            return null;
        }

        if (FortuneBootConfig.isAddressEnabled()) {
            try {
                String rspStr = HttpRequest.get(ADDRESS_QUERY_SITE + "?ip=" + ip + "&json=true")
                    .charset(CharsetUtil.CHARSET_GBK)
                    .setConnectionTimeout(2000)
                    .setReadTimeout(3000)
                    .execute()
                    .body();

                if (StrUtil.isEmpty(rspStr)) {
                    log.error("获取地理位置异常 {}", ip);
                    return null;
                }

                String province = JacksonUtil.getAsString(rspStr, "pro");
                String city = JacksonUtil.getAsString(rspStr, "city");
                return new IpRegion(province, city);
            } catch (Exception e) {
                log.error("获取地理位置异常 {}", ip);
            }
        }
        return null;
    }

}
