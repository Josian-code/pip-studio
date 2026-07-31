package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 热点热度和指标文本解析器，统一 JSON / HTML 来源的数值归一规则。
 */
public final class HotspotMetricTextParser {

    /**
     * 热度文本数字匹配规则，兼容 1.2 万、3 亿、15,168 这类公开榜单文本。
     */
    private static final Pattern HOT_NUMBER_PATTERN = Pattern.compile("(\\d+(?:,\\d{3})*(?:\\.\\d+)?|\\d+(?:\\.\\d+)?)\\s*([万亿])?");
    private static final Pattern STRICT_NUMBER_PATTERN = Pattern.compile("\\d+(?:,\\d{3})*(?:\\.\\d+)?\\s*(?:万|亿)?");
    /**
     * 纯数字但带前导零的文本通常是编码，不按热度数值转换。
     */
    private static final Pattern LEADING_ZERO_CODE_PATTERN = Pattern.compile("0\\d+");
    /**
     * 可从文本转换为数值的 metric 名称特征。
     */
    private static final Set<String> TEXT_NUMERIC_METRIC_NAME_MARKERS = Set.of(
            "heat", "hot", "score", "count", "num", "view", "read", "comment", "reply", "like", "praise",
            "collect", "collection", "favorite", "follow", "share", "repost", "forward", "visit", "star",
            "fork", "point", "rank", "position", "rate", "rating", "average", "play", "watch", "coin",
            "danmaku", "bullet", "popularity", "index", "magnitude", "depth", "player"
    );

    private HotspotMetricTextParser() {
    }

    /**
     * 判断完整文本是否只包含一个可归一化的指标数值。
     *
     * @param value 原始文本
     * @return 是否为纯指标文本
     */
    public static boolean isStrictNumberMetricText(String value) {
        return STRICT_NUMBER_PATTERN.matcher(JsonPayloads.valueOrEmpty(value).strip()).matches();
    }

    public static boolean putNumberMetricText(ObjectNode result, String name, String text) {
        if (result == null || !HOT_NUMBER_PATTERN.matcher(JsonPayloads.valueOrEmpty(text)).find()) {
            return false;
        }
        double number = firstNumber(text);
        if (number <= 0D) {
            return false;
        }
        String cleanName = JsonPayloads.valueOrEmpty(name).strip();
        if (cleanName.isBlank()) {
            return false;
        }
        if (Math.rint(number) == number) {
            result.put(cleanName, (long) number);
        } else {
            result.put(cleanName, number);
        }
        return true;
    }

    public static boolean shouldParseTextNumberMetric(String name, String text) {
        String cleanText = JsonPayloads.valueOrEmpty(text).strip();
        if (cleanText.isBlank() || LEADING_ZERO_CODE_PATTERN.matcher(cleanText).matches()) {
            return false;
        }
        String lowerName = JsonPayloads.valueOrEmpty(name).strip().toLowerCase(Locale.ROOT);
        return TEXT_NUMERIC_METRIC_NAME_MARKERS.stream().anyMatch(lowerName::contains);
    }

    public static double firstNumber(String value) {
        Matcher matcher = HOT_NUMBER_PATTERN.matcher(JsonPayloads.valueOrEmpty(value));
        if (!matcher.find()) {
            return 0D;
        }
        try {
            double number = Double.parseDouble(matcher.group(1).replace(",", ""));
            String unit = JsonPayloads.valueOrEmpty(matcher.group(2));
            if ("亿".equals(unit)) {
                return number * 100000000D;
            }
            if ("万".equals(unit)) {
                return number * 10000D;
            }
            return number;
        } catch (NumberFormatException ignored) {
            return 0D;
        }
    }
}
