package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformAccountSummaryDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** HTTP 账号分页摘要；ID 无损传输，不返回微信专用凭据字段。 */
public record PlatformAccountSummaryVO(
        @Schema(description = "账号 ID，十进制字符串") String id,
        @Schema(description = "空间 ID，十进制字符串") String workspaceId,
        @Schema(description = "发布平台稳定键") String platformKey,
        @Schema(description = "平台目录名称或历史平台键") String platformName,
        @Schema(description = "平台目录是否存在") boolean catalogAvailable,
        @Schema(description = "账号名称") String name,
        @Schema(description = "用户记录的外部身份提示，不是已验证身份") String externalIdentityHint,
        @Schema(description = "存储连接状态，configured 不等于授权验证通过") String authStatus,
        @Schema(description = "旧激活偏好，不用于隐式选择创作目标") boolean active,
        @Schema(description = "最多六条方向摘要，每条最多一百六十个字符") List<String> topicPreview,
        @Schema(description = "完整方向数量") int topicCount,
        @Schema(description = "受众摘要，最多一百六十个字符") String audienceSummary,
        @Schema(description = "写作风格摘要，最多一百六十个字符") String writingStyleSummary,
        @Schema(description = "已配置方向、受众、风格中的维度数") int configuredProfileDimensions,
        @Schema(description = "画像摘要统计维度总数，不是必填项数") int profileDimensionCount,
        @Schema(description = "默认排版主题偏好，不是平台规则") String defaultTheme,
        @Schema(description = "画像版本，无记录为 0") int profileVersion,
        @Schema(description = "画像来源") String profileSource,
        @Schema(description = "定位摘要，不是完整画像") String positioningSummary,
        @Schema(description = "账号头像地址，可空") String avatarUrl,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String displayName,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String accountUrl,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String accountType,
        List<String> preferredContentTypes,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) List<String> platformDeclaredContentTypes,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) List<String> effectiveContentTypes,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) Boolean workspaceDefault,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String accountStatus,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) java.time.LocalDateTime lastCheckedAt
) {
    /** 将只读摘要转为 HTTP 契约，不查询数据库或补发凭据。 */
    public static PlatformAccountSummaryVO from(PlatformAccountSummaryDTO ref) {
        return new PlatformAccountSummaryVO(String.valueOf(ref.id()), String.valueOf(ref.workspaceId()),
                ref.platformKey(), ref.platformName(), ref.catalogAvailable(), ref.name(),
                ref.externalIdentityHint(), ref.authStatus(), ref.active(), ref.topicPreview(), ref.topicCount(),
                ref.audienceSummary(), ref.writingStyleSummary(), ref.configuredProfileDimensions(),
                ref.profileDimensionCount(), ref.defaultTheme(), ref.profileVersion(), ref.profileSource(), ref.positioningSummary(),
                ref.avatarUrl(), ref.displayName(), ref.accountUrl(), ref.accountType(), ref.preferredContentTypes(),
                ref.platformDeclaredContentTypes(), ref.effectiveContentTypes(), ref.workspaceDefault(), ref.accountStatus(), ref.lastCheckedAt());
    }
}
