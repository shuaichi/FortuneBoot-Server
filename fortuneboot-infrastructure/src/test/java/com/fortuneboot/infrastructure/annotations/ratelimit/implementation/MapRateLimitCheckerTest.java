package com.fortuneboot.infrastructure.annotations.ratelimit.implementation;

import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.infrastructure.annotations.ratelimit.RateLimit;
import com.fortuneboot.infrastructure.annotations.ratelimit.RateLimit.CacheType;
import com.fortuneboot.infrastructure.annotations.ratelimit.RateLimit.LimitType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.annotation.Annotation;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("内存滑动时间窗限流器单元测试")
class MapRateLimitCheckerTest {

    private RateLimit stubRateLimit(String key, int timeSeconds, int maxCount) {
        return new RateLimit() {
            @Override
            public Class<? extends Annotation> annotationType() {
                return RateLimit.class;
            }

            @Override
            public String key() {
                return key;
            }

            @Override
            public int time() {
                return timeSeconds;
            }

            @Override
            public int maxCount() {
                return maxCount;
            }

            @Override
            public LimitType limitType() {
                return LimitType.GLOBAL;
            }

            @Override
            public CacheType cacheType() {
                return CacheType.MEMORY;
            }
        };
    }

    @Test
    @DisplayName("同一时间窗内允许连续突发达到 maxCount 次，第 maxCount+1 次精准触发限流且不同 key 互不干扰")
    void allowsConfiguredBurstWithinWindowAndIsolatesKeys() {
        MapRateLimitChecker checker = new MapRateLimitChecker();
        RateLimit captchaLimit = stubRateLimit("TestCaptcha:", 10, 5);
        RateLimit otherLimit = stubRateLimit("TestOther:", 10, 2);

        for (int i = 0; i < 5; i++) {
            assertDoesNotThrow(() -> checker.check(captchaLimit));
        }
        ApiException ex = assertThrows(ApiException.class, () -> checker.check(captchaLimit));
        assertEquals(ErrorCode.Client.COMMON_REQUEST_TOO_OFTEN, ex.getErrorCode());

        // 另一接口分桶不受影响
        assertDoesNotThrow(() -> checker.check(otherLimit));
        assertDoesNotThrow(() -> checker.check(otherLimit));
        assertThrows(ApiException.class, () -> checker.check(otherLimit));
    }
}
