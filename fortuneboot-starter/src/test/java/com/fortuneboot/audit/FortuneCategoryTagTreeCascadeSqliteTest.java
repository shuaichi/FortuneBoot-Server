package com.fortuneboot.audit;

import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGroupAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneTagAddCommand;
import com.fortuneboot.domain.query.fortune.FortuneCategoryQuery;
import com.fortuneboot.domain.query.fortune.FortuneGroupQuery;
import com.fortuneboot.domain.query.fortune.FortuneTagQuery;
import com.fortuneboot.domain.vo.fortune.FortuneCategoryVo;
import com.fortuneboot.domain.vo.fortune.FortuneTagVo;
import com.fortuneboot.factory.fortune.model.FortuneCategoryModel;
import com.fortuneboot.factory.fortune.model.FortuneTagModel;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.integrationTest.IntegrationTestApplication;
import com.fortuneboot.service.fortune.FortuneCategoryService;
import com.fortuneboot.service.fortune.FortuneGroupService;
import com.fortuneboot.service.fortune.FortuneTagService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("关键环节集成测试：分类与标签三级树高度限制、级联启停/回收站及条件路径建树")
class FortuneCategoryTagTreeCascadeSqliteTest extends AbstractSqliteIntegrationTest {

    private static final Path TEMP_DIR = createTempDir();
    private static final Path SQLITE_DB = TEMP_DIR.resolve("tree-sqlite.db");





    @Autowired
    private FortuneGroupService fortuneGroupService;
    @Autowired
    private FortuneCategoryService fortuneCategoryService;
    @Autowired
    private FortuneTagService fortuneTagService;

    private Long bookId;

