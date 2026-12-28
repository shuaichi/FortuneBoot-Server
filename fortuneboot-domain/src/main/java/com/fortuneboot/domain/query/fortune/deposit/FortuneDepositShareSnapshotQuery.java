package com.fortuneboot.domain.query.fortune.deposit;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class FortuneDepositShareSnapshotQuery {

    @NotNull(message = "账本ID不能为空")
    @Positive
    private Long bookId;

    @Size(max = 500, message = "单次分享选择存单ID数量不能超过500条")
    private List<Long> depositIds;

    /** 当未显式传入 depositIds 时的默认过滤状态（为空时默认查询 ACTIVE=1；传 0 则包含全部状态） */
    private Integer status;
}
