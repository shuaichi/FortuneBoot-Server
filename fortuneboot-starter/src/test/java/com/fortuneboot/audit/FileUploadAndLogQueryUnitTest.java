package com.fortuneboot.audit;

import cn.hutool.core.io.file.FileNameUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.constant.Constants;
import com.fortuneboot.common.constant.Constants.UploadSubDir;
import com.fortuneboot.common.utils.file.FileUploadUtils;
import com.fortuneboot.domain.entity.system.SysLoginInfoEntity;
import com.fortuneboot.domain.entity.system.SysOperationLogEntity;
import com.fortuneboot.domain.query.system.LoginLogQuery;
import com.fortuneboot.domain.query.system.OperationLogQuery;
import com.fortuneboot.rest.common.FileRest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("原子单元测试：文件相对路径规范化、下载端点防护与日志查询条件生成")
class FileUploadAndLogQueryUnitTest {

    @Test
    @DisplayName("相对路径 file-base-dir 自动规范化为绝对路径，上传文件可通过新文件名或相对URL正常下载且非法路径返回 403/404")
    void relativeBaseDir_uploadsAndDownloadsCleanly(@TempDir Path tempDir) {
        String previousRawBaseDir = FortuneBootConfig.getFileBaseDir();
        try {
            FortuneBootConfig cfg = new FortuneBootConfig();
            cfg.setFileBaseDir(tempDir.toString());

            MockMultipartFile avatar = new MockMultipartFile(
                    "file", "avatar.png", "image/png", "PNG_BYTES".getBytes(StandardCharsets.UTF_8));
            String relativeUrl = FileUploadUtils.upload(UploadSubDir.UPLOAD_PATH, avatar);
            assertThat(relativeUrl).startsWith("/" + Constants.RESOURCE_PREFIX + "/" + UploadSubDir.UPLOAD_PATH + "/");
            assertThat(relativeUrl).endsWith(".png");

            String generatedFileName = FileNameUtil.getName(relativeUrl);
            Path expectedFile = tempDir.resolve(Constants.RESOURCE_PREFIX)
                    .resolve(UploadSubDir.UPLOAD_PATH)
                    .resolve(generatedFileName)
                    .normalize();
            assertThat(Files.isRegularFile(expectedFile)).isTrue();

            FileRest fileRest = new FileRest();
            ResponseEntity<byte[]> okByFileName = fileRest.fileDownload(generatedFileName, new MockHttpServletResponse());
            assertThat(okByFileName.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(okByFileName.getBody()).isEqualTo("PNG_BYTES".getBytes(StandardCharsets.UTF_8));

            ResponseEntity<byte[]> okByRelativeUrl = fileRest.fileDownload(relativeUrl, new MockHttpServletResponse());
            assertThat(okByRelativeUrl.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(okByRelativeUrl.getBody()).isEqualTo("PNG_BYTES".getBytes(StandardCharsets.UTF_8));

            ResponseEntity<byte[]> forbiddenResp = fileRest.fileDownload("../secret.txt", new MockHttpServletResponse());
            assertThat(forbiddenResp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

            ResponseEntity<byte[]> notFoundResp = fileRest.fileDownload("nonexistent.png", new MockHttpServletResponse());
            assertThat(notFoundResp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        } finally {
            FortuneBootConfig.restoreRawFileBaseDir(previousRawBaseDir);
        }
    }

    @Test
    @DisplayName("LoginLogQuery 不再重复拼接 ORDER BY 列，OperationLogQuery 忽略空字符串筛选参数")
    void logQueries_avoidDuplicateOrderByAndEmptyStringFilters() {
        LoginLogQuery loginQuery = new LoginLogQuery();
        loginQuery.setOrderColumn("loginTime");
        loginQuery.setOrderDirection("descending");
        QueryWrapper<SysLoginInfoEntity> loginWrapper = loginQuery.toQueryWrapper();
        String loginSql = loginWrapper.getSqlSegment();
        // login_time 在 ORDER BY 子句中只应出现 1 次
        assertThat(loginSql.split("login_time", -1).length - 1).isEqualTo(1);

        OperationLogQuery opQuery = new OperationLogQuery();
        opQuery.setBusinessType("");
        opQuery.setStatus("");
        QueryWrapper<SysOperationLogEntity> opWrapper = opQuery.toQueryWrapper();
        assertThat(opWrapper.getSqlSegment()).doesNotContain("business_type");
        assertThat(opWrapper.getSqlSegment()).doesNotContain("status");
    }
}
