package com.pip.studio.module.operation.service;

import cn.hutool.core.text.csv.CsvReadConfig;
import cn.hutool.core.text.csv.CsvUtil;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.operation.model.form.AnalyticsForm.Entry;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.ZipInputStream;

import static com.pip.studio.module.operation.service.OperationEntryService.invalid;

/** 只解析用户选定账号的累计日表。文件仅在本次请求中读取，预览后只缓存有效业务字段。 */
@Component
public class OperationReportParser {
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final int MAX_INFLATED_BYTES = 12 * 1024 * 1024;
    private static final int MAX_ROWS = 1000;
    private static final int MAX_COLUMNS = 64;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu-M-d")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final Pattern INTEGER = Pattern.compile("(?:[0-9]{1,12}|[0-9]{1,3}(?:,[0-9]{3}){1,3})");
    private static final Map<String, String> FIELDS = Map.ofEntries(
            Map.entry("统计日", "date"), Map.entry("统计日期", "date"), Map.entry("截至日期", "date"),
            Map.entry("数据日期", "date"), Map.entry("日期", "date"), Map.entry("observedon", "date"),
            Map.entry("本站发布编号", "attempt"), Map.entry("publishattemptid", "attempt"),
            Map.entry("发布日", "published"), Map.entry("公开日", "published"), Map.entry("发布日期", "published"), Map.entry("发布时间", "published"),
            Map.entry("发文时间", "published"), Map.entry("发表时间", "published"), Map.entry("publishedon", "published"),
            Map.entry("作品形式", "type"), Map.entry("内容形式", "type"), Map.entry("contenttype", "type"),
            Map.entry("作品分类", "category"), Map.entry("作品主题", "category"), Map.entry("category", "category"),
            Map.entry("标题", "title"), Map.entry("图文标题", "title"), Map.entry("笔记标题", "title"),
            Map.entry("视频标题", "title"), Map.entry("作品标题", "title"), Map.entry("title", "title"),
            Map.entry("平台作品id", "id"), Map.entry("作品id", "id"), Map.entry("文章id", "id"),
            Map.entry("笔记id", "id"), Map.entry("视频id", "id"), Map.entry("externalid", "id"),
            Map.entry("链接", "url"), Map.entry("笔记链接", "url"), Map.entry("原文链接", "url"),
            Map.entry("作品链接", "url"), Map.entry("文章链接", "url"), Map.entry("originalurl", "url"),
            Map.entry("口径", "kind"), Map.entry("数据口径", "kind"), Map.entry("viewkind", "kind"),
            Map.entry("阅读量", "read"), Map.entry("阅读次数", "read"), Map.entry("图文阅读次数", "read"),
            Map.entry("观看量", "watch"), Map.entry("观看次数", "watch"), Map.entry("播放量", "play"),
            Map.entry("播放次数", "play"), Map.entry("次数", "views"), Map.entry("views", "views"),
            Map.entry("点赞数", "likes"), Map.entry("点赞量", "likes"), Map.entry("点赞", "likes"),
            Map.entry("赞", "likes"), Map.entry("likes", "likes"), Map.entry("评论数", "comments"),
            Map.entry("评论量", "comments"), Map.entry("评论", "comments"), Map.entry("comments", "comments"),
            Map.entry("分享数", "shares"), Map.entry("分享次数", "shares"), Map.entry("分享", "shares"),
            Map.entry("转发量", "shares"), Map.entry("shares", "shares"), Map.entry("收藏数", "favorites"),
            Map.entry("收藏量", "favorites"), Map.entry("收藏", "favorites"), Map.entry("favorites", "favorites"),
            Map.entry("粉丝总数", "fans"), Map.entry("粉丝数", "fans"), Map.entry("followers", "fans"));
    private static final Map<String, String> KINDS = Map.of("阅读", "read", "观看", "watch", "播放", "play",
            "read", "read", "watch", "watch", "play", "play");

