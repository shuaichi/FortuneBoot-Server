package com.fortuneboot.service.login;

import com.fortuneboot.config.SecurityConfig;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.infrastructure.user.web.RoleInfo;
import com.fortuneboot.infrastructure.user.web.DataScopeEnum;
import com.fortuneboot.common.enums.common.UserStatusEnum;
import com.fortuneboot.common.enums.common.StatusEnum;
import com.fortuneboot.common.enums.BasicEnumUtil;
import com.fortuneboot.domain.entity.system.SysMenuEntity;
import com.fortuneboot.domain.entity.system.SysRoleEntity;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.repository.system.SysMenuRepo;
import com.fortuneboot.repository.system.SysRoleRepo;
import com.fortuneboot.repository.system.SysUserRepo;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/**
 * 自定义加载用户信息通过用户名
 * 用于SpringSecurity 登录流程
 * 没有办法把这个类 放进loginService中  会在SecurityConfig中造成循环依赖
 * @see SecurityConfig#filterChain(HttpSecurity)
 * @author valarchie
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class UserDetailsServiceImpl implements UserDetailsService {

    private final SysUserRepo userService;

    private final SysMenuRepo menuService;

    private final SysRoleRepo roleService;

    private final TokenService tokenService;


    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        SysUserEntity userEntity = userService.getUserByUserName(username);
        if (userEntity == null) {
            log.info("登录用户：{} 不存在.", username);
            // 遵循 Spring Security 标准契约抛出 UsernameNotFoundException，由 DaoAuthenticationProvider 统一掩码为 BadCredentialsException，
            // 从而与密码错误共享失败计数锁定并消除用户名存在性枚举差异
            throw new UsernameNotFoundException(username);
        }
        // 【工程陷阱说明 / 防误报】：
        // 1. 严禁在 loadUserByUsername 中直接抛出非 AuthenticationException 的 ApiException，否则 DaoAuthenticationProvider 会将其包装为
        //    InternalAuthenticationServiceException，导致 LoginService 丢失 USER_IS_DISABLE 业务码或绕过失败计数锁定；
        // 2. 同时将账号停用拦截与 fillLoginInfo()（User-Agent / 客户端 IP / 离线归属地解析）全部延后至 BCrypt 密码校验通过且确认账号可用之后（由 LoginService 执行）：
        //    - 密码错误时统一抛出 BadCredentialsException（与活跃账号/不存在账号完全同构，消除旁路耗时差异并纳入防爆破锁定）；
        //    - 密码正确但已停用时精确返回 ErrorCode.Business.USER_IS_DISABLE 并计入失败审计。
        boolean accountEnabled = Objects.equals(UserStatusEnum.NORMAL.getValue(), userEntity.getStatus());
        RoleInfo roleInfo = accountEnabled
                ? getRoleInfo(userEntity.getRoleId(), userEntity.getIsAdmin())
                : RoleInfo.EMPTY_ROLE;

        SystemLoginUser loginUser = new SystemLoginUser(userEntity.getUserId(), userEntity.getIsAdmin(), userEntity.getUsername(), userEntity.getPassword(), roleInfo);
        loginUser.setAccountEnabled(accountEnabled);
        loginUser.setAutoRefreshCacheTime(System.currentTimeMillis()
            + TimeUnit.MINUTES.toMillis(tokenService.getAutoRefreshTime()));
        return loginUser;
    }

    public RoleInfo getRoleInfo(Long roleId, Boolean isAdmin) {
        if (roleId == null) {
            return RoleInfo.EMPTY_ROLE;
        }

        if (Boolean.TRUE.equals(isAdmin)) {
            LambdaQueryWrapper<SysMenuEntity> menuQuery = Wrappers.lambdaQuery();
            menuQuery.select(SysMenuEntity::getMenuId);
            List<SysMenuEntity> allMenus = menuService.list(menuQuery);

            Set<Long> allMenuIds = allMenus.stream().map(SysMenuEntity::getMenuId).collect(Collectors.toSet());

            return new RoleInfo(RoleInfo.ADMIN_ROLE_ID, RoleInfo.ADMIN_ROLE_KEY, DataScopeEnum.ALL, RoleInfo.ADMIN_PERMISSIONS, allMenuIds);

        }

        SysRoleEntity roleEntity = roleService.getById(roleId);

        if (roleEntity == null || !Objects.equals(StatusEnum.ENABLE.getValue(), roleEntity.getStatus())) {
            return RoleInfo.EMPTY_ROLE;
        }

        List<SysMenuEntity> menuList = roleService.getMenuListByRoleId(roleId);

        Set<Long> menuIds = menuList.stream().map(SysMenuEntity::getMenuId).collect(Collectors.toSet());
        Set<String> permissions = menuList.stream().map(SysMenuEntity::getPermission).collect(Collectors.toSet());

        DataScopeEnum dataScopeEnum = BasicEnumUtil.fromValue(DataScopeEnum.class, roleEntity.getDataScope());
        return new RoleInfo(roleId, roleEntity.getRoleKey(), dataScopeEnum, permissions, menuIds);
    }


}
