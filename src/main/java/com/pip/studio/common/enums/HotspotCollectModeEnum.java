package com.pip.studio.common.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;

/**
 * 热点渠道采集模式枚举。仅支持 RSSHub Feed。
 */
@Getter
public enum HotspotCollectModeEnum {

    /**
     * RSS / Atom Feed 采集。
     */
    RSS("rss", "RSSHub 采集");

    /**
     * 采集模式值，写入 tb_inspiration_channel.f_collect_mode。
     */
    private final String value;
    /**
     * 中文说明，用于后台展示和接口说明。
     */
    private final String desc;

    HotspotCollectModeEnum(String value, String desc) {
        this.value = value;
        this.desc = desc;
    }

    /**
     * 默认采集模式。
     *
     * @return 默认采集模式值
     */
    public static String defaultValue() {
        return RSS.value;
    }

    /**
     * 返回允许写入渠道表的采集模式。
     *
     * @return 采集模式列表
     */
    public static List<String> allowedValues() {
        return Arrays.stream(values()).map(HotspotCollectModeEnum::getValue).toList();
    }

    /**
     * 判断采集模式是否允许。
     *
     * @param value 采集模式
     * @return 是否允许
     */
    public static boolean isAllowedValue(String value) {
        return Arrays.stream(values()).anyMatch(item -> item.value.equals(normalize(value)));
    }

    /**
     * 归一化采集模式。
     *
     * @param value 采集模式
     * @return rss
     */
    public static String normalize(String value) {
        String mode = value == null ? "" : value.trim().toLowerCase();
        return mode;
    }

    /**
     * 判断是否为 RSS 采集模式。
     *
     * @param value 采集模式
     * @return 是否为 RSS
     */
    public static boolean isRssValue(String value) {
        return RSS.value.equals(normalize(value));
    }

}
