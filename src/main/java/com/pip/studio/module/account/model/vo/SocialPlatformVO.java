package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.SocialPlatformRefDTO;
import com.pip.studio.module.account.model.dto.SocialPlatformCatalogRowDTO;
import com.pip.studio.module.account.model.dto.SocialPlatformAdminSummaryDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import com.pip.studio.module.account.model.dto.PlatformConnectionConfigSpecDTO;
import com.pip.studio.module.account.model.dto.AccountContentDefaultsDTO;
import com.pip.studio.module.account.model.dto.AccountContentPolicy;

/** HTTP 发布目录摘要；ID 与 CAS 使用十进制字符串无损传输。 */
public record SocialPlatformVO(
        @Schema(description = "目录 ID，十进制字符串") String id,
        @Schema(description = "真实平台唯一标识") String platformKey,
        @Schema(description = "平台名称") String name,
        @Schema(description = "目录状态") String status,
        @Schema(description = "允许新增账号") boolean allowAddAccount,
        @Schema(description = "允许准备的目录开关，不代表有效能力") boolean allowPrepare,
        @Schema(description = "允许提交的目录开关，不替代规则、授权和确认") boolean allowSubmit,
        @Schema(description = "CAS 版本，十进制字符串") String version,
        @Schema(description = "官网") String officialSite,
        @Schema(description = "官方开发文档地址") String documentationUrl,
        @Schema(description = "服务区域") String serviceRegion,
        @Schema(description = "平台说明") String description,
        @Schema(description = "Logo 地址或对象存储引用") String logoUrl,
        @Schema(description = "停用原因") String disabledReason,
        @Schema(description = "停用影响摘要 JSON") String disabledImpactJson,
        @Schema(description = "目录阶段") String catalogStage,
        @Schema(description = "已开放场景数量") long openSceneCount,
        @Schema(description = "实际交付通道数量") long deliveryModeCount,
        @Schema(description = "受影响账号数量") long affectedAccountCount,
        @Schema(description = "当前生效规则最高业务版本") Integer activeRuleVersion,
        @Schema(description = "最近验证时间，UTC") java.time.LocalDateTime lastVerificationTime,
        @Schema(description = "告警数量") long alertCount,
        @Schema(description = "历史验证状态 verified/unverified") String verificationStatus,
        @Schema(description = "最近官方资料复查时间，UTC") java.time.LocalDateTime lastOfficialEvidenceTime,
        @Schema(description = "最近联调材料核对时间，UTC") java.time.LocalDateTime lastIntegrationVerificationTime,
        @Schema(description = "当前适配器运行状态 healthy/degraded/fault/unknown") String runtimeStatus,
        @Schema(description = "当前有效能力 deliverable/preparable/blocked/unknown") String effectiveCapabilityStatus,
        @Schema(description = "当前有效能力原因摘要") String effectiveCapabilityReason,
        @Schema(description = "无秘密账号对接参数定义，不代表连接能力") PlatformConnectionConfigSpecDTO connectionConfig,
        @Schema(description = "平台已登记场景的成品形式；空表示未声明，不代表实时可发送") java.util.List<String> supportedContentTypes,
        @Schema(description = "真实发布包及尝试统计，仅后台聚合分页读取") PlatformAccountPublishStatisticsVO publishStatistics,
        @Schema(description = "平台登记投放类型，不代表当前可发送") java.util.List<String> declaredContentTypes,
        @Schema(description = "平台建议的创作参数") AccountContentDefaultsDTO contentDefaults,
        @Schema(description = "目录排序") int sortOrder,
        @Schema(description = "对接定义业务修订，十进制字符串") String connectionConfigVersion
) {
    /** 转换公开目录快照，不额外查询业务事实。 */
    public static SocialPlatformVO from(SocialPlatformRefDTO ref) {
        return new SocialPlatformVO(String.valueOf(ref.id()), ref.platformKey(), ref.name(), ref.status(),
                ref.allowAddAccount(), ref.allowPrepare(), ref.allowSubmit(), String.valueOf(ref.version()),
                ref.officialSite(), ref.documentationUrl(), ref.serviceRegion(), ref.description(),
                ref.logoUrl(), ref.disabledReason(), ref.disabledImpactJson(), ref.catalogStage(),
                0L, 0L, 0L, null, null, 0L, "unverified", null, null, "unknown", "unknown", "未读取当前运行状态",
                ref.connectionConfig(), java.util.List.of(), null, ref.declaredContentTypes(), ref.contentDefaults(),
                ref.sortOrder(), String.valueOf(ref.connectionConfigVersion()));
    }

    /** 转换后台聚合目录行。 */
    public static SocialPlatformVO from(SocialPlatformCatalogRowDTO row) {
        return new SocialPlatformVO(String.valueOf(row.id()), row.platformKey(), row.name(), row.status(),
                row.allowAddAccount(), row.allowPrepare(), row.allowSubmit(), String.valueOf(row.version()),
                row.officialSite(), row.documentationUrl(), row.serviceRegion(), row.description(),
                row.logoUrl(), row.disabledReason(), row.disabledImpactJson(), row.catalogStage(),
                row.openSceneCount(), row.deliveryModeCount(), row.affectedAccountCount(),
                row.activeRuleVersion(), row.lastVerificationTime(), row.alertCount(), row.verificationStatus(),
                row.lastOfficialEvidenceTime(), row.lastIntegrationVerificationTime(), row.runtimeStatus(),
                row.effectiveCapabilityStatus(), row.effectiveCapabilityReason(),
                PlatformConnectionConfigSpecDTO.parse(row.connectionConfigJson()), java.util.List.of(), null,
                AccountContentPolicy.types(row.contentTypesJson(), false), AccountContentPolicy.readDefaults(row.contentDefaultsJson()),
                row.sortOrder() == null ? 0 : row.sortOrder(), String.valueOf(row.connectionConfigVersion() == null ? 1 : row.connectionConfigVersion()));
    }

    /** 转换已由目录 Owner 按页组合的公开摘要，不跨模块访问持久化。 */
    public static SocialPlatformVO from(SocialPlatformAdminSummaryDTO summary) {
        var row = summary.platform();
        return new SocialPlatformVO(String.valueOf(row.id()), row.platformKey(), row.name(), row.status(),
                row.allowAddAccount(), row.allowPrepare(), row.allowSubmit(), String.valueOf(row.version()),
                row.officialSite(), row.documentationUrl(), row.serviceRegion(), row.description(),
                row.logoUrl(), row.disabledReason(), row.disabledImpactJson(), row.catalogStage(),
                row.openSceneCount(), row.deliveryModeCount(), row.affectedAccountCount(),
                row.activeRuleVersion(), row.lastVerificationTime(), row.alertCount(), row.verificationStatus(),
                row.lastOfficialEvidenceTime(), row.lastIntegrationVerificationTime(), row.runtimeStatus(),
                row.effectiveCapabilityStatus(), row.effectiveCapabilityReason(),
                PlatformConnectionConfigSpecDTO.parse(row.connectionConfigJson()), summary.supportedContentTypes(),
                PlatformAccountPublishStatisticsVO.from(summary.publishStatistics()),
                AccountContentPolicy.types(row.contentTypesJson(), false), AccountContentPolicy.readDefaults(row.contentDefaultsJson()),
                row.sortOrder() == null ? 0 : row.sortOrder(), String.valueOf(row.connectionConfigVersion() == null ? 1 : row.connectionConfigVersion()));
    }
}
