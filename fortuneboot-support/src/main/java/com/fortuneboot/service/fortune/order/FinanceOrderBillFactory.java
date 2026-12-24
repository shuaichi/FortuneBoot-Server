package com.fortuneboot.service.fortune.order;

import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.enums.fortune.FinanceOrderLedgerVersionEnum;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderEntryCommand;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 单据流水实体工厂。
 * <p>用显式字段映射替代反射复制，统一ADD/MODIFY的状态初始化，避免隐式字段漂移。
 *
 * @author work.chi.zhang@gmail.com
 * @date 2026/10/9
 */
@Component
public class FinanceOrderBillFactory {

    /**
     * 【工程约束 / 防误报】使用可选字段注入保持无参默认构造签名，兼容既有单元测试 new FinanceOrderBillFactory()。
     */
    @Autowired(required = false)
    private FortuneBootConfig fortuneBootConfig;

    /**
     * 构建新增流水；主键留空由数据库生成，默认当前账本版本且有效。
     * <p>M0-S4：当调用方未传 tradeTime 时（幂等哈希已在 FinanceOrderRequestService 中基于原始空值计算完毕），
     * 在此处入库实体构建阶段按服务端标准时区补齐秒级当前时间，并同步回填已哈希后的内部 entryCommand 保证台账试算与落盘时间完全一致。
     */
    public FortuneBillEntity buildAddBill(FinanceOrderEntryCommand command) {
        FortuneBillEntity bill = new FortuneBillEntity();
        applyEditableFields(bill, command);
        if (bill.getTradeTime() == null) {
            LocalDateTime defaultTime = resolveCurrentServerSecond();
            bill.setTradeTime(defaultTime);
            command.setTradeTime(defaultTime);
        }
        bill.setBookId(command.getBookId());
        bill.setBillType(command.getBillType());
        bill.setOrderId(command.getOrderId());
        bill.setOrderComponent(command.getOrderComponent());
        bill.setOrderLedgerVersion(FinanceOrderLedgerVersionEnum.CURRENT.getValue());
        bill.setDeleted(false);
        bill.setRecycleBin(false);
        return bill;
    }

    /**
     * 复制流水全部实体字段，包括主键与审计字段，用于状态动作和修改前快照。
     */
    public FortuneBillEntity copyBill(FortuneBillEntity source) {
        FortuneBillEntity target = new FortuneBillEntity();
        target.setBillId(source.getBillId());
        target.setBookId(source.getBookId());
        target.setTitle(source.getTitle());
        target.setTradeTime(source.getTradeTime());
        target.setAccountId(source.getAccountId());
        target.setAmount(source.getAmount());
        target.setConvertedAmount(source.getConvertedAmount());
        target.setBookConvertedAmount(source.getBookConvertedAmount());
        target.setPayeeId(source.getPayeeId());
        target.setBillType(source.getBillType());
        target.setToAccountId(source.getToAccountId());
        target.setConfirm(source.getConfirm());
        target.setInclude(source.getInclude());
        target.setOrderId(source.getOrderId());
        target.setOrderComponent(source.getOrderComponent());
        target.setOrderLedgerVersion(source.getOrderLedgerVersion());
        target.setRemark(source.getRemark());
        target.setRecycleBin(source.getRecycleBin());
        target.setCreatorId(source.getCreatorId());
        target.setCreateTime(source.getCreateTime());
        target.setUpdaterId(source.getUpdaterId());
        target.setUpdateTime(source.getUpdateTime());
        target.setDeleted(source.getDeleted());
        return target;
    }

    /**
     * 修改流水可编辑字段；账本版本、组件、类型和归属不允许变化。
     * <p>M0-S4：编辑未传 tradeTime 时 100% 保留数据库原流水的历史 tradeTime，严禁覆写为 null 或当前时间。
     */
    public void applyModify(FortuneBillEntity bill, FinanceOrderEntryCommand command) {
        LocalDateTime originalTradeTime = bill.getTradeTime();
        applyEditableFields(bill, command);
        if (command.getTradeTime() == null) {
            bill.setTradeTime(originalTradeTime);
        }
    }

    private void applyEditableFields(FortuneBillEntity bill, FinanceOrderEntryCommand command) {
        bill.setTitle(command.getTitle());
        bill.setTradeTime(command.getTradeTime());
        bill.setAccountId(command.getAccountId());
        bill.setAmount(command.getAmount());
        bill.setConvertedAmount(command.getConvertedAmount());
        bill.setBookConvertedAmount(command.getConvertedAmount());
        bill.setPayeeId(command.getPayeeId());
        bill.setConfirm(command.getConfirm());
        bill.setInclude(command.getInclude());
        bill.setRemark(command.getRemark());
        bill.setToAccountId(null);
    }

    private LocalDateTime resolveCurrentServerSecond() {
        String zone = fortuneBootConfig != null
                ? fortuneBootConfig.resolveEffectiveTimezone()
                : FortuneBootConfig.DEFAULT_SERVER_TIMEZONE;
        return LocalDateTime.now(ZoneId.of(zone)).withNano(0);
    }
}
