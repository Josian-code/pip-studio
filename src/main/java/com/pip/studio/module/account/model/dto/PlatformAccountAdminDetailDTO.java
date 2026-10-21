package com.pip.studio.module.account.model.dto;

import com.pip.studio.module.publish.model.dto.PublishStatisticsDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/** 显式跨空间管理投影；只有详情加载完整画像与脱敏连接，不携带秘密或凭据引用。 */
public record PlatformAccountAdminDetailDTO(
        @Schema(description = "账号 ID") Long id,
        @Schema(description = "真实归属空间 ID") Long workspaceId,
        @Schema(description = "创建用户 ID") Long createUserId,
        @Schema(description = "最近修改用户 ID") Long updateUserId,
        @Schema(description = "真实发布平台键") String platformKey,
        @Schema(description = "发布目录名称，目录缺失时使用键") String platformName,
        @Schema(description = "平台目录 Logo，可空") String platformLogoUrl,
        @Schema(description = "账号运营名称") String name,
        @Schema(description = "记录的外部身份，不可从管理表单修改") String externalAccountId,
        @Schema(description = "默认署名") String authorName,
        @Schema(description = "已有身份依据，不可编辑") String identityBinding,
        @Schema(description = "已有授权状态，不代表实时发送能力") String authStatus,
        @Schema(description = "账号记录状态") String status,
        @Schema(description = "账号 CAS 版本") Long version,
        @Schema(description = "创建时间") LocalDateTime createTime,
        @Schema(description = "最近修改时间") LocalDateTime updateTime,
        @Schema(description = "身份业务版本") Integer identityVersion,
        @Schema(description = "授权业务版本") Integer authVersion,
        @Schema(description = "已核实身份，可空") String verifiedExternalIdentity,
        @Schema(description = "已有权限范围，不可编辑") List<String> scopes,
        @Schema(description = "已有授权截止，可空") LocalDateTime authExpiresAt,
        @Schema(description = "有凭据引用，不返回引用或秘密") boolean credentialConfigured,
        @Schema(description = "用户维护的账号头像地址，可空") String avatarUrl,
        @Schema(description = "平台真实登记场景的成品形式，不代表有效发送能力") List<String> supportedContentTypes,
        @Schema(description = "当前完整画像/媒体偏好/创作默认，仅详情加载") AccountProfileSnapshotDTO profile,
        @Schema(description = "方法定义、非秘密参数与存储标志，仅详情加载；目录缺失为空")
        AccountConnectionParametersDTO connectionParameters,
        @Schema(description = "已有真实授权、验证与存储证据，仅详情加载；不读取秘密或调用第三方")
        AccountConnectionStateDTO connection,
        @Schema(description = "发布 Owner 的真实包/尝试/结果统计") PublishStatisticsDTO publishStatistics,
        @Schema(description = "账号展示名称，可空") String displayName,
        @Schema(description = "公开账号主页，可空") String accountUrl,
        @Schema(description = "运营目标类别，可空") String accountType,
        @Schema(description = "历史账号常用形式原值；当前形式由平台统一配置") List<String> preferredContentTypes,
        @Schema(description = "平台声明的投放形式，不代表实时发送能力") List<String> platformDeclaredContentTypes,
        @Schema(description = "与平台登记形式一致，不代表发送资格") List<String> effectiveContentTypes,
        @Schema(description = "是否空间明确默认账号") boolean workspaceDefault,
        @Schema(description = "最近实际连接检测时间，可空") LocalDateTime lastCheckedAt,
        @Schema(description = "所属工作空间名称") String workspaceName) {
    public PlatformAccountAdminDetailDTO(Long id, Long workspaceId, Long createUserId, Long updateUserId,
            String platformKey, String platformName, String platformLogoUrl, String name,
            String externalAccountId, String authorName, String identityBinding, String authStatus, String status,
            Long version, LocalDateTime createTime, LocalDateTime updateTime, Integer identityVersion,
            Integer authVersion, String verifiedExternalIdentity, List<String> scopes, LocalDateTime authExpiresAt,
            boolean credentialConfigured, String avatarUrl, List<String> supportedContentTypes,
            AccountProfileSnapshotDTO profile, AccountConnectionParametersDTO connectionParameters,
            AccountConnectionStateDTO connection, PublishStatisticsDTO publishStatistics) {
        this(id, workspaceId, createUserId, updateUserId, platformKey, platformName, platformLogoUrl, name,
                externalAccountId, authorName, identityBinding, authStatus, status, version, createTime, updateTime,
                identityVersion, authVersion, verifiedExternalIdentity, scopes, authExpiresAt, credentialConfigured,
                avatarUrl, supportedContentTypes, profile, connectionParameters, connection, publishStatistics,
                null, null, null, null, List.of(), List.of(), false, null, null);
    }
}
