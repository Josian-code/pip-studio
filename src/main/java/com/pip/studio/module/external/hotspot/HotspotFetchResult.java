package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;

import java.time.Instant;
import java.util.List;

/**
 * 热点第三方协议抓取结果，只包含外部响应和协议诊断。
 *
 * @param sourceKey         请求来源标识
 * @param sourceName        第三方来源名称
 * @param fetchedAt         抓取时间
 * @param items             第三方标准化条目
 * @param adapterVersion    adapter 版本
 * @param configVersion     外部配置版本
 * @param requestProfile    请求 profile
 * @param runtimeBudgetJson 外部请求预算 JSON
 * @param fieldCoverageJson 外部字段覆盖率 JSON
 * @param partial           是否部分成功
 * @param retryable         是否可重试
 * @param blockedStage      外部阻塞阶段
 * @param errorCode         外部错误码
 * @param errorMessage      脱敏错误摘要
 * @param rawPayloadDigest  原始响应摘要
 * @param diagnosticJson    外部协议诊断 JSON
 * @param notModified       来源是否返回 304 未变化
 * @param statusCode        HTTP 状态码，非 HTTP adapter 使用 200
 * @param payloadBytes      原始响应字节数
 * @param durationMillis    外部请求耗时，单位毫秒
 */
public record HotspotFetchResult(
        String sourceKey,
        String sourceName,
        String fetchedAt,
        List<HotspotFetchedItem> items,
        String adapterVersion,
        String configVersion,
        String requestProfile,
        String runtimeBudgetJson,
        String fieldCoverageJson,
        boolean partial,
        boolean retryable,
        String blockedStage,
        String errorCode,
        String errorMessage,
        String rawPayloadDigest,
        String diagnosticJson,
        boolean notModified,
        int statusCode,
        long payloadBytes,
        long durationMillis
) {

    public HotspotFetchResult {
        sourceKey = JsonPayloads.text(sourceKey);
        sourceName = JsonPayloads.text(sourceName);
        fetchedAt = JsonPayloads.text(fetchedAt).isBlank() ? Instant.now().toString() : JsonPayloads.text(fetchedAt);
        items = items == null ? List.of() : List.copyOf(items);
        adapterVersion = JsonPayloads.blankDefault(adapterVersion, "java-adapter-v2");
        configVersion = JsonPayloads.blankDefault(configVersion, "hotspot-source-profile-v2");
        requestProfile = JsonPayloads.text(requestProfile);
        runtimeBudgetJson = JsonPayloads.blankDefault(runtimeBudgetJson, "{}");
        fieldCoverageJson = JsonPayloads.blankDefault(fieldCoverageJson, "{}");
        blockedStage = JsonPayloads.text(blockedStage);
        errorCode = JsonPayloads.text(errorCode);
        errorMessage = JsonPayloads.text(errorMessage);
        rawPayloadDigest = JsonPayloads.text(rawPayloadDigest);
        diagnosticJson = JsonPayloads.blankDefault(diagnosticJson, "{}");
        statusCode = statusCode <= 0 ? 200 : statusCode;
        payloadBytes = Math.max(0L, payloadBytes);
        durationMillis = Math.max(0L, durationMillis);
    }

    public HotspotFetchResult(
            String sourceKey,
            String sourceName,
            String fetchedAt,
            List<HotspotFetchedItem> items,
            String adapterVersion,
            String configVersion,
            String requestProfile,
            String runtimeBudgetJson,
            String fieldCoverageJson,
            boolean partial,
            boolean retryable,
            String blockedStage,
            String errorCode,
            String errorMessage,
            String rawPayloadDigest,
            String diagnosticJson
    ) {
        this(
                sourceKey,
                sourceName,
                fetchedAt,
                items,
                adapterVersion,
                configVersion,
                requestProfile,
                runtimeBudgetJson,
                fieldCoverageJson,
                partial,
                retryable,
                blockedStage,
                errorCode,
                errorMessage,
                rawPayloadDigest,
                diagnosticJson,
                false,
                200,
                0L,
                0L
        );
    }

    public HotspotFetchResult(
            String sourceKey,
            String sourceName,
            String fetchedAt,
            List<HotspotFetchedItem> items,
            boolean partial,
            boolean retryable,
            String blockedStage,
            String errorCode,
            String errorMessage,
            String rawPayloadDigest,
            String diagnosticJson
    ) {
        this(
                sourceKey,
                sourceName,
                fetchedAt,
                items,
                "java-adapter-v2",
                "hotspot-source-profile-v2",
                "",
                "{}",
                "{}",
                partial,
                retryable,
                blockedStage,
                errorCode,
                errorMessage,
                rawPayloadDigest,
                diagnosticJson,
                false,
                200,
                0L,
                0L
        );
    }

    public static HotspotFetchResult success(
            HotspotFetchChannelDTO channel,
            List<HotspotFetchedItem> items,
            String blockedStage,
            boolean partial
    ) {
        return success(channel, items, blockedStage, partial, "");
    }

    public static HotspotFetchResult success(
            HotspotFetchChannelDTO channel,
            List<HotspotFetchedItem> items,
            String blockedStage,
            boolean partial,
            String diagnosticJson
    ) {
        HotspotFetchChannelDTO safeChannel = channel == null ? new HotspotFetchChannelDTO("") : channel;
        return new HotspotFetchResult(
                safeChannel.sourceKey(),
                safeChannel.sourceName(),
                Instant.now().toString(),
                items,
                partial,
                false,
                blockedStage,
                "",
                "",
                "",
                diagnosticJson
        );
    }

    HotspotFetchResult withDiagnosticJson(String diagnostic) {
        return new HotspotFetchResult(sourceKey, sourceName, fetchedAt, items, adapterVersion, configVersion,
                requestProfile, runtimeBudgetJson, fieldCoverageJson, partial, retryable, blockedStage,
                errorCode, errorMessage, rawPayloadDigest, diagnostic, notModified, statusCode, payloadBytes, durationMillis);
    }

    public static HotspotFetchResult httpSuccess(
            HotspotFetchChannelDTO channel,
            List<HotspotFetchedItem> items,
            String blockedStage,
            boolean partial,
            String diagnosticJson,
            HotspotConfiguredRequest.Response response
    ) {
        HotspotFetchChannelDTO safeChannel = channel == null ? new HotspotFetchChannelDTO("") : channel;
        HotspotConfiguredRequest.Response safeResponse = response == null
                ? new HotspotConfiguredRequest.Response("", java.util.Map.of())
                : response;
        return new HotspotFetchResult(
                safeChannel.sourceKey(),
                safeChannel.sourceName(),
                Instant.now().toString(),
                items,
                "java-adapter-v2",
                "hotspot-source-profile-v2",
                "",
                "{}",
                "{}",
                partial,
                false,
                blockedStage,
                "",
                "",
                "",
                diagnosticJson,
                safeResponse.notModified(),
                safeResponse.statusCode(),
                safeResponse.payloadBytes(),
                safeResponse.durationMillis()
        );
    }
}
