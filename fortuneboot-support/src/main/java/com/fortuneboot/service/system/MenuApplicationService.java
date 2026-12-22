package com.fortuneboot.service.system;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.lang.tree.Tree;
import cn.hutool.core.lang.tree.TreeNodeConfig;
import cn.hutool.core.lang.tree.TreeUtil;
import com.fortuneboot.domain.command.system.AddMenuCommand;
import com.fortuneboot.domain.command.system.UpdateMenuCommand;
import com.fortuneboot.domain.dto.menu.MenuDTO;
import com.fortuneboot.domain.dto.menu.MenuDetailDTO;
import com.fortuneboot.domain.dto.menu.RouterDTO;
import com.fortuneboot.factory.system.model.MenuModel;
import com.fortuneboot.factory.system.factory.MenuModelFactory;
import com.fortuneboot.domain.query.system.MenuQuery;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.infrastructure.user.AuthenticationUtils;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fortuneboot.common.enums.common.StatusEnum;
import com.fortuneboot.domain.entity.system.SysMenuEntity;
import com.fortuneboot.domain.entity.system.SysRoleMenuEntity;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.repository.system.SysMenuRepo;
import com.fortuneboot.repository.system.SysRoleMenuRepo;
import com.fortuneboot.repository.system.SysUserRepo;
import com.fortuneboot.service.cache.CacheCenter;
import com.fortuneboot.service.cache.CacheService;
import java.util.Comparator;
import java.util.LinkedList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 菜单应用服务
 * @author valarchie
 */
@Slf4j
@Service
public class MenuApplicationService {

    private final SysMenuRepo menuRepository;

    private final MenuModelFactory menuModelFactory;

    private final SysRoleMenuRepo roleMenuRepository;

    private final SysUserRepo userRepository;

    private final CacheService cacheService;

    public MenuApplicationService(SysMenuRepo menuRepository, MenuModelFactory menuModelFactory) {
        this(menuRepository, menuModelFactory, null, null, null);
    }

    @Autowired
    public MenuApplicationService(SysMenuRepo menuRepository,
                                  MenuModelFactory menuModelFactory,
                                  SysRoleMenuRepo roleMenuRepository,
                                  SysUserRepo userRepository,
                                  CacheService cacheService) {
        this.menuRepository = menuRepository;
        this.menuModelFactory = menuModelFactory;
        this.roleMenuRepository = roleMenuRepository;
        this.userRepository = userRepository;
        this.cacheService = cacheService;
    }


    public List<MenuDTO> getMenuList(MenuQuery query) {
        List<SysMenuEntity> list = menuRepository.list(query.toQueryWrapper());
        return list.stream().map(MenuDTO::new)
            .sorted(Comparator.comparing(MenuDTO::getRank, Comparator.nullsLast(Integer::compareTo)))
            .collect(Collectors.toList());
    }

    public MenuDetailDTO getMenuInfo(Long menuId) {
        SysMenuEntity byId = menuRepository.getById(menuId);
        return new MenuDetailDTO(byId);
    }

    public List<Tree<Long>> getDropdownList(SystemLoginUser loginUser) {
        List<SysMenuEntity> menuEntityList =
            Boolean.TRUE.equals(loginUser.getIsAdmin()) ? menuRepository.list() : menuRepository.getMenuListByUserId(loginUser.getUserId());

        return buildMenuTreeSelect(menuEntityList);
    }


