package com.pip.studio.module.content.model.dto;

/** 独立待审阅编辑候选；不属于生成正文候选或发布包。 */
public record ContentEditCandidateDTO(
        Long candidateId,
        Long editInputId,
        Long jobId,
        String documentHash,
        ContentDocumentDTO document,
        Long adoptedBodyId) {
}
