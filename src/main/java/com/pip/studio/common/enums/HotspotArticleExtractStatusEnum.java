package com.pip.studio.common.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;

/**
 * 热点原文按需抽取状态。
 */
@Getter
public enum HotspotArticleExtractStatusEnum {

    /**
     * 未知状态，作为数据库默认值和兜底状态。
     */
    UNKNOWN("unknown", "未知", true, true),
    /**
     * 原文抽取成功，摘要和摘录可信度较高。
     */
    SUCCESS("success", "抽取成功", true, true),
    /**
     * 原文只完成部分抽取，摘要或摘录可用但置信度较低。
     */
    PARTIAL("partial", "部分抽取", true, true),
    /**
     * 原文抓取或抽取失败。
     */
    FAILED("failed", "抽取失败", true, true),
    /**
     * 命中预览限流，只作为接口响应态，不写入 PostgreSQL 引用快照。
     */
    RATE_LIMITED("rate_limited", "已限流", false, true);

    /**
     * 状态值。
     */
    private final String value;
    /**
     * 中文描述。
     */
    private final String desc;
    /**
     * 是否允许写入引用快照持久化事实。
     */
    private final boolean persistable;
    /**
     * 是否允许作为接口响应状态。
     */
    private final boolean responseVisible;

    HotspotArticleExtractStatusEnum(String value, String desc, boolean persistable, boolean responseVisible) {
        this.value = value;
        this.desc = desc;
        this.persistable = persistable;
        this.responseVisible = responseVisible;
    }

    /**
     * 返回原文抽取状态完整响应词表。
     *
     * @return 状态值列表
     */
    public static List<String> allowedValues() {
        return Arrays.stream(values()).map(HotspotArticleExtractStatusEnum::getValue).toList();
    }

    /**
     * 返回允许写入引用快照的抽取状态词表。
     *
     * @return 可持久化状态值列表
     */
    public static List<String> persistableValues() {
        return Arrays.stream(values())
                .filter(HotspotArticleExtractStatusEnum::isPersistable)
                .map(HotspotArticleExtractStatusEnum::getValue)
                .toList();
    }

    /**
     * 规范原文抽取响应状态，非法值回落到调用方默认值，默认值仍非法时回落 unknown。
     *
     * @param value    原始状态
     * @param fallback 回落状态
     * @return 规范状态值
     */
    public static String normalizeOrDefault(String value, String fallback) {
        String status = clean(value);
        if (isResponseVisibleValue(status)) {
            return status;
        }
        String fallbackStatus = clean(fallback);
        return isResponseVisibleValue(fallbackStatus) ? fallbackStatus : UNKNOWN.value;
    }

    /**
     * 规范可持久化原文抽取状态，响应专用状态不会写入 PostgreSQL。
     *
     * @param value    原始状态
     * @param fallback 回落状态
     * @return 可持久化状态值
     */
    public static String normalizePersistableOrDefault(String value, String fallback) {
        String status = clean(value);
        if (isPersistableValue(status)) {
            return status;
        }
        String fallbackStatus = clean(fallback);
        return isPersistableValue(fallbackStatus) ? fallbackStatus : UNKNOWN.value;
    }

    /**
     * 判断是否为可持久化状态。
     *
     * @param value 状态值
     * @return 是否可持久化
     */
    public static boolean isPersistableValue(String value) {
        String status = clean(value);
        return Arrays.stream(values()).anyMatch(item -> item.persistable && item.value.equals(status));
    }

    /**
     * 判断是否为允许对前端展示的响应状态。
     *
     * @param value 状态值
     * @return 是否允许响应
     */
    public static boolean isResponseVisibleValue(String value) {
        String status = clean(value);
        return Arrays.stream(values()).anyMatch(item -> item.responseVisible && item.value.equals(status));
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
