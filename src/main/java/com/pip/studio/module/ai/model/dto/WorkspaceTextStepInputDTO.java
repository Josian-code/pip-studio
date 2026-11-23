package com.pip.studio.module.ai.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

/** 自带文本模型的原调用条件；配置只保存无秘密身份，执行时精确读取同版本凭据。 */
public record WorkspaceTextStepInputDTO(
        @NotNull @Min(1) @Max(1) @Schema(description = "自带文本输入格式版本") Integer schemaVersion,
        @NotNull @Schema(description = "冻结的空间模型无秘密身份，不是托管策略或价格") ModelSelectionPreviewDTO model,
        @NotNull @Size(max = 200000) @Schema(description = "冻结系统提示词，不写日志") String systemPrompt,
        @NotBlank @Size(max = 200000) @Schema(description = "冻结用户提示词，不写日志") String userPrompt,
        @DecimalMin("0") @DecimalMax("2") @Schema(description = "采样温度") double temperature,
        @Min(1) @Max(32768) @Schema(description = "输出 token 上限") int maxOutputTokens,
        @Min(1) @Max(300) @Schema(description = "单次调用超时秒数") int timeoutSeconds,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        @Schema(description = "资料不足时请求模型联网补充；历史冻结输入省略此字段") Boolean webSearch) {
    public WorkspaceTextStepInputDTO(Integer schemaVersion, ModelSelectionPreviewDTO model, String systemPrompt,
            String userPrompt, double temperature, int maxOutputTokens, int timeoutSeconds) {
        this(schemaVersion, model, systemPrompt, userPrompt, temperature, maxOutputTokens, timeoutSeconds, null);
    }
    @Override public String toString() { return "WorkspaceTextStepInputDTO[modelId=" + (model == null ? null : model.configurationId()) + "]"; }
}
