package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformAccountAdminDetailDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/** 显式管理权限下的账号普通资料；所有 ID 与 CAS 无损传输。 */
public record PlatformAccountAdminDetailVO(
        @Schema(description = "账号 ID") String id,
        @Schema(description = "真实所属 Workspace ID，不可在后台编辑") String workspaceId,
        @Schema(description = "创建用户 ID") String createUserId,
        @Schema(description = "最近修改用户 ID") String updateUserId,
        @Schema(description = "真实平台键，不可更换") String platformKey,
        @Schema(description = "发布目录名称") String platformName,
        @Schema(description = "发布目录 Logo，可空") String platformLogoUrl,
        @Schema(description = "账号运营名称") String name,
        @Schema(description = "记录的外部身份，后台普通资料不能修改") String externalAccountId,
        @Schema(description = "默认署名") String authorName,
        @Schema(description = "unknown/userReported/providerVerified") String identityBinding,
        @Schema(description = "已有授权状态，不表示实时可发送") String authStatus,
        @Schema(description = "账号记录状态") String status,
        @Schema(description = "账号 CAS 版本") String version,
        @Schema(description = "创建时间") LocalDateTime createTime,
        @Schema(description = "最近修改时间") LocalDateTime updateTime,
        @Schema(description = "身份业务版本") Integer identityVersion,
        @Schema(description = "授权业务版本") Integer authVersion,
        @Schema(description = "已核实外部身份，可空") String verifiedExternalIdentity,
        @Schema(description = "已有权限范围，不可编辑") List<String> scopes,
        @Schema(description = "已有授权截止，可空") LocalDateTime authExpiresAt,
        @Schema(description = "存在凭据引用；不返回引用或秘密") boolean credentialConfigured,
        @Schema(description = "账号头像地址，可空") String avatarUrl,
        @Schema(description = "平台已登记场景的内容形式；空表示未声明，不是可发送证明") List<String> supportedContentTypes,
        @Schema(description = "完整共同画像、媒体偏好与创作默认，仅详情加载") AccountProfileSnapshotVO profile,
        @Schema(description = "无秘密连接参数，仅详情加载；平台目录缺失时为空")
        AccountConnectionParametersVO connectionParameters,
        @Schema(description = "已有授权、最近验证与存储证据，仅详情加载；不主动检查平台")
        AccountConnectionStateVO connection,
        @Schema(description = "真实发布包及尝试统计，草稿与公开分别表达")
        PlatformAccountPublishStatisticsVO publishStatistics,
        @Schema(description = "账号展示名称，可空") String displayName,
        @Schema(description = "公开账号主页，可空") String accountUrl,
        @Schema(description = "运营目标类别，可空") String accountType,
        @Schema(description = "历史账号常用形式原值；当前形式由平台统一配置") List<String> preferredContentTypes,
        @Schema(description = "平台声明的投放形式，不代表实时发送能力") List<String> platformDeclaredContentTypes,
        @Schema(description = "与平台登记形式一致，不代表发送资格") List<String> effectiveContentTypes,
        @Schema(description = "是否空间明确默认账号") boolean workspaceDefault,
        @Schema(description = "最近实际连接检测时间，可空") LocalDateTime lastCheckedAt,
        @Schema(description = "所属工作空间名称") String workspaceName) {
    public static PlatformAccountAdminDetailVO from(PlatformAccountAdminDetailDTO value) {
        return new PlatformAccountAdminDetailVO(id(value.id()), id(value.workspaceId()), id(value.createUserId()),
                id(value.updateUserId()), value.platformKey(), value.platformName(), value.platformLogoUrl(),
                value.name(), value.externalAccountId(), value.authorName(), value.identityBinding(),
                value.authStatus(), value.status(), id(value.version()), value.createTime(), value.updateTime(),
                value.identityVersion(), value.authVersion(), value.verifiedExternalIdentity(), value.scopes(),
                value.authExpiresAt(), value.credentialConfigured(), value.avatarUrl(), value.supportedContentTypes(),
                value.profile() == null ? null : AccountProfileSnapshotVO.from(value.profile()),
                value.connectionParameters() == null ? null : AccountConnectionParametersVO.from(value.connectionParameters()),
                value.connection() == null ? null : AccountConnectionStateVO.from(value.connection()),
                PlatformAccountPublishStatisticsVO.from(value.publishStatistics()),
                value.displayName(), value.accountUrl(), value.accountType(), value.preferredContentTypes(),
                value.platformDeclaredContentTypes(), value.effectiveContentTypes(), value.workspaceDefault(),
                value.lastCheckedAt(), value.workspaceName());
    }

    private static String id(Long value) { return value == null ? null : value.toString(); }
}
