package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 独立评审人核对一份联调原件的意见；不是平台场景激活申请。 */
public record PlatformIntegrationAssessmentForm(
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
        @Schema(description = "评审人范围内永久唯一的请求 UUID") String requestId,
        @NotNull @Positive @Schema(description = "原受控测试 Workspace") Long workspaceId,
        @NotNull @Positive @Schema(description = "联调材料提交记录 ID") Long submissionId,
        @NotNull @Schema(description = "核对时场景 CAS") Long expectedSceneVersion,
        @NotNull @Schema(description = "核对时规则 CAS") Long expectedRuleVersion,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "核对时规则摘要") String expectedRuleHash,
        @NotBlank @Schema(description = "核对范围：accountIdentity/applicationAuthorization/fieldsAndMedia/failureOrUnknown/workerDeployment")
        String scope,
        @NotBlank @Schema(description = "材料意见：corroborated/contradicted/inconclusive；不是平台最终结果")
        String decision,
        @NotBlank @Size(max = 500)
        @Schema(description = "独立核对理由与局限，不得写入正文、原始回执或凭据") String reason
) {}
