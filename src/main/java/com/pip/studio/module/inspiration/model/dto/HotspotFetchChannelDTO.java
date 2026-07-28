package com.pip.studio.module.inspiration.model.dto;

/**
 * 热点渠道采集业务参数。
 *
 * @param sourceKey     外部抓取来源标识
 * @param sourceName    渠道展示名
 * @param collectMode   采集模式
 * @param homeUrl       来源主页
 * @param rawConfigJson 渠道原始配置 JSON
 * @param platformKey   平台 key
 * @param boardKey      榜单 key
 * @param collectionMode 采集模式
 * @param timeWindow    榜单时间窗
 * @param region        区域
 * @param language      语言
 * @param mediaType     内容形态
 * @param sourceTopN    渠道榜单 TopN
 * @param sourceTimezone 渠道时区
 * @param channelId     渠道业务主键
 * @param sourceKind    真实来源类型：rss / json / html / custom
 * @param hotlistEnabled 是否具备热榜能力
 * @param subscriptionEnabled 是否具备订阅能力
 * @param inspirationType 抓取上下文类型，热榜为 hotlist，订阅流通常为空并由内容本身识别
 */
public record HotspotFetchChannelDTO(
        String sourceKey,
        String sourceName,
        String collectMode,
        String homeUrl,
        String rawConfigJson,
        String platformKey,
        String boardKey,
        String collectionMode,
        String timeWindow,
        String region,
        String language,
        String mediaType,
        Integer sourceTopN,
        String sourceTimezone,
        Long channelId,
        String sourceKind,
        boolean hotlistEnabled,
        boolean subscriptionEnabled,
        String inspirationType
) {

    public HotspotFetchChannelDTO(String sourceKey) {
        this(sourceKey, "", "", "", "{}");
    }

    public HotspotFetchChannelDTO(String sourceKey, String sourceName, String collectMode, String homeUrl, String rawConfigJson) {
        this(sourceKey, sourceName, collectMode, homeUrl, rawConfigJson, "", "", "", "", "", "", "", null, "");
    }

    public HotspotFetchChannelDTO(
            String sourceKey,
            String sourceName,
            String collectMode,
            String homeUrl,
            String rawConfigJson,
            String platformKey,
            String boardKey,
            String collectionMode,
            String timeWindow,
            String region,
            String language,
            String mediaType,
            Integer sourceTopN,
            String sourceTimezone
    ) {
        this(
                sourceKey,
                sourceName,
                collectMode,
                homeUrl,
                rawConfigJson,
                platformKey,
                boardKey,
                collectionMode,
                timeWindow,
                region,
                language,
                mediaType,
                sourceTopN,
                sourceTimezone,
                null,
                "",
                false,
                false,
                ""
        );
    }

}
