package com.pip.studio.module.execution.model.dto;

import lombok.Builder;
import lombok.Value;

/**
 * Job 对象级产物分页查询条件。
 */
@Value
@Builder
public class JobArtifactBatchResultQuery {

    Long workspaceId;
    Long jobId;
    String jobType;
    String summaryArtifactType;
    String itemArtifactType;
    String status;
    String reasonCode;
    Long channelId;
    String channelKey;
    int offset;
    int limit;
}
