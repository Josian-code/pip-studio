package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.fasterxml.jackson.annotation.JsonInclude;

/** 供 Brief 冻结或画像编辑消费的当前快照，后续修改不能追写已冻结的 Brief。 */
public record AccountProfileSnapshotDTO(
        @Schema(description = "空间 ID") Long workspaceId,
        @Schema(description = "账号 ID") Long accountId,
        @Schema(description = "账号身份业务版本，防止编辑时身份已更换") int identityVersion,
        @Schema(description = "画像业务版本；无画像记录时为 0") int profileVersion,
        @Schema(description = "画像 Schema 版本，历史 1/2，当前 3") int schemaVersion,
        @Schema(description = "来源 legacy/userConfirmed；无画像时为空") String source,
        @Schema(description = "平台中立的长期画像；contentDefaults 只保存账号覆盖") AccountProfileSpecDTO profile,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "平台建议默认值，不写入账号覆盖或历史画像") AccountContentDefaultsDTO platformContentDefaults,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "平台登记的投放类型，不代表当前可发送") java.util.List<String> platformDeclaredContentTypes,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "账号常用类型原值；null 继承，空数组无偏好") java.util.List<String> preferredContentTypes,
        @JsonInclude(JsonInclude.Include.NON_NULL) String platformKey
) {
    public AccountProfileSnapshotDTO(Long workspaceId, Long accountId, int identityVersion, int profileVersion,
            int schemaVersion, String source, AccountProfileSpecDTO profile, AccountContentDefaultsDTO defaults,
            java.util.List<String> types, java.util.List<String> preferred) {
        this(workspaceId, accountId, identityVersion, profileVersion, schemaVersion, source, profile, defaults, types, preferred, null);
    }
    /** 历史快照构造保持原账号覆盖；没有平台建议和常用类型事实时不虚构。 */
    public AccountProfileSnapshotDTO(Long workspaceId, Long accountId, int identityVersion, int profileVersion,
            int schemaVersion, String source, AccountProfileSpecDTO profile) {
        this(workspaceId, accountId, identityVersion, profileVersion, schemaVersion, source, profile,
                null, null, null);
    }
}
