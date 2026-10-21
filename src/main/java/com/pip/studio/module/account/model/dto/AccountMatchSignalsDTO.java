package com.pip.studio.module.account.model.dto;

import java.util.List;

/** 账号匹配所需的有界字面信号，不包含作品、Brief 或平台资格。 */
public record AccountMatchSignalsDTO(
        String title,
        String summary,
        String bodyExcerpt,
        String audience,
        String writingStyle,
        List<String> targetTopics) {
    public AccountMatchSignalsDTO {
        title = title == null ? "" : title;
        summary = summary == null ? "" : summary;
        bodyExcerpt = bodyExcerpt == null ? "" : bodyExcerpt;
        targetTopics = targetTopics == null ? List.of() : List.copyOf(targetTopics);
    }
}
