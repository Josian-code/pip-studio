package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 全局目录快照；三个开关不是有效能力结论。 */
public record SocialPlatformRefDTO(
        @Schema(description = "目录 ID") Long id,
        @Schema(description = "真实平台稳定标识") String platformKey,
        @Schema(description = "平台名称") String name,
        @Schema(description = "目录状态 active/disabled") String status,
        @Schema(description = "是否允许新增账号") boolean allowAddAccount,
        @Schema(description = "目录是否允许准备；仍需规则和适配器复核") boolean allowPrepare,
        @Schema(description = "目录是否允许提交；仍需资格、确认和实时复核") boolean allowSubmit,
        @Schema(description = "并发控制版本") Long version,
        @Schema(description = "官网") String officialSite,
        @Schema(description = "官方开发文档地址") String documentationUrl,
        @Schema(description = "服务区域") String serviceRegion,
        @Schema(description = "平台说明") String description,
        @Schema(description = "Logo 地址或对象存储引用") String logoUrl,
        @Schema(description = "停用原因") String disabledReason,
        @Schema(description = "停用影响摘要 JSON") String disabledImpactJson,
        @Schema(description = "目录阶段") String catalogStage,
        @Schema(description = "无秘密账号参数定义，不代表连接器已部署") PlatformConnectionConfigSpecDTO connectionConfig,
        @Schema(description = "登记投放类型，不代表实时发送能力") java.util.List<String> declaredContentTypes,
        @Schema(description = "平台创作建议默认，可空") AccountContentDefaultsDTO contentDefaults,
        @Schema(description = "目录排序") int sortOrder,
        @Schema(description = "对接定义独立业务修订") Long connectionConfigVersion
) {
    public SocialPlatformRefDTO(Long id, String platformKey, String name, String status,
            boolean allowAddAccount, boolean allowPrepare, boolean allowSubmit, Long version,
            String officialSite, String documentationUrl, String serviceRegion, String description,
            String logoUrl, String disabledReason, String disabledImpactJson, String catalogStage,
            PlatformConnectionConfigSpecDTO connectionConfig) {
        this(id, platformKey, name, status, allowAddAccount, allowPrepare, allowSubmit, version, officialSite,
                documentationUrl, serviceRegion, description, logoUrl, disabledReason, disabledImpactJson,
                catalogStage, connectionConfig, java.util.List.of(), null, 0, 1L);
    }
    /** 旧目录调用不改变连接参数定义。 */
    public SocialPlatformRefDTO(Long id, String platformKey, String name, String status,
            boolean allowAddAccount, boolean allowPrepare, boolean allowSubmit, Long version,
            String officialSite, String documentationUrl, String serviceRegion, String description,
            String logoUrl, String disabledReason, String disabledImpactJson, String catalogStage) {
        this(id, platformKey, name, status, allowAddAccount, allowPrepare, allowSubmit, version, officialSite,
                documentationUrl, serviceRegion, description, logoUrl, disabledReason, disabledImpactJson,
                catalogStage, PlatformConnectionConfigSpecDTO.empty(), java.util.List.of(), null, 0, 1L);
    }
    /** 兼容跨模块旧调用方；新增资料字段按空值处理。 */
    public SocialPlatformRefDTO(Long id, String platformKey, String name, String status,
            boolean allowAddAccount, boolean allowPrepare, boolean allowSubmit, Long version) {
        this(id, platformKey, name, status, allowAddAccount, allowPrepare, allowSubmit, version,
                null, null, null, null, null, null, null, null, PlatformConnectionConfigSpecDTO.empty(),
                java.util.List.of(), null, 0, 1L);
    }
}
