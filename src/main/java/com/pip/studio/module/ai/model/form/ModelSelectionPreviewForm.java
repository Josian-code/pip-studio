package com.pip.studio.module.ai.model.form;

import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.CreationModelSourceEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 创建输入的模型来源预检；省略来源选择系统托管，不猜测激活账号或默认空间。 */
public record ModelSelectionPreviewForm(
        @NotNull @Positive @Schema(description = "明确工作空间 ID") Long workspaceId,
        @NotNull @Schema(description = "strategy/executor/image") CreationModelRoleEnum role,
        @Schema(description = "managed/workspace；省略使用 managed，不回退自带配置") CreationModelSourceEnum source,
        @Positive @Schema(description = "仅 workspace 来源必填的当前空间 Profile 数据库 ID") Long workspaceProfileId) {
}
