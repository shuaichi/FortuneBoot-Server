package com.fortuneboot.common.constant;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 存单域常量：计息口径、金额精度、流水标题模板、提醒文案模板。
 * <p>
 *  discipline：凡出现 2 次以上的字面量一律进此类或枚举，业务代码禁止裸写。
 *
 * @author fortuneboot
 */
public final class DepositConstants {

    private DepositConstants() {
    }

    /** 计息年基天数。 */
    public static final int DAYS_PER_YEAR = 365;

    /** 提前支取默认活期年利率（百分数）。 */
    public static final BigDecimal DEFAULT_DEMAND_RATE = new BigDecimal("0.35");

    /** 金额保留小数位。 */
    public static final int AMOUNT_SCALE = 2;

    /** 利率保留小数位。 */
    public static final int RATE_SCALE = 4;

    /** 金额舍入模式。 */
    public static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

    /** 利息收入分类名。 */
    public static final String INTEREST_CATEGORY_NAME = "理财收益";

    /** 默认存单名前缀，默认名为 前缀 + 起存日。 */
    public static final String DEFAULT_DEPOSIT_NAME_PREFIX = "存单-";

    /** 存单名称最大长度。 */
    public static final int DEPOSIT_NAME_MAX_LENGTH = 50;

    /** 备注最大长度。 */
    public static final int REMARK_MAX_LENGTH = 200;

    /** 百分比基数：年利率以百分数存储，计息时需除以该基数。 */
    public static final BigDecimal PERCENT_BASE = new BigDecimal("100");

    /** 年利率上限（百分数）。 */
    public static final BigDecimal MAX_ANNUAL_RATE = new BigDecimal("100");

    /** 期限最小月数。 */
    public static final int MIN_TERM_MONTHS = 1;

    /** 期限最大月数。 */
    public static final int MAX_TERM_MONTHS = 360;

    /** 付息日最小值。 */
    public static final int MIN_PAY_DAY = 1;

    /** 付息日最大值。 */
    public static final int MAX_PAY_DAY = 31;

    // ---------------------------- 派生流水标题模板 ----------------------------
    public static final String BILL_TITLE_PREFIX = "存单";
    public static final String BILL_TITLE_CREATE = "存单建单-%s";
    public static final String BILL_TITLE_INTEREST = "存单利息-%s-第%d期";
    public static final String BILL_TITLE_MATURITY = "存单到期-%s";
    public static final String BILL_TITLE_EXTRA = "存单额外利息-%s";
    public static final String BILL_TITLE_EARLY_WITHDRAW = "存单提前支取-%s";
    public static final String BILL_TITLE_REVERSE = "存单收益冲回-%s";

    /** 标题前缀（本金类流水识别用，去掉模板的 %s 后段）。 */
    public static final String BILL_TITLE_CREATE_PREFIX = "存单建单-";
    public static final String BILL_TITLE_EARLY_WITHDRAW_PREFIX = "存单提前支取-";
    public static final String BILL_TITLE_REVERSE_PREFIX = "存单收益冲回-";

    // ---------------------------- 提醒文案模板 ----------------------------
    // 注意：%s 是存单名（可能自带"存单"二字），模板里不能再写"存单"避免重复。
    public static final String REMINDER_INTEREST_TEXT = "%s本期利息 %s 元到了，点一下确认";
    public static final String REMINDER_MATURITY_TEXT = "%s今天到期，本金 %s + 末期利息 %s 该回卡了";
    public static final String REMINDER_ONE_TIME_TEXT = "%s今天到期，本金 %s + 利息 %s 该回卡了";

    // 提前到账文案（earlyDays>0）：距付息日还有 N 天
    public static final String REMINDER_INTEREST_EARLY_TEXT =
            "%s本期利息 %s 元已提前到账（距付息日还有 %d 天），点一下确认";
    public static final String REMINDER_MATURITY_EARLY_TEXT =
            "%s即将到期（还有 %d 天），本金 %s + 末期利息 %s 该回卡了，已到账可先确认";
    public static final String REMINDER_ONE_TIME_EARLY_TEXT =
            "%s即将到期（还有 %d 天），本金 %s + 利息 %s 该回卡了，已到账可先确认";

    /** 确认到账开放窗口：付息日前 N 天起可确认（含带本金的末期/到期一次）。 */
    public static final int CONFIRM_WINDOW_DAYS = 7;

    /** 默认导出文件名（不含扩展名）。 */
    public static final String EXPORT_FILE_NAME = "存单列表";
}
