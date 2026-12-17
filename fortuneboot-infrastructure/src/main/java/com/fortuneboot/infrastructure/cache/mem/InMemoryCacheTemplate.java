package com.fortuneboot.infrastructure.cache.mem;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;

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

    private final Cache<String, T> guavaCache;
    private final String keyPrefix;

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

    /**
     * 从缓存中获取对象，如果获取不到则从 DB 层面获取（不缓存 null，避免负缓存锁定新创建实体）
     */
    public T getObjectById(Object id) {
        if (id == null) {
            return null;
        }
        String cachedKey = generateKey(id);
        T cached = guavaCache.getIfPresent(cachedKey);
        if (cached != null) {
            return cached;
        }
        T cacheObject = getObjectFromDb(id);
        log.debug("load cache from db, key: {} , value: {}", cachedKey, cacheObject);
        if (cacheObject != null) {
            guavaCache.put(cachedKey, cacheObject);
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
        return guavaCache.asMap().remove(generateKey(id));
    }

    public void set(Object id, T obj) {
        if (id != null && obj != null) {
            guavaCache.put(generateKey(id), obj);
        }
    }

    public void delete(Object id) {
        if (id != null) {
            guavaCache.invalidate(generateKey(id));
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
     * 从 key 中提取 id 部分
     */
    private Object extractId(String cachedKey) {
        if (cachedKey != null && cachedKey.startsWith(keyPrefix)) {
            return cachedKey.substring(keyPrefix.length());
        }
        return cachedKey;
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