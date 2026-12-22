package com.fortuneboot.audit;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fortuneboot.common.enums.common.MenuTypeEnum;
import com.fortuneboot.common.enums.common.StatusEnum;
import com.fortuneboot.common.enums.common.UserSourceEnum;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillExtraAccountSideEnum;
import com.fortuneboot.common.enums.fortune.BillExtraTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.poi.CustomExcelUtil;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillModifyCommand;
import com.fortuneboot.domain.command.system.AddMenuCommand;
import com.fortuneboot.domain.command.system.AddRoleCommand;
import com.fortuneboot.domain.command.system.UpdateMenuCommand;
import com.fortuneboot.domain.command.system.UpdateRoleCommand;
import com.fortuneboot.domain.command.user.AddUserCommand;
import com.fortuneboot.domain.command.user.UpdateProfileCommand;
import com.fortuneboot.domain.command.user.UpdateUserCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.dto.menu.MenuDTO;
import com.fortuneboot.domain.dto.menu.MenuDetailDTO;
import com.fortuneboot.domain.dto.menu.RouterDTO;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillExtraEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGroupEntity;
import com.fortuneboot.domain.entity.system.SysMenuEntity;
import com.fortuneboot.domain.entity.system.SysRoleEntity;
import com.fortuneboot.domain.entity.system.SysRoleMenuEntity;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.domain.query.system.MenuQuery;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillImportExcelVo;
import com.fortuneboot.factory.fortune.model.FortuneAccountModel;
import com.fortuneboot.infrastructure.user.web.DataScopeEnum;
import com.fortuneboot.infrastructure.user.web.RoleInfo;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBillExtraRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRelationRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRepo;
import com.fortuneboot.repository.fortune.FortuneGroupRepo;
import com.fortuneboot.repository.system.SysMenuRepo;
import com.fortuneboot.repository.system.SysRoleMenuRepo;
import com.fortuneboot.repository.system.SysRoleRepo;
import com.fortuneboot.repository.system.SysUserRepo;
import com.fortuneboot.service.cache.CacheCenter;
import com.fortuneboot.service.fortune.FortuneBillService;
import com.fortuneboot.service.fortune.importer.FortuneBillImportResponse;
import com.fortuneboot.service.fortune.importer.FortuneBillImportService;
import com.fortuneboot.service.login.LoginService;
import com.fortuneboot.service.login.command.LoginCommand;
import com.fortuneboot.service.permission.DataPermissionCheckerFactory;
import com.fortuneboot.service.permission.FortunePermissionService;
import com.fortuneboot.service.permission.MenuPermissionService;
import com.fortuneboot.service.permission.model.checker.DefaultDataPermissionChecker;
import com.fortuneboot.service.system.MenuApplicationService;
import com.fortuneboot.service.system.RoleApplicationService;
import com.fortuneboot.service.system.UserApplicationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Post-8771915 全量冷启动零锚定审计 Cycle-1 P1 / P2 回归测试套件
 */
class FortunePostReleaseAuditCycle1RegressionTest extends AbstractSqliteIntegrationTest {

    @Autowired
    private UserApplicationService userApplicationService;

    @Autowired
    private MenuApplicationService menuApplicationService;

    @Autowired
    private RoleApplicationService roleApplicationService;

    @Autowired
    private LoginService loginService;

    @Autowired
    private SysUserRepo sysUserRepo;

    @Autowired
    private SysRoleRepo sysRoleRepo;

    @Autowired
    private SysMenuRepo sysMenuRepo;

    @Autowired
    private SysRoleMenuRepo sysRoleMenuRepo;

    @Autowired
    private FortuneGroupRepo fortuneGroupRepo;

    @Autowired
    private FortuneBookRepo fortuneBookRepo;

    @Autowired
    private FortuneAccountRepo fortuneAccountRepo;

    @Autowired
    private FortuneCategoryRepo fortuneCategoryRepo;

    @Autowired
    private FortuneCategoryRelationRepo fortuneCategoryRelationRepo;

    @Autowired
    private FortuneBillRepo fortuneBillRepo;

    @Autowired
    private FortuneBillExtraRepo fortuneBillExtraRepo;

    @Autowired
    private FortuneBillService fortuneBillService;

    @Autowired
    private FortuneBillImportService fortuneBillImportService;

    @Autowired
    private MenuPermissionService menuPermissionService;

