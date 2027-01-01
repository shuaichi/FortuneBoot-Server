package com.fortuneboot.domain.vo.fortune.bill;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.ObjectUtil;
import com.fortuneboot.common.annotation.ExcelColumn;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.domain.bo.fortune.FortuneBillBo;
import com.fortuneboot.domain.vo.fortune.FortuneMemberVo;
import com.fortuneboot.domain.vo.fortune.FortuneTagVo;
import lombok.Data;
import org.apache.commons.collections4.CollectionUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * @Author work.chi.zhang@gmail.com
 * @Date 2025/1/12 23:01
 **/
@Data
public class FortuneBillVo {

    public FortuneBillVo(FortuneBillBo bo) {
        if (ObjectUtil.isNotEmpty(bo)) {
            BeanUtil.copyProperties(bo, this);
        }
        if (CollectionUtils.isNotEmpty(bo.getTagList())) {
            List<FortuneTagVo> tags = bo.getTagList().stream().map(FortuneTagVo::new).toList();
            this.setTagList(tags);
        }
        if (org.apache.commons.collections4.CollectionUtils.isNotEmpty(bo.getMemberList())) {
            List<FortuneMemberVo> members = bo.getMemberList().stream().map(FortuneMemberVo::new).toList();
            this.setMemberList(members);
        }
        if (CollectionUtils.isNotEmpty(bo.getExtras())) {
            List<FortuneBillExtraVo> extraVos = bo.getExtras().stream().map(FortuneBillExtraVo::new).toList();
            this.setExtras(extraVos);
        }
        this.setHasFile(bo.getHasFile());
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

    private BigDecimal amount;

    @ExcelColumn(name = "币种")
    private String currencyCode;

    private String toCurrencyCode;

    @ExcelColumn(name = "金额")
    private BigDecimal convertedAmount;

    private BigDecimal bookConvertedAmount;

    private Long payeeId;

    @ExcelColumn(name = "交易对象")
    private String payeeName;

    private String payeeIcon;

    /**
     * @see BillTypeEnum
     */
    private Integer billType;

    private Long toAccountId;

    private String toAccountName;

    private String toAccountIcon;

    private Boolean confirm;

    private Boolean include;

    private String remark;

    private List<BillCategoryAmountVo> categoryAmountPair;

    private List<FortuneTagVo> tagList;

    private List<FortuneMemberVo> memberList;

    private Boolean hasFile = false;

    private List<FortuneBillExtraVo> extras;
}
