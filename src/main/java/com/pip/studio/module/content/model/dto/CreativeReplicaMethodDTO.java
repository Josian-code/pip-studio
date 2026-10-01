package com.pip.studio.module.content.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.common.enums.ReplicaMethodModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 仅由 content Owner 确认的复刻方法；不能把用户方法或跳过标为 AI 分析。 */
public record CreativeReplicaMethodDTO(
        @NotNull ReplicaMethodModeEnum mode,
        @Size(max = 4000) @Schema(description = "用户确认的原创组织方法；跳过时为空") String method,
        @NotNull @Positive Long sourceSnapshotId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") String sourceSnapshotHash,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") String contextHash,
        @Positive @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "仅 AI 审阅采用时有值的服务端候选 ID") Long analysisCandidateId) {
    /** 历史 user/skip 构造与 JSON 保持原样；AI 引用只能由分析 Owner 提供。 */
    public CreativeReplicaMethodDTO(ReplicaMethodModeEnum mode, String method, Long sourceSnapshotId,
            String sourceSnapshotHash, String contextHash) {
        this(mode, method, sourceSnapshotId, sourceSnapshotHash, contextHash, null);
    }
}
