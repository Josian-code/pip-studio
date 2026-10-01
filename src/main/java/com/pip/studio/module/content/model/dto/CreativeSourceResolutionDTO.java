package com.pip.studio.module.content.model.dto;

/** 来源 Job 的结果定位；completed 表示证据已保存，不保证每条来源均可读或生成就绪。 */
public record CreativeSourceResolutionDTO(Long jobId, String status, Long briefId, Long briefVersion,
        Long snapshotId, String snapshotHash, String errorCode, String message) {
}
