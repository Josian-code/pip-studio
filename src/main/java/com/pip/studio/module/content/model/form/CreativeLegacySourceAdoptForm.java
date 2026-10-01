package com.pip.studio.module.content.model.form;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.module.content.model.dto.CreativeRequirementsDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 旧正文作为新创作资料的唯一写意图；原正文身份和 Hash 必须来自预览审阅。 */
public record CreativeLegacySourceAdoptForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "原历史作品 ID") Long sourceContentItemId,
        @NotNull @Positive @Schema(description = "原历史主正文 ID，不允许自动选择 latest") Long sourceBodyId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "已审阅的原正文摘要") String expectedSourceHash,
        @NotNull @Schema(description = "social/general") CreationModeEnum creationMode,
        @Positive @Schema(description = "社交模式选择的账号") Long accountId,
        @Pattern(regexp = "[a-z][a-z0-9_.-]{1,127}") @Schema(description = "社交模式的实际场景") String sceneKey,
        @Positive @Schema(description = "所选账号身份版本") Integer expectedIdentityVersion,
        @PositiveOrZero @Schema(description = "所选账号画像版本") Integer expectedProfileVersion,
        @NotNull @Schema(description = "目标形式，与旧稿形式独立") CreationContentTypeEnum contentType,
        @Pattern(regexp = "[a-zA-Z][a-zA-Z0-9_.-]{0,63}") @Schema(description = "目标表现子型") String presentationSubtype,
        @Valid @Schema(description = "本次创作条件，不改账号画像") CreativeRequirementsDTO requirements,
        @NotNull @Pattern(regexp = "[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")
        @Schema(description = "永久采用请求键，失响应以原键只读恢复") String requestId) {
}
