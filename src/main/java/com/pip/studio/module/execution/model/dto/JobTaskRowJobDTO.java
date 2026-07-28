package com.pip.studio.module.execution.model.dto;

import lombok.Builder;
import lombok.Value;

/**
 * Job 任务列表行的持久化事件摘要。
 */
@Value
@Builder
public class JobTaskRowJobDTO {

    Long jobId;

    Long workspaceId;

    Long eventCount;

    Long lastEventSeq;

    JobTaskRowEventDTO latestEvent;
}
