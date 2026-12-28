package com.fortuneboot.domain.command.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class FortuneDepositExtraCommand {

    @NotNull(message = "账本ID不能为空")
    @Positive
    private Long bookId;

    @NotNull(message = "存单ID不能为空")
    @Positive
    private Long depositId;

    @NotNull(message = "额外利息金额不能为空")
    private BigDecimal amount;

    @NotNull(message = "到账时间不能为空")
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime receivedDate;

    @NotNull(message = "入账账户不能为空")
    @Positive
    private Long accountId;

    @Size(max = 200, message = "备注长度不能超过200个字符")
    private String remark;

    @JsonIgnore
    private List<MultipartFile> fileList;
}
