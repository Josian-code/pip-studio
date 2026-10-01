package com.pip.studio.module.content.model.dto;

/** 单图准备的原工作稿基线和目标；模型与报价不来自HTTP。 */
public record ContentImageEditSelectionDTO(Long contentItemId, Long contentBodyId,
        Long expectedItemVersion, Long expectedBodyVersion, String expectedBodyHash,
        ContentImageEditTargetDTO target) {
}