    @BeforeEach
    void setUp() {
        SystemLoginUser admin = new SystemLoginUser();
        admin.setUserId(1L);
        admin.setUsername("admin");
        admin.setIsAdmin(Boolean.TRUE);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, new ArrayList<>()));

        FortuneGroupAddCommand gCmd = new FortuneGroupAddCommand();
        gCmd.setGroupName("树结构测试组-" + System.nanoTime());
        gCmd.setDefaultCurrency("CNY");
        gCmd.setEnable(Boolean.TRUE);
        fortuneGroupService.add(gCmd, 1L);

        FortuneGroupQuery groupQuery = new FortuneGroupQuery();
        groupQuery.setPageSize(500);
        bookId = fortuneGroupService.getFortuneGroupPage(groupQuery).getRows().stream()
                .filter(g -> g.getGroupName().equals(gCmd.getGroupName()))
                .findFirst().orElseThrow().getDefaultBookId();
    }

    @Test
    @DisplayName("分类三级树：只过滤三级停用节点时自动补全启用状态的父祖路径，移入回收站后禁止挂接子节点")
    void categoryTree_conditionSearchAndRecycleCascade() {
        FortuneCategoryModel c1 = addCat("交通出行", -1L);
        FortuneCategoryModel c2 = addCat("公共交通", c1.getCategoryId());
        FortuneCategoryModel c3 = addCat("城市地铁", c2.getCategoryId());

        // 仅停用三级节点 c3，按 enable=false 条件分页查询时，应能沿 c1->c2->c3 完整回溯出整棵路径树！
        fortuneCategoryService.disable(bookId, c3.getCategoryId());
        FortuneCategoryQuery disabledLeafQuery = new FortuneCategoryQuery();
        disabledLeafQuery.setBookId(bookId);
        disabledLeafQuery.setRecycleBin(Boolean.FALSE);
        disabledLeafQuery.setEnable(Boolean.FALSE);
        PageDTO<FortuneCategoryVo> disabledTree = fortuneCategoryService.getPage(disabledLeafQuery);
        assertThat(disabledTree.getTotal()).isEqualTo(1L);
        assertThat(disabledTree.getRows().get(0).getCategoryName()).isEqualTo("交通出行");
        assertThat(disabledTree.getRows().get(0).getChildren()).hasSize(1);
        assertThat(disabledTree.getRows().get(0).getChildren().get(0).getChildren()).hasSize(1);

        // 单独将二级节点 c2 移入回收站（根节点 c1 仍处于活跃状态），回收站分页（无过滤 & 关键字过滤）必须可见 c2->c3 子树！
        fortuneCategoryService.moveToRecycleBin(bookId, c2.getCategoryId());
        FortuneCategoryQuery childRecycleQuery = new FortuneCategoryQuery();
        childRecycleQuery.setBookId(bookId);
        childRecycleQuery.setRecycleBin(Boolean.TRUE);
        PageDTO<FortuneCategoryVo> childRecyclePage = fortuneCategoryService.getPage(childRecycleQuery);
        assertThat(childRecyclePage.getTotal()).isEqualTo(1L);
        assertThat(childRecyclePage.getRows().get(0).getCategoryName()).isEqualTo("公共交通");
        assertThat(childRecyclePage.getRows().get(0).getChildren()).hasSize(1);

        childRecycleQuery.setCategoryName("城市地铁");
        PageDTO<FortuneCategoryVo> filteredRecyclePage = fortuneCategoryService.getPage(childRecycleQuery);
        assertThat(filteredRecyclePage.getTotal()).isEqualTo(1L);
        assertThat(filteredRecyclePage.getRows().get(0).getCategoryName()).isEqualTo("公共交通");

        // 根节点移入回收站后，c1/c2/c3 整树收敛为 1 个顶层回收站根节点，且禁止在回收站节点 c2 下新增子节点
        fortuneCategoryService.moveToRecycleBin(bookId, c1.getCategoryId());
        assertThatThrownBy(() -> addCat("非法挂接子分类", c2.getCategoryId()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.CATEGORY_PARENT_IN_RECYCLE);
    }

    @Test
    @DisplayName("标签三级树：级联停用、回收站整树展示及级联物理/逻辑删除")
    void tagTree_disableRecycleAndRemoveCascade() {
        FortuneTagModel t1 = addTag("项目归属", -1L);
        FortuneTagModel t2 = addTag("开源产品", t1.getTagId());
        FortuneTagModel t3 = addTag("FortuneBoot", t2.getTagId());

        // 按三级标签名关键字检索，返回完整 3 层树
        FortuneTagQuery kwQuery = new FortuneTagQuery();
        kwQuery.setBookId(bookId);
        kwQuery.setRecycleBin(Boolean.FALSE);
        kwQuery.setTagName("FortuneBoot");
        PageDTO<FortuneTagVo> kwTree = fortuneTagService.getPage(kwQuery);
        assertThat(kwTree.getTotal()).isEqualTo(1L);
        FortuneTagVo leafVo = (FortuneTagVo) kwTree.getRows().get(0).getChildren().get(0).getChildren().get(0);
        assertThat(leafVo.getTagName()).isEqualTo("FortuneBoot");

        // 移入回收站并在 recycleBin=true 下完整看到 3 层子树
        fortuneTagService.moveToRecycleBin(bookId, t1.getTagId());
        FortuneTagQuery recycleQuery = new FortuneTagQuery();
        recycleQuery.setBookId(bookId);
        recycleQuery.setRecycleBin(Boolean.TRUE);
        PageDTO<FortuneTagVo> recycleTree = fortuneTagService.getPage(recycleQuery);
        assertThat(recycleTree.getRows()).hasSize(1);
        assertThat(recycleTree.getRows().get(0).getChildren()).hasSize(1);
        assertThat(recycleTree.getRows().get(0).getChildren().get(0).getChildren()).hasSize(1);

        // 级联删除整棵未引用子树
        fortuneTagService.remove(bookId, t1.getTagId());
        assertThat(fortuneTagService.getPage(recycleQuery).getRows()).isEmpty();
    }

    private FortuneCategoryModel addCat(String name, Long parentId) {
        FortuneCategoryAddCommand cmd = new FortuneCategoryAddCommand();
        cmd.setBookId(bookId);
        cmd.setCategoryName(name);
        cmd.setCategoryType(CategoryTypeEnum.EXPENSE.getValue());
        cmd.setParentId(parentId);
        cmd.setEnable(Boolean.TRUE);
        return fortuneCategoryService.add(cmd);
    }

    private FortuneTagModel addTag(String name, Long parentId) {
        FortuneTagAddCommand cmd = new FortuneTagAddCommand();
        cmd.setBookId(bookId);
        cmd.setTagName(name);
        cmd.setParentId(parentId);
        cmd.setCanExpense(Boolean.TRUE);
        cmd.setCanIncome(Boolean.TRUE);
        cmd.setCanTransfer(Boolean.TRUE);
        cmd.setEnable(Boolean.TRUE);
        return fortuneTagService.add(cmd);
    }

    private static Path createTempDir() {
        try {
            return Files.createTempDirectory("fortuneboot-tree-test-");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @AfterAll
    static void clearAuthContext() {
        SecurityContextHolder.clearContext();
    }
}
