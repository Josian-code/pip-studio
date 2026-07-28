package com.pip.studio.module.operation.model.dto;

import java.time.LocalDateTime;

/**
 * 跨模块使用的运营上下文快照引用。
 *
 * @param operatingBriefSnapshotId 运营上下文快照 ID
 * @param workspaceId              所属工作空间 ID
 * @param platformAccountId        平台账号 ID
 * @param sourceType               来源类型
 * @param sourceRefId              来源引用 ID
 * @param accountName              账号名称
 * @param briefJson                快照 JSON
 * @param sourceHash               来源哈希
 * @param snapshotReason           快照原因
 * @param status                   状态
 * @param traceId                  追踪 ID
 * @param createTime               创建时间
 * @param updateTime               更新时间
 */
public record OperatingBriefSnapshotRefDTO(
        Long operatingBriefSnapshotId,
        Long workspaceId,
        Long platformAccountId,
        String sourceType,
        Long sourceRefId,
        String accountName,
        String briefJson,
        String sourceHash,
        String snapshotReason,
        String status,
        String traceId,
        LocalDateTime createTime,
        LocalDateTime updateTime
) {
}
