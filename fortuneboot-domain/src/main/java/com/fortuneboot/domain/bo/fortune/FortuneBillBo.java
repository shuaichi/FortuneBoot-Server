package com.fortuneboot.domain.bo.fortune;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.ObjectUtil;
import com.fortuneboot.common.annotation.ExcelColumn;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillExtraEntity;
import com.fortuneboot.domain.entity.fortune.FortuneMemberEntity;
import com.fortuneboot.domain.entity.fortune.FortuneTagEntity;
import com.fortuneboot.domain.vo.fortune.bill.BillCategoryAmountVo;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * @Author work.chi.zhang@gmail.com
 * @Date 2025/2/9 21:51
 **/
@Data
@NoArgsConstructor
public class FortuneBillBo {

    public FortuneBillBo(FortuneBillEntity entity) {
        if (ObjectUtil.isNotEmpty(entity)) {
            BeanUtil.copyProperties(entity, this);
        }
    }

    @ExcelColumn(name = "账单ID")
    private Long billId;

    private Long bookId;

    @ExcelColumn(name = "账本")
    private String bookName;

    @ExcelColumn(name = "标题")
    private String title;

    @ExcelColumn(name = "交易时间")
    private LocalDateTime tradeTime;

    private Long accountId;

    private Long orderId;

    private Integer orderType;

    private String orderCurrencyCode;

    private Integer orderStatus;

    private String orderReconciliationStatus;

    /**
     * 关联归物id
     */
    private Long goodsKeeperId;

    /**
     * 关联归物名称
     */
    private String goodsKeeperName;

    private Long depositId;

    private String depositBillRole;

    private Long refundOfBillId;

    private String refundOfBillTitle;

    private BigDecimal refundedAmount;

    private BigDecimal refundableRemainingAmount;

    private String refundStatus;

    @ExcelColumn(name = "账户")
    private String accountName;

    private String accountIcon;

    @ExcelColumn(name = "金额")
    private BigDecimal amount;

    @ExcelColumn(name = "币种")
    private String currencyCode;

    private String toCurrencyCode;

    @ExcelColumn(name = "折算金额")
    private BigDecimal convertedAmount;

    @ExcelColumn(name = "账本本位币金额")
    private BigDecimal bookConvertedAmount;

    private Long payeeId;

    @ExcelColumn(name = "交易对象")
    private String payeeName;

    private String payeeIcon;

    private Integer billType;

    private Long toAccountId;

    private String toAccountName;

    private String toAccountIcon;

    private Boolean confirm;

    private Boolean include;

    private String orderComponent;

    private Integer orderLedgerVersion;

    private Boolean recycleBin;

    private String remark;

    private List<BillCategoryAmountVo> categoryAmountPair;

    private List<FortuneTagEntity> tagList;

    private List<FortuneMemberEntity> memberList;

    private Boolean hasFile = false;

    private List<FortuneBillExtraEntity> extras;

}
