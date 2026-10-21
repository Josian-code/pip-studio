package com.pip.studio.module.account.model.form;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 明确设置或清除空间共享默认；个人当前选中账号由前台Feature状态维护。 */
public record WorkspaceDefaultAccountSaveForm(@NotNull @Positive Long workspaceId, @Positive Long accountId,
        @Positive Long expectedDefaultAccountId) {}
