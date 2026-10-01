package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 原始 JSON 由专用严格解析器读取，避免 MVC 先丢弃未知字段或重复键。 */
public record PlatformConfigPreviewForm(
        @NotBlank @Size(max = 1048576)
        @Schema(description = "原始配置包 JSON；另有 1 MiB UTF-8 字节上限") String packageJson
) {}
