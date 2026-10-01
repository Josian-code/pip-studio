package com.pip.studio.module.execution.model.dto;

/** 交接产物的受控内部引用；JSON 不得进入日志，HTTP 由发布 Owner 转换。 */
public record JobHandoffArtifactRefDTO(Long artifactId, Long jobId, Long commandId,
        String checksum, String payloadJson) {
    @Override
    public String toString() {
        return "JobHandoffArtifactRefDTO[artifactId=" + artifactId + ", jobId=" + jobId + "]";
    }
}
