package com.fortuneboot.audit;

import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.enums.fortune.GoodsKeeperStatusEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneBookAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGoodsKeeperAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGoodsKeeperModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneGroupAddCommand;
import com.fortuneboot.domain.query.fortune.FortuneGoodsKeeperQuery;
import com.fortuneboot.domain.query.fortune.FortuneGroupQuery;
import com.fortuneboot.domain.vo.fortune.FortuneFileVo;
import com.fortuneboot.domain.vo.fortune.FortuneGoodsKeeperStatisticsVo;
import com.fortuneboot.domain.vo.fortune.FortuneGoodsKeeperVo;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.integrationTest.IntegrationTestApplication;
import com.fortuneboot.repository.fortune.FortuneFileRepo;
import com.fortuneboot.service.fortune.FortuneBookService;
import com.fortuneboot.service.fortune.FortuneCategoryService;
import com.fortuneboot.service.fortune.FortuneGoodsKeeperService;
import com.fortuneboot.service.fortune.FortuneGroupService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("关键环节集成测试：归物附件落库、级联清理与日均成本统计对齐")
class FortuneGoodsKeeperAttachmentAndStatsSqliteTest extends AbstractSqliteIntegrationTest {

    private static final Path TEMP_DIR = createTempDir();
    private static final Path SQLITE_DB = TEMP_DIR.resolve("gk-sqlite.db");





    @Autowired
    private FortuneGroupService fortuneGroupService;
    @Autowired
    private FortuneBookService fortuneBookService;
    @Autowired
    private FortuneCategoryService fortuneCategoryService;
    @Autowired
    private FortuneGoodsKeeperService fortuneGoodsKeeperService;
    @Autowired
    private FortuneFileRepo fortuneFileRepo;

