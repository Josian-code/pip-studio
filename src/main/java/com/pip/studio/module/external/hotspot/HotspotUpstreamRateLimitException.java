package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.util.JsonPayloads;

/**
 * 热点来源上游限流异常，保留 HTTP 状态和合法 Retry-After 退避信息。
 */
public final class HotspotUpstreamRateLimitException extends RuntimeException {

    private final int statusCode;
    private final int retryAfterSeconds;
    private final String retryAfterAt;

    public HotspotUpstreamRateLimitException(
            int statusCode,
            int retryAfterSeconds,
            String retryAfterAt
    ) {
        super("热点来源返回 " + Math.max(0, statusCode)
                + "，Retry-After=" + Math.max(0, retryAfterSeconds) + " 秒");
        this.statusCode = Math.max(0, statusCode);
        this.retryAfterSeconds = Math.max(0, retryAfterSeconds);
        this.retryAfterAt = JsonPayloads.valueOrEmpty(retryAfterAt).strip();
    }

    public int statusCode() {
        return statusCode;
    }

    public int retryAfterSeconds() {
        return retryAfterSeconds;
    }

    public String retryAfterAt() {
        return retryAfterAt;
    }
}
