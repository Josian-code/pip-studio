package com.pip.studio.common.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;

/**
 * 热点限流原因词表。用于 Redis 限流结果、AI 发散响应上下文和前端提示。
 */
@Getter
public enum HotspotRateLimitReasonEnum {

    /**
     * 同一用户同一热点仍在冷却期。
     */
    SAME_HOTSPOT_COOLDOWN("same_hotspot_cooldown", "同热点冷却中"),
    /**
     * Workspace 热点发散生成并发已满。
     */
    WORKSPACE_GENERATION_CONCURRENCY("workspace_generation_concurrency", "工作空间生成并发已满");

    /**
     * 限流原因值。
     */
    private final String value;
    /**
     * 中文描述。
     */
    private final String desc;

    HotspotRateLimitReasonEnum(String value, String desc) {
        this.value = value;
        this.desc = desc;
    }

    /**
     * 返回热点限流原因完整词表。
     *
     * @return 原因值列表
     */
    public static List<String> allowedValues() {
        return Arrays.stream(values()).map(HotspotRateLimitReasonEnum::getValue).toList();
    }

    /**
     * 规范限流原因，非法值回落到调用方默认值；默认值仍非法时回落同热点冷却。
     *
     * @param value    原始原因
     * @param fallback 回落原因
     * @return 规范原因值
     */
    public static String normalizeOrDefault(String value, String fallback) {
        String reason = clean(value);
        if (isAllowedValue(reason)) {
            return reason;
        }
        String fallbackReason = clean(fallback);
        return isAllowedValue(fallbackReason) ? fallbackReason : SAME_HOTSPOT_COOLDOWN.value;
    }

    /**
     * 判断是否为 Workspace 并发限流。
     *
     * @param value 原始原因
     * @return 是否 Workspace 并发已满
     */
    public static boolean isWorkspaceGenerationConcurrency(String value) {
        return WORKSPACE_GENERATION_CONCURRENCY.value.equals(clean(value));
    }

    /**
     * 判断是否为合法原因值。
     *
     * @param value 原始原因
     * @return 是否合法
     */
    public static boolean isAllowedValue(String value) {
        String reason = clean(value);
        return Arrays.stream(values()).anyMatch(item -> item.value.equals(reason));
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
