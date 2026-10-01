package com.pip.studio.module.ai.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.module.material.model.dto.MaterialFrozenImageRefDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 图片步骤的冻结输入，不含部署地址、凭据或平台投递样式。 */
public record ManagedImageStepInputDTO(
        @NotNull @Min(1) @Max(2) @Schema(description = "纯文本为 1，参考图为 2") Integer schemaVersion,
        @NotNull @Positive @Schema(description = "明确的托管图片策略 ID") Long policyId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "含图片规格和单张内部价格的不可变策略摘要") String configurationHash,
        @NotBlank @Size(max = 200000) @Schema(description = "单张图片提示词，不记录到审计或任务事件") String prompt,
        @NotBlank @Pattern(regexp = "[1-9][0-9]{0,4}x[1-9][0-9]{0,4}")
        @Schema(description = "经策略允许的明确 WxH，不在执行时替换为平台默认") String size,
        @Valid @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "受控单张参考图快照；历史纯文本步骤不序列化此字段") MaterialFrozenImageRefDTO referenceImage) {
    public ManagedImageStepInputDTO(Integer schemaVersion, Long policyId, String configurationHash, String prompt, String size) {
        this(schemaVersion, policyId, configurationHash, prompt, size, null);
    }

    @Override
    public String toString() {
        return "ManagedImageStepInputDTO[policyId=" + policyId + "]";
    }
}
