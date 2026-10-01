package com.pip.studio.module.content.model.dto;

/** 只供内容 Owner 的确认和 Worker 引用；不向 HTTP 返回原文或模型提示词。 */
public record ContentEditInputSnapshotDTO(Long inputId, String inputHash, Long commandId,
                                          ContentEditFrozenInputDTO input) {
    @Override
    public String toString() {
        return "ContentEditInputSnapshotDTO[inputId=" + inputId + "]";
    }
}