    record Raw(int number, List<String> cells, String error) {}
    record Table(List<Raw> rows, List<String> ignored, Map<String, Integer> columns, String kind, int width) {
        String get(Raw row, String name) {
            Integer index = columns.get(name);
            if (index == null || index >= row.cells().size()) return null;
            String value = row.cells().get(index).strip();
            return value.isEmpty() || "-".equals(value) || "—".equals(value) ? null : value;
        }

        Entry entry(Raw row, Long workspaceId, Long accountId, int identityVersion, LocalDate fallback) {
            if (row.error() != null) throw invalid(row.error());
            if (row.cells().size() > width && row.cells().subList(width, row.cells().size()).stream()
                    .anyMatch(s -> !s.isBlank())) throw invalid("列数多于表头，请检查逗号和引号");
            String rawKind = get(row, "kind");
            String unit = rawKind == null ? kind : KINDS.get(rawKind);
            if (rawKind != null && (unit == null || kind != null && !unit.equals(kind))) {
                throw invalid("口径应为阅读、观看或播放，并与次数列一致");
            }
            String type = switch (get(row, "type")) {
                case null -> null;
                case "图文", "文章", "article" -> "article";
                case "图片", "图集", "image" -> "image";
                case "视频", "video" -> "video";
                case "音频", "audio" -> "audio";
                case "未分类", "unknown" -> "unknown";
                default -> throw invalid("作品形式请填图文、图片、视频、音频或未分类");
            };
            String id = get(row, "id");
            if (id != null && id.matches("(?i)[0-9.]+e[+-]?[0-9]+")) throw invalid("作品 ID 请用文本保存，避免科学计数丢失精度");
            String attempt = get(row, "attempt");
            if (attempt != null && (!attempt.matches("[1-9][0-9]{0,18}") ||
                    attempt.length() == 19 && attempt.compareTo(Long.toString(Long.MAX_VALUE)) > 0)) {
                throw invalid("本站发布编号须为正整数，请按文本保存");
            }
            return new Entry(workspaceId, accountId, identityVersion, columns.containsKey("date")
                    ? date(get(row, "date"), "统计日") : fallback, date(get(row, "published"), "公开日"),
                    get(row, "title"), id, get(row, "url"), unit, number(get(row, "views"), "次数"),
                    number(get(row, "likes"), "点赞"), number(get(row, "comments"), "评论"),
                    number(get(row, "shares"), "分享"), number(get(row, "favorites"), "收藏"),
                    number(get(row, "fans"), "粉丝数"), null, null, null, type, get(row, "category"),
                    attempt == null ? null : Long.valueOf(attempt));
        }
    }

