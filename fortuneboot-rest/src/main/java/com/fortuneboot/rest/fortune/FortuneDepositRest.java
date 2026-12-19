package com.fortuneboot.rest.fortune;

import com.fortuneboot.common.core.dto.ResponseDTO;
import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.enums.common.BusinessTypeEnum;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.common.utils.poi.CustomExcelUtil;
import com.fortuneboot.customize.accessLog.AccessLog;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositConfirmCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositEarlyWithdrawCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositExtraCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositRemoveInstallmentCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositRemoveExtraCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositVoidCommand;
import com.fortuneboot.domain.command.fortune.deposit.DepositPreviewScheduleCommand;
import com.fortuneboot.domain.query.fortune.deposit.FortuneDepositQuery;
import com.fortuneboot.domain.vo.fortune.deposit.*;
import com.fortuneboot.service.fortune.deposit.FortuneDepositService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 存单 API（§4）。
 *
 * @author fortuneboot
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/fortune/deposit")
@Tag(name = "存单API", description = "固定存款存单的建单、确认、支取、导出")
public class FortuneDepositRest {

    private static final int MAX_EXPORT_SIZE = 10000;

    private final FortuneDepositService depositService;

    @Operation(summary = "建单")
    @PostMapping("/add")
    @AccessLog(title = "好记-存单", businessType = BusinessTypeEnum.ADD)
    @PreAuthorize("@fortune.bookActorPermission(#command.getBookId())")
    public ResponseDTO<FortuneDepositDetailVo> add(@Valid @RequestBody FortuneDepositAddCommand command) {
        return ResponseDTO.ok(depositService.add(command));
    }

    @Operation(summary = "分页查询存单")
    @GetMapping("/getPage")
    @PreAuthorize("@fortune.bookVisitorPermission(#query.getBookId())")
    public ResponseDTO<PageDTO<FortuneDepositListVo>> getPage(@Valid FortuneDepositQuery query) {
        return ResponseDTO.ok(depositService.getPage(query));
    }

    @Operation(summary = "存单详情")
    @GetMapping("/{bookId}/{depositId}")
    @PreAuthorize("@fortune.bookVisitorPermission(#bookId)")
    public ResponseDTO<FortuneDepositDetailVo> detail(@PathVariable @Positive Long bookId,
                                                      @PathVariable @Positive Long depositId) {
        return ResponseDTO.ok(depositService.detail(bookId, depositId));
    }

    @Operation(summary = "派息计划预览（只读不落库，与建单同内核）")
    @PostMapping("/previewSchedule")
    @PreAuthorize("@fortune.bookVisitorPermission(#command.getBookId())")
    public ResponseDTO<DepositSchedulePreviewVo> previewSchedule(
            @Valid @RequestBody DepositPreviewScheduleCommand command) {
        return ResponseDTO.ok(depositService.previewSchedule(command));
    }

    @Operation(summary = "编辑存单（干净单全字段重建；已有流水仅名称/备注）")
    @PostMapping("/modify")
    @AccessLog(title = "好记-存单", businessType = BusinessTypeEnum.MODIFY)
    @PreAuthorize("@fortune.bookActorPermission(#command.getBookId())")
    public ResponseDTO<FortuneDepositDetailVo> modify(
            @Valid @RequestBody com.fortuneboot.domain.command.fortune.deposit.FortuneDepositModifyCommand command) {
        return ResponseDTO.ok(depositService.modify(command));
    }

    @Operation(summary = "确认到账")
    @PostMapping("/confirmInstallment")
    @AccessLog(title = "好记-存单", businessType = BusinessTypeEnum.ADD)
    @PreAuthorize("@fortune.bookActorPermission(#command.getBookId())")
    public ResponseDTO<FortuneDepositConfirmVo> confirmInstallment(@Valid @RequestBody FortuneDepositConfirmCommand command) {
        return ResponseDTO.ok(depositService.confirmInstallment(command));
    }

    @Operation(summary = "删除某期已确认的派生流水（期次回到待收）")
    @PostMapping("/removeInstallmentConfirm")
    @AccessLog(title = "好记-存单", businessType = BusinessTypeEnum.DELETE)
    @PreAuthorize("@fortune.bookActorPermission(#command.getBookId())")
    public ResponseDTO<FortuneDepositDetailVo> removeInstallmentConfirm(
            @Valid @RequestBody FortuneDepositRemoveInstallmentCommand command) {
        return ResponseDTO.ok(depositService.removeInstallmentConfirm(command));
    }

