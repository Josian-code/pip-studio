package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

/** 人工提交的联调材料索引；声明不是供应商回执或验证通过结论。 */
public record PlatformIntegrationSubmissionForm(
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
        @Schema(description = "原提交请求 UUID，提交人范围内永久唯一") String requestId,
        @NotNull @Positive @Schema(description = "受控测试 Workspace ID") Long workspaceId,
        @NotBlank @Size(max = 128) @Schema(description = "原平台场景键") String sceneKey,
        @NotNull @Positive @Schema(description = "原规则版本 ID") Long ruleBundleId,
        @NotNull @Schema(description = "当前场景 CAS") Long expectedSceneVersion,
        @NotNull @Schema(description = "当前规则 CAS") Long expectedRuleVersion,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "当前规则规范化摘要") String expectedRuleHash,
        @NotNull @Positive @Schema(description = "已有受控成功或异常内部观察 ID") Long observationRunId,
        @NotBlank @Schema(description = "证据来源：providerConsole/providerSupport/accountInspection")
        String sourceKind,
        @NotBlank @Schema(description = "人工观察：draftVisible/submissionVisible/handoffReported/rejected/unresolved，不作为平台事实") String reportedOutcome,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "已上传原件的 SHA-256，提交时与私有对象索引核对") String artifactSha256,
        @NotBlank @Size(max = 128)
        @Schema(description = "同空间、同上传人的私有原件 ID 字符串，不得传 URL 或对象 Key")
        String artifactReference,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "实际应用标识的 SHA-256，频道使用机器人数字 ID，交接使用客户端应用标识。不得填写凭据") String applicationHash,
        @NotBlank @Schema(description = "测试设备范围：serverWorker/webClient/mobileClient") String deviceScope,
        @NotNull @Schema(description = "人工观察时间，UTC，不得晚于服务器当前时间") LocalDateTime observedAtUtc,
        @NotBlank @Size(max = 500)
        @Schema(description = "材料范围及待核验事项，不含正文、凭据或外部原始回执") String scopeNote
) {}
