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
        @Schema(description = "默认排版主题偏好，不等于平台格式规则") String defaultTheme
) {
}
