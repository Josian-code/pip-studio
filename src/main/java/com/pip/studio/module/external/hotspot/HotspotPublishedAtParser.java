package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.util.JsonPayloads;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 热点渠道发布时间解析器，统一 JSON / HTML 公开渠道的时间格式归一规则。
 */
final class HotspotPublishedAtParser {

    /**
     * 中国时区，用于中文来源本地时间和相对时间解析。
     */
    private static final ZoneId CHINA_ZONE_ID = ZoneId.of("Asia/Shanghai");
    /**
     * 中文资讯页常见的相对分钟时间，例如“今天 05:57”“昨天 18:43”。
     */
    private static final Pattern CHINA_RELATIVE_MINUTE_PATTERN = Pattern.compile("^(今天|昨天|前天)\\s*(\\d{1,2}):(\\d{2})(?::\\d{2})?$");
    /**
     * 中文资讯页常见的相对时长时间，例如“刚刚”“5分钟前”“2小时前”。
     */
    private static final Pattern CHINA_RELATIVE_DURATION_PATTERN = Pattern.compile("^(刚刚|(?:(\\d+)\\s*(秒钟?|分钟|分|小时|时|天|日)前))$");
    /**
     * 英文资讯页常见的相对时长时间，例如“just now”“5 minutes ago”“2 hours ago”。
     */
    private static final Pattern ENGLISH_RELATIVE_DURATION_PATTERN = Pattern.compile("(?i)^(just now|(?:(\\d+)\\s*(seconds?|secs?|minutes?|mins?|hours?|hrs?|days?)\\s+ago))$");
    /**
     * 中文资讯页常见的无年份分钟时间，例如“07-01 18:43”“7月1日 18:43”。
     */
    private static final Pattern CHINA_MONTH_DAY_MINUTE_PATTERN = Pattern.compile("^(\\d{1,2})(?:[-月/])(\\d{1,2})(?:日)?\\s+(\\d{1,2}):(\\d{2})(?::\\d{2})?$");
    /**
     * 公开页面脚本里常见的引号包裹本地时间，例如 jsDateDiff('2026/7/1 19:22:34')。
     */
    private static final Pattern QUOTED_LOCAL_DATE_TIME_PATTERN = Pattern.compile("[\"'](\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}\\s+\\d{1,2}:\\d{2}(?::\\d{2})?)[\"']");
    /**
     * RSS / HTTP 常见时间格式。
     */
    private static final DateTimeFormatter RFC_1123 = DateTimeFormatter.RFC_1123_DATE_TIME;
    /**
     * 兼容一位小时和 Z/+0800 偏移格式。
     */
    private static final DateTimeFormatter LOOSE_RFC_1123_OFFSET = new DateTimeFormatterBuilder()
            .parseCaseInsensitive()
            .appendPattern("EEE, d MMM yyyy H:mm:ss XX")
            .toFormatter(Locale.ENGLISH);
    /**
     * 兼容 EDT/EST/PDT/PST 这类英文时区缩写。
     */
    private static final DateTimeFormatter LOOSE_RFC_1123_ZONE_TEXT = new DateTimeFormatterBuilder()
            .parseCaseInsensitive()
            .appendPattern("EEE, d MMM yyyy H:mm:ss z")
            .toFormatter(Locale.ENGLISH);
    /**
     * 中文财经快讯常见的北京时间本地时间格式。
     */
    private static final DateTimeFormatter CHINA_LOCAL_DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /**
     * 中文资讯页常见的带短横分隔北京时间秒级格式。
     */
    private static final DateTimeFormatter CHINA_LOCAL_DATE_TIME_DASH = DateTimeFormatter.ofPattern("yyyy-MM-dd- HH:mm:ss");
    /**
     * 中文资讯页常见的北京时间分钟格式。
     */
    private static final DateTimeFormatter CHINA_LOCAL_MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    /**
     * 中文资讯页常见的点分隔北京时间分钟格式。
     */
    private static final DateTimeFormatter CHINA_LOCAL_MINUTE_DOT = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm");
    /**
     * 中文资讯页常见的中文年月日北京时间分钟格式。
     */
    private static final DateTimeFormatter CHINA_LOCAL_MINUTE_TEXT = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm");
    /**
     * 中文公开接口常见的不带时区 ISO 本地时间，按北京时间处理。
     */
    private static final DateTimeFormatter CHINA_LOCAL_ISO_DATE_TIME = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    /**
     * 中文来源常见的紧凑秒级北京时间格式，例如 20260701143000。
     */
    private static final DateTimeFormatter CHINA_COMPACT_DATE_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    /**
     * 中文来源常见的紧凑分钟北京时间格式，例如 202607011430。
     */
    private static final DateTimeFormatter CHINA_COMPACT_MINUTE = DateTimeFormatter.ofPattern("yyyyMMddHHmm");
    /**
     * 公开接口常见的紧凑日期格式，例如 20260701。
     */
    private static final DateTimeFormatter COMPACT_DATE = DateTimeFormatter.BASIC_ISO_DATE;
    /**
     * 中文来源常见的本地日期格式，例如 2026-6-24。
     */
    private static final DateTimeFormatter CHINA_LOCAL_DATE = DateTimeFormatter.ofPattern("yyyy-M-d");
    /**
     * 中文来源常见的斜杠分隔北京时间分钟格式。
     */
    private static final DateTimeFormatter CHINA_LOCAL_MINUTE_SLASH = DateTimeFormatter.ofPattern("yyyy/M/d H:mm");
    /**
     * 中文来源常见的斜杠分隔北京时间秒级格式。
     */
    private static final DateTimeFormatter CHINA_LOCAL_DATE_TIME_SLASH = DateTimeFormatter.ofPattern("yyyy/M/d H:mm:ss");

