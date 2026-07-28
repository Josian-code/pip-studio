package com.pip.studio.common.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;

/**
 * 热点缓存和临时态响应状态。
 */
@Getter
public enum HotspotCacheStatusEnum {

    /**
     * 命中可直接展示的最新缓存。
     */
    FRESH("fresh", "新鲜缓存", true, true, false, false),
    /**
     * 缓存已过期但仍可作为降级展示。
     */
    STALE("stale", "过期缓存", true, false, false, false),
    /**
     * Redis 未命中后由 PostgreSQL 轻量兜底重建列表缓存。
     */
    REBUILT("rebuilt", "已重建缓存", true, false, false, false),
    /**
     * Redis 未命中且未拿到构建锁时返回轻量兜底。
     */
    FALLBACK("fallback", "轻量兜底", true, true, false, false),
    /**
     * 无可用缓存或兜底数据。
     */
    EMPTY("empty", "空结果", true, true, false, false),
    /**
     * 原文短缓存命中。
     */
    HIT("hit", "命中原文短缓存", false, false, true, false),
    /**
     * 原文短缓存未命中并完成按需抓取。
     */
    MISS("miss", "未命中原文短缓存", false, false, true, false),
    /**
     * 原文引用快照已保存。
     */
    SAVED("saved", "已保存引用快照", false, false, true, false),
    /**
     * AI 发散临时 session。
     */
    SESSION("session", "临时 session", false, false, false, true),
    /**
     * 用户已选择并持久化的发散记录。
     */
    PERSISTED("persisted", "已持久化", false, false, false, true),
    /**
     * 命中限流或冷却。
     */
    RATE_LIMITED("rate_limited", "已限流", false, false, true, true);

    /**
     * 状态值。
     */
    private final String value;
    /**
     * 中文描述。
     */
    private final String desc;
    /**
     * 是否属于热点列表缓存状态。
     */
    private final boolean listVisible;
    /**
     * 是否属于趋势缓存状态。
     */
    private final boolean trendVisible;
    /**
     * 是否属于原文预览缓存状态。
     */
    private final boolean articleVisible;
    /**
     * 是否属于 AI 发散缓存或临时状态。
     */
    private final boolean expansionVisible;

    HotspotCacheStatusEnum(
            String value,
            String desc,
            boolean listVisible,
            boolean trendVisible,
            boolean articleVisible,
            boolean expansionVisible
    ) {
        this.value = value;
        this.desc = desc;
        this.listVisible = listVisible;
        this.trendVisible = trendVisible;
        this.articleVisible = articleVisible;
        this.expansionVisible = expansionVisible;
    }

    /**
     * 返回热点缓存状态完整词表。
     *
     * @return 状态值列表
     */
    public static List<String> allowedValues() {
        return Arrays.stream(values()).map(HotspotCacheStatusEnum::getValue).toList();
    }

    /**
     * 返回列表响应 cacheStatus 允许值。
     *
     * @return 列表缓存状态值
     */
    public static List<String> listValues() {
        return Arrays.stream(values())
                .filter(HotspotCacheStatusEnum::isListVisible)
                .map(HotspotCacheStatusEnum::getValue)
                .toList();
    }

    /**
     * 返回趋势响应 cacheStatus 允许值。
     *
     * @return 趋势缓存状态值
     */
    public static List<String> trendValues() {
        return Arrays.stream(values())
                .filter(HotspotCacheStatusEnum::isTrendVisible)
                .map(HotspotCacheStatusEnum::getValue)
                .toList();
    }

    /**
     * 返回原文预览 cacheStatus 允许值。
     *
     * @return 原文缓存状态值
     */
    public static List<String> articleValues() {
        return Arrays.stream(values())
                .filter(HotspotCacheStatusEnum::isArticleVisible)
                .map(HotspotCacheStatusEnum::getValue)
                .toList();
    }

    /**
     * 返回 AI 发散 cacheStatus 允许值。
     *
     * @return 发散缓存状态值
     */
    public static List<String> expansionValues() {
        return Arrays.stream(values())
                .filter(HotspotCacheStatusEnum::isExpansionVisible)
                .map(HotspotCacheStatusEnum::getValue)
                .toList();
    }

    /**
     * 规范缓存状态，非法值回落到调用方默认值，默认值仍非法时回落 empty。
     *
     * @param value    原始状态
     * @param fallback 回落状态
     * @return 规范状态值
     */
    public static String normalizeOrDefault(String value, String fallback) {
        String status = clean(value);
        if (isAllowedValue(status)) {
            return status;
        }
        String fallbackStatus = clean(fallback);
        return isAllowedValue(fallbackStatus) ? fallbackStatus : EMPTY.value;
    }

    /**
     * 判断是否为合法缓存状态。
     *
     * @param value 状态值
     * @return 是否合法
     */
    public static boolean isAllowedValue(String value) {
        String status = clean(value);
        return Arrays.stream(values()).anyMatch(item -> item.value.equals(status));
    }

    /**
     * 判断是否为列表响应状态。
     *
     * @param value 状态值
     * @return 是否为列表状态
     */
    public static boolean isListValue(String value) {
        String status = clean(value);
        return Arrays.stream(values()).anyMatch(item -> item.listVisible && item.value.equals(status));
    }

    /**
     * 判断是否为趋势响应状态。
     *
     * @param value 状态值
     * @return 是否为趋势状态
     */
    public static boolean isTrendValue(String value) {
        String status = clean(value);
        return Arrays.stream(values()).anyMatch(item -> item.trendVisible && item.value.equals(status));
    }

    /**
     * 判断是否为原文预览状态。
     *
     * @param value 状态值
     * @return 是否为原文状态
     */
    public static boolean isArticleValue(String value) {
        String status = clean(value);
        return Arrays.stream(values()).anyMatch(item -> item.articleVisible && item.value.equals(status));
    }

    /**
     * 判断是否为 AI 发散状态。
     *
     * @param value 状态值
     * @return 是否为发散状态
     */
    public static boolean isExpansionValue(String value) {
        String status = clean(value);
        return Arrays.stream(values()).anyMatch(item -> item.expansionVisible && item.value.equals(status));
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
