package com.fortuneboot.common.enums.fortune;

import com.fortuneboot.common.enums.BasicEnum;
import lombok.Getter;

import java.util.Arrays;
import java.util.Objects;

/**
 * 存单派生流水角色枚举（PRD §2.1.2 显式持久化于 fortune_bill.deposit_bill_role）。
 * <p>
 * 驱动账单编辑/删除权限矩阵（替代脆弱的标题前缀匹配）：
 * - editableAmountAndMeta: 仅 INTEREST_PERIODIC 与 INTEREST_EXTRA 允许在账单页修改正数金额、分类、时间、备注与附件；
 * - deletableFromBillList: 仅 INTEREST_PERIODIC、PRINCIPAL_MATURITY（原子联删兄弟单并回退期次/存单状态）与 INTEREST_EXTRA 允许在账单页删除。
 */
@Getter
public enum DepositBillRoleEnum implements BasicEnum<String> {
    PRINCIPAL_TRANSFER_IN("PRINCIPAL_TRANSFER_IN", "存单新购划入本金", false, false),
    PRINCIPAL_INIT("PRINCIPAL_INIT", "存量存单初始化本金", false, false),
    INTEREST_PERIODIC("INTEREST_PERIODIC", "分期派息收入", true, true),
    PRINCIPAL_MATURITY("PRINCIPAL_MATURITY", "存单到期还本", false, true),
    INTEREST_EXTRA("INTEREST_EXTRA", "存单额外加息贴息", true, true),
    PRINCIPAL_EARLY_WITHDRAW("PRINCIPAL_EARLY_WITHDRAW", "提前支取退回本金", false, false),
    INTEREST_EARLY_SETTLE("INTEREST_EARLY_SETTLE", "提前支取利息结算/冲回", false, false),
    ;

    private final String value;
    private final String description;
    private final boolean editableAmountAndMeta;
    private final boolean deletableFromBillList;

    DepositBillRoleEnum(String value, String description, boolean editableAmountAndMeta, boolean deletableFromBillList) {
        this.value = value;
        this.description = description;
        this.editableAmountAndMeta = editableAmountAndMeta;
        this.deletableFromBillList = deletableFromBillList;
    }

    public static DepositBillRoleEnum fromValueOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return Arrays.stream(values())
                .filter(e -> Objects.equals(e.value, value.trim()))
                .findFirst()
                .orElse(null);
    }
}
