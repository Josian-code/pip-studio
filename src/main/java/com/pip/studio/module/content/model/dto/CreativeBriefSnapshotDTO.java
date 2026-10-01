package com.pip.studio.module.content.model.dto;

import com.pip.studio.common.enums.CreativeBriefStatusEnum;
import io.swagger.v3.oas.annotations.media.Schema;

/** 已保存草稿头的快照，不向调用方暴露创建幂等摘要或持久化实体。 */
public record CreativeBriefSnapshotDTO(
        @Schema(description = "Brief ID") Long briefId,
        @Schema(description = "所属空间 ID") Long workspaceId,
        @Schema(description = "当前头 CAS 版本，不是冻结版本号") Long version,
        @Schema(description = "输入格式版本") int schemaVersion,
        @Schema(description = "服务器维护的草稿状态") CreativeBriefStatusEnum status,
        @Schema(description = "已明确采用的来源快照 ID，可空；不表示使用权或生成资格已通过") Long sourceSnapshotId,
        @Schema(description = "基于已存画像与输入的解释结果，不自动刷新画像") CreativeBriefPreviewDTO preview) {
}
