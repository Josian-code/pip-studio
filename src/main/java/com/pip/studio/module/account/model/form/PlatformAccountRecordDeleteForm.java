package com.pip.studio.module.account.model.form;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 删除记录并在同一事务替换或清除共享默认；不删除已有发布历史。 */
public record PlatformAccountRecordDeleteForm(@NotNull @Positive Long workspaceId, @NotNull @Positive Long accountId,
        @NotNull @PositiveOrZero Long expectedVersion, @Positive Long replacementDefaultAccountId) {}
