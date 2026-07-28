package com.pip.studio.module.inspiration.model.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 归一化热点主来源上下文。
 *
 * @param channelItemId      主渠道内容事实 ID
 * @param channelItemKey     主渠道内容稳定 key
 * @param canonicalUrl       规范内容 URL
 * @param sourceUrl          来源原始 URL
 * @param coverSourceUrl     来源封面 URL
 * @param coverStorageKey    封面对象存储 key
 * @param contentLanguage    内容语言
 * @param publishedTime      来源发布时间
 * @param currentRankNo      当前渠道排名
 * @param currentRawHeatText 当前来源热度文本
 * @param currentRawHeatValue 当前来源热度数值
 * @param channelId          主渠道 ID
 * @param channelKey         主渠道稳定 key
 * @param channelName        主渠道名称
 * @param regionOverride     渠道区域覆盖值
 * @param languageOverride   渠道语言覆盖值
 * @param platformId         平台 ID
 * @param platformKey        平台稳定 key
 * @param platformName       平台名称
 * @param platformType       平台类型
 * @param defaultRegion      平台默认区域
 * @param defaultLanguage    平台默认语言
 */
public record HotspotSourceContext(
        Long channelItemId,
        String channelItemKey,
        String canonicalUrl,
        String sourceUrl,
        String coverSourceUrl,
        String coverStorageKey,
        String contentLanguage,
        LocalDateTime publishedTime,
        Integer currentRankNo,
        String currentRawHeatText,
        BigDecimal currentRawHeatValue,
        Long channelId,
        String channelKey,
        String channelName,
        String regionOverride,
        String languageOverride,
        Long platformId,
        String platformKey,
        String platformName,
        String platformType,
        String defaultRegion,
        String defaultLanguage
) {

    /**
     * 返回空来源上下文。
     *
     * @return 空来源上下文
     */
    public static HotspotSourceContext empty() {
        return new HotspotSourceContext(
                null,
                "",
                "",
                "",
                "",
                "",
                "",
                null,
                null,
                "",
                null,
                null,
                "",
                "",
                "",
                "",
                null,
                "",
                "",
                "",
                "",
                ""
        );
    }
}
