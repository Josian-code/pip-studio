package com.pip.studio.module.content.model.form;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 原复刻草稿的一次独立分析准备；不接受模型输入或费用。 */
public record CreativeReplicaAnalysisPrepareForm(
        @NotNull @Positive Long workspaceId,
        @NotNull @Positive Long briefId,
        @NotNull @PositiveOrZero Long expectedVersion,
        @NotNull @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}") String requestId) {
}
