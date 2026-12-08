package com.qq.ijay997.miniodemo.service;

import com.qq.ijay997.miniodemo.dto.ExcelParseResult;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.xssf.eventusermodel.ReadOnlySharedStringsTable;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.springframework.stereotype.Service;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.parsers.SAXParserFactory;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Excel 流式解析服务（只支持 .xlsx）。
 * 采用 POI SAX 事件模型逐行读取，避免整表载入内存，适配大文件。
 */
@Slf4j
@Service
public class ExcelParseService {

    /** 样例最多保留的行数 */
    private static final int SAMPLE_LIMIT = 100;

    /**
     * 流式解析 Excel 首张工作表。
     *
     * @param in xlsx 文件输入流
     */
    public ExcelParseResult parse(InputStream in) throws Exception {
        long start = System.currentTimeMillis();

        // 生产环境大文件建议先落临时文件再 OPCPackage.open(File)，以获得随机访问能力；
        // Demo 直接以流打开，足够演示流式读取。
        try (OPCPackage pkg = OPCPackage.open(in)) {
            XSSFReader reader = new XSSFReader(pkg);
            ReadOnlySharedStringsTable sst = new ReadOnlySharedStringsTable(pkg);

            XMLReader xmlReader = SAXParserFactory.newInstance().newSAXParser().getXMLReader();
            SheetHandler handler = new SheetHandler(sst);
            xmlReader.setContentHandler(handler);

            try (InputStream sheet = reader.getSheetsData().next()) {
                xmlReader.parse(new InputSource(sheet));
            }

            ExcelParseResult result = new ExcelParseResult();
            result.setTotalRows(handler.totalRows);
            result.setSample(handler.sample);
            result.setElapsedMs(System.currentTimeMillis() - start);
            log.info("解析完成，总行数={}, 耗时={}ms", handler.totalRows, result.getElapsedMs());
            return result;
        }
    }

    /**
     * SAX 行解析器：逐行回调，统计总行数并保留前 N 行样例，不缓存全量数据。
     */
    private static class SheetHandler extends DefaultHandler {

        private final ReadOnlySharedStringsTable sst;
        private long totalRows = 0;
        private final List<List<String>> sample = new ArrayList<>();

        private List<String> currentRow;
        private String cellType;
        private StringBuilder value;
        private boolean inValue;
        private boolean inInlineStr;

        SheetHandler(ReadOnlySharedStringsTable sst) {
            this.sst = sst;
        }

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attrs) {
            if ("row".equals(localName) || "row".equals(qName)) {
                currentRow = new ArrayList<>();
            } else if ("c".equals(localName) || "c".equals(qName)) {
                cellType = attrs.getValue("t");
                value = null;
                inInlineStr = false;
            } else if ("v".equals(localName) || "v".equals(qName)) {
                inValue = true;
                value = new StringBuilder();
            } else if (("t".equals(localName) || "t".equals(qName)) && "inlineStr".equals(cellType)) {
                inInlineStr = true;
                value = new StringBuilder();
            }
        }

        @Override
        public void characters(char[] ch, int start, int length) {
            if (value != null && (inValue || inInlineStr)) {
                value.append(ch, start, length);
            }
        }

        @Override
        public void endElement(String uri, String localName, String qName) {
            if ("v".equals(localName) || "v".equals(qName)) {
                inValue = false;
                String v = value == null ? "" : value.toString().trim();
                if ("s".equals(cellType)) {
                    try {
                        v = sst.getItemAt(Integer.parseInt(v)).getString();
                    } catch (Exception e) {
                        // 索引异常时保留原值
                    }
                }
                currentRow.add(v);
            } else if ("t".equals(localName) || "t".equals(qName)) {
                if (inInlineStr) {
                    inInlineStr = false;
                    currentRow.add(value == null ? "" : value.toString().trim());
                }
            } else if ("row".equals(localName) || "row".equals(qName)) {
                if (currentRow != null && !currentRow.isEmpty()) {
                    totalRows++;
                    if (sample.size() < SAMPLE_LIMIT) {
                        sample.add(currentRow);
                    }
                    if (totalRows % 10000 == 0) {
                        log.info("已解析 {} 行", totalRows);
                    }
                }
                currentRow = null;
            }
        }
    }
}
