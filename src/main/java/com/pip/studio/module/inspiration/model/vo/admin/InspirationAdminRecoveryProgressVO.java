package com.pip.studio.module.inspiration.model.vo.admin;

import com.pip.studio.module.execution.model.dto.JobBatchRecoveryProgressDTO;

/** 无历史批次时返回空 ID 和零计数。 */
public record InspirationAdminRecoveryProgressVO(
        String jobId, boolean active, int total, int queued, int running, int recovered, int failed, int skipped
) {
    public static InspirationAdminRecoveryProgressVO from(JobBatchRecoveryProgressDTO row) {
        return row == null ? new InspirationAdminRecoveryProgressVO("", false, 0, 0, 0, 0, 0, 0)
                : new InspirationAdminRecoveryProgressVO(String.valueOf(row.getJobId()), Boolean.TRUE.equals(row.getActive()),
                row.getTotal(), row.getQueued(), row.getRunning(), row.getRecovered(), row.getFailed(), row.getSkipped());
    }
}
