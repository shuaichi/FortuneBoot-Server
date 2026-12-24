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

    /**
     * 账本id
     */
    @NotNull(message = "账本不能为空")
    @Positive
    private Long bookId;

    /**
     * 标题
     */
    @NotBlank(message = "标题不能为空")
    @Size(max = 50, message = "标题长度不能超过50个字符")
    private String title;

    /**
     * 交易时间
     */
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime tradeTime;

    /**
     * 账户id
     */
    private Long accountId;

    /**
     * 单据ID
     */
    private Long orderId;

    /**
     * 分类和金额
     */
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

    /**
     * 汇率转换后的金额（由后端根据汇率重新计算，前端传入的值会被忽略）
     */
    private BigDecimal convertedAmount;

    /**
     * 交易对象
     */
    private Long payeeId;

    /**
     * 流水类型
     *
     * @see BillTypeEnum
     */
    @NotNull(message = "流水类型不能为空")
    private Integer billType;

    /**
     * 转账到的账户
     */
    private Long toAccountId;

    /**
     * 是否确认
     */
    private Boolean confirm;

    /**
     * 是否统计
     */
    private Boolean include;

    /**
     * 备注
     */
    @Size(max = 512, message = "备注长度不能超过512个字符")
    private String remark;

    /**
     * 标签id
     */
    @Size(max = 100, message = "标签数量不能超过100")
    private List<Long> tagIdList;

    /**
     * 成员id
     */
    @Size(max = 100, message = "成员数量不能超过100")
    private List<Long> memberIdList;

    /**
     * 附件（通过 multipart files 部分单独注入，忽略 JSON 序列化防止操作日志切面序列化流报错）
     */
    @com.fasterxml.jackson.annotation.JsonIgnore
    private List<MultipartFile> fileList;

    /**
     * 附加费用列表（手续费/优惠）
     */
    @Valid
    @Size(max = 100, message = "附加费用数量不能超过100")
    private List<FortuneBillExtraAddCommand> extras;

    /**
     * 单据组件；仅统一单据管线使用，普通流水保持为空。
     *
     * @see com.fortuneboot.common.enums.fortune.FinanceOrderComponentEnum
     */
    private String orderComponent;

    /**
     * 请求幂等ID；普通流水为空时直通兼容旧端，非空时启用 M0-S7 双部摘要幂等保护（上限 64 字符）。
     */
    @Size(max = 64, message = "请求幂等ID长度不能超过64个字符")
    private String requestId;

    /**
     * 期望单据版本；旧接口为空时由服务端读取当前版本后执行CAS。
     */
    private Long expectedVersion;

    public String getRequestIdOrUuid() {
        return requestId == null || requestId.isBlank() ? UUID.randomUUID().toString() : requestId;
    }

}
