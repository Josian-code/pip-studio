package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** 后台平台目录聚合行；统计由数据库分页查询生成，不展开租户账号详情。 */
@Schema(description = "后台平台目录聚合摘要")
public record SocialPlatformCatalogRowDTO(
        @Schema(description = "平台目录 ID") Long id,
        @Schema(description = "真实平台稳定标识") String platformKey,
        @Schema(description = "平台名称") String name,
        @Schema(description = "目录状态") String status,
        @Schema(description = "是否允许新增账号") boolean allowAddAccount,
        @Schema(description = "是否允许准备") boolean allowPrepare,
        @Schema(description = "是否允许提交") boolean allowSubmit,
        @Schema(description = "CAS 版本") Long version,
        @Schema(description = "平台官网") String officialSite,
        @Schema(description = "官方开发文档") String documentationUrl,
        @Schema(description = "服务区域") String serviceRegion,
        @Schema(description = "平台说明") String description,
        @Schema(description = "Logo") String logoUrl,
        @Schema(description = "停用原因") String disabledReason,
        @Schema(description = "停用影响摘要") String disabledImpactJson,
        @Schema(description = "目录阶段") String catalogStage,
        @Schema(description = "已开放场景数量") Long openSceneCount,
        @Schema(description = "实际交付通道数量") Long deliveryModeCount,
        @Schema(description = "受影响账号数量；按平台聚合，不展开租户") Long affectedAccountCount,
        @Schema(description = "当前生效规则最高业务版本") Integer activeRuleVersion,
        @Schema(description = "最近验证时间，UTC") LocalDateTime lastVerificationTime,
        @Schema(description = "告警数量") Long alertCount,
        @Schema(description = "历史验证状态 verified/unverified") String verificationStatus,
        @Schema(description = "最近官方资料复查时间，UTC") LocalDateTime lastOfficialEvidenceTime,
        @Schema(description = "最近联调材料核对时间，UTC") LocalDateTime lastIntegrationVerificationTime,
        @Schema(description = "当前适配器运行状态 healthy/degraded/fault/unknown") String runtimeStatus,
        @Schema(description = "当前有效能力 deliverable/preparable/blocked/unknown") String effectiveCapabilityStatus,
        @Schema(description = "当前有效能力原因摘要") String effectiveCapabilityReason
) {
    /** 从基础目录快照构造无统计的兼容行。 */
    public static SocialPlatformCatalogRowDTO from(SocialPlatformRefDTO ref) {
        return new SocialPlatformCatalogRowDTO(ref.id(), ref.platformKey(), ref.name(), ref.status(),
                ref.allowAddAccount(), ref.allowPrepare(), ref.allowSubmit(), ref.version(),
                ref.officialSite(), ref.documentationUrl(), ref.serviceRegion(), ref.description(),
                ref.logoUrl(), ref.disabledReason(), ref.disabledImpactJson(), ref.catalogStage(),
                0L, 0L, 0L, null, null, 0L, "unverified", null, null, "unknown", "unknown", "未读取当前运行状态");
    }
}
