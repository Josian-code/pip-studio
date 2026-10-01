package com.pip.studio.module.billing.model.dto;

import com.pip.studio.module.external.ai.model.dto.TextModelCallEvidenceDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/**
 * AI Owner 提供的文本步骤回执；随原 dispatch 凭证保存到步骤，不由浏览器提交，不包含正文或秘密。
 * 这里只关联不可变策略与观测，能否核算以及价格换算仍由 AI Owner 判断。
 */
public record QuotaTextReceiptDTO(
        @NotNull @Positive @Schema(description = "原调用使用的不可变托管策略 ID") Long policyId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "包含价格的原配置摘要") String configurationHash,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "步骤输入摘要，必须与预算步骤相同") String inputHash,
        @NotNull @Valid @Schema(description = "来自 external 文本边界的终态观测，不含 Prompt、正文、密钥") TextModelCallEvidenceDTO evidence) {
}
