package com.fortuneboot.infrastructure.mybatisplus;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.fortuneboot.infrastructure.user.base.BaseLoginUser;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import java.time.LocalDateTime;
import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * MyBatis-Plus 审计字段自动填充处理器
 *
 * @author valarchie
 */
@Component
@Slf4j
public class CustomMetaObjectHandler implements MetaObjectHandler {

    public static final String CREATE_TIME_FIELD = "createTime";
    public static final String CREATOR_ID_FIELD = "creatorId";

    public static final String UPDATE_TIME_FIELD = "updateTime";
    public static final String UPDATER_ID_FIELD = "updaterId";

    @Override
    public void insertFill(MetaObject metaObject) {
        if (metaObject.hasSetter(CREATE_TIME_FIELD) && this.getFieldValByName(CREATE_TIME_FIELD, metaObject) == null) {
            this.setFieldValByName(CREATE_TIME_FIELD, LocalDateTime.now(), metaObject);
        }

        /*
         * 【工程约束 / 防误报】保留业务显式预设的 creatorId（如后台任务、迁移补偿或代记账显式传入归属人），
         * 仅在实体未预设该字段且当前线程存在已认证登录用户时填充；后台无用户线程静默跳过，严禁覆盖非空值或刷屏告警。
         */
        if (metaObject.hasSetter(CREATOR_ID_FIELD) && this.getFieldValByName(CREATOR_ID_FIELD, metaObject) == null) {
            Long userId = getUserIdSafely();
            if (userId != null) {
                this.setFieldValByName(CREATOR_ID_FIELD, userId, metaObject);
            }
        }
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        if (metaObject.hasSetter(UPDATE_TIME_FIELD)) {
            this.setFieldValByName(UPDATE_TIME_FIELD, LocalDateTime.now(), metaObject);
        }

        /*
         * 【工程约束 / 防误报】若业务侧已显式预设非空 updaterId 则严格保留原值；
         * 启动期 initRecurringBills、定时计息/快照巡检等非 HTTP 线程无登录态时安全跳过填充。
         */
        if (metaObject.hasSetter(UPDATER_ID_FIELD) && this.getFieldValByName(UPDATER_ID_FIELD, metaObject) == null) {
            Long userId = getUserIdSafely();
            if (userId != null) {
                this.setFieldValByName(UPDATER_ID_FIELD, userId, metaObject);
            }
        }
    }

    /**
     * 非抛异常式提取当前线程登录用户 ID。
     * 启动初始化与定时调度线程天然不存在 SecurityContext 登录态，此时直接静默返回 null，
     * 严禁调用抛异常方法并输出 INFO/WARN/ERROR 日志导致控制台刷屏。
     */
    public Long getUserIdSafely() {
        SecurityContext context = SecurityContextHolder.getContext();
        Authentication authentication = context != null ? context.getAuthentication() : null;
        if (authentication == null || !authentication.isAuthenticated()) {
            if (log.isTraceEnabled()) {
                log.trace("Skip audit user fill: no authenticated principal in current thread.");
            }
            return null;
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof SystemLoginUser systemLoginUser) {
            return systemLoginUser.getUserId();
        }
        if (principal instanceof BaseLoginUser baseLoginUser) {
            return baseLoginUser.getUserId();
        }
        if (log.isTraceEnabled()) {
            log.trace("Skip audit user fill: principal type [{}] is not BaseLoginUser.",
                    principal != null ? principal.getClass().getName() : "null");
        }
        return null;
    }

}
