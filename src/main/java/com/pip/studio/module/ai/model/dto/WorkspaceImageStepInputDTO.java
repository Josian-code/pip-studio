package com.pip.studio.module.ai.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

/** 自带图片模型的冻结条件；凭据只在执行时按原空间及配置版本读取。 */
public record WorkspaceImageStepInputDTO(
        @NotNull @Min(1) @Max(1) @Schema(description = "空间图片步骤格式版本") Integer schemaVersion,
        @NotNull @Schema(description = "原空间默认图片配置的无秘密身份") ModelSelectionPreviewDTO model,
        @NotBlank @Size(max = 200000) @Schema(description = "冻结提示词，不写日志") String prompt,
        @NotBlank @Pattern(regexp = "[1-9][0-9]{0,4}x[1-9][0-9]{0,4}")
        @Schema(description = "用户确认的明确图片宽高") String size) {
    @Override public String toString() {
        return "WorkspaceImageStepInputDTO[modelId=" + (model == null ? null : model.configurationId()) + "]";
    }
}
