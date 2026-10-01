package com.pip.studio.module.content.model.dto;

/** 原贴图规划的只读作品定位；数量最多报告两条，零条不证明未执行。 */
public record LegacyStickerPlanEvidenceDTO(Long contentItemId, int candidateCountAtLeast) {
}
