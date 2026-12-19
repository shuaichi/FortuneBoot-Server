package com.fortuneboot.audit;

import com.fortuneboot.common.enums.common.StatusEnum;
import com.fortuneboot.common.enums.common.UserSourceEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.system.ConfigAddCommand;
import com.fortuneboot.domain.command.system.UpdateMenuCommand;
import com.fortuneboot.domain.entity.system.SysMenuEntity;
import com.fortuneboot.domain.entity.system.SysRoleEntity;
import com.fortuneboot.domain.entity.system.SysRoleMenuEntity;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.factory.system.factory.ConfigModelFactory;
import com.fortuneboot.factory.system.factory.MenuModelFactory;
import com.fortuneboot.factory.system.factory.RoleModelFactory;
import com.fortuneboot.factory.system.model.ConfigModel;
import com.fortuneboot.factory.system.model.MenuModel;
import com.fortuneboot.factory.system.model.RoleModel;
import com.fortuneboot.factory.system.model.UserModel;
import com.fortuneboot.infrastructure.cache.guava.AbstractGuavaCacheTemplate;
import com.fortuneboot.infrastructure.cache.mem.InMemoryCacheTemplate;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.repository.system.SysConfigRepo;
import com.fortuneboot.repository.system.SysMenuRepo;
import com.fortuneboot.repository.system.SysRoleMenuRepo;
import com.fortuneboot.repository.system.SysUserRepo;
import com.fortuneboot.service.cache.CacheCenter;
import com.fortuneboot.service.cache.CacheService;
import com.fortuneboot.service.system.ConfigApplicationService;
import com.fortuneboot.service.system.MenuApplicationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("原子单元测试：系统参数/菜单权限缓存同步失效与角色注册/分配规则")
class SystemCacheInvalidationUnitTest {

    private AbstractGuavaCacheTemplate<String> previousConfigCache;
    private InMemoryCacheTemplate<SysRoleEntity> previousRoleCache;

