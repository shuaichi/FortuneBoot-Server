package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.query.fortune.deposit.FortuneDepositQuery;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositDetailVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositExportVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositMachineExportVo;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T-09 双轨导出集成测试。
 */
public class FortuneDepositExportTest extends DepositIntegrationTestBase {

    @Autowired FortuneDepositService service;

    private void createXue() {
        FortuneDepositAddCommand cmd = new FortuneDepositAddCommand();
        cmd.setBookId(901L); cmd.setDepositName("薛的6月期9%存单"); cmd.setBankAccountId(1001L);
        cmd.setPrincipal(new BigDecimal("170000")); cmd.setAnnualRate(new BigDecimal("9.00"));
        cmd.setStartDate(LocalDate.of(2026, 12, 7)); cmd.setTermMonths(6);
        cmd.setInterestType(DepositInterestTypeEnum.PERIODIC.getValue());
        cmd.setPayFrequency(DepositPayFrequencyEnum.MONTHLY.getValue()); cmd.setPayDay(10);
        cmd.setRequestId(UUID.randomUUID().toString());
        service.add(cmd);
    }

    private List<FortuneDepositDetailVo> details() {
        FortuneDepositQuery q = new FortuneDepositQuery();
        q.setBookId(901L); q.setPageNum(1); q.setPageSize(100);
        return service.listForExport(q);
    }

    @Test
    @DisplayName("人读导出：12列中文表头，字段口径正确")
    void humanExport() {
        createXue();
        List<FortuneDepositExportVo> rows = service.toHumanExport(details());
        assertThat(rows).hasSize(1);
        FortuneDepositExportVo vo = rows.get(0);
        assertThat(vo.getDepositName()).isEqualTo("薛的6月期9%存单");
        assertThat(vo.getPrincipal()).isEqualByComparingTo("170000");
        assertThat(vo.getInterestTypeDesc()).isEqualTo("按期付息");
        assertThat(vo.getStatusDesc()).isEqualTo("存续中");
        // 反射确认 12 个字段都有 @ExcelColumn
        long columns = java.util.Arrays.stream(FortuneDepositExportVo.class.getDeclaredFields())
                .filter(f -> f.isAnnotationPresent(com.fortuneboot.common.annotation.ExcelColumn.class)).count();
        assertThat(columns).isEqualTo(12);
    }

    @Test
    @DisplayName("机读导出：枚举原值+名、日期ISO、金额两位小数字符串")
    void machineExport() {
        createXue();
        List<FortuneDepositMachineExportVo> rows = service.toMachineExport(details());
        assertThat(rows).hasSize(1);
        FortuneDepositMachineExportVo vo = rows.get(0);
        assertThat(vo.getStatus()).isEqualTo(1);
        assertThat(vo.getStatusName()).isEqualTo("存续中");
        assertThat(vo.getInterestType()).isEqualTo(2);
        assertThat(vo.getInterestTypeName()).isEqualTo("按期付息");
        assertThat(vo.getPrincipal()).isEqualTo("170000.00");
        assertThat(vo.getTotalInterest()).isEqualTo("7629.04");
        assertThat(vo.getStartDate()).isEqualTo("2026-12-07");
        assertThat(vo.getInstallments()).hasSize(6);
        // JSON 可序列化且字段稳定
        String json = JacksonUtil.to(rows);
        assertThat(json).contains("\"statusName\":\"存续中\"").contains("\"principal\":\"170000.00\"");
    }
}
