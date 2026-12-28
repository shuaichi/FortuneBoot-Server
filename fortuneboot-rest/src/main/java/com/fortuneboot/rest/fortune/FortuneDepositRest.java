package com.fortuneboot.rest.fortune;

import com.fortuneboot.common.core.dto.ResponseDTO;
import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.enums.common.BusinessTypeEnum;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.common.utils.poi.CustomExcelUtil;
import com.fortuneboot.customize.accessLog.AccessLog;
import com.fortuneboot.domain.command.fortune.deposit.DepositPreviewScheduleCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositConfirmCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositEarlyWithdrawCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositExtraCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositModifyCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositRemoveExtraCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositRemoveInstallmentCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositVoidCommand;
import com.fortuneboot.domain.query.fortune.deposit.FortuneDepositQuery;
import com.fortuneboot.domain.query.fortune.deposit.FortuneDepositShareSnapshotQuery;
import com.fortuneboot.domain.vo.fortune.deposit.DepositSchedulePreviewVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositConfirmVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositDetailVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositEarlyWithdrawPreviewVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositEarlyWithdrawVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositExportVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositExtraVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositListVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositMachineExportVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositOverviewVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositReminderVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositShareSnapshotVo;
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
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 固定存款（存单）全生命周期与家庭分享快照 REST 控制器（PRD v2.1 共 17 个端点）。
 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/fortune/deposit")
@Tag(name = "存单API", description = "固定存款（存单）全生命周期管理、派息确认、提前支取与家庭财富分享快照")
public class FortuneDepositRest {

    private static final int MAX_EXPORT_SIZE = 10000;

    private final FortuneDepositService depositService;

    @Operation(summary = "存单资产汇总概览（4卡核心指标与多币种分布）")
    @GetMapping("/overview")
    @PreAuthorize("@fortune.bookVisitorPermission(#bookId)")
    public ResponseDTO<FortuneDepositOverviewVo> overview(@RequestParam("bookId") @Positive Long bookId) {
        return ResponseDTO.ok(depositService.overview(bookId));
    }

    @Operation(summary = "7天窗口内待确认付息/到期清单")
    @GetMapping("/reminders")
    @PreAuthorize("@fortune.bookVisitorPermission(#bookId)")
    public ResponseDTO<List<FortuneDepositReminderVo>> reminders(@RequestParam("bookId") @Positive Long bookId) {
        return ResponseDTO.ok(depositService.reminders(bookId));
    }

    @Operation(summary = "分页查询存单列表")
    @GetMapping("/getPage")
    @PreAuthorize("@fortune.bookVisitorPermission(#query.getBookId())")
    public ResponseDTO<PageDTO<FortuneDepositListVo>> getPage(@Valid FortuneDepositQuery query) {
        return ResponseDTO.ok(depositService.getPage(query));
    }

    @Operation(summary = "查询存单详情（含分期付息计划与额外利息列表）")
    @GetMapping("/{bookId}/{depositId}")
    @PreAuthorize("@fortune.bookVisitorPermission(#bookId)")
    public ResponseDTO<FortuneDepositDetailVo> detail(@PathVariable("bookId") @Positive Long bookId,
                                                      @PathVariable("depositId") @Positive Long depositId) {
        return ResponseDTO.ok(depositService.detail(bookId, depositId));
    }

    @Operation(summary = "家庭定存分享海报与电子存单聚合快照（纯JSON零AWT，支持全量或勾选子集）")
    @GetMapping("/shareSnapshot")
    @PreAuthorize("@fortune.bookVisitorPermission(#query.getBookId())")
    public ResponseDTO<FortuneDepositShareSnapshotVo> shareSnapshot(@Valid FortuneDepositShareSnapshotQuery query) {
        return ResponseDTO.ok(depositService.shareSnapshot(query));
    }

    @Operation(summary = "派息计划实时预览（只读不落库，与建单共享计息内核）")
    @PostMapping("/previewSchedule")
    @PreAuthorize("@fortune.bookVisitorPermission(#command.getBookId())")
    public ResponseDTO<DepositSchedulePreviewVo> previewSchedule(
            @Valid @RequestBody DepositPreviewScheduleCommand command) {
        return ResponseDTO.ok(depositService.previewSchedule(command));
    }

    @Operation(summary = "新建存单（支持新购划转与存量补录双模式及requestId幂等）")
    @PostMapping("/add")
    @AccessLog(title = "好记-存单", businessType = BusinessTypeEnum.ADD)
    @PreAuthorize("@fortune.bookActorPermission(#command.getBookId())")
    public ResponseDTO<FortuneDepositDetailVo> add(@Valid @RequestBody FortuneDepositAddCommand command) {
        return ResponseDTO.ok(depositService.add(command));
    }

    @Operation(summary = "分级编辑存单（干净存单全参数重建；已派息存单锁定财务参数）")
    @PostMapping("/modify")
    @AccessLog(title = "好记-存单", businessType = BusinessTypeEnum.MODIFY)
    @PreAuthorize("@fortune.bookActorPermission(#command.getBookId())")
    public ResponseDTO<FortuneDepositDetailVo> modify(@Valid @RequestBody FortuneDepositModifyCommand command) {
        return ResponseDTO.ok(depositService.modify(command));
    }

