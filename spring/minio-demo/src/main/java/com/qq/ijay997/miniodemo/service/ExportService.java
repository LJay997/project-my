package com.qq.ijay997.miniodemo.service;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 大数据量 Excel 导出服务：基于 SXSSF 流式写入，仅保留窗口行在内存，其余刷盘到临时文件，
 * 避免大结果集导致 OOM。
 */
@Slf4j
@Service
public class ExportService {

    private static final String[] COLUMNS = {"ID", "姓名", "邮箱", "手机号", "城市", "创建时间", "金额", "状态"};
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * 导出 rows 行测试数据到指定输出流。
     *
     * @param rows 数据行数（不含表头）
     */
    public void export(long rows, OutputStream out) throws IOException {
        long start = System.currentTimeMillis();
        // 窗口 100 行：内存中最多保留约 100 行，其余写临时文件
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(100)) {
            workbook.setCompressTempFiles(true);
            Sheet sheet = workbook.createSheet("测试数据");

            writeHeader(sheet.createRow(0));
            for (int r = 1; r <= rows; r++) {
                writeRow(sheet.createRow(r), r);
            }
            workbook.write(out);
        } finally {
            // try-with-resources 关闭时已 dispose，此处兜底防止临时文件残留
        }
        long cost = System.currentTimeMillis() - start;
        log.info("导出完成，行数={}, 耗时={}ms", rows, cost);
    }

    /**
     * 非窗口（非流式）导出：使用 XSSFWorkbook 全量在内存构建，用于与 SXSSF 做内存对比。
     * 内存占用随行数线性增长，大数据量容易 OOM，仅作演示。
     */
    public void exportNonWindow(long rows, OutputStream out) throws IOException {
        long start = System.currentTimeMillis();
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("测试数据");
            writeHeader(sheet.createRow(0));
            for (int r = 1; r <= rows; r++) {
                writeRow(sheet.createRow(r), r);
            }
            workbook.write(out);
        }
        long cost = System.currentTimeMillis() - start;
        log.info("非窗口导出完成，行数={}, 耗时={}ms", rows, cost);
    }

    private void writeHeader(Row row) {
        for (int i = 0; i < COLUMNS.length; i++) {
            row.createCell(i).setCellValue(COLUMNS[i]);
        }
    }

    private void writeRow(Row row, int index) {
        Cell c0 = row.createCell(0);
        c0.setCellValue(index);

        row.createCell(1).setCellValue("用户" + index);
        row.createCell(2).setCellValue("user" + index + "@example.com");
        row.createCell(3).setCellValue("138" + String.format("%08d", index));
        row.createCell(4).setCellValue("城市" + (index % 100));
        row.createCell(5).setCellValue(LocalDateTime.now().format(TIME_FORMAT));
        row.createCell(6).setCellValue(index * 1.5);
        row.createCell(7).setCellValue(index % 2 == 0 ? "正常" : "禁用");
    }
}
