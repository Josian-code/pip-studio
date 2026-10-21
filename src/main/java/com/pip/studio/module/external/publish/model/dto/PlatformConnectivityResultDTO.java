package com.pip.studio.module.external.publish.model.dto;

import java.time.Instant;

/** 无账号凭据的网络探测结果；HTTP 响应不代表授权或发布成功。 */
public record PlatformConnectivityResultDTO(String platformKey, String status, String endpoint,
        Integer httpStatus, long elapsedMs, Instant checkedAt, String message) {}
