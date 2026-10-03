package com.pip.studio.module.publish.model.dto;

/** 平台停用时的脱敏影响摘要；不包含租户正文、账号名称或凭据。 */
public record PlatformDisableImpactDTO(
        long recordedAccountCount,
        long activeConnectionCount,
        long pendingPackageCount,
        long pendingExecutionCount,
        long runningAttemptCount,
        long unknownAttemptCount
) {}
