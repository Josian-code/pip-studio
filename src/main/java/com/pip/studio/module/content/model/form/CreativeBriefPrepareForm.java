package com.pip.studio.module.content.model.form;

import com.pip.studio.common.enums.CreationModelSourceEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 生成准备只引用已保存草稿，不接受客户端自报画像、证据、价格或实际 Prompt。 */
public record CreativeBriefPrepareForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "已保存草稿 ID") Long briefId,
        @NotNull @PositiveOrZero @Schema(description = "当前草稿头 CAS 版本") Long expectedVersion,
        @Schema(description = "模型来源，省略使用 managed；尚未支持的自带冻结明确拒绝，不自动回退")
        CreationModelSourceEnum modelSource,
        @Positive @Schema(description = "仅 workspace 来源允许的明确模型 Profile ID；目前新冻结尚未支持")
        Long workspaceProfileId) {
}