    private void requireAdminForMenuMutation() {
        SystemLoginUser current = AuthenticationUtils.getSystemLoginUser();
        if (current == null || !current.isAdmin()) {
            throw new ApiException(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void addMenu(AddMenuCommand addCommand) {
        this.requireAdminForMenuMutation();
        MenuModel model = menuModelFactory.create();
        model.loadAddCommand(addCommand);

        // TODO 只允许在页面类型上添加按钮
        // 目前前端不支持嵌套的外链跳转
        model.checkMenuNameUnique();
        model.checkAddButtonInIframeOrOutLink();
        model.checkAddMenuNotInCatalog();
        model.checkExternalLink();

        model.insert();
        log.info("[菜单管理] 新增菜单成功, menuId={}, menuName={}, parentId={}, permission={}",
                model.getMenuId(), model.getMenuName(), model.getParentId(), model.getPermission());
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateMenu(UpdateMenuCommand updateCommand) {
        this.requireAdminForMenuMutation();
        MenuModel model = menuModelFactory.loadById(updateCommand.getMenuId());
        String oldPermission = model.getPermission();
        Integer oldStatus = model.getStatus();
        model.loadUpdateCommand(updateCommand);

        model.checkMenuNameUnique();
        model.checkAddButtonInIframeOrOutLink();
        model.checkAddMenuNotInCatalog();
        model.checkExternalLink();
        model.checkParentIdConflict();

        model.updateById();
        // 显式同步可空/可清空列（permission、path 及非空默认空串的 router_name），防止清空权限标识时 DB 旧权限静默残留
        menuRepository.update(null, Wrappers.<SysMenuEntity>lambdaUpdate()
                .eq(SysMenuEntity::getMenuId, model.getMenuId())
                .set(SysMenuEntity::getRouterName, Objects.requireNonNullElse(model.getRouterName(), ""))
                .set(SysMenuEntity::getPath, model.getPath())
                .set(SysMenuEntity::getPermission, model.getPermission()));
        boolean privilegeAffected = !Objects.equals(oldPermission, model.getPermission())
                || !Objects.equals(oldStatus, model.getStatus());
        if (privilegeAffected) {
            invalidateMenuBoundRoleAndLoginCaches(model.getMenuId());
        }
        log.info("[菜单管理] 修改菜单成功, menuId={}, menuName={}, privilegeAffected={}",
                model.getMenuId(), model.getMenuName(), privilegeAffected);
    }


    @Transactional(rollbackFor = Exception.class)
    public void remove(Long menuId) {
        this.requireAdminForMenuMutation();
        MenuModel menuModel = menuModelFactory.loadById(menuId);

        menuModel.checkHasChildMenus();
        menuModel.checkMenuAlreadyAssignToRole();

        menuModel.deleteById();
        log.info("[菜单管理] 删除菜单成功, menuId={}, menuName={}", menuId, menuModel.getMenuName());
    }

    private void invalidateMenuBoundRoleAndLoginCaches(Long menuId) {
        if (menuId == null || roleMenuRepository == null) {
            return;
        }
        List<Long> roleIds = roleMenuRepository.list(
                        Wrappers.<SysRoleMenuEntity>lambdaQuery()
                                .select(SysRoleMenuEntity::getRoleId)
                                .eq(SysRoleMenuEntity::getMenuId, menuId))
                .stream()
                .map(SysRoleMenuEntity::getRoleId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (roleIds.isEmpty()) {
            return;
        }
        if (CacheCenter.roleCache != null) {
            roleIds.forEach(CacheCenter.roleCache::delete);
        }
        if (userRepository != null && cacheService != null) {
            List<SysUserEntity> matchedUsers = new java.util.ArrayList<>();
            for (int start = 0; start < roleIds.size(); start += 500) {
                List<Long> chunk = roleIds.subList(start, Math.min(start + 500, roleIds.size()));
                matchedUsers.addAll(userRepository.list(
                        Wrappers.<SysUserEntity>lambdaQuery()
                                .select(SysUserEntity::getUserId)
                                .in(SysUserEntity::getRoleId, chunk)));
            }
            List<Long> userIds = matchedUsers.stream()
                    .map(SysUserEntity::getUserId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            if (!userIds.isEmpty()) {
                cacheService.removeLoginUsersByUserIds(userIds);
            }
            log.info("[菜单管理] 菜单权限/状态变更已同步失效角色与在线会话缓存, menuId={}, roleIds={}, evictedUserCount={}",
                    menuId, roleIds, userIds.size());
        }
    }


    /**
     * 构建前端所需要树结构
     *
     * @param menus 菜单列表
     * @return 树结构列表
     */
    public List<Tree<Long>> buildMenuTreeSelect(List<SysMenuEntity> menus) {
        TreeNodeConfig config = new TreeNodeConfig();
        //默认为id可以不设置
        config.setIdKey("menuId");
        return TreeUtil.build(menus, 0L, config, (menu, tree) -> {
            tree.setId(menu.getMenuId());
            tree.setParentId(menu.getParentId());
            tree.putExtra("label", menu.getMenuName());
        });
    }


    public List<Tree<Long>> buildMenuEntityTree(SystemLoginUser loginUser) {
        List<SysMenuEntity> allMenus;
        if (Boolean.TRUE.equals(loginUser.getIsAdmin())) {
            allMenus = menuRepository.list();
        } else {
            allMenus = menuRepository.getMenuListByUserId(loginUser.getUserId());
        }

        // 传给前端的路由排除掉按钮和停用的菜单
        List<SysMenuEntity> noButtonMenus = allMenus.stream()
            .filter(menu -> !Boolean.TRUE.equals(menu.getIsButton()))
            .filter(menu-> StatusEnum.ENABLE.getValue().equals(menu.getStatus()))
            .collect(Collectors.toList());

        TreeNodeConfig config = new TreeNodeConfig();
        // 默认为id 可以不设置
        config.setIdKey("menuId");

        return TreeUtil.build(noButtonMenus, 0L, config, (menu, tree) -> {
            tree.setId(menu.getMenuId());
            tree.setParentId(menu.getParentId());
            // TODO 可以取meta中的rank来排序
//            tree.setWeight(menu.getRank());
            tree.putExtra("entity", menu);
        });

    }


    public List<RouterDTO> buildRouterTree(List<Tree<Long>> trees) {
        List<RouterDTO> routers = new LinkedList<>();
        if (CollUtil.isNotEmpty(trees)) {
            for (Tree<Long> tree : trees) {
                Object entity = tree.get("entity");
                if (entity != null) {
                    RouterDTO routerDTO = new RouterDTO((SysMenuEntity) entity);
                    List<Tree<Long>> children = tree.getChildren();
                    if (CollUtil.isNotEmpty(children)) {
                        routerDTO.setChildren(buildRouterTree(children));
                    }
                    routers.add(routerDTO);
                }

            }
        }
        return routers;
    }


    public List<RouterDTO> getRouterTree(SystemLoginUser loginUser) {
        List<Tree<Long>> trees = buildMenuEntityTree(loginUser);
        return buildRouterTree(trees);
    }

}
