package com.qq.ijay997.miniodemo.controller;

import com.qq.ijay997.miniodemo.dto.ExcelParseResult;
import com.qq.ijay997.miniodemo.dto.Result;
import com.qq.ijay997.miniodemo.service.ExcelParseService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Excel 解析接口：接收 .xlsx 文件并流式解析。
 */
@RestController
@RequestMapping("/api/excel")
@RequiredArgsConstructor
public class ExcelParseController {

    private final ExcelParseService excelParseService;

    /**
     * 上传并流式解析 Excel，返回总行数与样例。
     *
     * @param file 上传的 .xlsx 文件
     */
    @PostMapping("/parse")
    public Result<ExcelParseResult> parse(@RequestParam("file") MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            return Result.error(4001, "文件不能为空");
        }
        return Result.ok(excelParseService.parse(file.getInputStream()));
    }
}
