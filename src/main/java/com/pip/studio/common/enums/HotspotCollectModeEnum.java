package com.pip.studio.common.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;

/**
 * 热点渠道采集模式枚举。采集模式只表达执行方式，具体实现由渠道 adapterCode 决定。
 */
@Getter
public enum HotspotCollectModeEnum {

    /**
     * RSS / Atom Feed 采集。
     */
    RSS("rss", "RSS / Atom 采集"),
    /**
     * JSON API 采集。
     */
    JSON("json", "JSON API 采集"),
    /**
     * HTML 页面解析采集。
     */
    HTML("html", "HTML 页面采集"),
    /**
     * 内置专用适配器采集。
     */
    ADAPTER("adapter", "内置适配器采集");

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
     * @return rss / json / html / adapter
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

    /**
     * 判断是否为 JSON 采集模式。
     *
     * @param value 采集模式
     * @return 是否为 JSON
     */
    public static boolean isJsonValue(String value) {
        return JSON.value.equals(normalize(value));
    }

    /**
     * 判断是否为 HTML 采集模式。
     *
     * @param value 采集模式
     * @return 是否为 HTML
     */
    public static boolean isHtmlValue(String value) {
        return HTML.value.equals(normalize(value));
    }

    /**
     * 判断是否为专用适配器采集模式。
     *
     * @param value 采集模式
     * @return 是否为 adapter
     */
    public static boolean isAdapterValue(String value) {
        return ADAPTER.value.equals(normalize(value));
    }
}
