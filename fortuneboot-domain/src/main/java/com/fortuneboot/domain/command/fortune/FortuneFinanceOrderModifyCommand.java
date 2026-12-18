package com.fortuneboot.domain.command.fortune;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 修改类型
 *
 * @author work.chi.zhang@gmail.com
 * @date 2025/8/16 18:21
 **/
@Data
@EqualsAndHashCode(callSuper = true)
public class FortuneFinanceOrderModifyCommand extends FortuneFinanceOrderAddCommand{

    /**
     * id
     */
    @NotNull
    @Positive
    private Long orderId;
}
