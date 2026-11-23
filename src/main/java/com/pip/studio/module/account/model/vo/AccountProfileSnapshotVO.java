package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 账号画像 HTTP 快照；仅详情接口返回完整画像。 */
public record AccountProfileSnapshotVO(
        @Schema(description = "空间 ID，十进制字符串") String workspaceId,
        @Schema(description = "账号 ID，十进制字符串") String accountId,
        @Schema(description = "账号身份业务版本") int identityVersion,
        @Schema(description = "画像业务版本，无记录为 0") int profileVersion,
        @Schema(description = "画像格式版本") int schemaVersion,
        @Schema(description = "来源 legacy/userConfirmed；无画像时为空") String source,
        @Schema(description = "长期画像内容，默认值只含账号覆盖") AccountProfileSpecDTO profile,
        @Schema(description = "平台建议默认值，不代表生产能力") com.pip.studio.module.account.model.dto.AccountContentDefaultsDTO platformContentDefaults,
        @Schema(description = "平台登记投放类型") java.util.List<String> platformDeclaredContentTypes,
        @Schema(description = "账号常用类型；null 继承，空数组无偏好") java.util.List<String> preferredContentTypes,
        String platformKey
) {
    /** 转换只读快照，不查询数据库，不产生保存副作用。 */
    public static AccountProfileSnapshotVO from(AccountProfileSnapshotDTO ref) {
        return new AccountProfileSnapshotVO(String.valueOf(ref.workspaceId()), String.valueOf(ref.accountId()),
                ref.identityVersion(), ref.profileVersion(), ref.schemaVersion(), ref.source(), ref.profile(),
                ref.platformContentDefaults(), ref.platformDeclaredContentTypes(), ref.preferredContentTypes(), ref.platformKey());
    }
}
