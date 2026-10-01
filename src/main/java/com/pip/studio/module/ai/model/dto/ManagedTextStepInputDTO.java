package com.pip.studio.module.ai.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 由内容 Owner 冻结的单步文本输入；不含部署密钥，不接受客户端在执行时改写。 */
public record ManagedTextStepInputDTO(
        @NotNull @Min(1) @Max(1) @Schema(description = "输入格式版本，目前为 1") Integer schemaVersion,
        @NotNull @Positive @Schema(description = "明确托管策略 ID，不在恢复时重新选默认") Long policyId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "原策略含模型、协议、价格及限制的摘要") String configurationHash,
        @NotNull @Size(max = 200000) @Schema(description = "冻结系统提示词，空字符串表示没有；不写日志")
        String systemPrompt,
        @NotBlank @Size(max = 200000) @Schema(description = "冻结用户提示词，不写日志") String userPrompt,
        @DecimalMin("0") @DecimalMax("2") @Schema(description = "可选采样温度，空时不发送该参数")
        Double temperature) {
    public ManagedTextStepInputDTO {
        if (temperature != null && temperature == 0.0) {
            temperature = 0.0;
        }
    }

    @Override
    public String toString() {
        return "ManagedTextStepInputDTO[policyId=" + policyId + "]";
    }
}
