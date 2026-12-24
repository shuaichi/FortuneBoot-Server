package com.fortuneboot.domain.entity.fortune;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 普通流水请求幂等收据表（M0-S7：九列表，独立于单据幂等表 fortune_finance_order_request）
 */
@Data
@TableName("fortune_bill_request")
public class FortuneBillRequestEntity {

    @Schema(description = "收据主键")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description = "账本ID")
    @TableField("book_id")
    private Long bookId;

    @Schema(description = "操作用户ID")
    @TableField("user_id")
    private Long userId;

    @Schema(description = "客户端请求幂等ID")
    @TableField("request_id")
    private String requestId;

    @Schema(description = "动作类型（ADD / MODIFY）")
    @TableField("action_type")
    private String actionType;

    @Schema(description = "双部规范化 SHA-256 十六进制摘要")
    @TableField("payload_sha256")
    private String payloadSha256;

    @Schema(description = "关联账单流水ID")
    @TableField("bill_id")
    private Long billId;

    @Schema(description = "创建时间")
    @TableField("created_at")
    private LocalDateTime createdAt;

    @Schema(description = "过期淘汰时间（+90天）")
    @TableField("expires_at")
    private LocalDateTime expiresAt;
}
