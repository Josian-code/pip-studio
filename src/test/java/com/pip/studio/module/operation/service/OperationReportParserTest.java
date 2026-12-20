package com.pip.studio.module.operation.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.operation.model.dto.AnalyticsWriteDTO.Checked;
import com.pip.studio.module.operation.model.dto.AnalyticsWriteDTO.Previous;
import com.pip.studio.module.operation.model.form.AnalyticsForm.Entry;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OperationReportParserTest {
    private final OperationReportParser parser = new OperationReportParser();
    private final LocalDate day = LocalDate.of(2025, 5, 6);

    private OperationReportParser.Table csv(String value) {
        return parser.parse(new MockMultipartFile("file", "报表.csv", "text/csv", value.getBytes(StandardCharsets.UTF_8)));
    }

    private Entry parse(String text) {
        var table = csv(text);
        return OperationEntryService.normalize(table.entry(table.rows().getFirst(), 1L, 2L, 1, day));
    }

    @Test
    void acceptsExactStudioIdsWithoutLettingTitlesOrLinksDefineTheRecord() {
        String header = "本站发布编号,平台作品ID,统计日,累计次数,点赞,作品主题\n";
        var table = csv(header + "9007199254740993,,2025-05-06,0,13,园艺");
        var entry = table.entry(table.rows().getFirst(), 1L, 2L, 1, day);
        assertEquals(9007199254740993L, entry.publishAttemptId());
        assertEquals(0L, entry.views());
        assertEquals("园艺", entry.category());
        for (var id : List.of("1.23E+17", "-4", "9.0", "9223372036854775808")) {
            var invalid = csv(header + id + ",,2025-05-06,0,13,园艺");
            assertThrows(BusinessException.class, () -> invalid.entry(invalid.rows().getFirst(), 1L, 2L, 1, day));
        }
        assertThrows(BusinessException.class, () -> csv("标题,原文链接,点赞\n甲,https://example.org/post,3"));
    }

    @Test
    void categoriesAreOptionalAndDoNotDependOnTheViewMetric() {
        String csv = "标题,作品ID,公开日,播放量,作品形式,作品主题\n旅行,01,2025-05-01,10,";
        var item = parse(csv + "音频, 城市声音 ");
        assertEquals("audio", item.contentType());
        assertEquals("城市声音", item.category());
        assertNull(parse(csv + ",").contentType());
        assertThrows(BusinessException.class, () -> parse(csv + "未知形式,旅行"));
        assertThrows(BusinessException.class, () -> parse(csv + "视频," + "长".repeat(41)));
    }

    @Test
    void rejectsTruncatedCountsFromManualRequestsAndAcceptsCachedIntegers() throws Exception {
        var json = new ObjectMapper();
        assertThrows(MismatchedInputException.class, () -> json.readValue("{\"likes\":4.75}", Entry.class));
        assertThrows(MismatchedInputException.class, () -> json.readValue("{\"followers\":-0.3}", Entry.class));
        assertEquals(0L, json.readValue("{\"views\":0}", Entry.class).views());
        assertEquals(500L, json.readValue("{\"favorites\":\"500\"}", Entry.class).favorites());
    }

    @Test
    void understandsQuotedTitlesAndSourceUnitsWithoutTurningMissingIntoZero() {
        String text = "\uFEFF笔记标题,笔记ID,发布时间,观看次数,点赞数,收藏,曝光量\r\n"
                + "\"照片, 日记\",00000001234567890123,2025/5/1 13:30,\"2,123\",0,—,8999\r\n";
        var record = parse(text);
        assertEquals("00000001234567890123", record.externalId());
        assertEquals("照片, 日记", record.title());
        assertEquals("watch", record.viewKind());
        assertEquals(day, record.observedOn());
        assertEquals(2123L, record.views());
        assertEquals(0L, record.likes());
        assertNull(record.favorites());
        assertEquals("曝光量", csv(text).ignored().getFirst());
        assertEquals(2, csv(text).rows().getFirst().number());
    }

    @Test
    void rejectsAmbiguousCountsUnknownDatesAndLossyIds() {
        var header = "标题,视频ID,公开日,播放量,统计日\n";
        for (String line : new String[]{"作品,1.234E+18,2024-1-1,0,2024-1-2", "作品,x,2024-2-30,2,2024-3-1",
                "作品,x,2024-1-2,0,2024-1-1", "作品,x,2024-1-2,-2,2024-1-3", "作品,x,2024-1-2,2.2,2024-1-3",
                "作品,x,2024-1-2,0,", "作品,x,2024-1-2,1234567890123,2024-1-4"}) {
            assertThrows(BusinessException.class, () -> parse(header + line), line);
        }
        assertThrows(BusinessException.class, () -> csv("标题,作品ID,阅读量,观看量\n文章,3,1,2"));
        assertThrows(BusinessException.class, () -> csv("粉丝总数\n" + "3\n".repeat(1001)));
        assertThrows(BusinessException.class, () -> parse("标题,原文链接,公开日,阅读量\n测试,javascript:void(0),2025-1-1,3"));
    }

    @Test
    void allowsAccountOnlyAndPreservesExplicitZeroOnRevision() {
        var fans = parse("粉丝总数,统计日\n0,2024-10-2");
        assertNull(fans.title());
        assertEquals(0L, fans.followers());
        var partial = parse("标题,平台作品ID,公开日,口径,点赞\n题目,id,2025-05-01,阅读,0");
        var merged = OperationEntryService.mergeMissing(partial, new Previous(7L, day, "原文", 12L, 7L, 8L, null, null, null, "image", "旅行"));
        assertEquals("image", merged.contentType());
        assertEquals("旅行", merged.category());
        assertEquals(12L, merged.views());
        assertEquals(0L, merged.likes());
        assertEquals(8L, merged.comments());
        assertNull(merged.favorites());
    }

    @Test
    void rejectsConflictingRowsAndAllowsNewObservationOfSameArticle() {
        var seen = new OperationReportService.Seen();
        String header = "标题,文章ID,公开日,阅读量,统计日\n";
        var first = checked(parse(header + "文章,xy,2025-5-1,10,2025-05-02"));
        assertFalse(seen.duplicate(first));
        assertTrue(seen.duplicate(first));
        assertFalse(seen.duplicate(checked(parse(header + "改名,xy,2025-5-1,20,2025-05-03"))));
        assertThrows(BusinessException.class, () -> seen.duplicate(checked(parse(header + "文章,xy,2025-5-1,12,2025-05-02"))));
    }

    private Checked checked(Entry entry) {
        return new Checked(entry, null, null, null, null, true, false);
    }

    @Test
    void parsesExcelDatesAndRefusesFormulaOrRoundedIdentifiers() throws Exception {
        try (var book = new XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
            var sheet = book.createSheet();
            var header = sheet.createRow(0);
            var columns = new String[]{"视频标题","视频ID","发布日期","播放次数"};
            for (int i = 0; i < columns.length; i++) header.createCell(i).setCellValue(columns[i]);
            var style = book.createCellStyle();
            style.setDataFormat(book.createDataFormat().getFormat("yyyy-mm-dd"));
            for (int i = 1; i <= 3; i++) {
                var row = sheet.createRow(i);
                row.createCell(0).setCellValue("教程");
                row.createCell(1).setCellValue("00123456789012345678");
                row.createCell(2).setCellValue(day);
                row.getCell(2).setCellStyle(style);
                row.createCell(3).setCellValue(123);
            }
            sheet.getRow(2).getCell(1).setCellValue(1e18);
            sheet.getRow(3).getCell(3).setCellFormula("1+2");
            book.write(out);
            var table = parser.parse(new MockMultipartFile("file", "测试.xlsx", null, out.toByteArray()));
            var row = table.entry(table.rows().getFirst(), 1L, 2L, 1, day);
            assertEquals(day, row.publishedOn());
            assertEquals("play", row.viewKind());
            assertEquals("00123456789012345678", row.externalId());
            assertEquals(123L, row.views());
            assertThrows(BusinessException.class, () -> table.entry(table.rows().get(1), 1L, 2L, 1, day));
            assertThrows(BusinessException.class, () -> table.entry(table.rows().get(2), 1L, 2L, 1, day));
        }
    }
}