    @Operation(summary = "删除一笔额外利息")
    @PostMapping("/removeExtraInterest")
    @AccessLog(title = "好记-存单", businessType = BusinessTypeEnum.DELETE)
    @PreAuthorize("@fortune.bookActorPermission(#command.getBookId())")
    public ResponseDTO<FortuneDepositDetailVo> removeExtraInterest(
            @Valid @RequestBody FortuneDepositRemoveExtraCommand command) {
        return ResponseDTO.ok(depositService.removeExtraInterest(command));
    }

    @Operation(summary = "加额外利息")
    @PostMapping("/addExtraInterest")
    @AccessLog(title = "好记-存单", businessType = BusinessTypeEnum.ADD)
    @PreAuthorize("@fortune.bookActorPermission(#command.getBookId())")
    public ResponseDTO<FortuneDepositExtraVo> addExtraInterest(
            @RequestPart("data") @Valid FortuneDepositExtraCommand command,
            @RequestPart(name = "files", required = false) List<MultipartFile> fileList) {
        command.setFileList(fileList);
        return ResponseDTO.ok(depositService.addExtraInterest(command));
    }

    @Operation(summary = "提前支取试算")
    @PostMapping("/previewEarlyWithdraw")
    @PreAuthorize("@fortune.bookVisitorPermission(#command.getBookId())")
    public ResponseDTO<FortuneDepositEarlyWithdrawPreviewVo> previewEarlyWithdraw(
            @Valid @RequestBody FortuneDepositEarlyWithdrawCommand command) {
        return ResponseDTO.ok(depositService.previewEarlyWithdraw(command));
    }

    @Operation(summary = "提前支取确认")
    @PostMapping("/earlyWithdraw")
    @AccessLog(title = "好记-存单", businessType = BusinessTypeEnum.ADD)
    @PreAuthorize("@fortune.bookActorPermission(#command.getBookId())")
    public ResponseDTO<FortuneDepositEarlyWithdrawVo> earlyWithdraw(
            @Valid @RequestBody FortuneDepositEarlyWithdrawCommand command) {
        return ResponseDTO.ok(depositService.earlyWithdraw(command));
    }

    @Operation(summary = "待确认清单")
    @GetMapping("/reminders")
    @PreAuthorize("@fortune.bookVisitorPermission(#bookId)")
    public ResponseDTO<List<FortuneDepositReminderVo>> reminders(@RequestParam @Positive Long bookId) {
        return ResponseDTO.ok(depositService.reminders(bookId));
    }

    @Operation(summary = "作废存单")
    @PostMapping("/void")
    @AccessLog(title = "好记-存单", businessType = BusinessTypeEnum.DELETE)
    @PreAuthorize("@fortune.bookActorPermission(#command.getBookId())")
    public ResponseDTO<Void> voidDeposit(@Valid @RequestBody FortuneDepositVoidCommand command) {
        depositService.voidDeposit(command.getBookId(), command.getDepositId());
        return ResponseDTO.ok();
    }

    @Operation(summary = "人读导出（Excel）")
    @GetMapping("/exportHuman")
    @PreAuthorize("@fortune.bookVisitorPermission(#query.getBookId())")
    public void exportHuman(HttpServletResponse response, @Valid FortuneDepositQuery query) {
        query.setPageNum(1);
        query.setPageSize(MAX_EXPORT_SIZE);
        List<FortuneDepositExportVo> rows = depositService.toHumanExport(depositService.listForExport(query));
        CustomExcelUtil.writeToResponse(rows, FortuneDepositExportVo.class, response);
    }

    @Operation(summary = "机读导出（JSON）")
    @GetMapping("/exportMachine")
    @PreAuthorize("@fortune.bookVisitorPermission(#query.getBookId())")
    public ResponseEntity<byte[]> exportMachine(@Valid FortuneDepositQuery query) {
        query.setPageNum(1);
        query.setPageSize(MAX_EXPORT_SIZE);
        List<FortuneDepositMachineExportVo> rows = depositService.toMachineExport(depositService.listForExport(query));
        byte[] body = JacksonUtil.to(rows).getBytes(StandardCharsets.UTF_8);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        headers.setContentDispositionFormData("attachment", "deposits.json");
        return ResponseEntity.ok().headers(headers).body(body);
    }
}
