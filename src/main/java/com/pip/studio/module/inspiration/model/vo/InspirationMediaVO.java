package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 灵感媒体 API 契约，包含稳定来源事实和运行时播放能力。
 */
@Value
@Builder(toBuilder = true)
@Schema(name = "InspirationMediaVO", description = "灵感媒体及运行时播放能力")
public class InspirationMediaVO {

    String mediaKey;
    String type;
    String sourceUrl;
    String posterUrl;
    String pageUrl;
    String source;
    String mimeType;
    String title;
    Long sizeBytes;
    Long durationSeconds;
    Integer width;
    Integer height;
    String provider;
    String providerMediaId;
    String playbackMode;
    String playbackUrl;
    LocalDateTime playbackExpiresAt;
    Boolean playbackAvailable;
    String playbackReason;
}