    private HotspotPublishedAtParser() {
    }

    /**
     * 解析发布时间并返回证据字段。相对时间必须基于本次抓取时间计算，不能使用不可回放的系统当前时间。
     *
     * @param value          渠道原始时间文本
     * @param sourceTimezone 渠道时区
     * @param fetchedAt      本次抓取时间，ISO 字符串
     * @return 发布时间证据
     */
    public static PublishedAtEvidence parsePublishedAtEvidence(String value, String sourceTimezone, String fetchedAt) {
        ZoneId zoneId = sourceZoneId(sourceTimezone);
        Instant observedInstant = observedInstant(fetchedAt, zoneId);
        String observedAt = DateTimeFormatter.ISO_INSTANT.format(observedInstant);
        String text = extractEmbeddedLocalDateTime(JsonPayloads.valueOrEmpty(value).strip());
        if (text.isBlank()) {
            return new PublishedAtEvidence("", "", "", "missing", 0D, observedAt);
        }
        PublishedAtEvidence relativeDuration = parseRelativeDurationEvidence(text, observedInstant, zoneId, observedAt);
        if (!relativeDuration.publishedAt().isBlank()) {
            return relativeDuration;
        }
        PublishedAtEvidence relativeMinute = parseRelativeMinuteEvidence(text, observedInstant, zoneId, observedAt);
        if (!relativeMinute.publishedAt().isBlank()) {
            return relativeMinute;
        }
        String parsed = parsePublishedAt(text);
        if (parsed.isBlank()) {
            return new PublishedAtEvidence("", text, "source_time", "unknown", 0D, observedAt);
        }
        String precision = absolutePrecision(text);
        return new PublishedAtEvidence(parsed, text, "source_time", precision, absoluteConfidence(text, precision), observedAt);
    }

