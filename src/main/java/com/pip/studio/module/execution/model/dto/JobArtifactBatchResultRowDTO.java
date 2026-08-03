package com.pip.studio.module.execution.model.dto;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * Job 对象级产物行的跨模块传输对象。
 */
@Value
@Builder
public class JobArtifactBatchResultRowDTO {

    Long artifactId;
    String status;
    String payloadJson;
    LocalDateTime createTime;
}
