package com.pip.studio.module.publish.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 保存一个平台适配版本；最终确认前允许创建新版本，不允许覆盖旧版本。 */
public record PublishPackageVersionPrepareForm(
        @NotNull @Positive @Schema(description = "工作空间") Long workspaceId,
        @NotNull @Positive @Schema(description = "计划目标") Long planTargetId,
        @NotNull @PositiveOrZero @Schema(description = "当前目标 CAS") Long expectedTargetVersion,
        @NotBlank @Size(max = 128) @Schema(description = "发布包准备请求键，超时恢复时必须复用") String packageRequestId,
        @NotBlank @Size(max = 64) @Schema(description = "客户端输入摘要，服务端会重新计算并校验") String requestHash,
        @NotBlank @Size(max = 200000) @Schema(description = "平台载荷 JSON，由服务端再次解析校验") String payloadJson,
        @Size(max = 200000) @Schema(description = "媒体清单 JSON") String mediaManifestJson,
        @Size(max = 200000) @Schema(description = "母稿与平台投影差异 JSON") String differenceJson,
        @Size(max = 200000) @Schema(description = "准备策略快照 JSON") String policySnapshotJson,
        @Size(max = 20000) @Schema(description = "非秘密扩展元数据 JSON") String metaJson) {

    /** 兼容已有服务内调用方；仍生成真实摘要，不能使用可绕过校验的哨兵值。 */
    public PublishPackageVersionPrepareForm(Long workspaceId, Long planTargetId, Long expectedTargetVersion,
            String payloadJson, String mediaManifestJson, String differenceJson, String policySnapshotJson,
            String metaJson) {
        this(workspaceId, planTargetId, expectedTargetVersion, "compat-" + java.util.UUID.randomUUID(),
                PublishPackageRequestHash.sha256("prepare", workspaceId, planTargetId, expectedTargetVersion, null, payloadJson),
                payloadJson, mediaManifestJson, differenceJson, policySnapshotJson, metaJson);
    }
}
