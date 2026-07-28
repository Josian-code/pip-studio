package com.pip.studio.module.execution.model.dto;

import lombok.Builder;
import lombok.Value;

/**
 * 队列状态统计快照，用于 admin 聚合和内部队列观测。
 */
@Value
@Builder
public class QueueStatsSnapshot {

    Long queued;

    Long running;

    Long failed;

    Long canceled;

    Long completed;

    public long queuedValue() {
        return queued == null ? 0L : queued;
    }

    public long runningValue() {
        return running == null ? 0L : running;
    }

    public long failedValue() {
        return failed == null ? 0L : failed;
    }

    public long canceledValue() {
        return canceled == null ? 0L : canceled;
    }

    public long completedValue() {
        return completed == null ? 0L : completed;
    }
}
