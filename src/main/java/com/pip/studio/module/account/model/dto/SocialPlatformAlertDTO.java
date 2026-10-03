package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** 平台级脱敏告警摘要；用于后台定位问题，不展开租户账号或正文。 */
@Schema(description = "平台告警摘要")
public record SocialPlatformAlertDTO(
        @Schema(description = "告警稳定类型") String type,
        @Schema(description = "告警级别") String level,
        @Schema(description = "告警数量") long count,
        @Schema(description = "最近发生时间，UTC") LocalDateTime latestAt,
        @Schema(description = "处理建议") String action
) {}
