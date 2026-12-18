package com.fortuneboot.infrastructure.annotations.ratelimit.implementation;

import cn.hutool.cache.impl.LRUCache;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.infrastructure.annotations.ratelimit.RateLimit;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 基于本地内存滑动时间窗的限流器（严格按 time 秒内允许 maxCount 次请求，按接口 key 分桶隔离容量）
 *
 * @author valarchie
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class MapRateLimitChecker extends AbstractRateLimitChecker {

    /**
     * 按接口 key 分桶隔离 LRU 缓存，防止单个公开接口被刷空影响全站限流
     */
    private final ConcurrentHashMap<String, LRUCache<String, SlidingWindowCounter>> buckets = new ConcurrentHashMap<>();

    @Override
    public void check(RateLimit rateLimit) {
        String combinedKey = rateLimit.limitType().generateCombinedKey(rateLimit);
        LRUCache<String, SlidingWindowCounter> bucket = buckets.computeIfAbsent(
                rateLimit.key(), k -> new LRUCache<>(4096)
        );

        long windowNanos = TimeUnit.SECONDS.toNanos(Math.max(1L, rateLimit.time()));
        int maxCount = Math.max(1, rateLimit.maxCount());
        SlidingWindowCounter counter = bucket.get(combinedKey, SlidingWindowCounter::new);

        if (!counter.tryAcquire(maxCount, windowNanos)) {
            log.info("[接口限流] 触发内存滑动窗口限流拦截, key={}, combinedKey={}, maxCount={}, windowSeconds={}",
                    rateLimit.key(), combinedKey, maxCount, rateLimit.time());
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_TOO_OFTEN);
        }

        log.debug("限制请求通过 key:{}, combined key:{}", rateLimit.key(), combinedKey);
    }

    static final class SlidingWindowCounter {
        private final Deque<Long> timestamps = new ArrayDeque<>();

        synchronized boolean tryAcquire(int maxCount, long windowNanos) {
            long now = System.nanoTime();
            long cutoff = now - windowNanos;
            while (!timestamps.isEmpty() && timestamps.peekFirst() <= cutoff) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxCount) {
                return false;
            }
            timestamps.addLast(now);
            return true;
        }
    }
}
