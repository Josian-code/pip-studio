package com.pip.studio.module.publish.model.vo;

import com.pip.studio.module.publish.model.dto.PublishAdapterRuntimeStatusDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 适配器健康状态脱敏响应。 */
public record PublishAdapterRuntimeStatusVO(
        String adapterKey,
        String instanceId,
        String deployVersion,
        @Schema(description = "healthy/degraded/fault/unknown") String status,
        boolean ready,
        String healthStatus,
        String circuitState,
        String heartbeatTime,
        String failureRate,
        Long averageLatencyMs
) {
    public static PublishAdapterRuntimeStatusVO from(PublishAdapterRuntimeStatusDTO value) {
        return new PublishAdapterRuntimeStatusVO(value.adapterKey(), value.instanceId(),
                value.deployVersion(), value.status(), value.ready(), value.healthStatus(),
                value.circuitState(), value.heartbeatTime() == null ? null : value.heartbeatTime().toString(),
                value.failureRate() == null ? null : value.failureRate().toPlainString(),
                value.averageLatencyMs());
    }
}
