package com.pip.studio.module.publish.model.dto;

/** 平台停用影响查询内部聚合行。 */
public record PlatformDisableImpactRowDTO(
        long recordedAccountCount,
        long activeConnectionCount,
        long pendingPackageCount,
        long pendingExecutionCount,
        long runningAttemptCount,
        long unknownAttemptCount
) {}
