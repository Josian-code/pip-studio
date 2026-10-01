package com.pip.studio.module.inspiration.model.dto;

/** 账号画像到公开热点的只读建议；热点来源类型不限制成品形式。 */
public record CreationHotspotSuggestionDTO(Long hotspotItemId, String title, String source, String reason) {
}
