package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 全局目录快照；三个开关不是有效能力结论。 */
public record SocialPlatformRefDTO(
        @Schema(description = "目录 ID") Long id,
        @Schema(description = "真实平台稳定标识") String platformKey,
        @Schema(description = "平台名称") String name,
        @Schema(description = "目录状态 active/disabled") String status,
        @Schema(description = "是否允许新增账号") boolean allowAddAccount,
        @Schema(description = "目录是否允许准备；仍需规则和适配器复核") boolean allowPrepare,
        @Schema(description = "目录是否允许提交；仍需资格、确认和实时复核") boolean allowSubmit,
        @Schema(description = "并发控制版本") Long version
) {}
