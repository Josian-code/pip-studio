package com.pip.studio.module.inspiration.service.collect;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/**
 * 热点渠道自适应刷新策略，根据内容变化和来源缓存提示计算可解释的下一次采集间隔。
 */
@Service
public class HotspotAdaptiveRefreshPolicy {

    /**
     * 自适应刷新算法版本，写入渠道运行画像用于审计和灰度回滚。
     */
    public static final String ALGORITHM_VERSION = "adaptive-refresh-v1";
    /**
     * 未配置渠道间隔时使用的默认秒数。
     */
    private static final int DEFAULT_INTERVAL_SECONDS = 1800;
    /**
     * 相对变化低于该比例时保持上一次间隔，避免调度频率来回震荡。
     */
    private static final double HYSTERESIS_RATIO = 0.15D;
    /**
     * 新内容变化间隔进入 EWMA 时的权重。
     */
    private static final double CHANGE_EWMA_ALPHA = 0.30D;
    /**
     * 稳定抖动幅度，最终间隔在目标值上下百分之五范围内。
     */
    private static final double JITTER_RATIO = 0.05D;

    private final Clock clock;

    public HotspotAdaptiveRefreshPolicy(Clock clock) {
        this.clock = clock;
    }

    /**
     * 计算一次成功采集后的刷新决策。
     *
     * @param channel     渠道
     * @param result      持久化统计
     * @param fetchResult 外部抓取结果
     * @return 自适应刷新决策
     */
    public RefreshDecision success(
            TbInspirationChannel channel,
            HotspotPersistenceService.PersistResult result,
            HotspotFetchResult fetchResult
    ) {
        HotspotPersistenceService.PersistResult safeResult = result == null
                ? HotspotPersistenceService.PersistResult.empty()
                : result;
        RuntimeSnapshot previous = runtimeSnapshot(channel);
        int baseInterval = baseIntervalSeconds(channel);
        IntervalBounds bounds = intervalBounds(channel, baseInterval);
        boolean contentChanged = safeResult.insertedCount() > 0 || safeResult.updatedCount() > 0;
        Instant now = clock.instant();
        int unchangedStreak = contentChanged ? 0 : previous.unchangedStreak() + 1;
        long changeEwmaSeconds = previous.changeIntervalEwmaSeconds();
        String lastContentChangeTime = previous.lastContentChangeTime();
        int targetInterval;
        String reasonCode;

        if (contentChanged) {
            long observedChangeInterval = observedChangeIntervalSeconds(previous, now, baseInterval);
            changeEwmaSeconds = previous.changeIntervalEwmaSeconds() <= 0L
                    ? observedChangeInterval
                    : Math.round(
                            previous.changeIntervalEwmaSeconds() * (1D - CHANGE_EWMA_ALPHA)
                                    + observedChangeInterval * CHANGE_EWMA_ALPHA
                    );
            targetInterval = clamp(
                    Math.min(baseInterval, Math.round(changeEwmaSeconds * 0.75D)),
                    bounds.minimumSeconds(),
                    bounds.maximumSeconds()
            );
            reasonCode = "content_changed_accelerate";
            lastContentChangeTime = now.toString();
        } else {
            double backoffFactor = 1D + Math.min(8, unchangedStreak) * 0.25D;
            targetInterval = clamp(
                    Math.round(baseInterval * backoffFactor),
                    bounds.minimumSeconds(),
                    bounds.maximumSeconds()
            );
            reasonCode = fetchResult != null && fetchResult.notModified()
                    ? "not_modified_backoff"
                    : "unchanged_backoff";
        }

        int sourceHintSeconds = sourceHintSeconds(fetchResult, now);
        if (sourceHintSeconds > targetInterval) {
            targetInterval = clamp(
                    sourceHintSeconds,
                    bounds.minimumSeconds(),
                    bounds.maximumSeconds()
            );
            reasonCode = "server_cache_hint";
        }
        if (previous.effectiveIntervalSeconds() > 0
                && relativeDifference(previous.effectiveIntervalSeconds(), targetInterval) < HYSTERESIS_RATIO) {
            targetInterval = previous.effectiveIntervalSeconds();
            reasonCode = "hysteresis_hold";
        }
        int effectiveInterval = stableJitterSeconds(channel, targetInterval, bounds);
        return new RefreshDecision(
                effectiveInterval,
                previous.effectiveIntervalSeconds() > 0
                        ? previous.effectiveIntervalSeconds()
                        : baseInterval,
                reasonCode,
                changeEwmaSeconds,
                unchangedStreak,
                lastContentChangeTime,
                "ready",
                sourceHintSeconds,
                now.toString()
        );
    }

