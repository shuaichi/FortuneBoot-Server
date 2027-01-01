package com.fortuneboot.service.fortune.idempotency;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fortuneboot.common.constant.Constants;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillExtraAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillRefundCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.service.fortune.FortuneFileService;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.StreamWriteFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * M0-S7 普通流水与关联退款双部复合规范化 SHA-256 幂等摘要器。
 */
@Component
public class FortuneBillRequestHasher {

    public static final String ACTION_ADD = "ADD";
    public static final String ACTION_MODIFY = "MODIFY";
    public static final String ACTION_REFUND = "REFUND";

    private static final DateTimeFormatter DATE_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final ObjectMapper CANONICAL_MAPPER = JsonMapper.builder()
            .changeDefaultPropertyInclusion(incl -> incl
                    .withValueInclusion(JsonInclude.Include.ALWAYS)
                    .withContentInclusion(JsonInclude.Include.ALWAYS))
            .configure(SerializationFeature.INDENT_OUTPUT, false)
            .enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN)
            .build();

    public String hashAdd(FortuneBillAddCommand command) {
        return computeTwoPartSha256(ACTION_ADD, null, command);
    }

    public String hashModify(FortuneBillModifyCommand command) {
        Long billId = command != null ? command.getBillId() : null;
        return computeTwoPartSha256(ACTION_MODIFY, billId, command);
    }

    public String hashRefund(FortuneBillRefundCommand command) {
        Map<String, Object> data = new TreeMap<>();
        data.put("accountId", command != null ? command.getAccountId() : null);
        data.put("actionType", ACTION_REFUND);
        data.put("amount", command != null ? normalizeDecimal(command.getAmount()) : null);
        data.put("bookId", command != null ? command.getBookId() : null);
        data.put("categoryId", command != null ? command.getCategoryId() : null);
        data.put("confirm", command == null || command.getConfirm() == null ? Boolean.TRUE : command.getConfirm());
        data.put("convertedAmount", command != null ? normalizeDecimal(command.getConvertedAmount()) : null);
        data.put("include", command == null || command.getInclude() == null ? Boolean.TRUE : command.getInclude());
        data.put("payeeId", command != null ? command.getPayeeId() : null);
        data.put("refundOfBillId", command != null ? command.getRefundOfBillId() : null);
        data.put("remark", command != null && command.getRemark() != null ? command.getRemark() : "");
        data.put("tagIds", normalizeSortedIdSet(command != null ? command.getTagIds() : null));
        data.put("title", command != null ? command.getTitle() : null);
        data.put("tradeTime", command != null && command.getTradeTime() != null
                ? DATE_TIME_FORMATTER.format(command.getTradeTime())
                : null);

        Map<String, Object> envelope = new TreeMap<>();
        envelope.put("data", data);
        envelope.put("files", List.of());
        byte[] canonicalJsonBytes = CANONICAL_MAPPER.writeValueAsString(envelope).getBytes(StandardCharsets.UTF_8);
        return sha256Hex(canonicalJsonBytes);
    }

    private String computeTwoPartSha256(String actionType, Long billId, FortuneBillAddCommand command) {
        Map<String, Object> envelope = new TreeMap<>();
        envelope.put("data", buildCanonicalDataPart(actionType, billId, command));
        envelope.put("files", buildCanonicalFilesPart(command != null ? command.getFileList() : null));
        byte[] canonicalJsonBytes = CANONICAL_MAPPER.writeValueAsString(envelope).getBytes(StandardCharsets.UTF_8);
        return sha256Hex(canonicalJsonBytes);
    }

    private Map<String, Object> buildCanonicalDataPart(String actionType, Long billId, FortuneBillAddCommand cmd) {
        Map<String, Object> data = new TreeMap<>();
        data.put("accountId", cmd != null ? cmd.getAccountId() : null);
        data.put("actionType", actionType);
        data.put("amount", cmd != null ? normalizeDecimal(cmd.getAmount()) : null);
        data.put("billId", billId);
        data.put("billType", cmd != null ? cmd.getBillType() : null);
        data.put("bookId", cmd != null ? cmd.getBookId() : null);
        data.put("categoryAmountPair", normalizeCategories(cmd != null ? cmd.getCategoryAmountPair() : null));
        data.put("confirm", cmd != null && cmd.getConfirm() != null ? cmd.getConfirm() : Boolean.FALSE);
        data.put("extras", normalizeExtras(cmd != null ? cmd.getExtras() : null));
        data.put("goodsKeeperId", cmd != null ? cmd.getGoodsKeeperId() : null);
        data.put("include", cmd != null && cmd.getInclude() != null ? cmd.getInclude() : Boolean.TRUE);
        data.put("memberIdList", normalizeSortedIdSet(cmd != null ? cmd.getMemberIdList() : null));
        data.put("payeeId", cmd != null ? cmd.getPayeeId() : null);
        data.put("remark", cmd != null && cmd.getRemark() != null ? cmd.getRemark() : "");
        data.put("tagIdList", normalizeSortedIdSet(cmd != null ? cmd.getTagIdList() : null));
        data.put("title", cmd != null ? cmd.getTitle() : null);
        data.put("toAccountId", cmd != null ? cmd.getToAccountId() : null);
        data.put("tradeTime", cmd != null && cmd.getTradeTime() != null
                ? DATE_TIME_FORMATTER.format(cmd.getTradeTime())
                : null);
        return data;
    }

    private List<Map<String, Object>> normalizeCategories(List<CategoryAmountDTO> rawCategories) {
        if (rawCategories == null || rawCategories.isEmpty()) {
            return List.of();
        }
        List<Map<String, Object>> result = new ArrayList<>(rawCategories.size());
        for (CategoryAmountDTO item : rawCategories) {
            if (item == null) {
                continue;
            }
            Map<String, Object> entry = new TreeMap<>();
            entry.put("amount", normalizeDecimal(item.getAmount()));
            entry.put("categoryId", item.getCategoryId());
            result.add(entry);
        }
        return result;
    }

    private List<Long> normalizeSortedIdSet(List<Long> rawIds) {
        if (rawIds == null || rawIds.isEmpty()) {
            return List.of();
        }
        return rawIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
    }

    private List<Map<String, Object>> normalizeExtras(List<FortuneBillExtraAddCommand> rawExtras) {
        if (rawExtras == null || rawExtras.isEmpty()) {
            return List.of();
        }
        List<Map<String, Object>> result = new ArrayList<>(rawExtras.size());
        for (FortuneBillExtraAddCommand extra : rawExtras) {
            if (extra == null) {
                continue;
            }
            Map<String, Object> entry = new TreeMap<>();
            entry.put("accountSide", extra.getAccountSide());
            entry.put("amount", normalizeDecimal(extra.getAmount()));
            entry.put("categoryId", extra.getCategoryId());
            entry.put("extraType", extra.getExtraType());
            entry.put("remark", extra.getRemark() != null ? extra.getRemark() : "");
            result.add(entry);
        }
        return result;
    }

    private List<Map<String, Object>> buildCanonicalFilesPart(List<MultipartFile> rawFiles) {
        if (rawFiles == null || rawFiles.isEmpty()) {
            return List.of();
        }
        List<MultipartFile> nonNullFiles = rawFiles.stream()
                .filter(Objects::nonNull)
                .toList();
        if (nonNullFiles.isEmpty()) {
            return List.of();
        }
        if (nonNullFiles.size() > FortuneFileService.MAX_FILES_PER_OWNER) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                    "单个账单或归物最多允许上传 " + FortuneFileService.MAX_FILES_PER_OWNER + " 个附件");
        }
        long declaredBatchBytes = 0L;
        for (MultipartFile file : nonNullFiles) {
            declaredBatchBytes += Math.max(file.getSize(), 0L);
            if (declaredBatchBytes > FortuneFileService.MAX_BATCH_TOTAL_BYTES) {
                throw new ApiException(ErrorCode.Business.UPLOAD_FILE_SIZE_EXCEED_MAX_SIZE,
                        FortuneFileService.MAX_BATCH_TOTAL_BYTES / Constants.MB);
            }
        }

        List<Map<String, Object>> filesPart = new ArrayList<>(nonNullFiles.size());
        for (int i = 0; i < nonNullFiles.size(); i++) {
            MultipartFile file = nonNullFiles.get(i);
            byte[] bytes;
            try {
                byte[] rawBytes = file.getBytes();
                bytes = rawBytes != null ? rawBytes : new byte[0];
            } catch (IOException ex) {
                throw new ApiException(ex, ErrorCode.Business.UPLOAD_FILE_FAILED, ex.getMessage());
            }
            Map<String, Object> fileEntry = new TreeMap<>();
            fileEntry.put("index", i);
            fileEntry.put("originalFilename", file.getOriginalFilename() != null ? file.getOriginalFilename() : "");
            fileEntry.put("sha256", sha256Hex(bytes));
            fileEntry.put("size", (long) bytes.length);
            filesPart.add(fileEntry);
        }
        return filesPart;
    }

    private static String normalizeDecimal(BigDecimal value) {
        if (value == null) {
            return null;
        }
        if (value.compareTo(BigDecimal.ZERO) == 0) {
            return "0";
        }
        return value.stripTrailingZeros().toPlainString();
    }

    private static String sha256Hex(byte[] input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 MessageDigest unavailable", e);
        }
    }
}
