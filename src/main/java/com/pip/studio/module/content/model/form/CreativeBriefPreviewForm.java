package com.pip.studio.module.content.model.form;

import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 预览当前输入的画像合并和缺口；不创建草稿或生成任务。 */
public record CreativeBriefPreviewForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @Positive @Schema(description = "选择账号时必填的身份版本") Integer expectedIdentityVersion,
        @PositiveOrZero @Schema(description = "选择账号时必填的画像版本") Integer expectedProfileVersion,
        @NotNull @Valid @Schema(description = "需要预览的完整输入") CreativeBriefInputDTO input) {
}
