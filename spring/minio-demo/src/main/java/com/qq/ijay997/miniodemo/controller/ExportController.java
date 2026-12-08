package com.qq.ijay997.miniodemo.controller;

import com.qq.ijay997.miniodemo.service.ExportService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Excel 导出接口。
 */
@RestController
@RequestMapping("/api/export")
@RequiredArgsConstructor
public class ExportController {

    private static final String EXCEL_CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final ExportService exportService;

    /**
     * 导出测试数据 Excel，支持浏览器直接下载。
     *
     * @param rows 导出数据行数（默认 10 万）
     */
    @GetMapping("/excel")
    public void exportExcel(@RequestParam(defaultValue = "100000") long rows,
                            HttpServletResponse response) throws IOException {
        String filename = "export_" + rows + ".xlsx";
        response.setContentType(EXCEL_CONTENT_TYPE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        // RFC 5987：filename* 支持中文等非 ASCII 字符
        String encoded = URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20");
        response.setHeader("Content-Disposition", "attachment; filename=\"" + filename + "\"; filename*=UTF-8''" + encoded);

        exportService.export(rows, response.getOutputStream());
    }

    /**
     * 非窗口（非流式）导出：全量在内存构建，用于与 SXSSF 流式导出做内存对比。
     *
     * @param rows 导出数据行数（默认 1 万，避免大数据量直接 OOM）
     */
    @GetMapping("/excel-xssf")
    public void exportExcelXssf(@RequestParam(defaultValue = "10000") long rows,
                                HttpServletResponse response) throws IOException {
        String filename = "export_xssf_" + rows + ".xlsx";
        response.setContentType(EXCEL_CONTENT_TYPE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String encoded = URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20");
        response.setHeader("Content-Disposition", "attachment; filename=\"" + filename + "\"; filename*=UTF-8''" + encoded);

        exportService.exportNonWindow(rows, response.getOutputStream());
    }
}
