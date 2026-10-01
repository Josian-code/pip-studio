package com.pip.studio.module.content.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 原请求的轻量定位；空值不代表写入已确定失败。 */
public record CreativeRecoveryDTO(
        @Schema(description = "已提交草稿 ID，可空") Long briefId,
        @Schema(description = "已提交作品 ID，可空") Long itemId,
        @Schema(description = "已冻结输入版本 ID，可空") Long inputVersionId,
        @Schema(description = "来源读取 Job ID，可空") Long sourceJobId,
        @Schema(description = "生成 Command ID，可空") Long commandId,
        @Schema(description = "已创建副本 ID，可空") Long copiedItemId,
        @Schema(description = "按原旧来源采用键找回的 Brief ID，可空") Long legacySourceBriefId,
        @Schema(description = "按原旧来源采用键找回的解析 Job ID，可空") Long legacySourceJobId) {
    /** 保持旧六定位调用者的构造契约。 */
    public CreativeRecoveryDTO(Long briefId, Long itemId, Long inputVersionId, Long sourceJobId,
            Long commandId, Long copiedItemId) {
        this(briefId, itemId, inputVersionId, sourceJobId, commandId, copiedItemId, null, null);
    }
}
