package com.pip.studio.module.publish.model.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** 适配器最近窗口的脱敏发布指标，不包含 Workspace、内容或第三方响应正文。 */
@Data
@NoArgsConstructor
public class PublishAdapterAttemptMetricsDTO {
    private long totalAttempts;
    private long failedAttempts;
    private BigDecimal failureRate;
    private Long averageLatencyMs;
}
