package com.pip.studio.module.content.model.dto;

import java.util.List;

/** 精确定稿的有界推荐信号；不携带正文全文、来源原文或可变 Brief。 */
public record ContentRecommendationSignalsDTO(
        String contentType,
        String title,
        String summary,
        String bodyExcerpt,
        String audience,
        String writingStyle,
        List<String> targetTopics) {
    public ContentRecommendationSignalsDTO {
        targetTopics = targetTopics == null ? List.of() : List.copyOf(targetTopics);
    }
}
