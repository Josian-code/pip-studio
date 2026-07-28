package com.pip.studio.common.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;

/**
 * 热点 AI 发散生成状态。
 */
@Getter
public enum HotspotExpansionStatusEnum {

    /**
     * 已创建 Redis session，等待 Job 执行。
     */
    QUEUED("queued", "排队中", true, true, false),
    /**
     * 生成中。
     */
    RUNNING("running", "生成中", true, true, false),
    /**
     * 生成完成，可选择选题并固化。
     */
    COMPLETED("completed", "已完成", true, true, true),
    /**
     * 生成失败。
     */
    FAILED("failed", "生成失败", true, true, true),
    /**
     * 命中限流或并发额度，只作为响应态，不写入 PostgreSQL 发散事实。
     */
    RATE_LIMITED("rate_limited", "已限流", false, true, true);

    /**
     * 状态值。
     */
    private final String value;
    /**
     * 中文描述。
     */
    private final String desc;
    /**
     * 是否允许写入持久化发散事实。
     */
    private final boolean persistable;
    /**
     * 是否允许作为前端响应状态。
     */
    private final boolean responseVisible;
    /**
     * 是否为终态。
     */
    private final boolean terminal;

    HotspotExpansionStatusEnum(String value, String desc, boolean persistable, boolean responseVisible, boolean terminal) {
        this.value = value;
        this.desc = desc;
        this.persistable = persistable;
        this.responseVisible = responseVisible;
        this.terminal = terminal;
    }

    /**
     * 返回热点发散状态完整响应词表。
     *
     * @return 状态值列表
     */
    public static List<String> allowedValues() {
        return Arrays.stream(values()).map(HotspotExpansionStatusEnum::getValue).toList();
    }

    /**
     * 返回可持久化到用户发散事实的状态。
     *
     * @return 可持久化状态值
     */
    public static List<String> persistableValues() {
        return Arrays.stream(values())
                .filter(HotspotExpansionStatusEnum::isPersistable)
                .map(HotspotExpansionStatusEnum::getValue)
                .toList();
    }

    /**
     * 返回可复用历史发散记录的状态。
     *
     * @return 可复用状态值
     */
    public static List<String> reusableValues() {
        return List.of(RUNNING.value, COMPLETED.value);
    }

    /**
     * 规范热点发散状态，非法值回落到调用方默认值，默认值仍非法时回落 failed。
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
        return isAllowedValue(fallbackStatus) ? fallbackStatus : FAILED.value;
    }

    /**
     * 判断是否为合法响应状态。
     *
     * @param value 状态值
     * @return 是否合法
     */
    public static boolean isAllowedValue(String value) {
        String status = clean(value);
        return Arrays.stream(values()).anyMatch(item -> item.responseVisible && item.value.equals(status));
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
     * 判断是否为终态。
     *
     * @param value 状态值
     * @return 是否终态
     */
    public static boolean isTerminalValue(String value) {
        String status = clean(value);
        return Arrays.stream(values()).anyMatch(item -> item.terminal && item.value.equals(status));
    }

    /**
     * 判断是否已完成。
     *
     * @param value 状态值
     * @return 是否完成
     */
    public static boolean isCompleted(String value) {
        return COMPLETED.value.equals(clean(value));
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