    @Autowired
    private FortunePermissionService fortunePermissionService;

    private Authentication switchToSuperAdmin() {
        Authentication previous = SecurityContextHolder.getContext().getAuthentication();
        SystemLoginUser admin = new SystemLoginUser(
                1L, Boolean.TRUE, "admin", "",
                new RoleInfo(1L, "admin", DataScopeEnum.ALL, Set.of(RoleInfo.ALL_PERMISSIONS), Set.of()));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, List.of()));
        return previous;
    }

    @Test
    @DisplayName("[P1-1] 个人中心与用户管理支持将邮箱/手机/性别/头像/备注置空为 null，且登录记录局部更新不误清空用户资料")
    void p1_1_userProfileAndAdminEditClearNullableFieldsWithoutLoginClobber() {
        Authentication previous = switchToSuperAdmin();
        Long createdUserId = null;
        try {
            String suffix = UUID.randomUUID().toString().substring(0, 8);
            AddUserCommand addCmd = new AddUserCommand();
            addCmd.setUsername("audit_u_" + suffix);
            addCmd.setNickname("审计用户");
            addCmd.setPassword("Pass@123456");
            addCmd.setRoleId(2L);
            addCmd.setStatus(StatusEnum.ENABLE.getValue());
            addCmd.setSource(UserSourceEnum.ADMIN_ADD.getValue());
            addCmd.setEmail("u_" + suffix + "@example.com");
            addCmd.setPhoneNumber("13800138" + suffix.substring(0, 3).replaceAll("[^0-9]", "0") + "00");
            addCmd.setSex(1);
            addCmd.setAvatar("/profile/avatar/demo.png");
            addCmd.setRemark("初始备注");
            userApplicationService.addUser(addCmd);

            SysUserEntity created = sysUserRepo.getUserByUserName(addCmd.getUsername());
            assertThat(created).isNotNull();
            createdUserId = created.getUserId();
            assertThat(created.getEmail()).isEqualTo(addCmd.getEmail());
            assertThat(created.getSex()).isEqualTo(1);
            assertThat(created.getRemark()).isEqualTo("初始备注");

            // 1. recordLoginInfo 局部更新不应清空已填字段
            SystemLoginUser loginPrincipal = new SystemLoginUser(
                    createdUserId, Boolean.FALSE, created.getUsername(), created.getPassword(),
                    RoleInfo.EMPTY_ROLE);
            loginService.recordLoginInfo(loginPrincipal);
            SysUserEntity afterLogin = sysUserRepo.getById(createdUserId);
            assertThat(afterLogin.getEmail()).isEqualTo(addCmd.getEmail());
            assertThat(afterLogin.getPhoneNumber()).isEqualTo(addCmd.getPhoneNumber());
            assertThat(afterLogin.getSex()).isEqualTo(1);
            assertThat(afterLogin.getRemark()).isEqualTo("初始备注");
            assertThat(afterLogin.getLoginDate()).isNotNull();

            // 2. 个人资料修改清空 email / phoneNumber / sex 为 null
            UpdateProfileCommand profileClear = new UpdateProfileCommand();
            profileClear.setUserId(createdUserId);
            profileClear.setNickname("审计用户改名");
            profileClear.setEmail(null);
            profileClear.setPhoneNumber(null);
            profileClear.setSex(null);
            userApplicationService.updateUserProfile(profileClear);

            SysUserEntity afterProfileClear = sysUserRepo.getById(createdUserId);
            assertThat(afterProfileClear.getNickname()).isEqualTo("审计用户改名");
            assertThat(afterProfileClear.getEmail()).isNull();
            assertThat(afterProfileClear.getPhoneNumber()).isNull();
            assertThat(afterProfileClear.getSex()).isNull();

            // 3. 重新写入后再通过管理员 updateUser 清空 email / phoneNumber / sex / avatar / remark 为 null
            UpdateUserCommand refill = new UpdateUserCommand();
            refill.setUserId(createdUserId);
            refill.setNickname("审计用户二改");
            refill.setRoleId(2L);
            refill.setStatus(StatusEnum.ENABLE.getValue());
            refill.setEmail("refill_" + suffix + "@example.com");
            refill.setPhoneNumber("13912345678");
            refill.setSex(0);
            refill.setAvatar("/profile/avatar/refill.png");
            refill.setRemark("二改备注");
            userApplicationService.updateUser(refill);

            UpdateUserCommand adminClear = new UpdateUserCommand();
            adminClear.setUserId(createdUserId);
            adminClear.setNickname("审计用户终态");
            adminClear.setRoleId(2L);
            adminClear.setStatus(StatusEnum.ENABLE.getValue());
            adminClear.setEmail(null);
            adminClear.setPhoneNumber(null);
            adminClear.setSex(null);
            adminClear.setAvatar(null);
            adminClear.setRemark(null);
            userApplicationService.updateUser(adminClear);

            SysUserEntity afterAdminClear = sysUserRepo.getById(createdUserId);
            assertThat(afterAdminClear.getNickname()).isEqualTo("审计用户终态");
            assertThat(afterAdminClear.getEmail()).isNull();
            assertThat(afterAdminClear.getPhoneNumber()).isNull();
            assertThat(afterAdminClear.getSex()).isNull();
            assertThat(afterAdminClear.getAvatar()).isNull();
            assertThat(afterAdminClear.getRemark()).isNull();
        } finally {
            if (createdUserId != null) {
                sysUserRepo.removeById(createdUserId);
                if (CacheCenter.userCache != null) {
                    CacheCenter.userCache.delete(createdUserId);
                }
            }
            SecurityContextHolder.getContext().setAuthentication(previous);
        }
    }

    @Test
    @DisplayName("[P1-2 & P1-3] 菜单新增/编辑缺省 meta 与 isButton 不产生 'null' 路由崩溃，且编辑清空 permission/path/routerName 真实落库")
    void p1_2_and_p1_3_menuClearNullableColumnsAndNullMetaSafety() {
        Authentication previous = switchToSuperAdmin();
        Long createdMenuId = null;
        try {
            String suffix = UUID.randomUUID().toString().substring(0, 8);
            AddMenuCommand addCmd = new AddMenuCommand();
            addCmd.setParentId(null);
            addCmd.setMenuName("审计菜单_" + suffix);
            addCmd.setMenuType(MenuTypeEnum.MENU.getValue());
            addCmd.setRouterName("AuditRoute_" + suffix);
            addCmd.setPath("/audit/" + suffix);
            addCmd.setIsButton(null);
            addCmd.setPermission("audit:menu:" + suffix);
            addCmd.setStatus(StatusEnum.ENABLE.getValue());
            addCmd.setMeta(null);
            menuApplicationService.addMenu(addCmd);

            SysMenuEntity saved = sysMenuRepo.getOne(Wrappers.<SysMenuEntity>lambdaQuery()
                    .eq(SysMenuEntity::getMenuName, addCmd.getMenuName()));
            assertThat(saved).isNotNull();
            createdMenuId = saved.getMenuId();
            assertThat(saved.getMetaInfo()).isEqualTo("{}");
            assertThat(saved.getIsButton()).isFalse();
            assertThat(saved.getParentId()).isZero();
            assertThat(saved.getPermission()).isEqualTo("audit:menu:" + suffix);

            // 动态路由树与菜单列表均不抛 NPE
            SystemLoginUser superAdmin = (SystemLoginUser) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
            assertThat(menuApplicationService.getRouterTree(superAdmin)).isNotEmpty();
            assertThat(menuApplicationService.getMenuList(new MenuQuery())).isNotEmpty();

            // 即使历史脏数据的 metaInfo 为字面量 "null" 且 isButton 为 null，DTO 转换也不抛 NPE
            SysMenuEntity dirtyEntity = new SysMenuEntity();
            dirtyEntity.setMenuId(999999L);
            dirtyEntity.setParentId(0L);
            dirtyEntity.setMenuName("历史脏菜单");
            dirtyEntity.setMenuType(MenuTypeEnum.MENU.getValue());
            dirtyEntity.setIsButton(null);
            dirtyEntity.setStatus(StatusEnum.ENABLE.getValue());
            dirtyEntity.setMetaInfo("null");
            RouterDTO dirtyRouter = new RouterDTO(dirtyEntity);
            assertThat(dirtyRouter.getMeta()).isNotNull();
            MenuDTO dirtyMenuDto = new MenuDTO(dirtyEntity);
            assertThat(dirtyMenuDto.getMenuName()).isEqualTo("历史脏菜单");
            MenuDetailDTO dirtyDetailDto = new MenuDetailDTO(dirtyEntity);
            assertThat(dirtyDetailDto.getMeta()).isNull();

            // 编辑菜单，将 permission、path、routerName 清空为 null
            UpdateMenuCommand updateCmd = new UpdateMenuCommand();
            updateCmd.setMenuId(createdMenuId);
            updateCmd.setParentId(0L);
            updateCmd.setMenuName("审计菜单_" + suffix);
            updateCmd.setMenuType(MenuTypeEnum.MENU.getValue());
            updateCmd.setIsButton(Boolean.FALSE);
            updateCmd.setStatus(StatusEnum.ENABLE.getValue());
            updateCmd.setPermission(null);
            updateCmd.setPath(null);
            updateCmd.setRouterName(null);
            updateCmd.setMeta(null);
            menuApplicationService.updateMenu(updateCmd);

            SysMenuEntity updated = sysMenuRepo.getById(createdMenuId);
            assertThat(updated.getPermission()).isNull();
            assertThat(updated.getPath()).isNull();
            assertThat(updated.getRouterName()).isEmpty();
            assertThat(updated.getMetaInfo()).isEqualTo("{}");
        } finally {
            if (createdMenuId != null) {
                sysMenuRepo.removeById(createdMenuId);
            }
            SecurityContextHolder.getContext().setAuthentication(previous);
        }
    }

    @Test
    @DisplayName("[P1-4] 角色编辑支持清空 remark、自动幂等去重重复 menuIds，且更新异常时完整回滚已清理的菜单关联")
    void p1_4_roleUpdateClearsRemarkDeduplicatesMenusAndRollsBackOnFailure() {
        Authentication previous = switchToSuperAdmin();
        Long createdRoleId = null;
        try {
            String suffix = UUID.randomUUID().toString().substring(0, 8);
            AddRoleCommand addRole = new AddRoleCommand();
            addRole.setRoleName("审计角色_" + suffix);
            addRole.setRoleKey("audit_role_" + suffix);
            addRole.setRoleSort(99);
            addRole.setDataScope("1");
            addRole.setStatus(String.valueOf(StatusEnum.ENABLE.getValue()));
            addRole.setAllowRegister(Boolean.FALSE);
            addRole.setMenuIds(new ArrayList<>(List.of(1L, 1L, 2L)));
            addRole.setRemark("角色初始备注");
            roleApplicationService.addRole(addRole);

            SysRoleEntity savedRole = sysRoleRepo.getOne(Wrappers.<SysRoleEntity>lambdaQuery()
                    .eq(SysRoleEntity::getRoleKey, addRole.getRoleKey()));
            assertThat(savedRole).isNotNull();
            createdRoleId = savedRole.getRoleId();
            assertThat(savedRole.getRemark()).isEqualTo("角色初始备注");

            List<SysRoleMenuEntity> savedMenus = sysRoleMenuRepo.list(Wrappers.<SysRoleMenuEntity>lambdaQuery()
                    .eq(SysRoleMenuEntity::getRoleId, createdRoleId));
            assertThat(savedMenus).extracting(SysRoleMenuEntity::getMenuId).containsExactlyInAnyOrder(1L, 2L);

            // 编辑角色：传入重复 menuIds 并清空 remark 为 null
            UpdateRoleCommand updateRole = new UpdateRoleCommand();
            updateRole.setRoleId(createdRoleId);
            updateRole.setRoleName("审计角色_" + suffix);
            updateRole.setRoleKey("audit_role_" + suffix);
            updateRole.setRoleSort(100);
            updateRole.setDataScope("1");
            updateRole.setStatus(String.valueOf(StatusEnum.ENABLE.getValue()));
            updateRole.setAllowRegister(Boolean.FALSE);
            updateRole.setMenuIds(new ArrayList<>(List.of(2L, 2L, 3L)));
            updateRole.setRemark(null);
            roleApplicationService.updateRole(updateRole);

            SysRoleEntity reloaded = sysRoleRepo.getById(createdRoleId);
            assertThat(reloaded.getRemark()).isNull();
            List<SysRoleMenuEntity> updatedMenus = sysRoleMenuRepo.list(Wrappers.<SysRoleMenuEntity>lambdaQuery()
                    .eq(SysRoleMenuEntity::getRoleId, createdRoleId));
            assertThat(updatedMenus).extracting(SysRoleMenuEntity::getMenuId).containsExactlyInAnyOrder(2L, 3L);

            // 模拟名称与超级管理员角色（admin）冲突触发异常，确认事务整体回滚且原菜单绑定不丢失
            UpdateRoleCommand conflictUpdate = new UpdateRoleCommand();
            conflictUpdate.setRoleId(createdRoleId);
            conflictUpdate.setRoleName("超级管理员");
            conflictUpdate.setRoleKey("admin");
            conflictUpdate.setRoleSort(100);
            conflictUpdate.setDataScope("1");
            conflictUpdate.setStatus(String.valueOf(StatusEnum.ENABLE.getValue()));
            conflictUpdate.setAllowRegister(Boolean.FALSE);
            conflictUpdate.setMenuIds(List.of(1L));
            assertThatThrownBy(() -> roleApplicationService.updateRole(conflictUpdate))
                    .isInstanceOf(ApiException.class);

            List<SysRoleMenuEntity> afterRollbackMenus = sysRoleMenuRepo.list(Wrappers.<SysRoleMenuEntity>lambdaQuery()
                    .eq(SysRoleMenuEntity::getRoleId, createdRoleId));
            assertThat(afterRollbackMenus).extracting(SysRoleMenuEntity::getMenuId).containsExactlyInAnyOrder(2L, 3L);
        } finally {
            if (createdRoleId != null) {
                sysRoleMenuRepo.remove(Wrappers.<SysRoleMenuEntity>lambdaQuery()
                        .eq(SysRoleMenuEntity::getRoleId, createdRoleId));
                sysRoleRepo.removeById(createdRoleId);
                if (CacheCenter.roleCache != null) {
                    CacheCenter.roleCache.delete(createdRoleId);
                }
            }
            SecurityContextHolder.getContext().setAuthentication(previous);
        }
    }

    @Test
    @DisplayName("[P2-A/B/C] 附加费用备注含冒号导入不截断、回收站账单拒绝直接写操作、账户空布尔能力开关安全抛业务异常")
    void p2_abc_extraColonRemarkRecycleBinBillGuardAndAccountNullBooleanSafety() throws Exception {
        Long groupId = null;
        Long bookId = null;
        Long accountId = null;
        Long categoryId = null;
        Long billId = null;
        List<Long> importedBillIds = new ArrayList<>();
        try {
            FortuneGroupEntity group = new FortuneGroupEntity();
            group.setGroupName("C1审计分组");
            group.setDefaultCurrency("CNY");
            group.setEnable(Boolean.TRUE);
            fortuneGroupRepo.save(group);
            groupId = group.getGroupId();

            FortuneBookEntity book = new FortuneBookEntity();
            book.setGroupId(groupId);
            book.setBookName("C1审计账本");
            book.setDefaultCurrency("CNY");
            book.setSort(1);
            book.setEnable(Boolean.TRUE);
            book.setRecycleBin(Boolean.FALSE);
            fortuneBookRepo.save(book);
            bookId = book.getBookId();

            FortuneAccountEntity account = new FortuneAccountEntity();
            account.setGroupId(groupId);
            account.setAccountName("C1审计账户");
            account.setAccountType(AccountTypeEnum.CURRENT.getValue());
            account.setCurrencyCode("CNY");
            account.setBalance(new BigDecimal("500.00"));
            account.setCanExpense(Boolean.TRUE);
            account.setCanIncome(Boolean.TRUE);
            account.setCanTransferIn(Boolean.TRUE);
            account.setCanTransferOut(Boolean.TRUE);
            account.setInclude(Boolean.TRUE);
            account.setEnable(Boolean.TRUE);
            account.setRecycleBin(Boolean.FALSE);
            account.setSort(1);
            fortuneAccountRepo.save(account);
            accountId = account.getAccountId();

            FortuneCategoryEntity category = new FortuneCategoryEntity();
            category.setBookId(bookId);
            category.setParentId(-1L);
            category.setCategoryName("手续费分类");
            category.setCategoryType(CategoryTypeEnum.EXPENSE.getValue());
            category.setEnable(Boolean.TRUE);
            category.setRecycleBin(Boolean.FALSE);
            category.setSort(1);
            category.setRemark("");
            fortuneCategoryRepo.save(category);
            categoryId = category.getCategoryId();

            // 1. P2-A: 通过完整 Excel 批量导入链路验证附加费用备注包含英文与中文冒号时完整保留不截断
            FortuneBillImportExcelVo excelVo = new FortuneBillImportExcelVo();
            excelVo.setTitle("含冒号附加费导入测试");
            excelVo.setBillType("支出");
            excelVo.setAccount("C1审计账户");
            excelVo.setCategoryAmounts("手续费分类:100.00");
            excelVo.setTradeTime(LocalDateTime.of(2026, 12, 20, 12, 30, 0));
            excelVo.setConfirm("是");
            excelVo.setInclude("是");
            excelVo.setExtras("手续费:2.50:转出账户:手续费分类:渠道：支付宝:时间:12:30");

            ByteArrayOutputStream excelOut = new ByteArrayOutputStream();
            CustomExcelUtil.writeToOutputStream(List.of(excelVo), FortuneBillImportExcelVo.class, excelOut);
            MockMultipartFile importFile = new MockMultipartFile(
                    "file", "import.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    excelOut.toByteArray());
            FortuneBillImportResponse importResp = fortuneBillImportService.importByExcel(bookId, importFile);
            assertThat(importResp.isSuccess())
                    .as(() -> {
                        if (importResp.getErrorFile() == null) return "no error file";
                        return CustomExcelUtil.readFromInputStream(
                                com.fortuneboot.domain.vo.fortune.bill.FortuneBillImportErrorVo.class,
                                new java.io.ByteArrayInputStream(importResp.getErrorFile())
                        ).stream().map(Object::toString).toList().toString();
                    })
                    .isTrue();

            List<FortuneBillEntity> bookBills = fortuneBillRepo.list(Wrappers.<FortuneBillEntity>lambdaQuery()
                    .eq(FortuneBillEntity::getBookId, bookId)
                    .eq(FortuneBillEntity::getTitle, "含冒号附加费导入测试"));
            assertThat(bookBills).hasSize(1);
            Long importedBillId = bookBills.get(0).getBillId();
            importedBillIds.add(importedBillId);
            List<FortuneBillExtraEntity> persistedExtras = fortuneBillExtraRepo.getByBillId(importedBillId);
            assertThat(persistedExtras).hasSize(1);
            assertThat(persistedExtras.get(0).getExtraType()).isEqualTo(BillExtraTypeEnum.FEE.getValue());
            assertThat(persistedExtras.get(0).getAccountSide()).isEqualTo(BillExtraAccountSideEnum.FROM.getValue());
            assertThat(persistedExtras.get(0).getRemark()).isEqualTo("渠道：支付宝:时间:12:30");

            // 2. P2-B: 处于 recycleBin=true 的非单据账单拒绝 modify / confirm / unConfirm / include
            FortuneBillAddCommand billAdd = new FortuneBillAddCommand();
            billAdd.setBookId(bookId);
            billAdd.setAccountId(accountId);
            billAdd.setTitle("测试账单");
            billAdd.setBillType(BillTypeEnum.EXPENSE.getValue());
            billAdd.setTradeTime(LocalDateTime.now());
            billAdd.setConfirm(Boolean.TRUE);
            billAdd.setInclude(Boolean.TRUE);
            billAdd.setCategoryAmountPair(List.of(new CategoryAmountDTO(categoryId, new BigDecimal("50.00"))));
            billId = fortuneBillService.add(billAdd);

            fortuneBillRepo.update(null, Wrappers.<FortuneBillEntity>lambdaUpdate()
                    .eq(FortuneBillEntity::getBillId, billId)
                    .set(FortuneBillEntity::getRecycleBin, Boolean.TRUE));

            final Long finalBookId = bookId;
            final Long finalBillId = billId;
            FortuneBillModifyCommand modifyCmd = new FortuneBillModifyCommand();
            modifyCmd.setBillId(finalBillId);
            modifyCmd.setBookId(finalBookId);
            modifyCmd.setAccountId(accountId);
            modifyCmd.setTitle("尝试修改回收站账单");
            modifyCmd.setBillType(BillTypeEnum.EXPENSE.getValue());
            modifyCmd.setTradeTime(LocalDateTime.now());
            modifyCmd.setConfirm(Boolean.TRUE);
            modifyCmd.setInclude(Boolean.TRUE);
            modifyCmd.setCategoryAmountPair(List.of(new CategoryAmountDTO(categoryId, new BigDecimal("80.00"))));

            assertThatThrownBy(() -> fortuneBillService.modify(modifyCmd))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION);
            assertThatThrownBy(() -> fortuneBillService.unConfirm(finalBookId, finalBillId))
                    .isInstanceOf(ApiException.class);
            assertThatThrownBy(() -> fortuneBillService.include(finalBookId, finalBillId))
                    .isInstanceOf(ApiException.class);

            // 3. P2-C: 账户能力开关为 null 时抛业务 ApiException 而非 NPE
            FortuneAccountModel nullFlagModel = new FortuneAccountModel(fortuneAccountRepo);
            nullFlagModel.setAccountName("空开关账户");
            nullFlagModel.setCanExpense(null);
            nullFlagModel.setCanIncome(null);
            nullFlagModel.setCanTransferIn(null);
            nullFlagModel.setCanTransferOut(null);
            assertThatThrownBy(nullFlagModel::checkCanExpense)
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.Business.ACCOUNT_CANNOT_EXPENSE);
            assertThatThrownBy(nullFlagModel::checkCanIncome).isInstanceOf(ApiException.class);
            assertThatThrownBy(nullFlagModel::checkCanTransferIn).isInstanceOf(ApiException.class);
            assertThatThrownBy(nullFlagModel::checkCanTransferOut).isInstanceOf(ApiException.class);
        } finally {
            for (Long impId : importedBillIds) {
                fortuneBillExtraRepo.removeByBillIds(List.of(impId));
                fortuneCategoryRelationRepo.removeByBillId(impId);
                fortuneBillRepo.removeById(impId);
            }
            if (billId != null) {
                fortuneCategoryRelationRepo.removeByBillId(billId);
                fortuneBillRepo.removeById(billId);
            }
            if (categoryId != null) {
                fortuneCategoryRepo.removeById(categoryId);
            }
            if (accountId != null) {
                fortuneAccountRepo.removeById(accountId);
            }
            if (bookId != null) {
                fortuneBookRepo.removeById(bookId);
            }
            if (groupId != null) {
                fortuneGroupRepo.removeById(groupId);
            }
        }
    }

    @Test
    @DisplayName("[P2-D/E] 权限服务空 roleInfo/dataScope 与非正数 ID 快速短路，登录空凭据快速拦截不污染失败日志")
    void p2_de_permissionNullSafetyAndLoginBlankCredentialFastFail() {
        Authentication previous = SecurityContextHolder.getContext().getAuthentication();
        try {
            SystemLoginUser noRoleUser = new SystemLoginUser(999L, Boolean.FALSE, "norole", "", null);
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(noRoleUser, null, List.of()));

            assertThat(menuPermissionService.has("system:user:list")).isFalse();
            assertThat(DataPermissionCheckerFactory.getChecker(null)).isInstanceOf(DefaultDataPermissionChecker.class);
            assertThat(DataPermissionCheckerFactory.getChecker(noRoleUser)).isInstanceOf(DefaultDataPermissionChecker.class);

            assertThat(fortunePermissionService.has(null)).isFalse();
            assertThat(fortunePermissionService.has(0L)).isFalse();
            assertThat(fortunePermissionService.groupOwnerPermissionByRelationId(null)).isFalse();
            assertThat(fortunePermissionService.groupOwnerPermissionByRelationId(-1L)).isFalse();
            assertThat(fortunePermissionService.bookOwnerPermission(null)).isFalse();
            assertThat(fortunePermissionService.bookActorPermission(0L)).isFalse();
            assertThat(fortunePermissionService.bookVisitorPermission(-5L)).isFalse();
            assertThat(fortunePermissionService.billVisitorPermission(null)).isFalse();
            assertThat(fortunePermissionService.accountVisitorPermission(0L)).isFalse();
            assertThat(fortunePermissionService.goodsKeeperVisitorPermission(-1L)).isFalse();

            assertThatThrownBy(() -> loginService.login(null))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID);

            LoginCommand blankPwd = new LoginCommand();
            blankPwd.setUsername("admin");
            blankPwd.setPassword("   ");
            assertThatThrownBy(() -> loginService.login(blankPwd))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID);
        } finally {
            SecurityContextHolder.getContext().setAuthentication(previous);
        }
    }
}
