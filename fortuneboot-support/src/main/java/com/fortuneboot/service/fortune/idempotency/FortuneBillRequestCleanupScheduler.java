package com.fortuneboot.service.fortune.idempotency;

import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.dao.fortune.FortuneBillRequestMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * M0-S7 90 天过期普通流水幂等收据清理调度器（启动补扫 + 每日定时 LIMIT 1000 分批清理）。
 * <p>
 * 【工程约束 / 防误报】：
 * 采用「SELECT id ... WHERE expires_at <= ? ORDER BY expires_at ASC LIMIT 1000」+「DELETE ... WHERE id IN (...)」
 * 两步式小批量清理，100% 兼容 SQLite（默认不支持 DELETE ... ORDER BY ... LIMIT）与 MySQL（避免大事务间隙锁放大）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FortuneBillRequestCleanupScheduler {

    public static final int CLEANUP_BATCH_LIMIT = 1000;
    private static final int MAX_BATCHES_PER_RUN = 200;

    private final FortuneBillRequestMapper fortuneBillRequestMapper;

    @Autowired(required = false)
    private FortuneBootConfig fortuneBootConfig;

    private final AtomicBoolean running = new AtomicBoolean(false);

    @EventListener(ApplicationReadyEvent.class)
    public void cleanupOnStartup() {
        cleanupExpiredReceipts();
    }

    @Scheduled(cron = "${fortuneboot.bill-request.cleanup-cron:0 30 3 * * ?}")
    public void cleanupDaily() {
        cleanupExpiredReceipts();
    }

    public int cleanupExpiredReceipts() {
        return cleanupExpiredReceipts(resolveCurrentServerSecond());
    }

    public int cleanupExpiredReceipts(LocalDateTime cutoffTime) {
        if (!running.compareAndSet(false, true)) {
            return 0;
        }
        int totalDeleted = 0;
        try {
            LocalDateTime effectiveCutoff = cutoffTime != null ? cutoffTime : resolveCurrentServerSecond();
            for (int batch = 0; batch < MAX_BATCHES_PER_RUN; batch++) {
                List<Long> expiredIds = fortuneBillRequestMapper.selectExpiredIds(effectiveCutoff, CLEANUP_BATCH_LIMIT);
                if (CollectionUtils.isEmpty(expiredIds)) {
                    break;
                }
                int deleted = fortuneBillRequestMapper.deleteByIdsInBatch(expiredIds);
                totalDeleted += Math.max(deleted, 0);
                if (expiredIds.size() < CLEANUP_BATCH_LIMIT || deleted <= 0) {
                    break;
                }
            }
            if (totalDeleted > 0) {
                log.info("[M0-S7 幂等收据清理] 分批清理过期普通流水幂等收据完成, deletedCount={}, cutoff={}",
                        totalDeleted, effectiveCutoff);
            }
        } catch (Exception ex) {
            log.warn("[M0-S7 幂等收据清理] 清理过期普通流水幂等收据发生异常（将于下一调度周期自动幂等续扫）: {}",
                    ex.getMessage(), ex);
        } finally {
            running.set(false);
        }
        return totalDeleted;
    }

    private LocalDateTime resolveCurrentServerSecond() {
        String zone = fortuneBootConfig != null
                ? fortuneBootConfig.resolveEffectiveTimezone()
                : FortuneBootConfig.DEFAULT_SERVER_TIMEZONE;
        return LocalDateTime.now(ZoneId.of(zone)).withNano(0);
    }
}
