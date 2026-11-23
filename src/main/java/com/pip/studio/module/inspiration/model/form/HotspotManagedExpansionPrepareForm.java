package com.pip.studio.module.inspiration.model.form;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 热点托管发散的原请求；正文和画像必须由服务端读取。 */
public record HotspotManagedExpansionPrepareForm(
        @NotNull @Positive @Schema(description = "明确 Workspace") Long workspaceId,
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")
        @Schema(description = "原准备请求 UUID，重试使用原键") String requestId,
        @NotNull @Positive @Schema(description = "归一热点 ID") Long hotspotItemId,
        @NotNull @Schema(description = "social/general") CreationModeEnum creationMode,
        @Positive @Schema(description = "社交模式的目标账号") Long accountId,
        @Positive @Schema(description = "账号身份版本") Integer expectedIdentityVersion,
        @PositiveOrZero @Schema(description = "账号画像版本") Integer expectedProfileVersion,
        @NotNull @Schema(description = "目标形式只影响方向表达") CreationContentTypeEnum contentType,
        @Size(max = 2000) @Schema(description = "本次临时要求") String userRequirements,
        @Valid @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "创作页本次输入，服务端计算实际画像与要求") CreativeBriefInputDTO creationInput
) {
}
