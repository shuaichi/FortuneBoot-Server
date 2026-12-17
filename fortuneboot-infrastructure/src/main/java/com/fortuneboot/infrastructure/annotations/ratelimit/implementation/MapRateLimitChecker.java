package com.fortuneboot.infrastructure.annotations.ratelimit.implementation;

import cn.hutool.cache.impl.LRUCache;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.infrastructure.annotations.ratelimit.RateLimit;
import com.google.common.util.concurrent.RateLimiter;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * @author valarchie
 */
@SuppressWarnings("UnstableApiUsage")
@Component
@RequiredArgsConstructor
@Slf4j
public class MapRateLimitChecker extends AbstractRateLimitChecker{

    /**
     * 按接口 key 分桶隔离 LRU 缓存，防止单个公开接口被刷空影响全站限流
     */
    private final ConcurrentHashMap<String, LRUCache<String, RateLimiter>> buckets = new ConcurrentHashMap<>();


    @Override
    public void check(RateLimit rateLimit) {
        String combinedKey = rateLimit.limitType().generateCombinedKey(rateLimit);
        LRUCache<String, RateLimiter> bucket = buckets.computeIfAbsent(
            rateLimit.key(), k -> new LRUCache<>(4096)
        );

        RateLimiter rateLimiter = bucket.get(combinedKey,
            () -> RateLimiter.create((double) rateLimit.maxCount() / rateLimit.time())
        );

        if (!rateLimiter.tryAcquire()) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_TOO_OFTEN);
        }

        log.info("限制请求key:{}, combined key:{}", rateLimit.key(), combinedKey);
    }

}
