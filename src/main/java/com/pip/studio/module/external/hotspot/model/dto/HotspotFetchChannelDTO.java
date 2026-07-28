package com.pip.studio.module.external.hotspot.model.dto;

/**
 * 热点第三方协议请求参数。
 *
 * @param sourceKey      请求来源标识，仅用于调用关联和诊断
 * @param sourceName     第三方来源名称
 * @param collectMode    外部协议提示，例如 rss / json / html
 * @param homeUrl        第三方来源主页
 * @param rawConfigJson  第三方请求和解析配置
 * @param sourceTimezone 第三方来源时区，用于时间字段解析
 * @param trustedPrivateNetworkOrigin 系统运行时注入的可信内网 Provider Origin，不允许来自持久化渠道配置
 * @param trustedProviderResponseTimeoutMillis 可信 Provider 响应超时，普通来源为 0
 * @param trustedProviderRequestTimeoutMillis 可信 Provider 请求总截止时间，普通来源为 0
 */
public record HotspotFetchChannelDTO(
        String sourceKey,
        String sourceName,
        String collectMode,
        String homeUrl,
        String rawConfigJson,
        String sourceTimezone,
        String trustedPrivateNetworkOrigin,
        int trustedProviderResponseTimeoutMillis,
        int trustedProviderRequestTimeoutMillis
) {

    public HotspotFetchChannelDTO(String sourceKey) {
        this(sourceKey, "", "", "", "{}", "", "", 0, 0);
    }

    public HotspotFetchChannelDTO(
            String sourceKey,
            String sourceName,
            String collectMode,
            String homeUrl,
            String rawConfigJson
    ) {
        this(sourceKey, sourceName, collectMode, homeUrl, rawConfigJson, "", "", 0, 0);
    }

    public HotspotFetchChannelDTO(
            String sourceKey,
            String sourceName,
            String collectMode,
            String homeUrl,
            String rawConfigJson,
            String sourceTimezone
    ) {
        this(sourceKey, sourceName, collectMode, homeUrl, rawConfigJson, sourceTimezone, "", 0, 0);
    }

    public HotspotFetchChannelDTO(
            String sourceKey,
            String sourceName,
            String collectMode,
            String homeUrl,
            String rawConfigJson,
            String sourceTimezone,
            String trustedPrivateNetworkOrigin
    ) {
        this(
                sourceKey,
                sourceName,
                collectMode,
                homeUrl,
                rawConfigJson,
                sourceTimezone,
                trustedPrivateNetworkOrigin,
                0,
                0
        );
    }
}
