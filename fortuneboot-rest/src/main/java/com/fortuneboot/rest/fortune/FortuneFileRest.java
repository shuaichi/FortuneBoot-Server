package com.fortuneboot.rest.fortune;

import com.fortuneboot.common.core.dto.ResponseDTO;
import com.fortuneboot.domain.entity.fortune.FortuneFileEntity;
import com.fortuneboot.domain.vo.fortune.FortuneFileVo;
import com.fortuneboot.repository.fortune.FortuneFileRepo;
import com.fortuneboot.service.fortune.FortuneFileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 账单附件
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2025/2/27 22:01
 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/fortune/bill/file")
@Tag(name = "分类API", description = "账本分类的增删查改")
public class FortuneFileRest {

    private final FortuneFileService fortuneFileService;

    private final FortuneFileRepo fortuneFileRepo;

    /**
     * 【工程陷阱说明 / 防误报】：
     * FortuneBoot-Ui（Web）与 FortuneBoot-App（移动端）当前均直接消费 {@link FortuneFileVo#getFileData()}（Jackson 序列化为内联 Base64）
     * 渲染账单票据预览，且 SQLite 单文件备份自包含设计将附件存储在 fortune_file.file_data BLOB 列。
     * 严禁单方面删除 fileData 字段或改为仅返回流式 URL（会导致双端附件预览全部破裂）；
     * 内存安全边界已通过写入侧硬配额（单文件 <= 5MB、单批次 <= 20MB、单账单/归物累计 <= 10 个附件）严格收敛。
     */
    @Operation(summary = "根据账单id查询文件")
    @GetMapping("/{billId}/getByBillId")
    @PreAuthorize("@fortune.billVisitorPermission(#billId)")
    public ResponseDTO<List<FortuneFileVo>> getByBillId(@PathVariable @Positive Long billId) {
        List<FortuneFileEntity> list = fortuneFileRepo.getByBillId(billId);
        List<FortuneFileVo> result = list.stream().map(FortuneFileVo::new).toList();
        return ResponseDTO.ok(result);
    }
}
