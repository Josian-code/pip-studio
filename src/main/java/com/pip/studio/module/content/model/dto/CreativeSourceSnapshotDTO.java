package com.pip.studio.module.content.model.dto;

import java.util.List;

/**
 * 精确 Brief 头版本下的一批不可变来源证据；不是可执行 BriefVersion 或生成授权。
 *
 * @param snapshotId 来源快照 ID
 * @param workspaceId 所属空间
 * @param briefId 草稿 ID
 * @param briefVersion 读取时的头 CAS 版本
 * @param jobId 产生此快照的唯一 Job
 * @param sourceInputHash 原有序来源引用摘要
 * @param snapshotHash 包含实际证据、时间和解析器版本的摘要
 * @param readerVersion 读取器语义版本
 * @param sources 实际已持久化的证据，允许零来源独立创作
 */
public record CreativeSourceSnapshotDTO(Long snapshotId, Long workspaceId, Long briefId, Long briefVersion,
        Long jobId, String sourceInputHash, String snapshotHash, String readerVersion,
        List<CreativeSourceEvidenceDTO> sources, List<CreativeSourceFactDTO> facts,
        List<CreativeSourceConflictDTO> conflicts) {
    /**
     * 兼容没有事实和冲突列表的历史内部调用；新代码应显式传入两类解析结果。
     */
    public CreativeSourceSnapshotDTO(Long snapshotId, Long workspaceId, Long briefId, Long briefVersion,
            Long jobId, String sourceInputHash, String snapshotHash, String readerVersion,
            List<CreativeSourceEvidenceDTO> sources) {
        this(snapshotId, workspaceId, briefId, briefVersion, jobId, sourceInputHash, snapshotHash, readerVersion,
                sources, List.of(), List.of());
    }

    public CreativeSourceSnapshotDTO {
        sources = sources == null ? List.of() : List.copyOf(sources);
        facts = facts == null ? List.of() : List.copyOf(facts);
        conflicts = conflicts == null ? List.of() : List.copyOf(conflicts);
    }
    @Override
    public String toString() {
        return "CreativeSourceSnapshotDTO[snapshotId=" + snapshotId + "]";
    }
}
