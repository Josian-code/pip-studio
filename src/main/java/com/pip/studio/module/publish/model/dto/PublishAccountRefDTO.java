package com.pip.studio.module.publish.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 已由账号管理入口核对归属的明确账号定位，不从激活账号或默认空间补全。 */
public record PublishAccountRefDTO(
        @Schema(description = "工作空间 ID，必须为正数") Long workspaceId,
        @Schema(description = "该空间的平台账号 ID，必须为正数") Long accountId
) {
}