    @Operation(summary = "确认分期利息/到期本金入账")
    @PostMapping("/confirmInstallment")
    @AccessLog(title = "好记-存单", businessType = BusinessTypeEnum.ADD)
    @PreAuthorize("@fortune.bookActorPermission(#command.getBookId())")
    public ResponseDTO<FortuneDepositConfirmVo> confirmInstallment(
            @Valid @RequestBody FortuneDepositConfirmCommand command) {
        return ResponseDTO.ok(depositService.confirmInstallment(command));
    }

    @Operation(summary = "撤销某期已确认的派生流水（原子联删兄弟单并回退期次/存单状态）")
    @PostMapping("/removeInstallmentConfirm")
    @AccessLog(title = "好记-存单", businessType = BusinessTypeEnum.DELETE)
    @PreAuthorize("@fortune.bookActorPermission(#command.getBookId())")
    public ResponseDTO<FortuneDepositDetailVo> removeInstallmentConfirm(
            @Valid @RequestBody FortuneDepositRemoveInstallmentCommand command) {
        return ResponseDTO.ok(depositService.removeInstallmentConfirm(command));
    }

    @Operation(summary = "登记存单额外利息/加息贴息（支持票据附件上传）")
    @PostMapping("/addExtraInterest")
    @AccessLog(title = "好记-存单", businessType = BusinessTypeEnum.ADD)
    @PreAuthorize("@fortune.bookActorPermission(#command.getBookId())")
    public ResponseDTO<FortuneDepositExtraVo> addExtraInterest(
            @RequestPart("data") @Valid FortuneDepositExtraCommand command,
            @RequestPart(name = "files", required = false) List<MultipartFile> fileList) {
        command.setFileList(fileList);
        return ResponseDTO.ok(depositService.addExtraInterest(command));
    }

    @Operation(summary = "删除存单额外利息记录并冲回入账流水")
    @PostMapping("/removeExtraInterest")
    @AccessLog(title = "好记-存单", businessType = BusinessTypeEnum.DELETE)
    @PreAuthorize("@fortune.bookActorPermission(#command.getBookId())")
    public ResponseDTO<FortuneDepositDetailVo> removeExtraInterest(
            @Valid @RequestBody FortuneDepositRemoveExtraCommand command) {
        return ResponseDTO.ok(depositService.removeExtraInterest(command));
    }

    @Operation(summary = "提前支取只读精算预览")
    @PostMapping("/previewEarlyWithdraw")
    @PreAuthorize("@fortune.bookVisitorPermission(#command.getBookId())")
    public ResponseDTO<FortuneDepositEarlyWithdrawPreviewVo> previewEarlyWithdraw(
            @Valid @RequestBody FortuneDepositEarlyWithdrawCommand command) {
        return ResponseDTO.ok(depositService.previewEarlyWithdraw(command));
    }

    @Operation(summary = "确认提前支取（本金回卡 + 利息补差或负收入冲回 + 未到期期次作废）")
    @PostMapping("/earlyWithdraw")
    @AccessLog(title = "好记-存单", businessType = BusinessTypeEnum.ADD)
    @PreAuthorize("@fortune.bookActorPermission(#command.getBookId())")
    public ResponseDTO<FortuneDepositEarlyWithdrawVo> earlyWithdraw(
            @Valid @RequestBody FortuneDepositEarlyWithdrawCommand command) {
        return ResponseDTO.ok(depositService.earlyWithdraw(command));
    }

    @Operation(summary = "作废干净存单（自动回滚建单本金流水）")
    @PostMapping("/void")
    @AccessLog(title = "好记-存单", businessType = BusinessTypeEnum.DELETE)
    @PreAuthorize("@fortune.bookActorPermission(#command.getBookId())")
    public ResponseDTO<Void> voidDeposit(@Valid @RequestBody FortuneDepositVoidCommand command) {
        depositService.voidDeposit(command.getBookId(), command.getDepositId());
        return ResponseDTO.ok();
    }

    @Operation(summary = "人读导出存单台账（Excel，内置公式注入转义防护）")
    @GetMapping("/exportHuman")
    @PreAuthorize("@fortune.bookVisitorPermission(#query.getBookId())")
    public void exportHuman(HttpServletResponse response, @Valid FortuneDepositQuery query) {
        query.setPageNum(1);
        query.enableExportPageSize(MAX_EXPORT_SIZE);
        List<FortuneDepositExportVo> rows = depositService.toHumanExport(depositService.listForExport(query));
        CustomExcelUtil.writeToResponse(rows, FortuneDepositExportVo.class, response);
    }

    @Operation(summary = "机读导出存单完整档案（JSON）")
    @GetMapping("/exportMachine")
    @PreAuthorize("@fortune.bookVisitorPermission(#query.getBookId())")
    public ResponseEntity<byte[]> exportMachine(@Valid FortuneDepositQuery query) {
        query.setPageNum(1);
        query.enableExportPageSize(MAX_EXPORT_SIZE);
        List<FortuneDepositMachineExportVo> rows = depositService.toMachineExport(depositService.listForExport(query));
        byte[] body = JacksonUtil.to(rows).getBytes(StandardCharsets.UTF_8);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        headers.setContentDispositionFormData("attachment", "deposits.json");
        return ResponseEntity.ok().headers(headers).body(body);
    }
}
