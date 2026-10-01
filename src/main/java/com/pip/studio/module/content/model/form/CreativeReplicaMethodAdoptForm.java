package com.pip.studio.module.content.model.form;

import com.pip.studio.common.enums.ReplicaMethodModeEnum;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 用户查看来源后采用自己的方法或明确跳过收费分析。 */
public record CreativeReplicaMethodAdoptForm(
        @NotNull @Positive Long workspaceId,
        @NotNull @Positive Long briefId,
        @NotNull @PositiveOrZero Long expectedVersion,
        @NotNull @Positive Long sourceSnapshotId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") String sourceSnapshotHash,
        @NotNull ReplicaMethodModeEnum mode,
        @Size(max = 4000) String method) {
}
