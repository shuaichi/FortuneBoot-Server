package com.fortuneboot.telemetry;

import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Supplier;

/**
 * 服务端匿名生态遥测运行期无锁增量计数器（v1.9.3 心跳 v1.1 协议）。
 * <p>
 * 仅维护粗粒度业务动作发生次数（绝不记录任何用户身份、账本名称或金额数字）：
 * 1. 采用无锁 {@link LongAdder} 在业务线程 O(1) 累加，零锁竞争；
 * 2. 仅将当前 &gt; 0 的指标放入心跳载荷 {@code counters}；
 * 3. 仅在收到 Hub HTTP 200 回执后按本次上报快照原子扣减 {@code add(-reported)}，并发新增增量零丢失，网络失败自动留存至下次合并上报。
 */
@Component
public class ServerEcosystemTelemetryCounters {

    public static final String KEY_BILLS_CREATED = "server_bills_created_delta";
    public static final String KEY_REFUNDS_CREATED = "server_refunds_created_delta";
    public static final String KEY_RECURRING_TRIGGERED = "server_recurring_triggered_delta";
    public static final String KEY_BILL_IMPORTS = "server_bill_imports_delta";
    public static final String KEY_WEB_LOGINS = "server_web_logins_delta";
    public static final String KEY_APP_LOGINS = "server_app_logins_delta";

    private static final String[] ORDERED_KEYS = {
            KEY_BILLS_CREATED,
            KEY_REFUNDS_CREATED,
            KEY_RECURRING_TRIGGERED,
            KEY_BILL_IMPORTS,
            KEY_WEB_LOGINS,
            KEY_APP_LOGINS
    };

    private static final ThreadLocal<Boolean> RECURRING_SCOPE = new ThreadLocal<>();

    private final Map<String, LongAdder> adders;

    public ServerEcosystemTelemetryCounters() {
        Map<String, LongAdder> map = new LinkedHashMap<>(ORDERED_KEYS.length);
        for (String key : ORDERED_KEYS) {
            map.put(key, new LongAdder());
        }
        this.adders = Collections.unmodifiableMap(map);
    }

    public <T> T executeInRecurringScope(Supplier<T> supplier) {
        Boolean previous = RECURRING_SCOPE.get();
        RECURRING_SCOPE.set(Boolean.TRUE);
        try {
            return supplier.get();
        } finally {
            if (previous == null) {
                RECURRING_SCOPE.remove();
            } else {
                RECURRING_SCOPE.set(previous);
            }
        }
    }

    public boolean isInRecurringScope() {
        return Boolean.TRUE.equals(RECURRING_SCOPE.get());
    }

    public void recordBillCreated() {
        if (isInRecurringScope()) {
            return;
        }
        increment(KEY_BILLS_CREATED);
    }

    public void recordRefundCreated() {
        increment(KEY_REFUNDS_CREATED);
    }

    public void recordRecurringTriggered() {
        increment(KEY_RECURRING_TRIGGERED);
    }

    public void recordBillImportSucceeded() {
        increment(KEY_BILL_IMPORTS);
    }

    public void recordWebLogin() {
        increment(KEY_WEB_LOGINS);
    }

    public void recordAppLogin() {
        increment(KEY_APP_LOGINS);
    }

    public void recordLoginSucceeded(String userAgent, String clientHeader) {
        if (isAppClientRequest(userAgent, clientHeader)) {
            recordAppLogin();
        } else {
            recordWebLogin();
        }
    }

    public static boolean isAppClientRequest(String userAgent, String clientHeader) {
        if (clientHeader != null && !clientHeader.isBlank()) {
            String lowerHeader = clientHeader.trim().toLowerCase(Locale.ROOT);
            if (lowerHeader.contains("web") || lowerHeader.contains("browser")) {
                return false;
            }
            if (lowerHeader.contains("app")
                    || lowerHeader.contains("flutter")
                    || lowerHeader.contains("ios")
                    || lowerHeader.contains("android")
                    || lowerHeader.contains("mobile")) {
                return true;
            }
        }
        if (userAgent == null || userAgent.isBlank()) {
            return false;
        }
        String lowerUa = userAgent.toLowerCase(Locale.ROOT);
        if (lowerUa.contains("fortuneboot-app")
                || lowerUa.contains("fortuneboot/")
                || lowerUa.contains("dart/")
                || lowerUa.contains("dart:io")
                || lowerUa.contains("flutter")
                || lowerUa.contains("okhttp")) {
            return true;
        }
        return lowerUa.contains("cfnetwork") && !lowerUa.contains("mozilla/");
    }

    private void increment(String key) {
        LongAdder adder = this.adders.get(key);
        if (adder != null) {
            adder.increment();
        }
    }

    public long currentDelta(String key) {
        LongAdder adder = this.adders.get(key);
        return adder != null ? Math.max(0L, adder.sum()) : 0L;
    }

    /**
     * 快照当前所有 &gt; 0 的增量计数，用于组装单次心跳上报载荷。
     */
    public Map<String, Long> snapshotPositiveDeltas() {
        Map<String, Long> snapshot = new LinkedHashMap<>();
        for (String key : ORDERED_KEYS) {
            LongAdder adder = this.adders.get(key);
            if (adder != null) {
                long value = adder.sum();
                if (value > 0L) {
                    snapshot.put(key, value);
                }
            }
        }
        return snapshot;
    }

    /**
     * 在收到 HTTP 200 成功回执后原子扣减本次已上报的增量快照，保留飞行期间并发累加的新增量。
     */
    public void acknowledgeReportedDeltas(Map<String, Long> reportedSnapshot) {
        if (reportedSnapshot == null || reportedSnapshot.isEmpty()) {
            return;
        }
        for (Map.Entry<String, Long> entry : reportedSnapshot.entrySet()) {
            Long delta = entry.getValue();
            if (delta == null || delta <= 0L) {
                continue;
            }
            LongAdder adder = this.adders.get(entry.getKey());
            if (adder != null) {
                adder.add(-delta);
            }
        }
    }
}
