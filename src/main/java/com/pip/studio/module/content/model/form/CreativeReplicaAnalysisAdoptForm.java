package com.pip.studio.module.content.model.form;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 用户审阅已完成候选后修改并采用自己的原创方法；候选归属由服务端核对。 */
public record CreativeReplicaAnalysisAdoptForm(
        @NotNull @Positive Long workspaceId,
        @NotNull @Positive Long briefId,
        @NotNull @PositiveOrZero Long expectedVersion,
        @NotNull @Positive Long commandId,
        @NotNull @Positive Long candidateId,
        @NotNull @Positive Long sourceSnapshotId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") String sourceSnapshotHash,
        @NotNull @Size(min = 1, max = 4000) String method) {
}