    /**
     * 计算失败采集后的刷新决策。
     *
     * @param channel        渠道
     * @param backoffSeconds 失败退避秒数
     * @param manualRequired 是否已经需要人工介入
     * @return 失败刷新决策
     */
    public RefreshDecision failure(
            TbInspirationChannel channel,
            int backoffSeconds,
            boolean manualRequired
    ) {
        return failure(channel, backoffSeconds, manualRequired, "failure_backoff");
    }

    /**
     * 计算带明确原因码的失败刷新决策。
     *
     * @param channel        渠道
     * @param backoffSeconds 失败退避秒数
     * @param manualRequired 是否已经需要人工介入
     * @param reasonCode     调度原因码
     * @return 失败刷新决策
     */
    public RefreshDecision failure(
            TbInspirationChannel channel,
            int backoffSeconds,
            boolean manualRequired,
            String reasonCode
    ) {
        RuntimeSnapshot previous = runtimeSnapshot(channel);
        int baseInterval = baseIntervalSeconds(channel);
        int effectiveInterval = Math.max(1, backoffSeconds);
        return new RefreshDecision(
                effectiveInterval,
                previous.effectiveIntervalSeconds() > 0
                        ? previous.effectiveIntervalSeconds()
                        : baseInterval,
                manualRequired
                        ? "manual_intervention_required"
                        : defaultText(reasonCode, "failure_backoff"),
                previous.changeIntervalEwmaSeconds(),
                previous.unchangedStreak(),
                previous.lastContentChangeTime(),
                manualRequired ? "failed" : previous.activationStatus(),
                0,
                clock.instant().toString()
        );
    }

    /**
     * 将刷新决策合并到渠道的 collectionRuntime 运行画像。
     *
     * @param channel  渠道
     * @param decision 刷新决策
     */
    public void apply(TbInspirationChannel channel, RefreshDecision decision) {
        if (channel == null || decision == null) {
            return;
        }
        JsonNode parsed = JsonPayloads.parseJson(channel.getMetaJson());
        ObjectNode root = parsed != null && parsed.isObject()
                ? (ObjectNode) parsed.deepCopy()
                : JsonPayloads.objectNode();
        JsonNode runtimeNode = root.path("collectionRuntime");
        ObjectNode runtime = runtimeNode.isObject()
                ? (ObjectNode) runtimeNode.deepCopy()
                : JsonPayloads.objectNode();
        runtime.put("algorithmVersion", ALGORITHM_VERSION);
        runtime.put("effectiveIntervalSeconds", decision.effectiveIntervalSeconds());
        runtime.put("previousIntervalSeconds", decision.previousIntervalSeconds());
        runtime.put("reasonCode", decision.reasonCode());
        runtime.put("changeIntervalEwmaSeconds", decision.changeIntervalEwmaSeconds());
        runtime.put("unchangedStreak", decision.unchangedStreak());
        runtime.put("lastContentChangeTime", clean(decision.lastContentChangeTime()));
        runtime.put("activationStatus", clean(decision.activationStatus()));
        runtime.put("sourceHintSeconds", decision.sourceHintSeconds());
        runtime.put("decisionTime", clean(decision.decisionTime()));
        root.set("collectionRuntime", runtime);
        channel.setMetaJson(JsonPayloads.toJsonString(root));
    }

    private RuntimeSnapshot runtimeSnapshot(TbInspirationChannel channel) {
        JsonNode runtime = JsonPayloads.parseJson(channel == null ? "" : channel.getMetaJson())
                .path("collectionRuntime");
        return new RuntimeSnapshot(
                positiveInt(runtime.path("effectiveIntervalSeconds").asInt(0)),
                Math.max(0L, runtime.path("changeIntervalEwmaSeconds").asLong(0L)),
                Math.max(0, runtime.path("unchangedStreak").asInt(0)),
                clean(runtime.path("lastContentChangeTime").asText("")),
                defaultText(runtime.path("activationStatus").asText(""), "waiting_activation")
        );
    }

    private IntervalBounds intervalBounds(TbInspirationChannel channel, int baseInterval) {
        boolean hotlist = channel != null
                && Boolean.TRUE.equals(channel.getHotlistEnabled());
        boolean coreHotlist = hotlist && (
                Boolean.TRUE.equals(channel.getPrimaryHotlist())
                        || channel.getPriority() != null
                        && channel.getPriority() > 0
                        && channel.getPriority() <= 20
        );
        if (coreHotlist) {
            return new IntervalBounds(
                    Math.max(30, Math.min(baseInterval, 60)),
                    Math.max(baseInterval, 900)
            );
        }
        if (hotlist) {
            return new IntervalBounds(
                    Math.max(60, Math.min(baseInterval, 300)),
                    Math.max(baseInterval, 3600)
            );
        }
        return new IntervalBounds(
                Math.max(60, Math.min(baseInterval, 300)),
                Math.max(baseInterval, 86_400)
        );
    }

