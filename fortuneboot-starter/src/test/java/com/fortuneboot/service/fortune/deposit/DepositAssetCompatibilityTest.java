package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositDetailVo;
import com.fortuneboot.domain.vo.fortune.include.AccountTypeAssetsVo;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.service.fortune.FortuneAccountService;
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

/** T-09 资产口径兼容：固定存款进总资产/资产页类型分布。 */
public class DepositAssetCompatibilityTest extends DepositIntegrationTestBase {

    @Autowired FortuneDepositService depositService;
    @Autowired FortuneAccountService accountService;

    @Test
    @DisplayName("getAssetsByAccountType 含固定存款栏=170000；总资产=Σinclude账户余额")
    void fixedDepositInAssets() {
        FortuneDepositAddCommand cmd = new FortuneDepositAddCommand();
        cmd.setBookId(901L); cmd.setDepositName("薛的6月期9%存单"); cmd.setBankAccountId(1001L);
        cmd.setPrincipal(new BigDecimal("170000")); cmd.setAnnualRate(new BigDecimal("9.00"));
        cmd.setStartDate(LocalDate.of(2026, 12, 7)); cmd.setTermMonths(6);
        cmd.setInterestType(DepositInterestTypeEnum.PERIODIC.getValue());
        cmd.setPayFrequency(DepositPayFrequencyEnum.MONTHLY.getValue()); cmd.setPayDay(10);
        cmd.setRequestId(UUID.randomUUID().toString());
        FortuneDepositDetailVo vo = depositService.add(cmd);

        List<AccountTypeAssetsVo> byType = accountService.getAssetsByAccountType(900L);
        AccountTypeAssetsVo fixed = byType.stream().filter(v -> v.getAccountTypeName().equals("固定存款")).findFirst().orElse(null);
        assertThat(fixed).isNotNull();
        assertThat(fixed.getAssets()).isEqualByComparingTo("170000");

        BigDecimal sumInclude = jdbc.queryForObject(
                "select coalesce(sum(balance),0) from fortune_account where include=1 and deleted=0", BigDecimal.class);
        assertThat(sumInclude).isEqualByComparingTo("250000.00"); // 卡A30000 + 卡B50000 + 存单170000
    }
}
