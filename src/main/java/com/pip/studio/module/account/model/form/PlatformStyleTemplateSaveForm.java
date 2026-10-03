package com.pip.studio.module.account.model.form;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;

/** 平台样式模板版本维护参数；模板正文使用受限 JSON，不执行任意脚本。 */
public record PlatformStyleTemplateSaveForm(
        @NotBlank @Size(max = 64) String platformKey,
        @NotBlank @Size(max = 128) String sceneKey,
        @NotNull @Schema(description = "成品形式") CreationContentTypeEnum contentType,
        @NotBlank @Size(max = 128) String templateKey,
        @Positive Integer templateVersion,
        @NotBlank @Size(max = 65536) String schemaJson,
        @Size(max = 65536) String previewJson,
        @NotBlank @Size(max = 128) String adapterKey,
        @Positive Integer minAdapterVersion,
        @Positive Integer maxAdapterVersion,
        @NotBlank @Size(max = 32) String status,
        Long templateId,
        Long expectedVersion,
        @NotBlank @Size(max = 500) String reason
) {}
