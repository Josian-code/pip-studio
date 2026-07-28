package com.pip.studio.module.execution.model.dto;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Builder;
import lombok.Value;

/**
 * Job 任务列表最新事件快照。
 */
@Value
@Builder
public class JobTaskRowEventDTO {

    Long eventId;

    Long jobId;

    Long commandId;

    Long eventSeq;

    String type;

    String stage;

    String status;

    String message;

    JsonNode payload;

    String createdAt;

    String visibility;

    String traceId;
}
