package com.fortuneboot.domain.vo.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FortuneDepositExtraVo {
    private Long extraId;
    private Long depositId;
    private BigDecimal amount;
    private Long billId;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime receivedDate;
    private Long accountId;
    private String accountName;
    private String remark;
    private List<String> fileNames;
}
