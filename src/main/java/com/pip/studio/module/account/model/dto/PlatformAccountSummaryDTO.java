package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** 有界账号选择摘要，不包含完整画像、凭据引用或秘密。 */
public record PlatformAccountSummaryDTO(
        @Schema(description = "账号 ID") Long id,
        @Schema(description = "所属空间 ID") Long workspaceId,
        @Schema(description = "发布平台稳定键") String platformKey,
        @Schema(description = "后台目录名称；目录缺失时显示平台键") String platformName,
        @Schema(description = "平台目录是否存在；false 时不能据此开放新场景") boolean catalogAvailable,
        @Schema(description = "账号名称") String name,
        @Schema(description = "用户记录的外部身份提示，不代表平台验证通过") String externalIdentityHint,
        @Schema(description = "已存储连接状态；configured 仅表示配置存在，不代表授权有效") String authStatus,
        @Schema(description = "旧空间激活偏好，仅展示，不作为新创作默认目标") boolean active,
        @Schema(description = "主题方向预览，最多六条，每条最多一百六十个字符") List<String> topicPreview,
        @Schema(description = "完整主题方向数量") int topicCount,
        @Schema(description = "目标受众摘要，最多一百六十个字符") String audienceSummary,
        @Schema(description = "写作风格摘要，最多一百六十个字符") String writingStyleSummary,
        @Schema(description = "已配置的画像关键维度数，只计算方向、受众、写作风格") int configuredProfileDimensions,
        @Schema(description = "画像摘要参与统计的维度数，不是生成必填项数") int profileDimensionCount,
        @Schema(description = "默认排版主题偏好，不等于平台格式规则") String defaultTheme,
        @Schema(description = "已保存画像版本，无画像为 0") int profileVersion,
        @Schema(description = "画像来源，历史画像需要复核") String profileSource,
        @Schema(description = "账号定位摘要，最多一百六十个字符") String positioningSummary,
        @Schema(description = "用户维护的账号头像地址，可空") String avatarUrl,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String displayName,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String accountUrl,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String accountType,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) List<String> preferredContentTypes,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) List<String> platformDeclaredContentTypes,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) List<String> effectiveContentTypes,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) Boolean workspaceDefault,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String accountStatus,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) java.time.LocalDateTime lastCheckedAt,
        @Schema(description = "主要领域摘要，供账号匹配使用") String domainSummary
) {
    public PlatformAccountSummaryDTO(Long id, Long workspaceId, String platformKey, String platformName,
            boolean catalogAvailable, String name, String externalIdentityHint, String authStatus, boolean active,
            List<String> topicPreview, int topicCount, String audienceSummary, String writingStyleSummary,
            int configuredProfileDimensions, int profileDimensionCount, String defaultTheme, int profileVersion,
            String profileSource, String positioningSummary, String avatarUrl) {
        this(id, workspaceId, platformKey, platformName, catalogAvailable, name, externalIdentityHint, authStatus,
                active, topicPreview, topicCount, audienceSummary, writingStyleSummary, configuredProfileDimensions,
                profileDimensionCount, defaultTheme, profileVersion, profileSource, positioningSummary, avatarUrl,
                null, null, null, null, null, null, null, null, null, null);
    }
    /** 既有推荐快照不额外加载账号展示元数据。 */
    public PlatformAccountSummaryDTO(Long id, Long workspaceId, String platformKey, String platformName,
            boolean catalogAvailable, String name, String externalIdentityHint, String authStatus, boolean active,
            List<String> topicPreview, int topicCount, String audienceSummary, String writingStyleSummary,
            int configuredProfileDimensions, int profileDimensionCount, String defaultTheme, int profileVersion,
            String profileSource, String positioningSummary) {
        this(id, workspaceId, platformKey, platformName, catalogAvailable, name, externalIdentityHint, authStatus,
                active, topicPreview, topicCount, audienceSummary, writingStyleSummary, configuredProfileDimensions,
                profileDimensionCount, defaultTheme, profileVersion, profileSource, positioningSummary, null);
    }
}
