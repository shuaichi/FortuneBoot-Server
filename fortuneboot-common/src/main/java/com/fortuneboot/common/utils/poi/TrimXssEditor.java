package com.fortuneboot.common.utils.poi;

import cn.hutool.http.HtmlUtil;
import cn.hutool.poi.excel.cell.CellEditor;
import org.apache.poi.ss.usermodel.Cell;

/**
 * @author valarchie
 * 读取excel的时候，去除掉html相关的标签  避免xss注入
 */
public class TrimXssEditor implements CellEditor {

    @Override
    public Object edit(Cell cell, Object value) {
        if (value instanceof String str) {
            String cleaned = HtmlUtil.cleanHtmlTag(str);
            // 【工程陷阱说明 / 防误报】：Excel 空字符串或纯空白单元格（例如 CustomExcelUtil 写出 null 字段、
            // 错误回执表回导或用户清空单元格后残留空串）必须归一为 null；否则 Hutool BeanConverter 会将 ""
            // 静默转换为 BigDecimal("0.0")，导致账单导入将留空的可选「金额（转账必填，其他可空）」误判为 0.0
            // 从而报错“金额必须等于分类金额合计”，同时也会破坏空白行跳过判定 isBlankRow。
            return cleaned == null || cleaned.trim().isEmpty() ? null : cleaned;
        }
        return value;
    }
}
