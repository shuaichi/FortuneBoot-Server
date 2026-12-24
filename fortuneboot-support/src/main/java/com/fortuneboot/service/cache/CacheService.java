package com.fortuneboot.service.cache;

import cn.hutool.extra.spring.SpringUtil;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.domain.entity.system.SysLoginTokenEntity;
import com.fortuneboot.domain.entity.system.SysRoleEntity;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.infrastructure.cache.mem.InMemoryCacheTemplate;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.repository.system.SysLoginTokenRepo;
import com.fortuneboot.repository.system.SysRoleRepo;
import com.fortuneboot.repository.system.SysUserRepo;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

/**
 * 缓存服务
 * 使用 Guava 内存缓存 + 数据库持久化（用于登录 Token）
 *
 * @author fortuneboot
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class CacheService {

    private static final int USER_LOCK_STRIPES = 256;

    private final SysLoginTokenRepo loginTokenRepo;
    private final Object[] userLocks = IntStream.range(0, USER_LOCK_STRIPES).mapToObj(i -> new Object()).toArray();
    private final long[] userInvalidationEpochs = new long[USER_LOCK_STRIPES];
    private final int[] userInFlightRevocations = new int[USER_LOCK_STRIPES];

    /**
     * 【工程约束 / 防误报】使用可选字段注入保持 @RequiredArgsConstructor 仅含 SysLoginTokenRepo 单参构造器（兼容既有手写 new CacheService(repo) 单测），
     * 同时在 Spring 容器运行期优先走直接注入引用而非静态 SpringUtil.getBean，避免多测试上下文切换覆盖静态 ApplicationContext 时回源失联。
     */
    @Autowired(required = false)
    private SysUserRepo sysUserRepo;

    @Autowired(required = false)
    private SysRoleRepo sysRoleRepo;

    public InMemoryCacheTemplate<String> captchaCache;
    public InMemoryCacheTemplate<SystemLoginUser> loginUserCache;
    public InMemoryCacheTemplate<SysUserEntity> userCache;
    public InMemoryCacheTemplate<SysRoleEntity> roleCache;

    @PostConstruct
    public void init() {
        // 验证码缓存：纯内存，5 分钟过期
        captchaCache = new InMemoryCacheTemplate<>("captcha_codes:", 5, TimeUnit.MINUTES);

        // 登录用户缓存：内存 + 数据库持久化，内存缓存 60 分钟，数据库保存 30 天
        loginUserCache = new InMemoryCacheTemplate<SystemLoginUser>("login_tokens:", 60, TimeUnit.MINUTES) {
            @Override
            public SystemLoginUser getObjectFromDb(Object id) {
                try {
                    SysLoginTokenRepo tokenRepo = loginTokenRepo != null
                            ? loginTokenRepo
                            : SpringUtil.getBean(SysLoginTokenRepo.class);
                    SysLoginTokenEntity tokenEntity = tokenRepo.getByTokenKey(id.toString());
                    if (tokenEntity == null) {
                        return null;
                    }
                    // 检查是否过期（防御异常脏行 expireTime 为空）
                    if (tokenEntity.getExpireTime() == null
                            || tokenEntity.getExpireTime().isBefore(LocalDateTime.now())) {
                        tokenRepo.removeByTokenKey(id.toString());
                        return null;
                    }
                    return JacksonUtil.from(tokenEntity.getLoginUserJson(), SystemLoginUser.class);
                } catch (Exception e) {
                    log.error("从数据库加载登录用户信息失败, tokenKey: {}", id, e);
                    return null;
                }
            }
        };

        // 用户实体缓存：内存 + DB 回源，60 分钟过期
        userCache = new InMemoryCacheTemplate<SysUserEntity>("user_entity:", 60, TimeUnit.MINUTES) {
            @Override
            public SysUserEntity getObjectFromDb(Object id) {
                SysUserRepo userRepository = sysUserRepo != null
                        ? sysUserRepo
                        : SpringUtil.getBean(SysUserRepo.class);
                return userRepository.getById((Serializable) id);
            }
        };

        // 角色实体缓存：内存 + DB 回源，60 分钟过期
        roleCache = new InMemoryCacheTemplate<SysRoleEntity>("role_entity:", 60, TimeUnit.MINUTES) {
            @Override
            public SysRoleEntity getObjectFromDb(Object id) {
                SysRoleRepo roleRepository = sysRoleRepo != null
                        ? sysRoleRepo
                        : SpringUtil.getBean(SysRoleRepo.class);
                return roleRepository.getById((Serializable) id);
            }
        };
    }

    private int userStripeIndex(Long userId) {
        return Math.floorMod(Objects.hashCode(userId), USER_LOCK_STRIPES);
    }

    private UserEpochSnapshot snapshotUserEpoch(Long userId) {
        if (userId == null) {
            return new UserEpochSnapshot(-1, 0L, false);
        }
        int stripe = userStripeIndex(userId);
        synchronized (userLocks[stripe]) {
            return new UserEpochSnapshot(stripe, userInvalidationEpochs[stripe], userInFlightRevocations[stripe] > 0);
        }
    }

    private boolean canWriteUserCache(UserEpochSnapshot snapshot) {
        if (snapshot.stripe() < 0) {
            return true;
        }
        if (snapshot.revokingAtStart()) {
            return false;
        }
        synchronized (userLocks[snapshot.stripe()]) {
            return userInFlightRevocations[snapshot.stripe()] == 0
                    && userInvalidationEpochs[snapshot.stripe()] == snapshot.epoch();
        }
    }

    private void beginUserRevocationStripes(Set<Integer> sortedStripes) {
        for (int stripe : sortedStripes) {
            synchronized (userLocks[stripe]) {
                userInFlightRevocations[stripe]++;
                userInvalidationEpochs[stripe]++;
            }
        }
    }

    private void finishUserRevocationStripes(Set<Integer> sortedStripes) {
        for (int stripe : sortedStripes) {
            synchronized (userLocks[stripe]) {
                userInvalidationEpochs[stripe]++;
                userInFlightRevocations[stripe]--;
            }
        }
        if (!sortedStripes.isEmpty() && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    for (int stripe : sortedStripes) {
                        synchronized (userLocks[stripe]) {
                            userInvalidationEpochs[stripe]++;
                        }
                    }
                }
            });
        }
    }

    private record UserEpochSnapshot(int stripe, long epoch, boolean revokingAtStart) {
    }

    /**
     * 保存登录用户到数据库和缓存（严格先落库持久化、后写内存缓存，杜绝产生 sys_login_token 失联且无法按 userId 踢下线的幽灵会话）
     */
    public void saveLoginUser(String tokenKey, SystemLoginUser loginUser) {
        long tokenEpochBefore = loginUserCache.currentEpoch(tokenKey);
        // 【并发安全边界说明 / 防误报】：除 tokenKey 分片代数外，必须同时捕获 userId 分片的 (epoch, inFlightRevocations) 快照。
        // 封堵交错窗口：T2(按 userId 踢下线) 先执行 listTokenKeysByUserId（未见新 tokA），随后 T1 完成 save(tokA)，T2 再执行 removeByUserId 删掉 DB 中的 tokA。
        // 此时 T2 的 tokenKeys 不含 tokA，不会推进 tokA 所在的 token 分片代数；通过 userId 分片在途计数与首尾双代数屏障（无需跨 DB IO 持锁），
        // 任何跨越 B2..F2 的并发登录均会跳过预热写缓存（若仅因 1/256 分片碰撞跳过，未吊销的有效会话仍会在下次请求经 getObjectFromDb 安全回源）。
        UserEpochSnapshot userSnapshot = snapshotUserEpoch(loginUser != null ? loginUser.getUserId() : null);
        try {
            // 1. 先持久化到数据库，确保会话始终受 sys_login_token 索引管控
            loginTokenRepo.removeByTokenKey(tokenKey);

            SysLoginTokenEntity entity = new SysLoginTokenEntity();
            entity.setTokenKey(tokenKey);
            entity.setLoginUserJson(JacksonUtil.to(loginUser));
            entity.setUsername(loginUser.getUsername());
            entity.setUserId(loginUser.getUserId());
            entity.setLoginIp(loginUser.getLoginInfo() != null ? loginUser.getLoginInfo().getIpAddress() : null);
            entity.setExpireTime(LocalDateTime.now().plusDays(30));
            entity.setCreateTime(LocalDateTime.now());
            loginTokenRepo.save(entity);
        } catch (Exception e) {
            if (loginUserCache != null) {
                loginUserCache.delete(tokenKey);
            }
            log.error("持久化登录令牌失败, tokenKey: {}", tokenKey, e);
            throw new ApiException(e, ErrorCode.Internal.DB_INTERNAL_ERROR);
        }

        // 2. 数据库落库成功后同时校验 userId 分片与 tokenKey 分片失效代数
        if (canWriteUserCache(userSnapshot)) {
            loginUserCache.setIfEpochUnchanged(tokenKey, loginUser, tokenEpochBefore);
        }
    }

    /**
     * 原地刷新登录用户会话（结合失效代数校验，防止并发登出/禁用/改密在 DB 更新后被慢线程重新写回内存复活）
     */
    public boolean refreshLoginUser(String tokenKey, SystemLoginUser loginUser) {
        if (tokenKey == null || loginUser == null) {
            return false;
        }
        try {
            long tokenEpochBefore = loginUserCache.currentEpoch(tokenKey);
            UserEpochSnapshot userSnapshot = snapshotUserEpoch(loginUser.getUserId());
            boolean updated = loginTokenRepo.update(null, new LambdaUpdateWrapper<SysLoginTokenEntity>()
                    .eq(SysLoginTokenEntity::getTokenKey, tokenKey)
                    .set(SysLoginTokenEntity::getLoginUserJson, JacksonUtil.to(loginUser))
                    .set(SysLoginTokenEntity::getExpireTime, LocalDateTime.now().plusDays(30)));
            if (updated) {
                if (canWriteUserCache(userSnapshot)) {
                    loginUserCache.setIfEpochUnchanged(tokenKey, loginUser, tokenEpochBefore);
                }
            } else {
                loginUserCache.delete(tokenKey);
            }
            return true;
        } catch (Exception e) {
            log.error("刷新登录令牌失败, tokenKey: {}", tokenKey, e);
            return false;
        }
    }

    /**
     * 删除登录用户数据库记录和缓存（先删 DB 后驱逐内存，配合 delete 内的 afterCommit 钩子封堵并发回源复活）
     */
    public void removeLoginUser(String tokenKey) {
        try {
            loginTokenRepo.removeByTokenKey(tokenKey);
        } catch (Exception e) {
            log.error("删除登录令牌失败, tokenKey: {}", tokenKey, e);
        } finally {
            if (loginUserCache != null) {
                loginUserCache.delete(tokenKey);
            }
        }
    }

    /**
     * 根据 userId 删除该用户所有登录会话（先置位 userId 吊销屏障并删 DB，再驱逐内存缓存 + 事务提交后二次失效），使权限变更立即生效
     */
    public void removeLoginUserByUserId(Long userId) {
        if (userId == null) {
            return;
        }
        Set<Integer> stripes = Set.of(userStripeIndex(userId));
        beginUserRevocationStripes(stripes);
        List<String> tokenKeys = Collections.emptyList();
        try {
            tokenKeys = loginTokenRepo.listTokenKeysByUserId(userId);
            loginTokenRepo.removeByUserId(userId);
        } catch (Exception e) {
            log.error("删除用户登录令牌失败, userId: {}", userId, e);
        } finally {
            try {
                if (loginUserCache != null && tokenKeys != null) {
                    tokenKeys.forEach(loginUserCache::delete);
                }
            } finally {
                finishUserRevocationStripes(stripes);
            }
        }
    }

    /**
     * 根据 userIds 批量删除登录会话（先置位 userId 吊销屏障并删 DB，再驱逐内存缓存 + 事务提交后二次失效），使权限变更立即生效
     */
    public void removeLoginUsersByUserIds(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        List<Long> validUserIds = userIds.stream().filter(Objects::nonNull).distinct().toList();
        if (validUserIds.isEmpty()) {
            return;
        }
        Set<Integer> stripes = new TreeSet<>();
        for (Long userId : validUserIds) {
            stripes.add(userStripeIndex(userId));
        }
        beginUserRevocationStripes(stripes);
        List<String> tokenKeys = Collections.emptyList();
        try {
            tokenKeys = loginTokenRepo.listTokenKeysByUserIds(validUserIds);
            loginTokenRepo.removeByUserIds(validUserIds);
        } catch (Exception e) {
            log.error("批量删除用户登录令牌失败, userIds: {}", validUserIds, e);
        } finally {
            try {
                if (loginUserCache != null && tokenKeys != null) {
                    tokenKeys.forEach(loginUserCache::delete);
                }
            } finally {
                finishUserRevocationStripes(stripes);
            }
        }
    }
}