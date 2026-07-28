package com.pip.studio.module.execution.model.dto;

import lombok.Builder;
import lombok.Value;

/**
 * 队列运行配置更新请求，用于 admin 到 job service 的内部调用。
 */
@Value
@Builder
public class QueueSettingsUpdate {

    Boolean dispatchEnabled;

    Integer maxConcurrency;

    Integer hotspotReservedPercent;

    Integer generalReservedPercent;

    /**
     * Redis 队列阻塞等待秒数，不用于数据库轮询。
     */
    Integer pollIntervalSeconds;

    Integer defaultTimeoutSeconds;

    Integer graceTimeoutSeconds;
}
