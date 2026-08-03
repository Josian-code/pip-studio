package com.pip.studio.module.external.hotspot.model.dto;

import java.time.LocalDateTime;

/**
 * 热点外部依赖探针结果。
 *
 * @param status             探针状态：healthy、degraded、fault、unknown
 * @param reasonCode         稳定原因码
 * @param responseTimeMillis 探针响应耗时，未发起请求时为空
 * @param checkedTime        实际检查时间
 * @param expiresTime        当前结果过期时间
 * @param probeType          探针类型：http、tcp、config
 */
public record HotspotDependencyProbeResult(
        String status,
        String reasonCode,
        Long responseTimeMillis,
        LocalDateTime checkedTime,
        LocalDateTime expiresTime,
        String probeType
) {
}
