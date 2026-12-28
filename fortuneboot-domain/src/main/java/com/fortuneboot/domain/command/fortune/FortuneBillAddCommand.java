package com.fortuneboot.domain.command.fortune;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * @Author work.chi.zhang@gmail.com
 * @Date 2025/1/12 23:15
 **/
@Data
public class FortuneBillAddCommand {

    @NotNull(message = "账本不能为空")
    @Positive
    private Long bookId;

    @NotBlank(message = "标题不能为空")
    @Size(max = 50, message = "标题长度不能超过50个字符")
    private String title;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime tradeTime;

    private Long accountId;

    private Long orderId;

    /**
     * 关联归物id（仅普通收入/支出账单可关联）
     */
    @Positive(message = "关联归物ID必须为正整数")
    private Long goodsKeeperId;

    @Valid
    @NotNull(message = "分类和金额不能为空")
    @Size(max = 100, message = "分类明细数量不能超过100")
    private List<CategoryAmountDTO> categoryAmountPair;

    /**
     * 金额（非转账场景由后端从 categoryAmountPair 累加计算，转账场景使用该字段）。
     * <p>
     * 设计约定（非 BUG，请勿限制为正数）：
     * 业务上明确允许金额为负值（例如负数支出代表付款后的退款），请勿在此处或策略层拦截负值金额。
     * </p>
     */
    private BigDecimal amount;

    private BigDecimal convertedAmount;

    private Long payeeId;

    /**
     * @see BillTypeEnum
     */
    @NotNull(message = "流水类型不能为空")
    private Integer billType;

    private Long toAccountId;

    private Boolean confirm;

    private Boolean include;

    @Size(max = 512, message = "备注长度不能超过512个字符")
    private String remark;

    @Size(max = 100, message = "标签数量不能超过100")
    private List<Long> tagIdList;

    @Size(max = 100, message = "成员数量不能超过100")
    private List<Long> memberIdList;

    @com.fasterxml.jackson.annotation.JsonIgnore
    private List<MultipartFile> fileList;

    @Valid
    @Size(max = 100, message = "附加费用数量不能超过100")
    private List<FortuneBillExtraAddCommand> extras;

    private String orderComponent;

    @Size(max = 64, message = "请求幂等ID长度不能超过64个字符")
    private String requestId;

    private Long expectedVersion;

    @com.fasterxml.jackson.annotation.JsonIgnore
    private Long depositId;

    @com.fasterxml.jackson.annotation.JsonIgnore
    private String depositBillRole;

    public String getRequestIdOrUuid() {
        return requestId == null || requestId.isBlank() ? UUID.randomUUID().toString() : requestId;
    }

}
