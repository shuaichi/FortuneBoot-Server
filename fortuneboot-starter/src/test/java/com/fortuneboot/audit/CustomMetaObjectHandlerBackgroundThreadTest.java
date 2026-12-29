package com.fortuneboot.audit;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillLogEntity;
import com.fortuneboot.infrastructure.mybatisplus.CustomMetaObjectHandler;
import com.fortuneboot.infrastructure.user.app.AppLoginUser;
import com.fortuneboot.infrastructure.user.web.RoleInfo;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.reflection.SystemMetaObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * v1.9.2 启动与后台定时线程 CustomMetaObjectHandler 零刷屏告警及审计字段保护门禁测试。
 */
@DisplayName("v1.9.2 CustomMetaObjectHandler 后台无用户线程零告警与预设审计字段保护门禁")
class CustomMetaObjectHandlerBackgroundThreadTest {

    private final CustomMetaObjectHandler handler = new CustomMetaObjectHandler();

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("后台无 SecurityContext / 匿名线程执行 insertFill 与 updateFill：0 异常、0 条 INFO/WARN/ERROR 日志，且不覆盖显式预设 creatorId/updaterId")
    void backgroundUserlessThreadEmitsZeroWarnLogsAndPreservesPresetAuditIds() throws Exception {
        Logger handlerLogger = (Logger) LoggerFactory.getLogger(CustomMetaObjectHandler.class);
        Level originalLevel = handlerLogger.getLevel();
        handlerLogger.setLevel(Level.INFO);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        handlerLogger.addAppender(appender);

        try {
            AtomicReference<Throwable> threadError = new AtomicReference<>();
            Thread backgroundWorker = new Thread(() -> {
                try {
                    SecurityContextHolder.clearContext();

                    // 1. 未预设 creatorId / updaterId 的后台实体：静默填充时间戳，跳过用户 ID，零日志刷屏
                    FortuneRecurringBillLogEntity blankEntity = new FortuneRecurringBillLogEntity();
                    MetaObject blankMeta = SystemMetaObject.forObject(blankEntity);
                    handler.insertFill(blankMeta);
                    assertThat(blankEntity.getCreateTime()).isNotNull();
                    assertThat(blankEntity.getCreatorId()).isNull();

                    handler.updateFill(blankMeta);
                    assertThat(blankEntity.getUpdateTime()).isNotNull();
                    assertThat(blankEntity.getUpdaterId()).isNull();

                    // 2. 业务显式预设了 creatorId / updaterId 的后台实体：严格保留预设值，严禁被 null 覆盖
                    LocalDateTime presetCreateTime = LocalDateTime.of(2026, 12, 29, 8, 30, 0);
                    FortuneRecurringBillLogEntity presetEntity = new FortuneRecurringBillLogEntity();
                    presetEntity.setCreateTime(presetCreateTime);
                    presetEntity.setCreatorId(888L);
                    presetEntity.setUpdaterId(999L);
                    MetaObject presetMeta = SystemMetaObject.forObject(presetEntity);

                    handler.insertFill(presetMeta);
                    assertThat(presetEntity.getCreateTime()).isEqualTo(presetCreateTime);
                    assertThat(presetEntity.getCreatorId()).isEqualTo(888L);

                    handler.updateFill(presetMeta);
                    assertThat(presetEntity.getUpdaterId()).isEqualTo(999L);

                    // 3. Spring Security 匿名上下文（anonymousUser）同样静默返回 null、零告警
                    SecurityContextHolder.getContext().setAuthentication(
                            new AnonymousAuthenticationToken(
                                    "anon-key",
                                    "anonymousUser",
                                    List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));
                    assertThat(handler.getUserIdSafely()).isNull();
                } catch (Throwable t) {
                    threadError.set(t);
                } finally {
                    SecurityContextHolder.clearContext();
                }
            }, "fortune-recurring-init-test");

            backgroundWorker.start();
            backgroundWorker.join(5_000L);

            assertThat(threadError.get()).isNull();
            assertThat(appender.list)
                    .as("后台无用户线程执行 insertFill / updateFill 严禁输出任何 INFO/WARN/ERROR 日志")
                    .isEmpty();
        } finally {
            handlerLogger.detachAppender(appender);
            appender.stop();
            handlerLogger.setLevel(originalLevel);
        }
    }

    @Test
    @DisplayName("已认证 Web / App 用户线程正常填充空白 creatorId/updaterId，同时不覆盖业务已显式预设的非空审计字段")
    void authenticatedWebAndAppUserFillsBlankAuditFieldsWithoutOverwritingPresetValues() {
        SystemLoginUser webUser = new SystemLoginUser(42L, false, "alice", "pwd", RoleInfo.EMPTY_ROLE);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(webUser, null, List.of()));

        FortuneRecurringBillLogEntity normalEntity = new FortuneRecurringBillLogEntity();
        MetaObject normalMeta = SystemMetaObject.forObject(normalEntity);
        handler.insertFill(normalMeta);
        handler.updateFill(normalMeta);
        assertThat(normalEntity.getCreatorId()).isEqualTo(42L);
        assertThat(normalEntity.getUpdaterId()).isEqualTo(42L);

        // 即使当前线程存在登录用户，业务已显式预设的 creatorId / updaterId 也必须保留原值
        FortuneRecurringBillLogEntity explicitEntity = new FortuneRecurringBillLogEntity();
        explicitEntity.setCreatorId(7001L);
        explicitEntity.setUpdaterId(7002L);
        MetaObject explicitMeta = SystemMetaObject.forObject(explicitEntity);
        handler.insertFill(explicitMeta);
        handler.updateFill(explicitMeta);
        assertThat(explicitEntity.getCreatorId()).isEqualTo(7001L);
        assertThat(explicitEntity.getUpdaterId()).isEqualTo(7002L);

        // AppLoginUser 同样兼容提取 userId
        AppLoginUser appUser = new AppLoginUser(77L, true, "app-cache-key");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(appUser, null, List.of()));
        assertThat(handler.getUserIdSafely()).isEqualTo(77L);
    }
}
