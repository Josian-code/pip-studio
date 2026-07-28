package com.pip.studio.module.execution.model.dto;

import com.pip.studio.module.execution.model.vo.JobEventVO;
import lombok.Builder;
import lombok.Value;

/**
 * Job 事件摘要内部对象，用于列表和事件流快速展示持久化进度事实。
 */
@Value
@Builder
public class JobEventSummary {

    Long jobId;

    long eventCount;

    Long lastEventSeq;

    JobEventVO latestEvent;
}
