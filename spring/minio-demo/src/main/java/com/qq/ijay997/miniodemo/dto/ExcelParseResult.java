package com.qq.ijay997.miniodemo.dto;

import lombok.Data;

import java.util.List;

/**
 * Excel 解析结果。
 */
@Data
public class ExcelParseResult {

    /** 解析到的总行数（含表头） */
    private long totalRows;

    /** 前 100 行样例（每行是一个单元格值列表） */
    private List<List<String>> sample;

    /** 解析耗时（毫秒） */
    private long elapsedMs;
}
