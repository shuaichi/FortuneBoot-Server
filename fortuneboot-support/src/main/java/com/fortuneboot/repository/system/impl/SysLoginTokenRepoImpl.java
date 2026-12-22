package com.fortuneboot.repository.system.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.dao.system.SysLoginTokenMapper;
import com.fortuneboot.domain.entity.system.SysLoginTokenEntity;
import com.fortuneboot.repository.system.SysLoginTokenRepo;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 登录令牌持久化 服务实现类
 *
 * @author fortuneboot
 */
@Service
public class SysLoginTokenRepoImpl extends ServiceImpl<SysLoginTokenMapper, SysLoginTokenEntity>
        implements SysLoginTokenRepo {

    @Override
    public SysLoginTokenEntity getByTokenKey(String tokenKey) {
        LambdaQueryWrapper<SysLoginTokenEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysLoginTokenEntity::getTokenKey, tokenKey);
        return this.getOne(wrapper);
    }

    @Override
    public boolean removeByTokenKey(String tokenKey) {
        LambdaQueryWrapper<SysLoginTokenEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysLoginTokenEntity::getTokenKey, tokenKey);
        return this.remove(wrapper);
    }

    @Override
    public int cleanExpiredTokens() {
        LambdaQueryWrapper<SysLoginTokenEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.lt(SysLoginTokenEntity::getExpireTime, LocalDateTime.now());
        long count = this.count(wrapper);
        this.remove(wrapper);
        return (int) count;
    }

    @Override
    public List<SysLoginTokenEntity> listValidTokens() {
        LambdaQueryWrapper<SysLoginTokenEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.ge(SysLoginTokenEntity::getExpireTime, LocalDateTime.now());
        return this.list(wrapper);
    }

    @Override
    public List<SysLoginTokenEntity> listValidTokens(String username, String ipAddress, int maxRows) {
        LambdaQueryWrapper<SysLoginTokenEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.ge(SysLoginTokenEntity::getExpireTime, LocalDateTime.now())
                .eq(cn.hutool.core.util.StrUtil.isNotEmpty(username), SysLoginTokenEntity::getUsername, username)
                .eq(cn.hutool.core.util.StrUtil.isNotEmpty(ipAddress), SysLoginTokenEntity::getLoginIp, ipAddress)
                .orderByDesc(SysLoginTokenEntity::getId);
        return this.page(com.baomidou.mybatisplus.extension.plugins.pagination.Page.of(1, Math.max(1, maxRows), false), wrapper)
                .getRecords();
    }

    @Override
    public List<SysLoginTokenEntity> listByTokenKeyPrefix(String prefix) {
        LambdaQueryWrapper<SysLoginTokenEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.likeRight(SysLoginTokenEntity::getTokenKey, prefix)
                .ge(SysLoginTokenEntity::getExpireTime, LocalDateTime.now());
        return this.list(wrapper);
    }

    @Override
    public List<String> listTokenKeysByUserId(Long userId) {
        LambdaQueryWrapper<SysLoginTokenEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.select(SysLoginTokenEntity::getTokenKey)
                .eq(SysLoginTokenEntity::getUserId, userId);
        return this.list(wrapper).stream()
                .map(SysLoginTokenEntity::getTokenKey)
                .collect(Collectors.toList());
    }

    @Override
    public List<String> listTokenKeysByUserIds(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> cleanIds = userIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (cleanIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> result = new java.util.ArrayList<>();
        for (int start = 0; start < cleanIds.size(); start += 500) {
            List<Long> chunk = cleanIds.subList(start, Math.min(start + 500, cleanIds.size()));
            LambdaQueryWrapper<SysLoginTokenEntity> wrapper = new LambdaQueryWrapper<>();
            wrapper.select(SysLoginTokenEntity::getTokenKey)
                    .in(SysLoginTokenEntity::getUserId, chunk);
            this.list(wrapper).stream()
                    .map(SysLoginTokenEntity::getTokenKey)
                    .forEach(result::add);
        }
        return result;
    }

    @Override
    public boolean removeByUserId(Long userId) {
        LambdaQueryWrapper<SysLoginTokenEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysLoginTokenEntity::getUserId, userId);
        return this.remove(wrapper);
    }

    @Override
    public boolean removeByUserIds(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return true;
        }
        List<Long> cleanIds = userIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (cleanIds.isEmpty()) {
            return true;
        }
        boolean removedAny = false;
        for (int start = 0; start < cleanIds.size(); start += 500) {
            List<Long> chunk = cleanIds.subList(start, Math.min(start + 500, cleanIds.size()));
            LambdaQueryWrapper<SysLoginTokenEntity> wrapper = new LambdaQueryWrapper<>();
            wrapper.in(SysLoginTokenEntity::getUserId, chunk);
            removedAny = this.remove(wrapper) || removedAny;
        }
        return removedAny;
    }
}