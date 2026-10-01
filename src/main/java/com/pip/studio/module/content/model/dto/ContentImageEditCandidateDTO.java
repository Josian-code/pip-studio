package com.pip.studio.module.content.model.dto;

/** 原单图任务的完整候选与唯一采用回执；生成图片不等于工作稿已经变化。 */
public record ContentImageEditCandidateDTO(Long candidateId, Long editInputId, Long jobId,
        Long generatedAssetId, String documentHash, ContentDocumentDTO document, Long adoptedBodyId) {
    @Override
    public String toString() {
        return "ContentImageEditCandidateDTO[candidateId=" + candidateId + "]";
    }
}
