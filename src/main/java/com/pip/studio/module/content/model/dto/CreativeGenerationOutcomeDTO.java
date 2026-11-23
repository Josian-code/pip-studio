package com.pip.studio.module.content.model.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.pip.studio.common.enums.QuotaStepStatusEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** 生成成功只索引正式候选，计量状态是完成时观测，不代表后续核账结果。 */
public record CreativeGenerationOutcomeDTO(
        @NotNull @Positive @JsonSerialize(using = ToStringSerializer.class)
        @Schema(description = "原作品 ID") Long contentItemId,
        @NotNull @Positive @JsonSerialize(using = ToStringSerializer.class)
        @Schema(description = "独立候选正文 ID") Long candidateBodyId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "候选正文摘要") String bodyHash,
        @Schema(description = "托管生成完成时步骤计量；自带模型为空，供应商账单独立于平台额度") QuotaStepStatusEnum meteringStatus) {
}
