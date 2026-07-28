package com.pip.studio.module.inspiration.model.dto;

import com.pip.studio.common.util.JsonPayloads;

import java.time.Instant;
import java.util.List;

/**
 * 灵感模块统一采集结果，负责承载渠道业务上下文和外部抓取诊断。
 *
 * @param sourceKey        渠道 key
 * @param sourceName       来源名称
 * @param channelId        渠道业务主键
 * @param sourceKind       真实来源类型：rss / json / html / custom
 * @param hotlistEnabled   是否具备热榜能力
 * @param subscriptionEnabled 是否具备订阅能力
 * @param inspirationType  灵感类型
 * @param fetchedAt        抓取时间
 * @param items            标准热点候选
 * @param adapterVersion   adapter 版本
 * @param configVersion    渠道配置版本
 * @param requestProfile   请求 profile
 * @param runtimeBudgetJson 运行预算 JSON
 * @param fieldCoverageJson 字段覆盖率 JSON
 * @param partial          是否部分成功
 * @param retryable        是否可重试
 * @param blockedStage     阻塞阶段
 * @param errorCode        错误码
 * @param errorMessage     脱敏错误摘要
 * @param rawPayloadDigest 原始响应摘要
 * @param diagnosticJson   adapter 结构化诊断 JSON
 * @param notModified      来源是否返回 304 未变化
 * @param statusCode       HTTP 状态码，非 HTTP adapter 使用 200
 * @param payloadBytes     原始响应字节数
 * @param durationMillis   外部请求耗时，单位毫秒
 * @param failureEvidenceCandidate 仅在失败或结构漂移时短暂传递的原始响应候选
 */
public record HotspotFetchResult(
        String sourceKey,
        String sourceName,
        Long channelId,
        String sourceKind,
        boolean hotlistEnabled,
        boolean subscriptionEnabled,
        String inspirationType,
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
        long durationMillis,
        HotspotFailureEvidenceCandidateDTO failureEvidenceCandidate
) {

    public HotspotFetchResult {
        sourceKey = JsonPayloads.text(sourceKey);
        sourceName = JsonPayloads.text(sourceName);
        sourceKind = JsonPayloads.blankDefault(sourceKind, "custom");
        inspirationType = JsonPayloads.text(inspirationType);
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
        failureEvidenceCandidate = failureEvidenceCandidate == null
                ? new HotspotFailureEvidenceCandidateDTO(new byte[0], "")
                : failureEvidenceCandidate;
    }

    public HotspotFetchResult(
            String sourceKey,
            String sourceName,
            Long channelId,
            String sourceKind,
            boolean hotlistEnabled,
            boolean subscriptionEnabled,
            String inspirationType,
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
                channelId,
                sourceKind,
                hotlistEnabled,
                subscriptionEnabled,
                inspirationType,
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
                0L,
                null
        );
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
                null,
                "custom",
                false,
                false,
                "",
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
                0L,
                null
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
                null,
                "custom",
                false,
                false,
                "",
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
                0L,
                null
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
            String rawPayloadDigest
    ) {
        this(sourceKey, sourceName, fetchedAt, items, partial, retryable, blockedStage, errorCode, errorMessage, rawPayloadDigest, "{}");
    }

    /**
     * 构造成功结果。
     *
     * @param channel      渠道配置
     * @param items        标准热点候选
     * @param blockedStage 阻塞阶段，可为空
     * @param partial      是否部分成功
     * @return 标准抓取结果
     */
    public static HotspotFetchResult success(
            HotspotFetchChannelDTO channel,
            List<HotspotFetchedItem> items,
            String blockedStage,
            boolean partial
    ) {
        return success(channel, items, blockedStage, partial, "");
    }

    /**
     * 构造带结构化诊断的成功结果。
     *
     * @param channel        渠道配置
     * @param items          标准热点候选
     * @param blockedStage   阻塞阶段，可为空
     * @param partial        是否部分成功
     * @param diagnosticJson adapter 结构化诊断 JSON
     * @return 标准抓取结果
     */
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
                null,
                safeChannel.sourceKind(),
                safeChannel.hotlistEnabled(),
                safeChannel.subscriptionEnabled(),
                "",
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
                false,
                200,
                0L,
                0L,
                null
        );
    }
}
