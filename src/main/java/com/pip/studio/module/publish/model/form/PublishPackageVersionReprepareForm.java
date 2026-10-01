package com.pip.studio.module.publish.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 确认前按原目标追加冻结包版本，不覆盖旧内容与媒体证据。 */
public record PublishPackageVersionReprepareForm(
        @NotNull @Positive @Schema(description = "所属工作空间") Long workspaceId,
        @NotNull @Positive @Schema(description = "原计划目标 ID") Long planTargetId,
        @NotNull @PositiveOrZero @Schema(description = "当前目标 CAS") Long expectedTargetVersion,
        @NotNull @Positive @Schema(description = "用户已读取的当前包版本 ID") Long expectedCurrentVersionId,
        @NotBlank @Size(max = 128) @Schema(description = "重新准备请求键，超时恢复时必须复用") String packageRequestId,
        @NotBlank @Size(max = 64) @Schema(description = "客户端输入摘要，服务端会重新计算并校验") String requestHash,
        @NotBlank @Size(max = 200000) @Schema(description = "仅含允许补充字段的 JSON，素材仍由冻结作品提供")
        String payloadJson) {

    /** 兼容已有服务内调用方；仍生成真实摘要，不能使用可绕过校验的哨兵值。 */
    public PublishPackageVersionReprepareForm(Long workspaceId, Long planTargetId, Long expectedTargetVersion,
            Long expectedCurrentVersionId, String payloadJson) {
        this(workspaceId, planTargetId, expectedTargetVersion, expectedCurrentVersionId,
                "compat-" + java.util.UUID.randomUUID(),
                PublishPackageRequestHash.sha256("reprepare", workspaceId, planTargetId, expectedTargetVersion,
                        expectedCurrentVersionId, payloadJson), payloadJson);
    }
}
