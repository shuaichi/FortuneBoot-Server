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

    /**
     * id
     */
    @ExcelColumn(name = "账单ID")
    private Long billId;

    /**
     * 账本id
     */
    private Long bookId;

    /**
     * 账本名称
     */
    @ExcelColumn(name = "账本")
    private String bookName;

    /**
     * 标题
     */
    @ExcelColumn(name = "标题")
    private String title;

    /**
     * 交易时间
     */
    @ExcelColumn(name = "交易时间")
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
     * 单据类型
     */
    private Integer orderType;

    /**
     * 单据币种
     */
    private String orderCurrencyCode;

    /**
     * 单据状态
     */
    private Integer orderStatus;

    /**
     * 单据对账状态
     */
    private String orderReconciliationStatus;

    /**
     * 账户
     */
    @ExcelColumn(name = "账户")
    private String accountName;

    /**
     * 账户图标（Iconify 图标名，如 ep:wallet）
     */
    private String accountIcon;

    /**
     * 金额（账户原币金额）
     */
    @ExcelColumn(name = "金额")
    private BigDecimal amount;

    /**
     * 币种
     */
    @ExcelColumn(name = "币种")
    private String currencyCode;

    /**
     * 被转入账户金额币种
     */
    private String toCurrencyCode;

    /**
     * 汇率转换后的金额
     */
    @ExcelColumn(name = "折算金额")
    private BigDecimal convertedAmount;

    /**
     * 账本本位币折算金额
     */
    @ExcelColumn(name = "账本本位币金额")
    private BigDecimal bookConvertedAmount;

    /**
     * 交易对象
     */
    private Long payeeId;

    /**
     * 交易对象
     */
    @ExcelColumn(name = "交易对象")
    private String payeeName;

    /**
     * 交易对象图标（Iconify 图标名，如 ep:shop）
     */
    private String payeeIcon;

    /**
     * 流水类型
     * com.fortuneboot.common.enums.fortune.BillTypeEnum
     */
    private Integer billType;

    /**
     * 转账到的账户
     */
    private Long toAccountId;

    /**
     * 转账到的账户
     */
    private String toAccountName;

    /**
     * 转入账户图标（Iconify 图标名，如 ep:wallet）
     */
    private String toAccountIcon;

    /**
     * 是否确认
     */
    private Boolean confirm;

    /**
     * 是否统计
     */
    private Boolean include;

    /**
     * 单据组件
     */
    private String orderComponent;

    /**
     * 单据账本版本
     */
    private Integer orderLedgerVersion;

    /**
     * 是否作废
     */
    private Boolean recycleBin;

    /**
     * 备注
     */
    private String remark;

    /**
     * 分类
     */
    private List<BillCategoryAmountVo> categoryAmountPair;

    /**
     * 标签
     */
    private List<FortuneTagEntity> tagList;

    /**
     * 成员
     */
    private List<FortuneMemberEntity> memberList;

    /**
     * 是否存在附件
     * 分页接口派生字段，默认 false；由服务批量判定填充，避免N+1
     */
    private Boolean hasFile = false;

    /**
     * 附加费用（手续费/优惠）
     */
    private List<FortuneBillExtraEntity> extras;

}