    Table parse(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() > MAX_BYTES) throw invalid("请选择不超过 2 MB 的 CSV 或 XLSX 文件");
        String name = String.valueOf(file.getOriginalFilename()).toLowerCase(Locale.ROOT);
        var rows = new ArrayList<Raw>();
        try {
            byte[] bytes = file.getBytes();
            if (name.endsWith(".csv")) csv(bytes, rows);
            else if (name.endsWith(".xlsx")) excel(bytes, rows);
            else throw invalid("仅支持 UTF-8 CSV 和 XLSX 文件");
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw invalid("报表无法读取，请检查文件是否损坏、加密，或将 CSV 另存为 UTF-8");
        }
        if (rows.size() < 2) throw invalid("报表需要表头和至少一行数据");
        var header = rows.removeFirst();
        if (header.error() != null) throw invalid(header.error());
        var ignored = new ArrayList<String>();
        var columns = new HashMap<String, Integer>();
        String kind = null;
        for (int i = 0; i < header.cells().size(); i++) {
            String original = header.cells().get(i).strip();
            String key = original.toLowerCase(Locale.ROOT).replace(" ", "").replaceFirst("^累计", "");
            String field = FIELDS.get(key);
            if (field == null) {
                if (!original.isBlank()) ignored.add(original.substring(0, Math.min(80, original.length())));
                continue;
            }
            if (KINDS.containsKey(field)) {
                kind = field;
                field = "views";
            }
            if (columns.put(field, i) != null) throw invalid("报表有重复的指标列，请只保留一种阅读、观看或播放口径和一份累计值");
        }
        if (!columns.containsKey("fans") && !columns.containsKey("attempt") && !columns.containsKey("id")) {
            throw invalid("请填写本站发布编号或可核实的消息 ID，也可单独登记粉丝总数");
        }
        return new Table(rows, ignored, columns, kind, header.cells().size());
    }

    private static void csv(byte[] bytes, List<Raw> rows) throws IOException {
        String input = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        if (input.startsWith("\uFEFF")) input = input.substring(1);
        var config = CsvReadConfig.defaultConfig().setSkipEmptyRows(true);
        config.setCommentCharacter(null);
        CsvUtil.getReader(config).read(new StringReader(input), row ->
                add(rows, new Raw(Math.toIntExact(row.getOriginalLineNumber() + 1), List.copyOf(row.getRawList()), null)));
    }

    private static void excel(byte[] bytes, List<Raw> rows) throws IOException {
        // 先检查整个工作簿的展开体积，包含隐藏工作表和共享字符串。
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            int total = 0, entries = 0;
            byte[] buffer = new byte[8192];
            while (zip.getNextEntry() != null) {
                if (++entries > 256) throw invalid("工作簿文件过多，请仅导出需要的数据表");
                int n;
                while ((n = zip.read(buffer)) > 0) {
                    total += n;
                    if (total > MAX_INFLATED_BYTES) throw invalid("工作簿展开后过大，请缩小范围后重试");
                }
            }
        }
        try (var book = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            if (book.getNumberOfSheets() != 1 || book.isSheetHidden(0) || book.isSheetVeryHidden(0)) {
                throw invalid("请将要导入的工作表单独保存为一个可见的 XLSX 工作表");
            }
            for (var row : book.getSheetAt(0)) {
                if (row.getLastCellNum() > MAX_COLUMNS) throw invalid("报表最多支持 64 列");
                var cells = new ArrayList<String>();
                String error = null;
                for (int i = 0; i < row.getLastCellNum(); i++) {
                    try {
                        cells.add(cell(row.getCell(i)));
                    } catch (BusinessException e) {
                        error = e.getMessage();
                        cells.add("");
                    }
                }
                add(rows, new Raw(row.getRowNum() + 1, cells, error));
            }
        }
    }

    private static String cell(Cell cell) {
        if (cell == null) return "";
        return switch (cell.getCellType()) {
            case BLANK -> "";
            case STRING -> cell.getStringCellValue();
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) yield cell.getLocalDateTimeCellValue().toLocalDate().toString();
                double number = cell.getNumericCellValue();
                if (Math.abs(number) >= 1e15) throw invalid("长数字请用文本格式保存，防止作品 ID 丢失精度");
                yield BigDecimal.valueOf(number).stripTrailingZeros().toPlainString();
            }
            default -> throw invalid("请将公式或错误单元格替换为实际文本和数值");
        };
    }

    private static void add(List<Raw> rows, Raw row) {
        if (row.cells().size() > MAX_COLUMNS) throw invalid("报表最多支持 64 列");
        if (row.error() == null && row.cells().stream().allMatch(String::isBlank)) return;
        if (rows.size() > MAX_ROWS) throw invalid("单次最多导入 1,000 行，请拆分报表");
        rows.add(row);
    }

    private static LocalDate date(String value, String label) {
        if (value == null) return null;
        try {
            return LocalDate.parse(value.replace('/', '-').replaceFirst("[ T]\\d{1,2}:\\d{2}(:\\d{2})?$", ""), DATE);
        } catch (DateTimeParseException e) {
            throw invalid(label + "无效，请使用年-月-日");
        }
    }

    private static Long number(String value, String label) {
        if (value == null) return null;
        if (!INTEGER.matcher(value).matches()) throw invalid(label + "须为不超过 12 位的非负整数");
        return Long.parseLong(value.replace(",", ""));
    }
}
