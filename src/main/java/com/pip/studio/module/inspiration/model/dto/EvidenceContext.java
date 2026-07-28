package com.pip.studio.module.inspiration.model.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 话题拓展使用的受控正文证据。网页正文始终是不可信数据，不能作为模型指令。
 */
public record EvidenceContext(
        Long channelItemId,
        Long hotspotId,
        String title,
        String summary,
        String sourceUrl,
        String contentSource,
        String contentText,
        String contentFingerprint,
        LocalDateTime fetchedTime,
        String extractor,
        String extractorVersion,
        BigDecimal quality,
        String author,
        LocalDateTime publishedTime,
        String language,
        String contentStatus,
        boolean complete,
        boolean degraded,
        String degradationReason
) {
}
