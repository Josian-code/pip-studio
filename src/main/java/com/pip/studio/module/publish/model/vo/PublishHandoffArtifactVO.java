package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 交接清单展示；全部 bigint 使用字符串，字段只按文字显示。 */
public record PublishHandoffArtifactVO(
        @Schema(description = "持久产物ID") String artifactId,
        @Schema(description = "原JSON文件SHA-256") String artifactHash,
        @Schema(description = "原材料所属空间ID") String workspaceId,
        @Schema(description = "原计划ID") String planId,
        @Schema(description = "原目标ID") String planTargetId,
        @Schema(description = "原尝试ID") String attemptId,
        @Schema(description = "原任务ID") String jobId,
        @Schema(description = "原包版本ID") String packageVersionId,
        @Schema(description = "预选账号ID，不证明客户端当前登录账号") String accountId,
        @Schema(description = "目标平台") String platformKey,
        @Schema(description = "原场景") String sceneKey,
        @Schema(description = "已审阅字段") List<PublishPackageReviewVO.FieldVO> fields,
        @Schema(description = "原媒体顺序及证据") List<PublishPackageReviewVO.ImageVO> media,
        @Schema(description = "恒为false") boolean providerVerified) {}
