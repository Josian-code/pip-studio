package com.pip.studio.module.content.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 类型专有队列规格，创建和确认仍由原公共 Owner 完成。 */
public record ContentProductionJobSpecDTO(
        @Schema(description = "已注册受保护 Job 类型") String jobType,
        @Schema(description = "执行时间上限，秒") int timeoutSeconds,
        @Schema(description = "原租约恢复尝试上限，不授权重发外部步骤") int maxAttempts,
        @Schema(description = "队列显示名称") String displayName) { }
