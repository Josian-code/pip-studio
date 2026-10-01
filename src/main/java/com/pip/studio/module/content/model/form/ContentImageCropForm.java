package com.pip.studio.module.content.model.form;

import com.pip.studio.module.content.model.dto.ContentImageEditTargetDTO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 内容工作区的确定性裁切请求；不调用模型，不接受对象存储地址。 */
public record ContentImageCropForm(
        @NotNull @Positive Long workspaceId,
        @NotNull @Positive Long contentItemId,
        @NotNull @Positive Long contentBodyId,
        @NotNull @PositiveOrZero Long expectedItemVersion,
        @NotNull @PositiveOrZero Long expectedBodyVersion,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") String expectedBodyHash,
        @NotNull @Valid ContentImageEditTargetDTO target,
        @NotNull @PositiveOrZero @Max(16000000) Integer x,
        @NotNull @PositiveOrZero @Max(16000000) Integer y,
        @NotNull @Positive @Max(16000000) Integer width,
        @NotNull @Positive @Max(16000000) Integer height,
        @NotNull @Pattern(regexp = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}") String requestId) {
}
