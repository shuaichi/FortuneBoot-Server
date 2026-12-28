package com.fortuneboot.common.constant;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 存单领域常量定义（PRD v2.1）。
 *
 * @author fortuneboot
 */
public final class DepositConstants {

    private DepositConstants() {
    }

    /** 提前支取默认活期年利率（百分数 0.35%）。 */
    public static final BigDecimal DEFAULT_DEMAND_RATE = new BigDecimal("0.35");

    /** 金额保留小数位。 */
    public static final int AMOUNT_SCALE = 2;

    /** 利率保留小数位（支持 4 位有效小数，如 1.7525%）。 */
    public static final int RATE_SCALE = 4;

    /** 金额舍入模式。 */
    public static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

    /** 默认利息收入分类名称。 */
    public static final String INTEREST_CATEGORY_NAME = "理财收益";

    /** 按 (groupId, currencyCode) 自动托管的固定存款总账账户命名模板。 */
    public static final String MANAGED_GL_ACCOUNT_NAME_TEMPLATE = "固定存款（%s）";

    /** 默认存单名前缀：存单-{startDate}。 */
    public static final String DEFAULT_DEPOSIT_NAME_PREFIX = "存单-";

    public static final int DEPOSIT_NAME_MAX_LENGTH = 50;
    public static final int REMARK_MAX_LENGTH = 200;

    public static final BigDecimal PERCENT_BASE = new BigDecimal("100");
    public static final BigDecimal MAX_ANNUAL_RATE = new BigDecimal("100");

    public static final int MIN_TERM_MONTHS = 1;
    public static final int MAX_TERM_MONTHS = 600;
    public static final int MIN_PAY_DAY = 1;
    public static final int MAX_PAY_DAY = 31;

    /** 确认到账开放窗口：付息日前 7 天起允许确认。 */
    public static final int CONFIRM_WINDOW_DAYS = 7;

    // ---------------------------- 7 类派生流水标准标题模板（PRD §2.1.2） ----------------------------
    public static final String BILL_TITLE_PRINCIPAL_TRANSFER_IN = "存单存入-%s";
    public static final String BILL_TITLE_PRINCIPAL_INIT = "存量存单初始化-%s";
    public static final String BILL_TITLE_INTEREST_PERIODIC = "存单利息-%s-第%d期";
    public static final String BILL_TITLE_PRINCIPAL_MATURITY = "存单到期还本-%s";
    public static final String BILL_TITLE_INTEREST_EXTRA = "存单额外利息-%s";
    public static final String BILL_TITLE_PRINCIPAL_EARLY_WITHDRAW = "存单提前支取本金-%s";
    public static final String BILL_TITLE_INTEREST_EARLY_POSITIVE = "存单提前支取利息-%s";
    public static final String BILL_TITLE_INTEREST_EARLY_RECOVER = "存单收益冲回-%s";

    // ---------------------------- 多币种提醒文案模板 ----------------------------
    public static final String REMINDER_INTEREST_TEXT = "%s 本期利息 %s %s 已到付息日，请确认入账";
    public static final String REMINDER_MATURITY_TEXT = "%s 今日到期，本金 %s %s + 末期利息 %s 可确认回卡或一键续存";
    public static final String REMINDER_ONE_TIME_TEXT = "%s 今日到期，本金 %s %s + 全期利息 %s 可确认回卡或一键续存";

    public static final String REMINDER_INTEREST_EARLY_TEXT =
            "%s 本期利息 %s %s 距付息日还有 %d 天，若银行已提前派息可立即确认";
    public static final String REMINDER_MATURITY_EARLY_TEXT =
            "%s 距到期还有 %d 天（本金 %s %s + 末期利息 %s），若已到账可提前确认";
    public static final String REMINDER_ONE_TIME_EARLY_TEXT =
            "%s 距到期还有 %d 天（本金 %s %s + 全期利息 %s），若已到账可提前确认";

    public static final String EXPORT_FILE_NAME = "存单列表";
}
