package com.pip.studio.module.content.model.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 删除用户刚确认的目录记录；时间戳原样回传，拒绝删除确认后变化的内容。 */
public record CreativeRecordDeleteForm(
        @NotNull @Positive Long workspaceId,
        @NotBlank String kind,
        @NotNull @Positive Long recordId,
        @NotNull @Positive Long briefId,
        @NotBlank @Size(max = 26) String expectedUpdatedAt,
        @NotNull @Positive Long commandId) {
}