    /**
     * 类级 fork 隔离（reuseForks=false，v1.1 起为存单上下文串库加的）下，本纯 Mockito 测试
     * 无 Spring 预热 MyBatis-Plus lambda cache；被测 MenuApplicationService.updateMenu 用
     * SysRoleMenuEntity::getRoleId 的 LambdaQueryWrapper 会因 cache 未初始化而抛
     * MybatisPlusException。上游单跑靠 JVM 复用碰巧预热过，这里显式预热一次即可（不改断言）。
     */
    @BeforeAll
    static void warmUpLambdaCache() {
        org.apache.ibatis.builder.MapperBuilderAssistant assistant =
                new org.apache.ibatis.builder.MapperBuilderAssistant(new org.apache.ibatis.session.Configuration(),
                        "com.fortuneboot.audit.SystemCacheInvalidationUnitTest");
        assistant.setCurrentNamespace("com.fortuneboot.audit.SystemCacheInvalidationUnitTest");
        // 被测 updateMenu 及其依赖会用到这几个实体的 LambdaQueryWrapper，逐个预热 TableInfo
        for (Class<?> entity : new Class<?>[]{SysRoleMenuEntity.class, SysUserEntity.class,
                SysRoleEntity.class, SysMenuEntity.class}) {
            com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, entity);
        }
    }

    @BeforeEach
    void capturePreviousCaches() {
        previousConfigCache = CacheCenter.configCache;
        previousRoleCache = CacheCenter.roleCache;
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        CacheCenter.configCache = previousConfigCache;
        CacheCenter.roleCache = previousRoleCache;
    }

    @Test
    @DisplayName("ConfigApplicationService 新增与删除参数时同步失效 configCache 负缓存，且空 configOptions 自动归一为空串")
    @SuppressWarnings("unchecked")
    void configAddAndDelete_invalidatesConfigCache() {
        SysConfigRepo configRepo = mock(SysConfigRepo.class);
        ConfigModelFactory factory = mock(ConfigModelFactory.class);
        ConfigModel model = spy(new ConfigModel(configRepo));
        doReturn(true).when(model).insert();
        doReturn(true).when(model).deleteById();
        when(factory.create()).thenReturn(model);
        when(factory.loadById(88L)).thenReturn(model);

        AbstractGuavaCacheTemplate<String> mockConfigCache = mock(AbstractGuavaCacheTemplate.class);
        CacheCenter.configCache = mockConfigCache;

        ConfigApplicationService service = new ConfigApplicationService(factory, configRepo);
        ConfigAddCommand addCmd = new ConfigAddCommand();
        addCmd.setConfigName("自定义统计开关");
        addCmd.setConfigKey("fortune.custom.toggle");
        addCmd.setConfigValue("true");
        addCmd.setConfigOptions(null);
        addCmd.setIsAllowChange(Boolean.TRUE);

        service.addSystemConfig(addCmd);
        assertThat(model.getConfigOptions()).isEqualTo("");
        verify(mockConfigCache).invalidate("fortune.custom.toggle");

        service.deleteSystemConfig(88L);
        verify(mockConfigCache, org.mockito.Mockito.times(2)).invalidate("fortune.custom.toggle");
    }

    @Test
    @DisplayName("MenuApplicationService 修改菜单权限标识时自动失效关联角色缓存并踢出受影响在线会话")
    @SuppressWarnings("unchecked")
    void updateMenuPermission_evictsRoleAndLoginCaches() {
        SystemLoginUser admin = new SystemLoginUser();
        admin.setUserId(1L);
        admin.setIsAdmin(Boolean.TRUE);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, new ArrayList<>()));

        SysMenuRepo menuRepo = mock(SysMenuRepo.class);
        MenuModelFactory menuFactory = mock(MenuModelFactory.class);
        SysRoleMenuRepo roleMenuRepo = mock(SysRoleMenuRepo.class);
        SysUserRepo userRepo = mock(SysUserRepo.class);
        CacheService cacheService = mock(CacheService.class);

        SysMenuEntity existing = new SysMenuEntity();
        existing.setMenuId(50L);
        existing.setParentId(0L);
        existing.setMenuName("账单导出");
        existing.setMenuType(2);
        existing.setIsButton(Boolean.TRUE);
        existing.setStatus(StatusEnum.ENABLE.getValue());
        existing.setPermission("fortune:bill:export");

        MenuModel spyMenu = spy(new MenuModel(existing, menuRepo));
        doReturn(true).when(spyMenu).updateById();
        when(menuFactory.loadById(50L)).thenReturn(spyMenu);

        SysRoleMenuEntity rm = new SysRoleMenuEntity();
        rm.setRoleId(2L);
        rm.setMenuId(50L);
        when(roleMenuRepo.list(org.mockito.ArgumentMatchers.<com.baomidou.mybatisplus.core.conditions.Wrapper<SysRoleMenuEntity>>any())).thenReturn(List.of(rm));

        SysUserEntity affectedUser = new SysUserEntity();
        affectedUser.setUserId(101L);
        affectedUser.setRoleId(2L);
        when(userRepo.list(org.mockito.ArgumentMatchers.<com.baomidou.mybatisplus.core.conditions.Wrapper<SysUserEntity>>any())).thenReturn(List.of(affectedUser));

        InMemoryCacheTemplate<SysRoleEntity> mockRoleCache = mock(InMemoryCacheTemplate.class);
        CacheCenter.roleCache = mockRoleCache;

        MenuApplicationService service = new MenuApplicationService(
                menuRepo, menuFactory, roleMenuRepo, userRepo, cacheService);

        UpdateMenuCommand cmd = new UpdateMenuCommand();
        cmd.setMenuId(50L);
        cmd.setParentId(0L);
        cmd.setMenuName("账单导出");
        cmd.setMenuType(2);
        cmd.setIsButton(Boolean.TRUE);
        cmd.setStatus(StatusEnum.ENABLE.getValue());
        cmd.setPermission("fortune:bill:export:v2");

        service.updateMenu(cmd);

        verify(mockRoleCache).delete(2L);
        verify(cacheService).removeLoginUsersByUserIds(List.of(101L));
    }

    @Test
    @DisplayName("UserModel：公开注册拦截已停用角色，管理员修改注册来源用户时允许分配非公开角色")
    void userModel_blocksDisabledRegisterRoleAndAllowsAdminRoleUpgrade() {
        SysUserRepo userRepo = mock(SysUserRepo.class);
        RoleModelFactory roleFactory = mock(RoleModelFactory.class);

        RoleModel disabledPublicRole = new RoleModel();
        disabledPublicRole.setRoleId(2L);
        disabledPublicRole.setAllowRegister(Boolean.TRUE);
        disabledPublicRole.setStatus(StatusEnum.DISABLE.getValue());
        when(roleFactory.loadById(2L)).thenReturn(disabledPublicRole);

        UserModel registeringUser = new UserModel(userRepo, roleFactory);
        registeringUser.setRoleId(2L);
        registeringUser.setSource(UserSourceEnum.REGISTER.getValue());
        assertThatThrownBy(registeringUser::checkAddFieldRelatedEntityExist)
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.USER_ROLE_NOT_ALLOW_REGISTER);

        RoleModel internalAuditorRole = new RoleModel();
        internalAuditorRole.setRoleId(9L);
        internalAuditorRole.setAllowRegister(Boolean.FALSE);
        internalAuditorRole.setStatus(StatusEnum.ENABLE.getValue());
        when(roleFactory.loadById(9L)).thenReturn(internalAuditorRole);

        UserModel existingRegisteredUser = new UserModel(userRepo, roleFactory);
        existingRegisteredUser.setRoleId(9L);
        existingRegisteredUser.setSource(UserSourceEnum.REGISTER.getValue());
        assertThatCode(existingRegisteredUser::checkModifyFieldRelatedEntityExist).doesNotThrowAnyException();
    }
}
