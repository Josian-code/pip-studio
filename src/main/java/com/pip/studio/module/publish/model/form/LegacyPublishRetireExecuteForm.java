package com.pip.studio.module.publish.model.form;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 只执行本人已确认的原停用意图，不接受新目标或新载荷。 */
public record LegacyPublishRetireExecuteForm(
        @NotNull @Positive Long workspaceId, @NotNull @Positive Long commandId
) {
}
