package com.pip.studio.module.execution.model.dto;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Job 对象级产物分页结果的跨模块传输对象。
 */
@Value
@Builder
public class JobArtifactBatchResultPageDTO {

    Long jobId;
    Long workspaceId;
    Long commandId;
    String commandStatus;
    String jobType;
    String jobStatus;
    String jobMessage;
    String traceId;
    String jobOutputJson;
    String summaryPayloadJson;
    LocalDateTime summaryCreateTime;
    long itemArtifactCount;
    long filteredTotal;
    List<JobArtifactBatchResultRowDTO> rows;
}
