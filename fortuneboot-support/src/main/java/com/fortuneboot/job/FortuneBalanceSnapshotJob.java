package com.fortuneboot.job;

import com.fortuneboot.service.fortune.FortuneBalanceSnapshotService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 账户余额快照任务
 *
 * @author zhangchi118
 * @date 2026/8/4 20:48
 **/
@Slf4j
@Component
@RequiredArgsConstructor
public class FortuneBalanceSnapshotJob {

    private static final String REBUILD_LOCK_NAME = "fortune_balance_snapshot_rebuild";
    private static final int LOCK_TIMEOUT_SECONDS = 1;

    private final FortuneBalanceSnapshotService fortuneBalanceSnapshotService;
    private final DataSource dataSource;
    private final AtomicBoolean running = new AtomicBoolean(false);

    @Value("${db.type:sqlite}")
    private String dbType;

    @Scheduled(cron = "${fortune.balance-snapshot.cron:0 10 3 * * ?}")
    public void rebuildDailySnapshots() {
        if (!running.compareAndSet(false, true)) {
            log.warn("账户余额每日快照重算仍在执行，本次任务跳过");
            return;
        }
        try {
            if (!"mysql".equalsIgnoreCase(dbType)) {
                try {
                    log.info("开始重算账户余额每日快照");
                    fortuneBalanceSnapshotService.rebuildDailySnapshots();
                    log.info("账户余额每日快照重算完成");
                } catch (Exception e) {
                    log.error("账户余额每日快照重算失败", e);
                }
                return;
            }
            // MySQL GET_LOCK / RELEASE_LOCK 为会话级锁，必须固定在同一条 JDBC Connection 上加锁与释放
            try (Connection lockConn = dataSource.getConnection()) {
                if (!tryAcquireMysqlLock(lockConn)) {
                    log.warn("账户余额每日快照重算跳过：未获取到数据库锁");
                    return;
                }
                try {
                    log.info("开始重算账户余额每日快照");
                    fortuneBalanceSnapshotService.rebuildDailySnapshots();
                    log.info("账户余额每日快照重算完成");
                } finally {
                    releaseMysqlLock(lockConn);
                }
            } catch (Exception e) {
                log.error("账户余额每日快照重算异常", e);
            }
        } finally {
            running.set(false);
        }
    }

    private boolean tryAcquireMysqlLock(Connection conn) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement("SELECT GET_LOCK(?, ?)")) {
            ps.setString(1, REBUILD_LOCK_NAME);
            ps.setInt(2, LOCK_TIMEOUT_SECONDS);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) == 1;
            }
        }
    }

    private void releaseMysqlLock(Connection conn) {
        try (PreparedStatement ps = conn.prepareStatement("SELECT RELEASE_LOCK(?)")) {
            ps.setString(1, REBUILD_LOCK_NAME);
            try (ResultSet ignored = ps.executeQuery()) {
                // MySQL RELEASE_LOCK 通过查询触发，显式关闭游标避免资源泄漏
            }
        } catch (Exception e) {
            log.warn("释放 MySQL 快照重算锁失败: {}", e.getMessage());
        }
    }
}
