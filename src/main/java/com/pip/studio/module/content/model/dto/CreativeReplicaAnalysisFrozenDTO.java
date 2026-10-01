package com.pip.studio.module.content.model.dto;

/** 仅在 content Owner 内传递冻结分析；不可直接作为 HTTP 响应或 Job 输入。 */
public record CreativeReplicaAnalysisFrozenDTO(Long id, String inputHash, CreativeReplicaAnalysisInputDTO input) {
    @Override public String toString() {
        return "CreativeReplicaAnalysisFrozenDTO[id=" + id + "]";
    }
}
