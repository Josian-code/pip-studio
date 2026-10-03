package com.pip.studio.module.publish.model.vo;

import com.pip.studio.module.publish.model.dto.PlatformDisableImpactDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 平台停用影响聚合响应，不包含租户明细。 */
public record PlatformDisableImpactVO(
        @Schema(description = "已记录账号数") long recordedAccountCount,
        @Schema(description = "有效连接数") long activeConnectionCount,
        @Schema(description = "待处理发布包数") long pendingPackageCount,
        @Schema(description = "待执行数量") long pendingExecutionCount,
        @Schema(description = "运行中 Attempt 数") long runningAttemptCount,
        @Schema(description = "结果未知 Attempt 数") long unknownAttemptCount
) {
    public static PlatformDisableImpactVO from(PlatformDisableImpactDTO value) {
        return new PlatformDisableImpactVO(value.recordedAccountCount(), value.activeConnectionCount(),
                value.pendingPackageCount(), value.pendingExecutionCount(), value.runningAttemptCount(),
                value.unknownAttemptCount());
    }
}
