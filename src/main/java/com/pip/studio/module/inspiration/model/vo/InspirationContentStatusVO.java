package com.pip.studio.module.inspiration.model.vo;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 订阅原文补齐状态。
 */
@Value
@Builder
public class InspirationContentStatusVO {

    Long itemId;
    Long jobId;
    String contentStatus;
    String contentSource;
    BigDecimal contentQuality;
    LocalDateTime contentFetchedTime;
    String failureReason;
    Integer retryAfterSeconds;
}
