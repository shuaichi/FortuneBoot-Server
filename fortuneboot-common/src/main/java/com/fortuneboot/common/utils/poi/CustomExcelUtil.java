package com.fortuneboot.common.utils.poi;

import cn.hutool.poi.excel.ExcelReader;
import cn.hutool.poi.excel.ExcelUtil;
import cn.hutool.poi.excel.ExcelWriter;
import com.fortuneboot.common.annotation.ExcelColumn;
import com.fortuneboot.common.annotation.ExcelSheet;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.exception.error.ErrorCode.Internal;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 自定义Excel 导入导出工具
 *
 * @author valarchie
 */
@Slf4j
public class CustomExcelUtil {

    private static final int DEFAULT_MAX_IMPORT_ROWS = 10000;

    static {
        ZipSecureFile.setMinInflateRatio(0.02d);
        ZipSecureFile.setMaxEntrySize(16 * 1024 * 1024L);
    }

    private CustomExcelUtil() {
    }

    public static <T> void writeToResponse(List<T> list, Class<T> clazz, HttpServletResponse response) {
        try {
            writeToOutputStream(list, clazz, response.getOutputStream());
        } catch (IOException e) {
            throw new ApiException(e, Internal.EXCEL_PROCESS_ERROR, e.getMessage());
        }
    }

    public static <T> List<T> readFromRequest(Class<T> clazz, MultipartFile file) {
        try {
            return readFromInputStream(clazz, file.getInputStream(), DEFAULT_MAX_IMPORT_ROWS);
        } catch (IOException e) {
            // 注意如果是捕获到的错误 一定要放进ApiException当中
            throw new ApiException(e, Internal.EXCEL_PROCESS_ERROR, e.getMessage());
        }
    }

    public static <T> List<T> readFromRequest(Class<T> clazz, MultipartFile file, int maxRows) {
        List<T> sources;
        try {
            sources = readFromInputStream(clazz, file.getInputStream(), maxRows);
        } catch (IOException e) {
            throw new ApiException(e, Internal.EXCEL_PROCESS_ERROR, e.getMessage());
        }
        if (CollectionUtils.isEmpty(sources)) {
            throw new ApiException(ErrorCode.Business.UPLOAD_IMPORT_EXCEL_FAILED, "导入文件没有有效账单数据");
        }
        return sources;
    }

    public static <T> void writeToOutputStream(List<T> list, Class<T> clazz, OutputStream outputStream) {
        // 通过工具类创建writer，使用 try-with-resources 避免工作簿内存泄漏
        try (ExcelWriter writer = ExcelUtil.getWriter(true)) {
            ExcelSheet sheetAnno = clazz.getAnnotation(ExcelSheet.class);

            if (sheetAnno != null) {
                // 默认的sheetName是 sheet1
                writer.renameSheet(sheetAnno.name());
            }

            Field[] fields = clazz.getDeclaredFields();
            List<Field> aliasedFields = new ArrayList<>();

            //自定义标题别名
            for (Field field : fields) {
                ExcelColumn annotation = field.getAnnotation(ExcelColumn.class);
                if (annotation != null) {
                    writer.addHeaderAlias(field.getName(), annotation.name());
                    field.setAccessible(true);
                    aliasedFields.add(field);
                }
            }

            // 默认的，未添加alias的属性也会写出，如果想只写出加了别名的字段，可以调用此方法排除之
            writer.setOnlyAlias(true);

            // 对字符串单元格进行公式注入防护（不修改调用方原始对象）
            List<Map<String, Object>> sanitizedRows = new ArrayList<>();
            if (list != null) {
                for (T item : list) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (Field field : aliasedFields) {
                        Object value;
                        try {
                            value = field.get(item);
                        } catch (IllegalAccessException e) {
                            throw new ApiException(e, Internal.EXCEL_PROCESS_ERROR, e.getMessage());
                        }
                        if (value instanceof String str) {
                            value = sanitizeFormulaCell(str);
                        }
                        row.put(field.getName(), value);
                    }
                    sanitizedRows.add(row);
                }
            }

            writer.write(sanitizedRows, true);
            writer.flush(outputStream, true);
        }
    }

    public static String sanitizeFormulaCell(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        char first = value.charAt(0);
        if (first == '=' || first == '+' || first == '@' || first == '\t' || first == '\r' || first == '\n') {
            return "'" + value;
        }
        if (first == '-' && !value.matches("^-\\d+(\\.\\d+)?$")) {
            return "'" + value;
        }
        String stripped = stripLeadingFormulaIgnorable(value);
        if (!stripped.isEmpty()) {
            char strippedFirst = stripped.charAt(0);
            if (strippedFirst == '=' || strippedFirst == '+' || strippedFirst == '@') {
                return "'" + value;
            }
            if (strippedFirst == '-' && !stripped.matches("^-\\d+(\\.\\d+)?$")) {
                return "'" + value;
            }
        }
        return value;
    }

    public static String stripLeadingFormulaIgnorable(String text) {
        int len = text.length();
        int idx = 0;
        while (idx < len) {
            char ch = text.charAt(idx);
            if (Character.isWhitespace(ch) || Character.isISOControl(ch)
                    || ch == '\u00A0' || ch == '\u200B' || ch == '\u200C'
                    || ch == '\u200D' || ch == '\uFEFF') {
                idx++;
            } else {
                break;
            }
        }
        return idx == 0 ? text : text.substring(idx);
    }

    public static <T> List<T> readFromInputStream(Class<T> clazz, InputStream inputStream) {
        return readFromInputStream(clazz, inputStream, DEFAULT_MAX_IMPORT_ROWS);
    }

    public static <T> List<T> readFromInputStream(Class<T> clazz, InputStream inputStream, int maxRows) {
        try (ExcelReader reader = ExcelUtil.getReader(inputStream)) {
            if (maxRows > 0 && reader.getRowCount() - 1 > maxRows) {
                throw new ApiException(Internal.EXCEL_PROCESS_ERROR, "导入数据不能超过" + maxRows + "行");
            }
            // 去除掉excel中的html标签语言  避免xss攻击
            reader.setCellEditor(new TrimXssEditor());

            Field[] fields = clazz.getDeclaredFields();

            //自定义标题别名
            for (Field field : fields) {
                ExcelColumn annotation = field.getAnnotation(ExcelColumn.class);
                if (annotation != null) {
                    reader.addHeaderAlias(annotation.name(), field.getName());
                    String simpleHeaderName = annotation.name().replaceFirst("[（(].*$", "");
                    reader.addHeaderAlias(simpleHeaderName, field.getName());
                    String legacyHeaderName = annotation.name().replace("/true/false/1/0", "");
                    reader.addHeaderAlias(legacyHeaderName, field.getName());
                    String legacyExtraHeaderName = legacyHeaderName.replace("；非转账分类必填", "");
                    reader.addHeaderAlias(legacyExtraHeaderName, field.getName());
                }
            }

            return reader.read(0, 1, clazz);
        }
    }



}
