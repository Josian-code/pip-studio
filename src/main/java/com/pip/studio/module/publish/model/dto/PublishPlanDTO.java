package com.pip.studio.module.publish.model.dto;

import com.pip.studio.common.enums.PublishPlanStatusEnum;
import com.pip.studio.common.enums.PublishTargetClaimStatusEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 发布准备意向与当前占用观测，状态不等同包就绪、确认或公开。 */
public record PublishPlanDTO(
        @Schema(description = "计划 ID") Long planId,
        @Schema(description = "空间") Long workspaceId,
        @Schema(description = "原创建请求") String requestId,
        @Schema(description = "计划 CAS") Long version,
        @Schema(description = "作品") Long contentItemId,
        @Schema(description = "原定稿正文") Long contentBodyId,
        @Schema(description = "原定稿摘要") String bodyHash,
        @Schema(description = "分发身份") Long distributionIdentity,
        @Schema(description = "批次状态") PublishPlanStatusEnum status,
        @Schema(description = "有限目标集合，不含正文或凭据") List<Target> targets) {
    public record Target(
            @Schema(description = "目标 ID") Long targetId,
            @Schema(description = "当前目标 CAS") Long version,
            @Schema(description = "真实平台") String platformKey,
            @Schema(description = "平台展示名称") String platformName,
            @Schema(description = "明确账号") Long accountId,
            @Schema(description = "账号展示名称") String accountName,
            @Schema(description = "准备时身份版本") Integer identityVersion,
            @Schema(description = "场景") String sceneKey,
            @Schema(description = "准备时场景 CAS") Long sceneVersion,
            @Schema(description = "场景通道") String deliveryMode,
            @Schema(description = "场景动作，不代表已执行") String deliveryAction,
            @Schema(description = "受限联调资格 ID；普通发布为空") Long testGrantId,
            @Schema(description = "实际关联的发布包；未准备为空") Long publishPackageId,
            @Schema(description = "当前占用观测；不表示本目标已取得占用") Claim observedClaim) {
    }
    public record Claim(
            @Schema(description = "占用 ID") Long claimId,
            @Schema(description = "占用账号") Long accountId,
            @Schema(description = "占用所属目标，可供恢复") Long ownerTargetId,
            @Schema(description = "占用状态；released 不等于已重新取得资格") PublishTargetClaimStatusEnum status,
            @Schema(description = "占用代次") Long claimVersion,
            @Schema(description = "历史效果核对来源；没有新发布目标") Long legacyResolutionId) {
    }
}
