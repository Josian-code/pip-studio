package com.pip.studio.module.publish.model.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 后台适配器运行状态；无近期心跳必须返回 unknown。 */
public record PublishAdapterRuntimeStatusDTO(
        String adapterKey,
        String instanceId,
        String deployVersion,
        String status,
        boolean ready,
        String healthStatus,
        String circuitState,
        LocalDateTime heartbeatTime,
        BigDecimal failureRate,
        Long averageLatencyMs
) {}
