package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** 平台配置变更摘要；只返回脱敏的规则治理与审计事实。 */
public record PlatformChangeLogDTO(
        @Schema(description = "变更时间，UTC") LocalDateTime occurredAt,
        @Schema(description = "变更类型") String changeType,
        @Schema(description = "稳定资源标识") String resourceKey,
        @Schema(description = "变更前状态") String beforeStatus,
        @Schema(description = "变更后状态") String afterStatus,
        @Schema(description = "操作结果") String result,
        @Schema(description = "操作编号") String requestId,
        @Schema(description = "规则摘要") String ruleHash,
        @Schema(description = "操作者用户 ID") Long operatorUserId
) {}
