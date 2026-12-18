package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 灵感资讯后台批量治理结果分页。
 */
@Value
@Builder
public class InspirationAdminBatchResultPageVO {

    Long jobId;
    Long commandId;
    String commandStatus;
    String jobStatus;
    String jobMessage;
    String traceId;
    String action;
    InspirationAdminRecoveryProgressVO recoveryProgress;
    String artifactStatus;
    String paginationMode;
    Integer total;
    Integer succeeded;
    Integer failed;
    Integer skipped;
    Integer conflicted;
    Integer cancelled;
    List<InspirationAdminBatchResultItemVO> records;
    Long totalCount;
    LocalDateTime artifactTime;
}
