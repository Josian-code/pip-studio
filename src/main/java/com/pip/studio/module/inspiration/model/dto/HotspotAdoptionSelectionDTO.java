package com.pip.studio.module.inspiration.model.dto;

import java.util.List;

/** 已由 inspiration 核实的原始热点及可选临时方向，不等于内容使用权。 */
public record HotspotAdoptionSelectionDTO(Long hotspotItemId, Long channelItemId, String sourceTitle,
        String sessionId, Long candidateId, String angleTitle, String coreViewpoint,
        List<String> outline, List<String> referenceLinks, List<String> riskNotes,
        String audienceHint, String approach) {
}
