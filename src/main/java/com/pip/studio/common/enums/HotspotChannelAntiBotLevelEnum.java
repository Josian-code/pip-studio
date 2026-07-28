package com.pip.studio.common.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * 热点渠道反爬等级。
 */
@Getter
public enum HotspotChannelAntiBotLevelEnum {

    /**
     * 无明显反爬，普通 Java 采集可尝试。
     */
    NONE("none", "无反爬", false, false, 1D),
    /**
     * 低反爬，普通 Java 采集可尝试但需限流。
     */
    LOW("low", "低反爬", false, false, 1D),
    /**
     * 中反爬，默认后置到受限渠道或专项验证。
     */
    MEDIUM("medium", "中反爬", true, false, 0.85D),
    /**
     * 高反爬，默认后置到专项攻关。
     */
    HIGH("high", "高反爬", true, true, 0.70D);

    /**
     * 反爬等级值，写入渠道诊断或采集记录。
     */
    private final String value;
    /**
     * 中文描述，用于后台展示和接口说明。
     */
    private final String desc;
    /**
     * 是否需要后置采集或专项处理。
     */
    private final boolean deferred;
    /**
     * 是否为高反爬风险。
     */
    private final boolean high;
    /**
     * 渠道热度权重乘数。
     */
    private final double channelWeightMultiplier;

    HotspotChannelAntiBotLevelEnum(String value, String desc, boolean deferred, boolean high, double channelWeightMultiplier) {
        this.value = value;
        this.desc = desc;
        this.deferred = deferred;
        this.high = high;
        this.channelWeightMultiplier = channelWeightMultiplier;
    }

    /**
     * 默认反爬等级。
     *
     * @return 默认等级值
     */
    public static String defaultValue() {
        return NONE.value;
    }

    /**
     * 返回允许的全部反爬等级值。
     *
     * @return 反爬等级值列表
     */
    public static List<String> allowedValues() {
        return Arrays.stream(values()).map(HotspotChannelAntiBotLevelEnum::getValue).toList();
    }

    /**
     * 清理反爬等级，空值或未知值回落到 none。
     *
     * @param value 原始等级值
     * @return 清理后的等级值
     */
    public static String normalizeOrDefault(String value) {
        String level = clean(value);
        return Arrays.stream(values())
                .filter(item -> item.value.equals(level))
                .findFirst()
                .map(HotspotChannelAntiBotLevelEnum::getValue)
                .orElse(defaultValue());
    }

    /**
     * 判断反爬等级是否需要后置采集。
     *
     * @param value 原始等级值
     * @return 是否后置
     */
    public static boolean isDeferredValue(String value) {
        String level = normalizeOrDefault(value);
        return Arrays.stream(values())
                .filter(item -> item.value.equals(level))
                .findFirst()
                .map(HotspotChannelAntiBotLevelEnum::isDeferred)
                .orElse(NONE.deferred);
    }

    /**
     * 判断反爬等级是否为高风险。
     *
     * @param value 原始等级值
     * @return 是否高风险
     */
    public static boolean isHighValue(String value) {
        String level = normalizeOrDefault(value);
        return Arrays.stream(values())
                .filter(item -> item.value.equals(level))
                .findFirst()
                .map(HotspotChannelAntiBotLevelEnum::isHigh)
                .orElse(NONE.high);
    }

    /**
     * 判断反爬等级是否为中风险。
     *
     * @param value 原始等级值
     * @return 是否中风险
     */
    public static boolean isMediumValue(String value) {
        return MEDIUM.value.equals(normalizeOrDefault(value));
    }

    /**
     * 返回反爬等级对应的渠道热度权重乘数。
     *
     * @param value 原始等级值
     * @return 权重乘数
     */
    public static double channelWeightMultiplier(String value) {
        String level = normalizeOrDefault(value);
        return Arrays.stream(values())
                .filter(item -> item.value.equals(level))
                .findFirst()
                .map(HotspotChannelAntiBotLevelEnum::getChannelWeightMultiplier)
                .orElse(NONE.channelWeightMultiplier);
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
