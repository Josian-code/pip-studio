package com.pip.studio.common.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;

/**
 * 热点趋势状态。
 */
@Getter
public enum HotspotTrendStatusEnum {

    /**
     * 短窗口内首次出现。
     */
    NEW("new", "新出现", true, 2),
    /**
     * 热度分持续上升。
     */
    RISING("rising", "上升", true, 1),
    /**
     * 短时间快速爆发。
     */
    BURST("burst", "爆发", true, 0),
    /**
     * 波动不明显。
     */
    STABLE("stable", "稳定", true, 3),
    /**
     * 热度分明显回落。
     */
    FALLING("falling", "回落", true, 4),
    /**
     * 超出窗口或来源不再出现。
     */
    EXPIRED("expired", "过期", true, 5),
    /**
     * 趋势缺失或 Redis 无数据时的响应态，不写入持久化事实。
     */
    UNKNOWN("unknown", "未知", false, 6);

    /**
     * 触发 burst 的短窗口热度变化阈值。
     */
    private static final double BURST_HEAT_DELTA = 15D;
    /**
     * 触发 rising 的最小热度变化阈值，用于过滤分数轻微抖动。
     */
    private static final double RISING_HEAT_DELTA = 3D;
    /**
     * 触发 falling 的最大热度变化阈值，用于过滤分数轻微抖动。
     */
    private static final double FALLING_HEAT_DELTA = -3D;
    /**
     * 触发 surge=true 的短窗口热度变化阈值。
     */
    private static final double SURGE_HEAT_DELTA = 30D;

    /**
     * 状态值。
     */
    private final String value;
    /**
     * 中文描述。
     */
    private final String desc;
    /**
     * 是否允许作为持久化趋势事实。
     */
    private final boolean persistable;
    /**
     * 话题聚合趋势优先级，数字越小优先级越高。
     */
    private final int priority;

    HotspotTrendStatusEnum(String value, String desc, boolean persistable, int priority) {
        this.value = value;
        this.desc = desc;
        this.persistable = persistable;
        this.priority = priority;
    }

    /**
     * 返回全部趋势响应状态。
     *
     * @return 状态值列表
     */
    public static List<String> allowedValues() {
        return Arrays.stream(values()).map(HotspotTrendStatusEnum::getValue).toList();
    }

    /**
     * 返回可持久化到热点 item/topic 的趋势状态。
     *
     * @return 可持久化状态值列表
     */
    public static List<String> persistableValues() {
        return Arrays.stream(values())
                .filter(HotspotTrendStatusEnum::isPersistable)
                .map(HotspotTrendStatusEnum::getValue)
                .toList();
    }

    /**
     * 规范趋势状态，非法值回落到 fallback。
     *
     * @param value    原始状态
     * @param fallback 回落状态
     * @return 规范状态值
     */
    public static String normalizeOrDefault(String value, String fallback) {
        String status = clean(value);
        return Arrays.stream(values())
                .filter(item -> item.value.equals(status))
                .findFirst()
                .map(HotspotTrendStatusEnum::getValue)
                .orElseGet(() -> normalizeFallback(fallback));
    }

    /**
     * 规范可持久化趋势状态，unknown 不写入持久化事实。
     *
     * @param value    原始状态
     * @param fallback 回落状态
     * @return 可持久化状态值
     */
    public static String normalizePersistableOrDefault(String value, String fallback) {
        String normalized = normalizeOrDefault(value, fallback);
        return Arrays.stream(values())
                .filter(item -> item.persistable && item.value.equals(normalized))
                .findFirst()
                .map(HotspotTrendStatusEnum::getValue)
                .orElseGet(() -> normalizePersistableFallback(fallback));
    }

    /**
     * 根据热度变化生成短窗口趋势状态，surge 由独立布尔值表达。
     *
     * @param heatDelta 热度变化
     * @return 趋势状态
     */
    public static String statusByHeatDelta(Double heatDelta) {
        double delta = heatDelta == null ? 0D : heatDelta;
        if (delta >= BURST_HEAT_DELTA) {
            return BURST.value;
        }
        if (delta >= RISING_HEAT_DELTA) {
            return RISING.value;
        }
        if (delta <= FALLING_HEAT_DELTA) {
            return FALLING.value;
        }
        return STABLE.value;
    }

    /**
     * 判断热度变化是否达到骤升阈值。
     *
     * @param heatDelta 热度变化
     * @return 是否骤升
     */
    public static boolean isSurgeHeatDelta(Double heatDelta) {
        return heatDelta != null && heatDelta >= SURGE_HEAT_DELTA;
    }

    /**
     * 按话题聚合优先级选择更强趋势。
     *
     * @param current  当前趋势
     * @param incoming 新趋势
     * @return 更优先趋势
     */
    public static String prefer(String current, String incoming) {
        HotspotTrendStatusEnum currentStatus = byValue(normalizePersistableOrDefault(current, NEW.value));
        HotspotTrendStatusEnum incomingStatus = byValue(normalizePersistableOrDefault(incoming, currentStatus.value));
        return incomingStatus.priority < currentStatus.priority ? incomingStatus.value : currentStatus.value;
    }

    private static HotspotTrendStatusEnum byValue(String value) {
        String status = clean(value);
        return Arrays.stream(values())
                .filter(item -> item.value.equals(status))
                .findFirst()
                .orElse(NEW);
    }

    private static String normalizeFallback(String fallback) {
        String status = clean(fallback);
        return Arrays.stream(values())
                .filter(item -> item.value.equals(status))
                .findFirst()
                .map(HotspotTrendStatusEnum::getValue)
                .orElse(UNKNOWN.value);
    }

    private static String normalizePersistableFallback(String fallback) {
        String normalized = normalizeFallback(fallback);
        return Arrays.stream(values())
                .filter(item -> item.persistable && item.value.equals(normalized))
                .findFirst()
                .map(HotspotTrendStatusEnum::getValue)
                .orElse(NEW.value);
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
