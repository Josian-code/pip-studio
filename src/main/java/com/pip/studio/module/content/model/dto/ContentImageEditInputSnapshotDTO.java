package com.pip.studio.module.content.model.dto;

/** 已严格校验的原冻结输入；仅在内容服务边界传输，不投影全文到任务或日志。 */
public record ContentImageEditInputSnapshotDTO(Long inputId, String requestId, String requestHash,
        String inputHash, Long commandId, ContentImageEditFrozenInputDTO input) {
    @Override
    public String toString() {
        return "ContentImageEditInputSnapshotDTO[inputId=" + inputId + "]";
    }
}
