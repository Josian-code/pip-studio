package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

/** 只保存现有微信文章和贴图消费者的软偏好，不授予授权或自动发送权限。 */
public record AccountScenePreferenceSaveForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "明确账号 ID") Long accountId,
        @NotNull @Positive @Schema(description = "读取时的身份业务版本") Integer expectedIdentityVersion,
        @PositiveOrZero @Schema(description = "偏好行 CAS 版本，无记录时为空") Long expectedVersion,
        @NotBlank @Size(max = 128) @Schema(description = "文章排版主题") String defaultTheme,
        @NotNull @Min(1) @Max(9) @Schema(description = "贴图默认张数，1 至 9") Integer stickerDefaultImageCount,
        @NotBlank @Pattern(regexp = "[0-9]{3,4}:[0-9]{3,4}") @Schema(description = "贴图默认画布宽高，像素") String stickerDefaultRatio,
        @NotNull @Min(30) @Max(1000) @Schema(description = "贴图文案字数偏好，30 至 1000") Integer stickerDefaultCaptionWords,
        @Size(max = 8000) @Schema(description = "贴图长期说明，可空") String stickerNotes
) {
}
