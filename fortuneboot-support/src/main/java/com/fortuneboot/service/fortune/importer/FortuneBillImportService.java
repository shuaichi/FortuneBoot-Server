package com.fortuneboot.service.fortune.importer;

import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.utils.poi.CustomExcelUtil;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillImportExcelVo;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillImportResultVo;
import com.fortuneboot.factory.fortune.factory.FortuneBookFactory;
import com.fortuneboot.factory.fortune.model.FortuneBookModel;
import com.fortuneboot.telemetry.ServerEcosystemTelemetryCounters;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * @author zhangchi118
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FortuneBillImportService {

    private final FortuneBookFactory fortuneBookFactory;
    private final FortuneBillImportFileValidator fileValidator;
    private final FortuneBillImportContextLoader contextLoader;
    private final FortuneBillImportRowBuilder rowBuilder;
    private final FortuneBillImportPersistService persistService;
    private final FortuneBillImportExcelWriter excelWriter;

    @Autowired(required = false)
    private ServerEcosystemTelemetryCounters telemetryCounters;

    public FortuneBillImportResponse importByExcel(Long bookId, MultipartFile file) {
        fileValidator.validate(file);
        FortuneBookModel bookModel = fortuneBookFactory.loadById(bookId);
        bookModel.checkUsable();
        List<FortuneBillImportExcelVo> sources = CustomExcelUtil.readFromRequest(FortuneBillImportExcelVo.class, file, FortuneBillImportFileValidator.MAX_IMPORT_ROWS);
        FortuneBillImportContext context = contextLoader.load(bookModel);
        List<FortuneBillImportRow> rows = rowBuilder.buildRows(sources, context);
        List<FortuneBillImportRow> errorRows = rows.stream().filter(FortuneBillImportRow::hasError).toList();
        if (CollectionUtils.isNotEmpty(errorRows)) {
            log.info("[账单导入] 预校验未通过，生成错误回执文件, bookId={}, totalRows={}, errorRowCount={}",
                    bookId, rows.size(), errorRows.size());
            return new FortuneBillImportResponse(false, null, excelWriter.writeErrorFile(errorRows));
        }
        FortuneBillImportResultVo result;
        try {
            result = persistService.persistRows(rows, context);
        } catch (ApiException e) {
            List<FortuneBillImportRow> persistErrorRows = rows.stream().filter(FortuneBillImportRow::hasError).toList();
            if (CollectionUtils.isNotEmpty(persistErrorRows)) {
                log.info("[账单导入] 入库阶段发现业务冲突，生成错误回执文件, bookId={}, totalRows={}, errorRowCount={}",
                        bookId, rows.size(), persistErrorRows.size());
                return new FortuneBillImportResponse(false, null, excelWriter.writeErrorFile(persistErrorRows));
            }
            throw e;
        }
        result.setTotalCount(rows.size());
        result.setSuccessCount(rows.size());
        result.setFailCount(0);
        result.setMessage("导入成功，共导入" + rows.size() + "条账单");
        if (telemetryCounters != null) {
            telemetryCounters.recordBillImportSucceeded();
        }
        log.info("[账单导入] Excel 批量导入完成, bookId={}, importedCount={}", bookId, rows.size());
        return new FortuneBillImportResponse(true, result, null);
    }

    public byte[] template() {
        return excelWriter.writeTemplate();
    }
}
