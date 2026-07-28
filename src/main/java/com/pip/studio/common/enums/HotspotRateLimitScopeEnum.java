package com.pip.studio.common.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;

/**
 * 热点刷新限流 scope 词表。用于刷新提交响应中的 rateLimitedSources.scope。
 */
@Getter
public enum HotspotRateLimitScopeEnum {

    /**
     * Workspace 全局刷新提交限流。
     */
    WORKSPACE_REFRESH("workspace_refresh", "全局刷新"),
    /**
     * 单来源刷新提交限流。
     */
    SOURCE_REFRESH("source_refresh", "单来源刷新"),
    /**
     * 热点采集全局并发。
     */
    REFRESH_GLOBAL_CONCURRENCY("refresh_global_concurrency", "采集全局并发"),
    /**
     * 热点采集平台并发。
     */
    REFRESH_PLATFORM_CONCURRENCY("refresh_platform_concurrency", "采集平台并发"),
    /**
     * 热点采集域名并发。
     */
    REFRESH_DOMAIN_CONCURRENCY("refresh_domain_concurrency", "采集域名并发"),
    /**
     * 热点采集代理出口并发。
     */
    REFRESH_PROXY_EXIT_CONCURRENCY("refresh_proxy_exit_concurrency", "采集代理出口并发"),
    /**
     * 热点采集 Bridge 实例并发。
     */
    REFRESH_BRIDGE_CONCURRENCY("refresh_bridge_concurrency", "采集 Bridge 并发"),
    /**
     * 热点采集 adapter profile 并发。
     */
    REFRESH_ADAPTER_CONCURRENCY("refresh_adapter_concurrency", "采集 adapter 并发");

    /**
     * scope 值。
     */
    private final String value;
    /**
     * 中文描述。
     */
    private final String desc;

    HotspotRateLimitScopeEnum(String value, String desc) {
        this.value = value;
        this.desc = desc;
    }

    /**
     * 返回刷新限流 scope 完整词表。
     *
     * @return scope 值列表
     */
    public static List<String> allowedValues() {
        return Arrays.stream(values()).map(HotspotRateLimitScopeEnum::getValue).toList();
    }

    /**
     * 规范刷新限流 scope，非法值回落到调用方默认值；默认值仍非法时回落全局刷新。
     *
     * @param value    原始 scope
     * @param fallback 回落 scope
     * @return 规范 scope 值
     */
    public static String normalizeOrDefault(String value, String fallback) {
        String scope = clean(value);
        if (isAllowedValue(scope)) {
            return scope;
        }
        String fallbackScope = clean(fallback);
        return isAllowedValue(fallbackScope) ? fallbackScope : WORKSPACE_REFRESH.value;
    }

    /**
     * 判断是否为合法 scope。
     *
     * @param value 原始 scope
     * @return 是否合法
     */
    public static boolean isAllowedValue(String value) {
        String scope = clean(value);
        return Arrays.stream(values()).anyMatch(item -> item.value.equals(scope));
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