    public static String parsePublishedAt(String value) {
        String text = extractEmbeddedLocalDateTime(JsonPayloads.valueOrEmpty(value).strip());
        if (text.isBlank()) {
            return "";
        }
        String englishRelativeDurationTime = parseEnglishRelativeDurationTime(text);
        if (!englishRelativeDurationTime.isBlank()) {
            return englishRelativeDurationTime;
        }
        String chinaRelativeDurationTime = parseChinaRelativeDurationTime(text);
        if (!chinaRelativeDurationTime.isBlank()) {
            return chinaRelativeDurationTime;
        }
        String chinaRelativeTime = parseChinaRelativeMinuteTime(text);
        if (!chinaRelativeTime.isBlank()) {
            return chinaRelativeTime;
        }
        String compactDateTime = parseCompactDateTime(text);
        if (!compactDateTime.isBlank()) {
            return compactDateTime;
        }
        if (text.matches("\\d{10,13}")) {
            try {
                long epoch = Long.parseLong(text);
                Instant instant = text.length() >= 13 ? Instant.ofEpochMilli(epoch) : Instant.ofEpochSecond(epoch);
                return DateTimeFormatter.ISO_INSTANT.format(instant);
            } catch (Exception ignored) {
            }
        }
        try {
            return OffsetDateTime.parse(text, RFC_1123).withOffsetSameInstant(ZoneOffset.UTC).format(DateTimeFormatter.ISO_INSTANT);
        } catch (Exception ignored) {
        }
        try {
            return OffsetDateTime.parse(text, LOOSE_RFC_1123_OFFSET).withOffsetSameInstant(ZoneOffset.UTC).format(DateTimeFormatter.ISO_INSTANT);
        } catch (Exception ignored) {
        }
        try {
            return ZonedDateTime.parse(text, LOOSE_RFC_1123_ZONE_TEXT).withZoneSameInstant(ZoneOffset.UTC).format(DateTimeFormatter.ISO_INSTANT);
        } catch (Exception ignored) {
        }
        try {
            return OffsetDateTime.parse(text).withOffsetSameInstant(ZoneOffset.UTC).format(DateTimeFormatter.ISO_INSTANT);
        } catch (Exception ignored) {
        }
        try {
            return Instant.parse(text).toString();
        } catch (Exception ignored) {
        }
        try {
            return LocalDate.parse(text, DateTimeFormatter.ISO_LOCAL_DATE)
                    .atStartOfDay(ZoneOffset.UTC)
                    .format(DateTimeFormatter.ISO_INSTANT);
        } catch (Exception ignored) {
        }
        try {
            return LocalDate.parse(text, CHINA_LOCAL_DATE)
                    .atStartOfDay(CHINA_ZONE_ID)
                    .withZoneSameInstant(ZoneOffset.UTC)
                    .format(DateTimeFormatter.ISO_INSTANT);
        } catch (Exception ignored) {
        }
        try {
            return LocalDateTime.parse(text, CHINA_LOCAL_ISO_DATE_TIME)
                    .atZone(CHINA_ZONE_ID)
                    .withZoneSameInstant(ZoneOffset.UTC)
                    .format(DateTimeFormatter.ISO_INSTANT);
        } catch (Exception ignored) {
        }
        try {
            return LocalDateTime.parse(text, CHINA_LOCAL_DATE_TIME)
                    .atZone(CHINA_ZONE_ID)
                    .withZoneSameInstant(ZoneOffset.UTC)
                    .format(DateTimeFormatter.ISO_INSTANT);
        } catch (Exception ignored) {
        }
        try {
            return LocalDateTime.parse(text, CHINA_LOCAL_DATE_TIME_DASH)
                    .atZone(CHINA_ZONE_ID)
                    .withZoneSameInstant(ZoneOffset.UTC)
                    .format(DateTimeFormatter.ISO_INSTANT);
        } catch (Exception ignored) {
        }
        try {
            return LocalDateTime.parse(text, CHINA_LOCAL_MINUTE)
                    .atZone(CHINA_ZONE_ID)
                    .withZoneSameInstant(ZoneOffset.UTC)
                    .format(DateTimeFormatter.ISO_INSTANT);
        } catch (Exception ignored) {
        }
        try {
            return LocalDateTime.parse(text, CHINA_LOCAL_MINUTE_DOT)
                    .atZone(CHINA_ZONE_ID)
                    .withZoneSameInstant(ZoneOffset.UTC)
                    .format(DateTimeFormatter.ISO_INSTANT);
        } catch (Exception ignored) {
        }
        try {
            return LocalDateTime.parse(text, CHINA_LOCAL_MINUTE_TEXT)
                    .atZone(CHINA_ZONE_ID)
                    .withZoneSameInstant(ZoneOffset.UTC)
                    .format(DateTimeFormatter.ISO_INSTANT);
        } catch (Exception ignored) {
        }
        try {
            return LocalDateTime.parse(text, CHINA_LOCAL_DATE_TIME_SLASH)
                    .atZone(CHINA_ZONE_ID)
                    .withZoneSameInstant(ZoneOffset.UTC)
                    .format(DateTimeFormatter.ISO_INSTANT);
        } catch (Exception ignored) {
        }
        try {
            return LocalDateTime.parse(text, CHINA_LOCAL_MINUTE_SLASH)
                    .atZone(CHINA_ZONE_ID)
                    .withZoneSameInstant(ZoneOffset.UTC)
                    .format(DateTimeFormatter.ISO_INSTANT);
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String extractEmbeddedLocalDateTime(String text) {
        String cleanText = JsonPayloads.valueOrEmpty(text).strip();
        if (cleanText.isBlank()) {
            return "";
        }
        Matcher matcher = QUOTED_LOCAL_DATE_TIME_PATTERN.matcher(cleanText);
        if (matcher.find()) {
            return matcher.group(1).strip();
        }
        return cleanText;
    }

    private static String parseEnglishRelativeDurationTime(String text) {
        Matcher matcher = ENGLISH_RELATIVE_DURATION_PATTERN.matcher(JsonPayloads.valueOrEmpty(text).strip());
        if (!matcher.matches()) {
            return "";
        }
        Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);
        if ("just now".equalsIgnoreCase(matcher.group(1))) {
            return DateTimeFormatter.ISO_INSTANT.format(now);
        }
        try {
            long amount = Long.parseLong(matcher.group(2));
            String unit = matcher.group(3).toLowerCase(Locale.ROOT);
            Instant resolved;
            if (unit.startsWith("sec")) {
                resolved = now.minusSeconds(amount);
            } else if (unit.startsWith("min")) {
                resolved = now.minus(Duration.ofMinutes(amount));
            } else if (unit.startsWith("hr") || unit.startsWith("hour")) {
                resolved = now.minus(Duration.ofHours(amount));
            } else if (unit.startsWith("day")) {
                resolved = now.minus(Duration.ofDays(amount));
            } else {
                resolved = now;
            }
            return DateTimeFormatter.ISO_INSTANT.format(resolved);
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String parseChinaRelativeDurationTime(String text) {
        Matcher matcher = CHINA_RELATIVE_DURATION_PATTERN.matcher(JsonPayloads.valueOrEmpty(text).strip());
        if (!matcher.matches()) {
            return "";
        }
        ZonedDateTime now = ZonedDateTime.now(CHINA_ZONE_ID).withSecond(0).withNano(0);
        if ("刚刚".equals(matcher.group(1))) {
            return now.withZoneSameInstant(ZoneOffset.UTC).format(DateTimeFormatter.ISO_INSTANT);
        }
        try {
            long amount = Long.parseLong(matcher.group(2));
            String unit = matcher.group(3);
            ZonedDateTime resolved = switch (unit) {
                case "秒", "秒钟" -> now.minusSeconds(amount);
                case "分钟", "分" -> now.minusMinutes(amount);
                case "小时", "时" -> now.minusHours(amount);
                case "天", "日" -> now.minusDays(amount);
                default -> now;
            };
            return resolved.withZoneSameInstant(ZoneOffset.UTC).format(DateTimeFormatter.ISO_INSTANT);
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String parseChinaRelativeMinuteTime(String text) {
        LocalDate today = LocalDate.now(CHINA_ZONE_ID);
        Matcher relativeMatcher = CHINA_RELATIVE_MINUTE_PATTERN.matcher(JsonPayloads.valueOrEmpty(text).strip());
        if (relativeMatcher.matches()) {
            LocalDate date = switch (relativeMatcher.group(1)) {
                case "昨天" -> today.minusDays(1);
                case "前天" -> today.minusDays(2);
                default -> today;
            };
            return formatChinaLocalMinute(date, relativeMatcher.group(2), relativeMatcher.group(3));
        }
        Matcher monthDayMatcher = CHINA_MONTH_DAY_MINUTE_PATTERN.matcher(JsonPayloads.valueOrEmpty(text).strip());
        if (!monthDayMatcher.matches()) {
            return "";
        }
        try {
            int month = Integer.parseInt(monthDayMatcher.group(1));
            int day = Integer.parseInt(monthDayMatcher.group(2));
            LocalDate date = LocalDate.of(today.getYear(), month, day);
            if (date.isAfter(today.plusDays(1))) {
                date = date.minusYears(1);
            }
            return formatChinaLocalMinute(date, monthDayMatcher.group(3), monthDayMatcher.group(4));
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String formatChinaLocalMinute(LocalDate date, String hourText, String minuteText) {
        try {
            int hour = Integer.parseInt(hourText);
            int minute = Integer.parseInt(minuteText);
            return date.atTime(hour, minute)
                    .atZone(CHINA_ZONE_ID)
                    .withZoneSameInstant(ZoneOffset.UTC)
                    .format(DateTimeFormatter.ISO_INSTANT);
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String parseCompactDateTime(String text) {
        try {
            if (text.matches("\\d{14}")) {
                return LocalDateTime.parse(text, CHINA_COMPACT_DATE_TIME)
                        .atZone(CHINA_ZONE_ID)
                        .withZoneSameInstant(ZoneOffset.UTC)
                        .format(DateTimeFormatter.ISO_INSTANT);
            }
            if (text.matches("\\d{12}")) {
                return LocalDateTime.parse(text, CHINA_COMPACT_MINUTE)
                        .atZone(CHINA_ZONE_ID)
                        .withZoneSameInstant(ZoneOffset.UTC)
                        .format(DateTimeFormatter.ISO_INSTANT);
            }
            if (text.matches("\\d{8}")) {
                return LocalDate.parse(text, COMPACT_DATE)
                        .atStartOfDay(ZoneOffset.UTC)
                        .format(DateTimeFormatter.ISO_INSTANT);
            }
        } catch (Exception ignored) {
            return "";
        }
        return "";
    }

    private static PublishedAtEvidence parseRelativeDurationEvidence(String text, Instant observedInstant, ZoneId zoneId, String observedAt) {
        Matcher englishMatcher = ENGLISH_RELATIVE_DURATION_PATTERN.matcher(JsonPayloads.valueOrEmpty(text).strip());
        if (englishMatcher.matches()) {
            Instant base = observedInstant.truncatedTo(ChronoUnit.MINUTES);
            if ("just now".equalsIgnoreCase(englishMatcher.group(1))) {
                return new PublishedAtEvidence(DateTimeFormatter.ISO_INSTANT.format(base), text, "source_time", "relative", 0.75D, observedAt);
            }
            try {
                long amount = Long.parseLong(englishMatcher.group(2));
                String unit = englishMatcher.group(3).toLowerCase(Locale.ROOT);
                Instant resolved;
                if (unit.startsWith("sec")) {
                    resolved = base.minusSeconds(amount);
                } else if (unit.startsWith("min")) {
                    resolved = base.minus(Duration.ofMinutes(amount));
                } else if (unit.startsWith("hr") || unit.startsWith("hour")) {
                    resolved = base.minus(Duration.ofHours(amount));
                } else if (unit.startsWith("day")) {
                    resolved = base.minus(Duration.ofDays(amount));
                } else {
                    resolved = base;
                }
                return new PublishedAtEvidence(DateTimeFormatter.ISO_INSTANT.format(resolved), text, "source_time", "relative", 0.75D, observedAt);
            } catch (Exception ignored) {
                return new PublishedAtEvidence("", text, "source_time", "unknown", 0D, observedAt);
            }
        }
        Matcher chinaMatcher = CHINA_RELATIVE_DURATION_PATTERN.matcher(JsonPayloads.valueOrEmpty(text).strip());
        if (!chinaMatcher.matches()) {
            return new PublishedAtEvidence("", text, "source_time", "unknown", 0D, observedAt);
        }
        ZonedDateTime base = observedInstant.atZone(zoneId).withSecond(0).withNano(0);
        if ("刚刚".equals(chinaMatcher.group(1))) {
            return new PublishedAtEvidence(base.withZoneSameInstant(ZoneOffset.UTC).format(DateTimeFormatter.ISO_INSTANT), text, "source_time", "relative", 0.75D, observedAt);
        }
        try {
            long amount = Long.parseLong(chinaMatcher.group(2));
            String unit = chinaMatcher.group(3);
            ZonedDateTime resolved = switch (unit) {
                case "秒", "秒钟" -> base.minusSeconds(amount);
                case "分钟", "分" -> base.minusMinutes(amount);
                case "小时", "时" -> base.minusHours(amount);
                case "天", "日" -> base.minusDays(amount);
                default -> base;
            };
            return new PublishedAtEvidence(resolved.withZoneSameInstant(ZoneOffset.UTC).format(DateTimeFormatter.ISO_INSTANT), text, "source_time", "relative", 0.75D, observedAt);
        } catch (Exception ignored) {
            return new PublishedAtEvidence("", text, "source_time", "unknown", 0D, observedAt);
        }
    }

    private static PublishedAtEvidence parseRelativeMinuteEvidence(String text, Instant observedInstant, ZoneId zoneId, String observedAt) {
        LocalDate today = observedInstant.atZone(zoneId).toLocalDate();
        Matcher relativeMatcher = CHINA_RELATIVE_MINUTE_PATTERN.matcher(JsonPayloads.valueOrEmpty(text).strip());
        if (relativeMatcher.matches()) {
            LocalDate date = switch (relativeMatcher.group(1)) {
                case "昨天" -> today.minusDays(1);
                case "前天" -> today.minusDays(2);
                default -> today;
            };
            return new PublishedAtEvidence(formatLocalMinute(date, relativeMatcher.group(2), relativeMatcher.group(3), zoneId), text, "source_time", "relative", 0.8D, observedAt);
        }
        Matcher monthDayMatcher = CHINA_MONTH_DAY_MINUTE_PATTERN.matcher(JsonPayloads.valueOrEmpty(text).strip());
        if (!monthDayMatcher.matches()) {
            return new PublishedAtEvidence("", text, "source_time", "unknown", 0D, observedAt);
        }
        try {
            int month = Integer.parseInt(monthDayMatcher.group(1));
            int day = Integer.parseInt(monthDayMatcher.group(2));
            LocalDate date = LocalDate.of(today.getYear(), month, day);
            if (date.isAfter(today.plusDays(1))) {
                date = date.minusYears(1);
            }
            return new PublishedAtEvidence(formatLocalMinute(date, monthDayMatcher.group(3), monthDayMatcher.group(4), zoneId), text, "source_time", "relative", 0.72D, observedAt);
        } catch (Exception ignored) {
            return new PublishedAtEvidence("", text, "source_time", "unknown", 0D, observedAt);
        }
    }

    private static String formatLocalMinute(LocalDate date, String hourText, String minuteText, ZoneId zoneId) {
        try {
            int hour = Integer.parseInt(hourText);
            int minute = Integer.parseInt(minuteText);
            return date.atTime(hour, minute)
                    .atZone(zoneId)
                    .withZoneSameInstant(ZoneOffset.UTC)
                    .format(DateTimeFormatter.ISO_INSTANT);
        } catch (Exception ignored) {
            return "";
        }
    }

    private static ZoneId sourceZoneId(String timezone) {
        String text = JsonPayloads.valueOrEmpty(timezone).strip();
        if (text.isBlank()) {
            return CHINA_ZONE_ID;
        }
        try {
            return ZoneId.of(text);
        } catch (Exception ignored) {
            return CHINA_ZONE_ID;
        }
    }

    private static Instant observedInstant(String fetchedAt, ZoneId zoneId) {
        String text = JsonPayloads.valueOrEmpty(fetchedAt).strip();
        if (text.isBlank()) {
            return Instant.now().truncatedTo(ChronoUnit.MINUTES);
        }
        try {
            return Instant.parse(text);
        } catch (Exception ignored) {
        }
        try {
            return OffsetDateTime.parse(text).toInstant();
        } catch (Exception ignored) {
        }
        try {
            return LocalDateTime.parse(text).atZone(zoneId).toInstant();
        } catch (Exception ignored) {
            return Instant.now().truncatedTo(ChronoUnit.MINUTES);
        }
    }

    private static String absolutePrecision(String text) {
        String value = JsonPayloads.valueOrEmpty(text).strip();
        if (value.matches("\\d{8}") || value.matches("\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}") || value.matches("\\d{4}年\\d{1,2}月\\d{1,2}日")) {
            return "date";
        }
        return "absolute";
    }

    private static double absoluteConfidence(String text, String precision) {
        if ("date".equals(precision)) {
            return 0.65D;
        }
        String value = JsonPayloads.valueOrEmpty(text).strip();
        if (value.matches("\\d{10,13}") || value.endsWith("Z") || value.matches(".*[+-]\\d{2}:?\\d{2}$") || value.contains("GMT")) {
            return 0.95D;
        }
        return 0.85D;
    }

    /**
     * 发布时间解析证据。
     */
    public record PublishedAtEvidence(
            String publishedAt,
            String rawText,
            String source,
            String precision,
            double confidence,
            String observedAt
    ) {
        public PublishedAtEvidence {
            publishedAt = JsonPayloads.valueOrEmpty(publishedAt).strip();
            rawText = JsonPayloads.valueOrEmpty(rawText).strip();
            source = JsonPayloads.valueOrEmpty(source).strip();
            precision = JsonPayloads.blankDefault(precision, publishedAt.isBlank() ? "missing" : "unknown");
            confidence = Math.max(0D, Math.min(confidence, 1D));
            observedAt = JsonPayloads.valueOrEmpty(observedAt).strip();
        }
    }
}
