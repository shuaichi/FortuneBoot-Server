package com.fortuneboot.infrastructure.cache.mem;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 纯内存缓存模板（基于 Guava Cache）
 * <p>
 * 适用于验证码、用户/角色实体等不需要跨进程共享的缓存场景。
 * 对于需要持久化的场景（如登录Token），请使用子类覆盖 getObjectFromDb 方法实现 DB 回源。
 *
 * @author fortuneboot
 */
@Slf4j
public class InMemoryCacheTemplate<T> {

    private static final int LOCK_STRIPES = 256;

    private final Cache<String, T> guavaCache;
    private final String keyPrefix;
    private final Object[] keyLocks = IntStream.range(0, LOCK_STRIPES).mapToObj(i -> new Object()).toArray();
    private final long[] invalidationEpochs = new long[LOCK_STRIPES];

    public InMemoryCacheTemplate(String keyPrefix, int expiration, TimeUnit timeUnit) {
        this(keyPrefix, expiration, timeUnit, 1024);
    }

    public InMemoryCacheTemplate(String keyPrefix, int expiration, TimeUnit timeUnit, int maximumSize) {
        this.keyPrefix = keyPrefix;
        this.guavaCache = CacheBuilder.newBuilder()
                .maximumSize(maximumSize)
                .expireAfterWrite(expiration, timeUnit)
                .concurrencyLevel(64)
                .initialCapacity(128)
                .build();
    }

    private int stripeIndex(String cachedKey) {
        return Math.floorMod(Objects.hashCode(cachedKey), LOCK_STRIPES);
    }

    /**
     * 获取当前 key 所在分片的失效代数（用于跨 DB 更新后的条件写回防复活校验）
     */
    public long currentEpoch(Object id) {
        if (id == null) {
            return -1L;
        }
        String cachedKey = generateKey(id);
        int stripe = stripeIndex(cachedKey);
        synchronized (keyLocks[stripe]) {
            return invalidationEpochs[stripe];
        }
    }

    /**
     * 仅当失效代数未变化时写入内存缓存，防止并发登出/封禁/改密删除后被慢线程旧快照写回复活
     */
    public boolean setIfEpochUnchanged(Object id, T obj, long expectedEpoch) {
        if (id == null || obj == null) {
            return false;
        }
        String cachedKey = generateKey(id);
        int stripe = stripeIndex(cachedKey);
        synchronized (keyLocks[stripe]) {
            if (invalidationEpochs[stripe] != expectedEpoch) {
                return false;
            }
            guavaCache.put(cachedKey, obj);
            return true;
        }
    }

    /**
     * 从缓存中获取对象，如果获取不到则从 DB 层面获取（不缓存 null，且通过失效代数防止回源慢读覆盖并发 delete）
     */
    public T getObjectById(Object id) {
        if (id == null) {
            return null;
        }
        String cachedKey = generateKey(id);
        int stripe = stripeIndex(cachedKey);
        long epochBefore;
        synchronized (keyLocks[stripe]) {
            T cached = guavaCache.getIfPresent(cachedKey);
            if (cached != null) {
                return cached;
            }
            epochBefore = invalidationEpochs[stripe];
        }
        // DB 回源在内存分段锁外执行，避免持锁跨 IO 引发锁顺序反转
        T cacheObject = getObjectFromDb(id);
        log.debug("load cache from db, key: {} , value: {}", cachedKey, cacheObject);
        if (cacheObject != null) {
            synchronized (keyLocks[stripe]) {
                if (invalidationEpochs[stripe] == epochBefore) {
                    guavaCache.put(cachedKey, cacheObject);
                }
            }
        }
        return cacheObject;
    }

    /**
     * 仅从缓存获取对象，不回源 DB
     */
    public T getObjectOnlyInCacheById(Object id) {
        if (id == null) {
            return null;
        }
        String cachedKey = generateKey(id);
        return getObjectOnlyInCacheByKey(cachedKey);
    }

    /**
     * 通过完整 key 仅从缓存获取对象
     */
    public T getObjectOnlyInCacheByKey(String cachedKey) {
        return cachedKey == null ? null : guavaCache.getIfPresent(cachedKey);
    }

    /**
     * 原子读取并删除缓存项（适用于一次性验证码消费，避免并发重放）
     */
    public T getAndDelete(Object id) {
        if (id == null) {
            return null;
        }
        String cachedKey = generateKey(id);
        int stripe = stripeIndex(cachedKey);
        synchronized (keyLocks[stripe]) {
            invalidationEpochs[stripe]++;
            return guavaCache.asMap().remove(cachedKey);
        }
    }

    public void set(Object id, T obj) {
        if (id != null && obj != null) {
            String cachedKey = generateKey(id);
            int stripe = stripeIndex(cachedKey);
            synchronized (keyLocks[stripe]) {
                guavaCache.put(cachedKey, obj);
            }
        }
    }

    public void delete(Object id) {
        if (id != null) {
            String cachedKey = generateKey(id);
            invalidateNow(cachedKey);
            // 若当前处于未提交写事务中，注册 afterCommit 二次驱逐，防止并发读线程在提交前读到旧 DB 行并回填内存缓存
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new PostCommitInvalidation(this, cachedKey));
            }
        }
    }

    private void invalidateNow(String cachedKey) {
        int stripe = stripeIndex(cachedKey);
        synchronized (keyLocks[stripe]) {
            invalidationEpochs[stripe]++;
            guavaCache.invalidate(cachedKey);
        }
    }

    private static final class PostCommitInvalidation implements TransactionSynchronization {
        private final InMemoryCacheTemplate<?> target;
        private final String cachedKey;

        private PostCommitInvalidation(InMemoryCacheTemplate<?> target, String cachedKey) {
            this.target = target;
            this.cachedKey = cachedKey;
        }

        @Override
        public void afterCommit() {
            target.invalidateNow(cachedKey);
        }
    }

    public void refresh(Object id) {
        if (id == null) {
            return;
        }
        delete(id);
        getObjectById(id);
    }

    public String generateKey(Object id) {
        return keyPrefix + id;
    }

    /**
     * 从数据库加载数据，子类可覆盖实现 DB 回源
     */
    public T getObjectFromDb(Object id) {
        return null;
    }

    public String getKeyPrefix() {
        return keyPrefix;
    }
}