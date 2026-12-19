package com.fortuneboot.domain.command.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 额外利息入参。
 *
 * @author fortuneboot
 */
@Data
public class FortuneDepositExtraCommand {
    @NotNull @Positive
    private Long bookId;
    @NotNull @Positive
    private Long depositId;
    @NotNull
    @DecimalMin(value = "0.01", message = "金额必须大于0")
    private BigDecimal amount;
    /** 到账时间，精确到秒；为空取服务器当前时间到秒。 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime receivedDate;
    /** 到账账户，默认存单绑定的银行卡。 */
    private Long accountId;
    @Size(max = 200)
    private String remark;
    /** 附件（multipart），随派生收入流水落 fortune_file。 */
    private List<MultipartFile> fileList;
}
