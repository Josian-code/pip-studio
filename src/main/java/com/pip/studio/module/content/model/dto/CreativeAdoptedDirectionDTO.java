package com.pip.studio.module.content.model.dto;

import java.util.List;

/** 已采用的一条 AI 方向；来源事实、用户最终方向与 AI 建议仍分别表达。 */
public record CreativeAdoptedDirectionDTO(String requestId, String sessionId, Long candidateId,
        String angleTitle, String coreViewpoint, String audienceHint, String approach,
        List<String> outline, List<String> referenceLinks, List<String> riskNotes, String adoptedAngle) {
    public CreativeAdoptedDirectionDTO {
        outline = outline == null ? List.of() : List.copyOf(outline);
        referenceLinks = referenceLinks == null ? List.of() : List.copyOf(referenceLinks);
        riskNotes = riskNotes == null ? List.of() : List.copyOf(riskNotes);
    }
}
