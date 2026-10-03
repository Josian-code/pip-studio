package com.pip.studio.module.publish.model.vo;

import com.pip.studio.module.publish.model.dto.PublishPlanDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** HTTP 发布计划摘要，全部 Long 在服务端转字符串，不返回正文、画像或凭据。 */
public record PublishPlanVO(
        @Schema(description = "计划 ID") String planId,
        @Schema(description = "空间 ID") String workspaceId,
        @Schema(description = "原创建 UUID") String requestId,
        @Schema(description = "计划 CAS") String version,
        @Schema(description = "作品 ID") String contentItemId,
        @Schema(description = "原冻结正文 ID") String contentBodyId,
        @Schema(description = "原正文摘要") String bodyHash,
        @Schema(description = "分发身份") String distributionIdentity,
        @Schema(description = "批次状态，preparing 不表示平台已准备") String status,
        @Schema(description = "有限目标集合") List<TargetVO> targets) {

    /** ID 转字符串，保留明确的可空后续事实引用。 */
    public static PublishPlanVO from(PublishPlanDTO value) {
        return new PublishPlanVO(id(value.planId()), id(value.workspaceId()), value.requestId(), id(value.version()),
                id(value.contentItemId()), id(value.contentBodyId()), value.bodyHash(), id(value.distributionIdentity()),
                value.status().getValue(), value.targets().stream().map(TargetVO::from).toList());
    }

    public record TargetVO(
            @Schema(description = "目标 ID") String targetId,
            @Schema(description = "当前目标 CAS") String version,
            @Schema(description = "真实平台键") String platformKey,
            @Schema(description = "平台展示名称") String platformName,
            @Schema(description = "明确账号 ID") String accountId,
            @Schema(description = "账号展示名称") String accountName,
            @Schema(description = "准备时身份版本") Integer identityVersion,
            @Schema(description = "场景键") String sceneKey,
            @Schema(description = "准备时场景 CAS") String sceneVersion,
            @Schema(description = "交付通道 serverApi/clientHandoff") String deliveryMode,
            @Schema(description = "真实动作 saveDraft/submit/handoff") String deliveryAction,
            @Schema(description = "受限联调资格 ID；普通发布为空") String testGrantId,
            @Schema(description = "后续发布包 ID；未准备为空") String publishPackageId,
            @Schema(description = "当前占用观测，可空；不代表本目标已取得占用") ClaimVO observedClaim) {
        static TargetVO from(PublishPlanDTO.Target value) {
            return new TargetVO(id(value.targetId()), id(value.version()), value.platformKey(), value.platformName(),
                    id(value.accountId()), value.accountName(), value.identityVersion(), value.sceneKey(),
                    id(value.sceneVersion()), value.deliveryMode(), value.deliveryAction(),
                    id(value.testGrantId()), id(value.publishPackageId()),
                    value.observedClaim() == null ? null : ClaimVO.from(value.observedClaim()));
        }
    }

    public record ClaimVO(
            @Schema(description = "占用 ID") String claimId,
            @Schema(description = "占用账号 ID") String accountId,
            @Schema(description = "原占用所属目标 ID") String ownerTargetId,
            @Schema(description = "reserved/effectRecorded/unknown/released") String status,
            @Schema(description = "占用代次") String claimVersion,
            @Schema(description = "历史效果核对来源，普通占用为空") String legacyResolutionId) {
        static ClaimVO from(PublishPlanDTO.Claim value) {
            return new ClaimVO(id(value.claimId()), id(value.accountId()), id(value.ownerTargetId()),
                    value.status().getValue(), id(value.claimVersion()), id(value.legacyResolutionId()));
        }
    }

    private static String id(Long value) {
        return value == null ? null : value.toString();
    }
}
