package com.pip.studio.module.billing.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** AI Owner 准备一个稳定步骤；改变实际输入必须使用新的步骤身份。 */
public record QuotaStepPrepareDTO(
        @NotNull @Positive @Schema(description = "已预占的创作预算 ID") Long reservationId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "原确认的整次创作摘要，必须与父预算一致") String scopeHash,
        @NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{0,127}")
        @Schema(description = "Job 内稳定步骤键，重试不能换键绕过单次调用检查") String stepKey,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "本步骤输入、模型版本、规格和价格策略摘要") String inputHash,
        @NotNull @DecimalMin("0.0001") @Digits(integer = 14, fraction = 4)
        @Schema(description = "本步骤最大额度，不超过剩余可分配预算") BigDecimal maximumUnits,
        @NotBlank @Size(max = 64) @Schema(description = "真实已选择供应商标识") String provider,
        @NotBlank @Size(max = 255) @Schema(description = "真实已选择模型名") String modelName,
        @Valid @Schema(description = "文本步骤的原计价策略；无绑定的非文本步骤不能写文本回执")
        QuotaTextPolicyRefDTO textPolicy,
        @Valid @Schema(description = "图片步骤的原固定单价策略；与文本计价策略互斥")
        QuotaImagePolicyRefDTO imagePolicy) {
    /** 保留既有文本步骤构造契约，不能隐式给图片步骤授权。 */
    public QuotaStepPrepareDTO(Long reservationId, String scopeHash, String stepKey, String inputHash,
            BigDecimal maximumUnits, String provider, String modelName, QuotaTextPolicyRefDTO textPolicy) {
        this(reservationId, scopeHash, stepKey, inputHash, maximumUnits, provider, modelName, textPolicy, null);
    }
}
