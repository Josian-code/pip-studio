package com.pip.studio.module.execution.service;

import com.pip.studio.module.execution.entity.TbCommandRequest;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;

/**
 * execution 模块内部的跨模块引用快照转换器。
 */
final class ExecutionRefs {

    private ExecutionRefs() {
    }

    static CommandRefDTO toCommandRef(TbCommandRequest command) {
        if (command == null || command.getId() == null) {
            return null;
        }
        return new CommandRefDTO(
                command.getId(),
                command.getWorkspaceId(),
                command.getOperatorUserId(),
                command.getActivePlatformAccountId(),
                command.getCommandType(),
                command.getCommandSource(),
                command.getIdempotencyKey(),
                command.getStatus(),
                command.getRequiresConfirmation(),
                command.getRiskLevel(),
                command.getConfirmedTime(),
                command.getRequestJson(),
                command.getOperatingBriefSnapshotId(),
                command.getPolicySnapshotJson(),
                // 存储层的 0 与 NULL 均表示未预占；创作确认和任务执行只认实际预占 ID。
                Long.valueOf(0L).equals(command.getQuotaReservationId()) ? null : command.getQuotaReservationId(),
                command.getResultJson(),
                command.getErrorCode(),
                command.getErrorMessage(),
                command.getTraceId(),
                command.getCreateTime(),
                command.getUpdateTime(),
                command.getMetaJson()
        );
    }

    static JobRefDTO toJobRef(TbJob job) {
        if (job == null || job.getId() == null) {
            return null;
        }
        return new JobRefDTO(
                job.getId(),
                job.getWorkspaceId(),
                job.getCommandId(),
                job.getParentJobId(),
                job.getJobKey(),
                job.getTraceId(),
                job.getUserId(),
                job.getAccountId(),
                job.getArticleId(),
                job.getType(),
                job.getStatus(),
                job.getInputJson(),
                job.getOutputJson(),
                job.getMessage(),
                job.getAttempts(),
                job.getMaxAttempts(),
                job.getTimeoutSeconds(),
                job.getCancelRequested(),
                job.getStartedAt(),
                job.getFinishedAt(),
                job.getWorkerId(),
                job.getLeaseOwner(),
                job.getLeaseExpiresAt(),
                job.getLeaseExpireTime()
        );
    }
}
