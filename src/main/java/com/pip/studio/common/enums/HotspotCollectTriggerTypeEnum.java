package com.pip.studio.common.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;

/**
 * 热点采集触发方式。
 */
@Getter
public enum HotspotCollectTriggerTypeEnum {

    /**
     * 用户或管理员显式手动刷新。
     */
    MANUAL("manual", "手动刷新", true),
    /**
     * 定时调度触发刷新。
     */
    SCHEDULE("schedule", "定时刷新", true),
    /**
     * 失败来源重试。
     */
    RETRY("retry", "失败重试", true),
    /**
     * 用户首次关注订阅渠道后触发首次采集。
     */
    FIRST_FOLLOW("first_follow", "首次订阅", true),
    /**
     * 用户正在查看订阅来源时触发受限短时提权。
     */
    VIEWING("viewing", "正在查看", true),
    /**
     * WebSub hub 通知触发权威 Feed 刷新。
     */
    WEB_SUB("websub", "WebSub 推送", true);

    /**
     * 触发方式值，写入采集运行和风险证据。
     */
    private final String value;
    /**
     * 中文描述，用于后台展示和接口说明。
     */
    private final String desc;
    /**
     * 是否允许根据采集结果自动调整渠道健康 / 启停状态。
     */
    private final boolean channelStatusTransitionAllowed;

    HotspotCollectTriggerTypeEnum(String value, String desc, boolean channelStatusTransitionAllowed) {
        this.value = value;
        this.desc = desc;
        this.channelStatusTransitionAllowed = channelStatusTransitionAllowed;
    }

    /**
     * 默认触发方式。
     *
     * @return 默认触发方式值
     */
    public static String defaultValue() {
        return MANUAL.value;
    }

    /**
     * 返回设计允许的全部触发方式值。
     *
     * @return 触发方式列表
     */
    public static List<String> allowedValues() {
        return Arrays.stream(values()).map(HotspotCollectTriggerTypeEnum::getValue).toList();
    }

    /**
     * 清理触发方式，空值或未知值回落到手动刷新。
     *
     * @param value 原始触发方式
     * @return 清理后的触发方式
     */
    public static String normalizeOrDefault(String value) {
        String triggerType = clean(value);
        return Arrays.stream(values())
                .filter(item -> item.value.equals(triggerType))
                .findFirst()
                .map(HotspotCollectTriggerTypeEnum::getValue)
                .orElse(defaultValue());
    }

    /**
     * 判断触发方式是否允许自动调整渠道状态。
     *
     * @param value 原始触发方式
     * @return 是否允许自动调整
     */
    public static boolean allowsChannelStatusTransition(String value) {
        String triggerType = normalizeOrDefault(value);
        return Arrays.stream(values())
                .filter(item -> item.value.equals(triggerType))
                .findFirst()
                .map(HotspotCollectTriggerTypeEnum::isChannelStatusTransitionAllowed)
                .orElse(MANUAL.channelStatusTransitionAllowed);
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
