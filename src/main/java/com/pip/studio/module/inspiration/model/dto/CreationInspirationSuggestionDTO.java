package com.pip.studio.module.inspiration.model.dto;

/** 本人订阅灵感与明确账号画像的只读匹配结果，不代表来源全文已读取。 */
public record CreationInspirationSuggestionDTO(Long itemId, String channelName, String inspirationType,
        String title, String reason) {
}
