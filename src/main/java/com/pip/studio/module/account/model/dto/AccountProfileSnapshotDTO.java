package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 供 Brief 冻结或画像编辑消费的当前快照，后续修改不能追写已冻结的 Brief。 */
public record AccountProfileSnapshotDTO(
        @Schema(description = "空间 ID") Long workspaceId,
        @Schema(description = "账号 ID") Long accountId,
        @Schema(description = "账号身份业务版本，防止编辑时身份已更换") int identityVersion,
        @Schema(description = "画像业务版本；无画像记录时为 0") int profileVersion,
        @Schema(description = "画像 Schema 版本，本版为 1") int schemaVersion,
        @Schema(description = "来源 legacy/userConfirmed；无画像时为空") String source,
        @Schema(description = "平台中立的长期画像") AccountProfileSpecDTO profile
) {
}
