package com.pip.studio.module.external.publish.model.dto;

import java.time.LocalDateTime;

/**
 * 平台应用探测结果；消息必须是脱敏摘要，不能包含第三方原始响应或凭据。
 *
 * @param status healthy、degraded、fault、unknown 或 unavailable
 * @param reasonCode 稳定原因码
 * @param message 可展示的脱敏说明
 * @param checkedAtUtc 探测完成时间
 */
public record PlatformApplicationProbeResultDTO(
        String status,
        String reasonCode,
        String message,
        LocalDateTime checkedAtUtc
) {
}
