package com.pip.studio.module.inspiration.model.dto;

import com.pip.studio.common.util.JsonPayloads;

import java.time.Instant;

/**
 * 热点来源联网验证结果。
 *
 * <p>该结果只描述本次外部来源验证，不代表采集记录成功，也不触碰渠道内容、权威快照和归一化事实。</p>
 */
public record HotspotSourceValidationResult(
        String channelKey,
        String channelName,
        boolean ok,
        String message,
        int statusCode,
        int itemCount,
        boolean partial,
        boolean retryable,
        String blockedStage,
        String errorCode,
        String errorMessage,
        String rawPayloadDigest,
        String diagnosticJson,
        String fieldCoverageJson,
        long payloadBytes,
        long durationMillis,
        String validatedAt
) {

    public HotspotSourceValidationResult {
        channelKey = JsonPayloads.text(channelKey);
        channelName = JsonPayloads.text(channelName);
        message = JsonPayloads.text(message);
        statusCode = statusCode <= 0 ? 200 : statusCode;
        itemCount = Math.max(0, itemCount);
        blockedStage = JsonPayloads.text(blockedStage);
        errorCode = JsonPayloads.text(errorCode);
        errorMessage = JsonPayloads.text(errorMessage);
        rawPayloadDigest = JsonPayloads.text(rawPayloadDigest);
        diagnosticJson = JsonPayloads.blankDefault(diagnosticJson, "{}");
        fieldCoverageJson = JsonPayloads.blankDefault(fieldCoverageJson, "{}");
        payloadBytes = Math.max(0L, payloadBytes);
        durationMillis = Math.max(0L, durationMillis);
        validatedAt = JsonPayloads.text(validatedAt).isBlank()
                ? Instant.now().toString()
                : JsonPayloads.text(validatedAt);
    }

    public HotspotSourceValidationResult withStatusCode(int nextStatusCode) {
        return new HotspotSourceValidationResult(
                channelKey,
                channelName,
                ok,
                message,
                nextStatusCode,
                itemCount,
                partial,
                retryable,
                blockedStage,
                errorCode,
                errorMessage,
                rawPayloadDigest,
                diagnosticJson,
                fieldCoverageJson,
                payloadBytes,
                durationMillis,
                validatedAt
        );
    }
}
