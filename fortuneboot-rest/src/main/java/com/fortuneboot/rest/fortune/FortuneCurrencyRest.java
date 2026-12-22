package com.fortuneboot.rest.fortune;

import com.fortuneboot.common.core.dto.ResponseDTO;
import com.fortuneboot.domain.bo.fortune.tenplate.CurrencyTemplateBo;
import com.fortuneboot.domain.query.fortune.FortuneCurrencyQuery;
import com.fortuneboot.domain.vo.fortune.FortuneCurrencyVo;
import com.fortuneboot.infrastructure.annotations.ratelimit.RateLimit;
import com.fortuneboot.service.fortune.FortuneCurrencyService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 汇率接口
 *
 * @author zhangchi118
 * @date 2025/3/29 17:40
 **/
@Validated
@RestController
@RequestMapping("/fortune/currency")
@AllArgsConstructor
public class FortuneCurrencyRest {

    private final FortuneCurrencyService fortuneCurrencyService;

    @Operation(summary = "刷新汇率")
    @PreAuthorize("@permission.has('*:*:*')")
    @RateLimit(key = "currency_refresh:", time = 60, maxCount = 3, limitType = RateLimit.LimitType.GLOBAL)
    @PostMapping("/refresh")
    public ResponseDTO<Void> refresh() {
        fortuneCurrencyService.refreshCurrency();
        return ResponseDTO.ok();
    }

    /**
     * 汇率模板对所有已认证用户只读可见（新建分组/账本/账户前即需查询公共汇率列表，因此绑定登录态而非特定 bookId）。
     */
    @Operation(summary = "查询汇率")
    @PreAuthorize("isAuthenticated()")
    @GetMapping
    public ResponseDTO<List<FortuneCurrencyVo>> get(@Valid FortuneCurrencyQuery query) {
        FortuneCurrencyQuery safeQuery = query == null ? new FortuneCurrencyQuery() : query;
        List<CurrencyTemplateBo> currencyTemplateBoList = fortuneCurrencyService.getCurrencyTemplateBoList(safeQuery);
        List<FortuneCurrencyVo> result = currencyTemplateBoList.stream()
                .map(item -> new FortuneCurrencyVo(item, safeQuery.getBase()))
                .toList();
        return ResponseDTO.ok(result);
    }

}