    @BeforeEach
    void setupAuth() {
        SystemLoginUser admin = new SystemLoginUser();
        admin.setUserId(1L);
        admin.setUsername("admin");
        admin.setIsAdmin(Boolean.TRUE);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, new ArrayList<>()));
    }

    @Test
    @DisplayName("归物附件入库、非法文件拦截、修改替换、账本删除级联清理及 VO/SQL 日均成本一致")
    void goodsKeeperAttachmentsAndStats_persistCascadeAndMatchVoFormula() {
        FortuneGroupAddCommand gCmd = new FortuneGroupAddCommand();
        gCmd.setGroupName("归物专项测试组-" + System.nanoTime());
        gCmd.setDefaultCurrency("CNY");
        gCmd.setEnable(Boolean.TRUE);
        fortuneGroupService.add(gCmd, 1L);

        Long groupId = fortuneGroupService.getEnableGroupList().stream()
                .filter(g -> g.getGroupName().equals(gCmd.getGroupName()))
                .findFirst().orElseThrow().getGroupId();

        FortuneBookAddCommand bCmd = new FortuneBookAddCommand();
        bCmd.setGroupId(groupId);
        bCmd.setBookName("归物测试子账本");
        bCmd.setDefaultCurrency("CNY");
        Long bookId = fortuneBookService.add(bCmd).getBookId();

        FortuneCategoryAddCommand cCmd = new FortuneCategoryAddCommand();
        cCmd.setBookId(bookId);
        cCmd.setCategoryName("数码设备");
        cCmd.setCategoryType(CategoryTypeEnum.EXPENSE.getValue());
        cCmd.setParentId(-1L);
        cCmd.setEnable(Boolean.TRUE);
        Long categoryId = fortuneCategoryService.add(cCmd).getCategoryId();

        // 1. 非法扩展名附件必须被拒绝（防止恶意脚本上传）
        FortuneGoodsKeeperAddCommand badFileCmd = new FortuneGoodsKeeperAddCommand();
        badFileCmd.setBookId(bookId);
        badFileCmd.setGoodsName("非法附件物品");
        badFileCmd.setCategoryId(categoryId);
        badFileCmd.setPrice(new BigDecimal("100.00"));
        badFileCmd.setPurchaseDate(LocalDate.now());
        badFileCmd.setStatus(GoodsKeeperStatusEnum.ACTIVE.getValue());
        badFileCmd.setFileList(List.of(
                new MockMultipartFile("files", "evil.html", "text/html", "<script>".getBytes(StandardCharsets.UTF_8))
        ));
        assertThatThrownBy(() -> fortuneGoodsKeeperService.add(badFileCmd))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.UPLOAD_FILE_TYPE_NOT_ALLOWED);

        // 2. 新增两件归物：一件 useByTimes=null（默认按持有天数 10 天计算：1000/10 = 100.00/天），一件按次使用（600/3 = 200.00/次）
        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        FortuneGoodsKeeperAddCommand item1 = new FortuneGoodsKeeperAddCommand();
        item1.setBookId(bookId);
        item1.setGoodsName("索尼相机");
        item1.setCategoryId(categoryId);
        item1.setPrice(new BigDecimal("1000.00"));
        item1.setPurchaseDate(LocalDate.now().minusDays(9)); // 含今天共 10 天
        item1.setUseByTimes(null);
        item1.setStatus(GoodsKeeperStatusEnum.ACTIVE.getValue());
        item1.setFileList(List.of(
                new MockMultipartFile("files", "camera.png", "image/png", pngBytes),
                new MockMultipartFile("files", "invoice.pdf", "application/pdf", "%PDF-1.4".getBytes(StandardCharsets.UTF_8))
        ));
        Long keeper1Id = fortuneGoodsKeeperService.add(item1);

        FortuneGoodsKeeperAddCommand item2 = new FortuneGoodsKeeperAddCommand();
        item2.setBookId(bookId);
        item2.setGoodsName("露营帐篷");
        item2.setCategoryId(categoryId);
        item2.setPrice(new BigDecimal("600.00"));
        item2.setPurchaseDate(LocalDate.now().minusDays(30));
        item2.setUseByTimes(Boolean.TRUE);
        item2.setUsageNum(3L);
        item2.setStatus(GoodsKeeperStatusEnum.ACTIVE.getValue());
        Long keeper2Id = fortuneGoodsKeeperService.add(item2);

        // 3. 验证附件真实落库且二进制内容完全一致
        List<FortuneFileVo> files = fortuneGoodsKeeperService.getFilesByGoodsKeeperId(bookId, keeper1Id);
        assertThat(files).hasSize(2);
        assertThat(files.get(0).getFileData()).isEqualTo(pngBytes);
        assertThat(fortuneGoodsKeeperService.getFilesByGoodsKeeperId(bookId, keeper2Id)).isEmpty();

        // 4. 验证 VO 日均成本与 SQLite XML 统计 SQL 完全一致：100.00 + 200.00 = 300.00
        FortuneGoodsKeeperQuery pageQuery = new FortuneGoodsKeeperQuery();
        pageQuery.setBookId(bookId);
        PageDTO<FortuneGoodsKeeperVo> page = fortuneGoodsKeeperService.getPage(pageQuery);
        BigDecimal voDailySum = page.getRows().stream()
                .map(FortuneGoodsKeeperVo::getDailyAverageCost)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        FortuneGoodsKeeperStatisticsVo sqlStats = fortuneGoodsKeeperService.getGoodsKeeperStatistics(bookId);
        assertThat(sqlStats.getAllPrice()).isEqualByComparingTo("1600.00");
        assertThat(sqlStats.getActivePrice()).isEqualByComparingTo("1600.00");
        assertThat(sqlStats.getAllDailyPrice()).isEqualByComparingTo("300.00");
        assertThat(sqlStats.getAllDailyPrice()).isEqualByComparingTo(voDailySum);

        // 5. 修改 item1 先将 2 个附件替换为 1 个，再传空附件列表清空为 0 个并验证 hasFile=false，最后重新挂上 1 个附件用于测账本级联删除
        FortuneGoodsKeeperModifyCommand replaceOneMod = new FortuneGoodsKeeperModifyCommand();
        replaceOneMod.setGoodsKeeperId(keeper1Id);
        replaceOneMod.setBookId(bookId);
        replaceOneMod.setGoodsName("索尼相机");
        replaceOneMod.setCategoryId(categoryId);
        replaceOneMod.setPrice(new BigDecimal("1000.00"));
        replaceOneMod.setPurchaseDate(LocalDate.now().minusDays(9));
        replaceOneMod.setStatus(GoodsKeeperStatusEnum.ACTIVE.getValue());
        replaceOneMod.setFileList(List.of(
                new MockMultipartFile("files", "kept.png", "image/png", pngBytes)
        ));
        fortuneGoodsKeeperService.modify(replaceOneMod);
        assertThat(fortuneFileRepo.getByGoodsKeeperId(keeper1Id)).hasSize(1);

        replaceOneMod.setFileList(List.of());
        fortuneGoodsKeeperService.modify(replaceOneMod);
        assertThat(fortuneFileRepo.getByGoodsKeeperId(keeper1Id)).isEmpty();
        FortuneGoodsKeeperVo afterClearVo = fortuneGoodsKeeperService.getPage(pageQuery).getRows().stream()
                .filter(v -> keeper1Id.equals(v.getGoodsKeeperId()))
                .findFirst().orElseThrow();
        assertThat(afterClearVo.getHasFile()).isFalse();

        replaceOneMod.setFileList(List.of(
                new MockMultipartFile("files", "cascade-check.png", "image/png", pngBytes)
        ));
        fortuneGoodsKeeperService.modify(replaceOneMod);
        assertThat(fortuneFileRepo.getByGoodsKeeperId(keeper1Id)).hasSize(1);

        // 6. 删除子账本 bookId 时，必须级联逻辑删除归物及其关联的 fortune_file 附件记录
        fortuneBookService.remove(bookId);
        assertThat(fortuneFileRepo.getByGoodsKeeperId(keeper1Id)).isEmpty();
    }

    private static Path createTempDir() {
        try {
            return Files.createTempDirectory("fortuneboot-gk-test-");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @AfterAll
    static void clearAuthContext() {
        SecurityContextHolder.clearContext();
    }
}
