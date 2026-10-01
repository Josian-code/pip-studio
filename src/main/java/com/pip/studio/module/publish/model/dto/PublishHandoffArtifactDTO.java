package com.pip.studio.module.publish.model.dto;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 原冻结包的不可变交接清单，不包含凭据、URL 或当前工作稿。 */
public record PublishHandoffArtifactDTO(
        @Schema(description = "清单契约版本，当前为1") int schemaVersion,
        @Schema(description = "原空间") Long workspaceId,
        @Schema(description = "原计划") Long planId,
        @Schema(description = "原目标") Long planTargetId,
        @Schema(description = "原发布包") Long publishPackageId,
        @Schema(description = "原包版本") Long packageVersionId,
        @Schema(description = "原尝试") Long attemptId,
        @Schema(description = "原任务") Long jobId,
        @Schema(description = "目标平台") String platformKey,
        @Schema(description = "预选账号，不证明客户端当前登录身份") Long platformAccountId,
        @Schema(description = "原账号身份版本") int identityVersion,
        @Schema(description = "原场景") String sceneKey,
        @Schema(description = "原场景CAS") Long sceneVersion,
        @Schema(description = "原规则") Long ruleBundleId,
        @Schema(description = "原规则指纹") String ruleHash,
        @Schema(description = "真实执行器") String adapterKey,
        @Schema(description = "执行器版本") int adapterVersion,
        @Schema(description = "原定稿正文") Long contentBodyId,
        @Schema(description = "原定稿指纹") String contentBodyHash,
        @Schema(description = "原平台包指纹") String payloadHash,
        @Schema(description = "原包的已审阅字段") JsonNode fields,
        @Schema(description = "角色内顺序及真实素材证据") List<Media> media,
        @Schema(description = "恒为false，不证明平台收到或公开") boolean providerVerified) {
    public record Media(Long assetId, String role, int position, String checksum,
            String contentType, long sizeBytes, int width, int height) {}

    @Override
    public String toString() {
        return "PublishHandoffArtifactDTO[attemptId=" + attemptId + ", packageVersionId=" + packageVersionId + "]";
    }
}