    private int sourceHintSeconds(HotspotFetchResult fetchResult, Instant now) {
        JsonNode diagnostic = JsonPayloads.parseJson(fetchResult == null ? "" : fetchResult.diagnosticJson());
        JsonNode checkpoint = diagnostic.path("outputCheckpoint");
        int cacheControlSeconds = cacheControlMaxAge(checkpoint.path("cacheControl").asText(""));
        int expiresSeconds = expiresSeconds(checkpoint.path("expires").asText(""), now);
        int robotsDelaySeconds = (int) Math.min(
                Integer.MAX_VALUE,
                Math.max(0L, diagnostic.path("webCrawlPolicy").path("crawlDelayMillis").asLong(0L) / 1000L)
        );
        return Math.max(Math.max(cacheControlSeconds, expiresSeconds), robotsDelaySeconds);
    }

    private int cacheControlMaxAge(String cacheControl) {
        String text = clean(cacheControl).toLowerCase(Locale.ROOT);
        if (text.isBlank()) {
            return 0;
        }
        for (String directive : text.split(",")) {
            String candidate = directive.trim();
            if (!candidate.startsWith("s-maxage=") && !candidate.startsWith("max-age=")) {
                continue;
            }
            int separator = candidate.indexOf('=');
            if (separator < 0 || separator == candidate.length() - 1) {
                continue;
            }
            try {
                return Math.max(0, Integer.parseInt(candidate.substring(separator + 1).replace("\"", "").trim()));
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }

    private int expiresSeconds(String expires, Instant now) {
        String text = clean(expires);
        if (text.isBlank()) {
            return 0;
        }
        try {
            Instant expiry = ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
            long seconds = expiry.getEpochSecond() - now.getEpochSecond();
            return seconds <= 0L ? 0 : (int) Math.min(Integer.MAX_VALUE, seconds);
        } catch (DateTimeParseException ignored) {
            return 0;
        }
    }

    private long observedChangeIntervalSeconds(
            RuntimeSnapshot previous,
            Instant now,
            int fallbackSeconds
    ) {
        String lastChanged = clean(previous.lastContentChangeTime());
        if (lastChanged.isBlank()) {
            return Math.max(1, fallbackSeconds);
        }
        try {
            long seconds = now.getEpochSecond() - Instant.parse(lastChanged).getEpochSecond();
            return Math.max(1L, seconds);
        } catch (DateTimeParseException ignored) {
            return Math.max(1, fallbackSeconds);
        }
    }

    private int stableJitterSeconds(
            TbInspirationChannel channel,
            int targetSeconds,
            IntervalBounds bounds
    ) {
        String stableKey = channel == null
                ? ""
                : defaultText(channel.getChannelKey(), String.valueOf(channel.getId()));
        int bucket = Math.floorMod(stableKey.hashCode(), 1001) - 500;
        double ratio = bucket / 500D * JITTER_RATIO;
        return clamp(
                Math.round(targetSeconds * (1D + ratio)),
                bounds.minimumSeconds(),
                bounds.maximumSeconds()
        );
    }

    private double relativeDifference(int previous, int current) {
        int denominator = Math.max(1, previous);
        return Math.abs((double) current - previous) / denominator;
    }

    private int baseIntervalSeconds(TbInspirationChannel channel) {
        Integer configured = channel == null ? null : channel.getRefreshIntervalSeconds();
        return configured == null || configured <= 0 ? DEFAULT_INTERVAL_SECONDS : configured;
    }

    private int clamp(long value, int minimum, int maximum) {
        return (int) Math.max(minimum, Math.min(maximum, value));
    }

    private int positiveInt(Integer value) {
        return value == null || value <= 0 ? 0 : value;
    }

    private String defaultText(String value, String fallback) {
        String text = clean(value);
        return text.isBlank() ? clean(fallback) : text;
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * 一次可解释的刷新策略决策。
     */
    public record RefreshDecision(
            int effectiveIntervalSeconds,
            int previousIntervalSeconds,
            String reasonCode,
            long changeIntervalEwmaSeconds,
            int unchangedStreak,
            String lastContentChangeTime,
            String activationStatus,
            int sourceHintSeconds,
            String decisionTime
    ) {
    }

    private record RuntimeSnapshot(
            int effectiveIntervalSeconds,
            long changeIntervalEwmaSeconds,
            int unchangedStreak,
            String lastContentChangeTime,
            String activationStatus
    ) {
    }

    private record IntervalBounds(int minimumSeconds, int maximumSeconds) {
    }
}
