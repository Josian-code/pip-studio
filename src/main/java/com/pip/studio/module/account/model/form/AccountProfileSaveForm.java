package com.pip.studio.module.account.model.form;

import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 独立保存长期画像，临时创作约束不得经本接口隐式写回。 */
public record AccountProfileSaveForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "明确账号 ID") Long accountId,
        @NotNull @Positive @Schema(description = "打开编辑时的账号身份业务版本") Integer expectedIdentityVersion,
        @NotNull @PositiveOrZero @Schema(description = "打开编辑时的画像版本；无画像为 0") Integer expectedProfileVersion,
        @NotNull @Positive @Schema(description = "画像格式：1 保留媒介模块，2/3 保存画像与媒介模块；创作默认始终由独立接口维护") Integer schemaVersion,
        @NotNull @Valid @Schema(description = "完整画像表单；空值表示清除该项偏好") AccountProfileSpecDTO profile
) {
}
