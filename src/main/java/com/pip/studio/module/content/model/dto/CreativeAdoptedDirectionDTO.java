package com.pip.studio.module.content.model.dto;

import java.util.List;

/** 已采用的灵感来源或 AI 方向；直接选用时允许没有会话和创作角度，不冒充 AI 发散结果。 */
public record CreativeAdoptedDirectionDTO(String requestId, String sessionId, Long candidateId,
        String angleTitle, String coreViewpoint, String audienceHint, String approach,
        List<String> outline, List<String> referenceLinks, List<String> riskNotes, String adoptedAngle) {
    public CreativeAdoptedDirectionDTO {
        outline = outline == null ? List.of() : List.copyOf(outline);
        referenceLinks = referenceLinks == null ? List.of() : List.copyOf(referenceLinks);
        riskNotes = riskNotes == null ? List.of() : List.copyOf(riskNotes);
    }
}
