package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

/**
 * 灵感资讯后台批量治理任务受理结果。
 */
@Value
@Builder
public class InspirationAdminBatchJobVO {

    String action;
    Boolean accepted;
    Boolean alreadyActive;
    Integer matchedCount;
    Integer blockedCount;
    Long commandId;
    String commandStatus;
    Long jobId;
    String jobStatus;
    String traceId;
    String message;
}
