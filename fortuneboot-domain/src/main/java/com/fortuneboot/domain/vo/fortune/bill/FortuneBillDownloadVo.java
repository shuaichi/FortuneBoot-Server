package com.fortuneboot.domain.vo.fortune.bill;

import com.fortuneboot.common.annotation.ExcelColumn;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderTypeEnum;
import com.fortuneboot.domain.bo.fortune.FortuneBillBo;
import com.fortuneboot.domain.entity.fortune.FortuneTagEntity;
import lombok.Data;
import org.springframework.beans.BeanUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * @author zhangchi118
 * @date 2025/4/29 10:51
 **/
@Data
public class FortuneBillDownloadVo {

    public FortuneBillDownloadVo(FortuneBillBo bo) {
        if (Objects.isNull(bo)) {
            return;
        }
        BeanUtils.copyProperties(bo, this);
        this.billTypeDesc = BillTypeEnum.getDescByValue(bo.getBillType());
        this.categories = Optional.ofNullable(bo.getCategoryAmountPair())
                .orElse(new ArrayList<>()).stream()
                .map(BillCategoryAmountVo::getCategoryName)
                .collect(Collectors.joining("， "));
        this.tags = Optional.ofNullable(bo.getTagList())
                .orElse(new ArrayList<>()).stream()
                .map(FortuneTagEntity::getTagName)
                .collect(Collectors.joining("， "));
        this.confirm = Boolean.TRUE.equals(bo.getConfirm()) ? "是" : "否";
        this.include = Boolean.TRUE.equals(bo.getInclude()) ? "是" : "否";
        if (Objects.equals(BillTypeEnum.TRANSFER.getValue(), bo.getBillType())) {
            this.accountName = bo.getAccountName() + " -> " + bo.getToAccountName();
        }
        this.hasFileDesc = Boolean.TRUE.equals(bo.getHasFile()) ? "是" : "否";
        this.orderTypeDesc = FinanceOrderTypeEnum.getDescByValue(bo.getOrderType());
        this.orderConfirm = Boolean.TRUE.equals(bo.getConfirm()) ? "是" : "否";
        this.orderVoided = Boolean.TRUE.equals(bo.getRecycleBin()) ? "是" : "否";
        this.orderCurrencyCode = bo.getOrderCurrencyCode();
    }

    @ExcelColumn(name = "账单ID")
    private Long billId;

    @ExcelColumn(name = "账本")
    private String bookName;

    @ExcelColumn(name = "标题")
    private String title;

    @ExcelColumn(name = "交易时间")
    private LocalDateTime tradeTime;

    @ExcelColumn(name = "账户")
    private String accountName;

    @ExcelColumn(name = "币种")
    private String currencyCode;

    @ExcelColumn(name = "流水类型")
    private String billTypeDesc;

    /**
     * 账户原币金额（与 currencyCode 严格对齐，防止外币账单张冠李戴）
     */
    @ExcelColumn(name = "金额")
    private BigDecimal amount;

    /**
     * 汇率折算金额（转账为转入账户币种金额，非转账为账本默认币种折算金额）
     */
    @ExcelColumn(name = "折算金额")
    private BigDecimal convertedAmount;

    /**
     * 账本本位币折算金额
     */
    @ExcelColumn(name = "账本本位币金额")
    private BigDecimal bookConvertedAmount;

    @ExcelColumn(name = "交易对象")
    private String payeeName;

    @ExcelColumn(name = "分类")
    private String categories;

    @ExcelColumn(name = "标签")
    private String tags;

    @ExcelColumn(name = "是否确认")
    private String confirm;

    @ExcelColumn(name = "是否统计")
    private String include;

    @ExcelColumn(name = "包含附件")
    private String hasFileDesc;

    @ExcelColumn(name = "备注")
    private String remark;

    @ExcelColumn(name = "单据ID")
    private Long orderId;

    @ExcelColumn(name = "单据类型")
    private String orderTypeDesc;

    @ExcelColumn(name = "单据组件")
    private String orderComponent;

    @ExcelColumn(name = "确认状态")
    private String orderConfirm;

    @ExcelColumn(name = "作废状态")
    private String orderVoided;

    @ExcelColumn(name = "单据币种")
    private String orderCurrencyCode;

}
