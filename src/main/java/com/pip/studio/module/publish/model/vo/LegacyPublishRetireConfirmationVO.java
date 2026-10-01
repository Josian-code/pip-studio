package com.pip.studio.module.publish.model.vo;

import java.time.LocalDateTime;

/** 确认只停止原任务，不解锁平台占用，也不表示已核实平台无效果。 */
public record LegacyPublishRetireConfirmationVO(
        String commandId, String jobId, String accountId, String status, String inspectionHash,
        String note, LocalDateTime expiresAt
) {
}
