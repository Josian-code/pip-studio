package com.pip.studio.module.inspiration.model.dto;

/**
 * 灵感媒体稳定来源事实。播放地址和播放模式由运行时解析器生成，不写入数据库。
 */
public record InspirationMediaDTO(
        String mediaKey,
        String type,
        String sourceUrl,
        String posterUrl,
        String pageUrl,
        String source,
        String mimeType,
        String title,
        long sizeBytes,
        long durationSeconds,
        int width,
        int height,
        String provider,
        String providerMediaId
) {
}
