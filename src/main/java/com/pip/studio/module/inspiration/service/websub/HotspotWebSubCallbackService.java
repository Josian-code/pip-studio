package com.pip.studio.module.inspiration.service.websub;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationUserFollow;
import com.pip.studio.module.inspiration.entity.TbInspirationWebSubSubscription;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationUserFollowMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationWebSubSubscriptionMapper;
import com.pip.studio.module.inspiration.model.vo.HotspotRefreshVO;
import com.pip.studio.module.inspiration.service.cache.HotspotRedisKeyPolicy;
import com.pip.studio.module.inspiration.service.collect.HotspotRefreshOrchestrationService;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * WebSub 匿名验证和内容通知的协议、安全与任务提交服务。
 */
@Service
@RequiredArgsConstructor
public class HotspotWebSubCallbackService {

    private static final int MAX_CHALLENGE_LENGTH = 4096;
    private static final int MIN_LEASE_SECONDS = 300;
    private static final int MAX_LEASE_SECONDS = 30 * 24 * 60 * 60;

    private final TbInspirationWebSubSubscriptionMapper subscriptionMapper;
    private final TbInspirationChannelMapper channelMapper;
    private final TbInspirationUserFollowMapper followMapper;
    private final HotspotWebSubSecretProvider secretProvider;
    private final HotspotWebSubLifecycleService lifecycleService;
    private final HotspotWebSubProperties properties;
    private final HotspotRefreshOrchestrationService refreshOrchestrationService;
    private final ObjectProvider<RedissonClient> redissonClientProvider;
    private Clock clock = Clock.systemUTC();

    /**
     * 处理 hub 的订阅或取消验证。
     */
    public VerificationResult verify(
            String callbackKey,
            String mode,
            String topicUrl,
            String challenge,
            Integer leaseSeconds,
            String reason
    ) {
        if (!secretProvider.operational()) {
            return VerificationResult.unavailable();
        }
        TbInspirationWebSubSubscription subscription = findByCallbackKey(callbackKey);
        if (subscription == null) {
            return VerificationResult.notFound();
        }
        String safeMode = clean(mode).toLowerCase(Locale.ROOT);
        if ("denied".equals(safeMode)) {
            lifecycleService.markVerificationDenied(subscription, safeMode, reason);
            return VerificationResult.noContent();
        }
        if (!"subscribe".equals(safeMode) && !"unsubscribe".equals(safeMode)) {
            return VerificationResult.badRequest();
        }
        if (!clean(subscription.getTopicUrl()).equals(clean(topicUrl))) {
            return VerificationResult.conflict();
        }
        String safeChallenge = JsonPayloads.valueOrEmpty(challenge);
        if (safeChallenge.isBlank() || safeChallenge.length() > MAX_CHALLENGE_LENGTH) {
            return VerificationResult.badRequest();
        }
        LocalDateTime now = utcNow();
        int updated;
        if ("subscribe".equals(safeMode)) {
            int safeLeaseSeconds = clamp(
                    leaseSeconds,
                    Math.max(MIN_LEASE_SECONDS, properties.getRequestedLeaseSeconds()),
                    MIN_LEASE_SECONDS,
                    MAX_LEASE_SECONDS
            );
            LocalDateTime leaseExpiresAt = now.plusSeconds(safeLeaseSeconds);
            double renewRatio = Math.max(0.5D, Math.min(0.95D, properties.getRenewRatio()));
            LocalDateTime renewAt = now.plusSeconds(
                    Math.max(60L, (long) Math.floor(safeLeaseSeconds * renewRatio))
            );
            updated = subscriptionMapper.confirmSubscription(
                    subscription.getId(),
                    clean(topicUrl),
                    safeLeaseSeconds,
                    now,
                    leaseExpiresAt,
                    renewAt,
                    verificationDiagnostic("subscribe", safeLeaseSeconds, "")
            );
        } else {
            updated = subscriptionMapper.confirmUnsubscribe(
                    subscription.getId(),
                    clean(topicUrl),
                    now,
                    verificationDiagnostic("unsubscribe", 0, "")
            );
        }
        return updated > 0
                ? VerificationResult.challenge(safeChallenge)
                : VerificationResult.conflict();
    }

    /**
     * 校验通知签名、速率和重放后提交权威 Feed 刷新 Job。
     */
    public CallbackResult acceptNotification(
            String callbackKey,
            byte[] body,
            String signature256,
            String signature
    ) {
        if (!secretProvider.operational()) {
            return CallbackResult.unavailable();
        }
        byte[] payload = body == null ? new byte[0] : body.clone();
        if (payload.length > Math.max(1, properties.getCallbackMaxBodyBytes())) {
            return CallbackResult.payloadTooLarge();
        }
        TbInspirationWebSubSubscription subscription = findByCallbackKey(callbackKey);
        if (!acceptsCallback(subscription)) {
            return CallbackResult.notFound();
        }
        String secret = secretProvider.resolveSecret(subscription.getSecretRef());
        if (secret.isBlank()
                || !validSignature(payload, secret, signature256, signature)) {
            return CallbackResult.unauthorized();
        }
        RedissonClient redissonClient = redissonClientProvider.getIfAvailable();
        if (redissonClient == null) {
            return CallbackResult.unavailable();
        }
        String payloadDigest = sha256(payload);
        if (!withinRateLimit(redissonClient, subscription.getId())) {
            return CallbackResult.rateLimited();
        }
        String replayKey = HotspotRedisKeyPolicy.webSubReplayKey(
                subscription.getId(),
                payloadDigest
        );
        RBucket<String> replayBucket = redissonClient.getBucket(replayKey);
        boolean reserved;
        try {
            reserved = replayBucket.trySet(
                    "processing",
                    Math.max(60, properties.getReplayWindowSeconds()),
                    TimeUnit.SECONDS
            );
        } catch (Exception ex) {
            return CallbackResult.unavailable();
        }
        if (!reserved) {
            return CallbackResult.accepted();
        }
        try {
            TbInspirationChannel channel = channelMapper.selectById(subscription.getChannelId());
            if (channel == null || clean(channel.getChannelKey()).isBlank()) {
                replayBucket.delete();
                return CallbackResult.notFound();
            }
            if (!eligibleChannel(channel)) {
                subscriptionMapper.markCallbackAccepted(
                        subscription.getId(),
                        utcNow(),
                        ignoredCallbackDiagnostic(payloadDigest, "channel_ineligible")
                );
                replayBucket.set(
                        "accepted",
                        Math.max(60, properties.getReplayWindowSeconds()),
                        TimeUnit.SECONDS
                );
                return CallbackResult.accepted();
            }
            HotspotRefreshVO refresh = refreshOrchestrationService.submitWebSubSourceRefreshJob(
                    channel.getChannelKey(),
                    payloadDigest.substring(0, Math.min(24, payloadDigest.length()))
            );
            if (refresh == null || !Boolean.TRUE.equals(refresh.getOk())) {
                replayBucket.delete();
                return CallbackResult.unavailable();
            }
            subscriptionMapper.markCallbackAccepted(
                    subscription.getId(),
                    utcNow(),
                    callbackDiagnostic(payloadDigest, refresh)
            );
            replayBucket.set(
                    "accepted",
                    Math.max(60, properties.getReplayWindowSeconds()),
                    TimeUnit.SECONDS
            );
            return CallbackResult.accepted();
        } catch (Exception ex) {
            try {
                replayBucket.delete();
            } catch (Exception ignored) {
                // 重放占位有 TTL；清理失败时依赖轮询继续兜底。
            }
            return CallbackResult.unavailable();
        }
    }

    public int maxBodyBytes() {
        return Math.max(1, properties.getCallbackMaxBodyBytes());
    }

    private boolean withinRateLimit(RedissonClient redissonClient, Long subscriptionId) {
        long epochMinute = Math.floorDiv(clock.instant().getEpochSecond(), 60L);
        String key = HotspotRedisKeyPolicy.webSubRateLimitKey(subscriptionId, epochMinute);
        try {
            RAtomicLong counter = redissonClient.getAtomicLong(key);
            long count = counter.incrementAndGet();
            if (count == 1L) {
                counter.expire(70L, TimeUnit.SECONDS);
            }
            return count <= Math.max(1, properties.getCallbackRateLimitPerMinute());
        } catch (Exception ex) {
            return false;
        }
    }

    private boolean validSignature(
            byte[] payload,
            String secret,
            String signature256,
            String signature
    ) {
        return matchesSignature(payload, secret, signature256, "sha256")
                || matchesDeclaredSignature(payload, secret, signature);
    }

    private boolean matchesDeclaredSignature(
            byte[] payload,
            String secret,
            String signature
    ) {
        for (String candidate : clean(signature).split(",")) {
            String value = clean(candidate).toLowerCase(Locale.ROOT);
            if (value.startsWith("sha256=")
                    && matchesSignature(payload, secret, value, "sha256")) {
                return true;
            }
            if (value.startsWith("sha1=")
                    && matchesSignature(payload, secret, value, "sha1")) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesSignature(
            byte[] payload,
            String secret,
            String signature,
            String algorithm
    ) {
        String value = clean(signature).toLowerCase(Locale.ROOT);
        String prefix = algorithm + "=";
        if (!value.startsWith(prefix)) {
            return false;
        }
        String expectedHex = value.substring(prefix.length());
        if (!expectedHex.matches("[0-9a-f]+")) {
            return false;
        }
        try {
            String macAlgorithm = "sha1".equals(algorithm) ? "HmacSHA1" : "HmacSHA256";
            Mac mac = Mac.getInstance(macAlgorithm);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), macAlgorithm));
            byte[] supplied = HexFormat.of().parseHex(expectedHex);
            byte[] calculated = mac.doFinal(payload);
            return MessageDigest.isEqual(calculated, supplied);
        } catch (Exception ignored) {
            return false;
        }
    }

    private boolean acceptsCallback(TbInspirationWebSubSubscription subscription) {
        if (subscription == null || subscription.getId() == null) {
            return false;
        }
        String status = clean(subscription.getStatus());
        String verification = clean(subscription.getVerificationStatus());
        return ("subscribing".equals(status) || "subscribed".equals(status))
                && ("pending".equals(verification) || "verified".equals(verification));
    }

    private boolean eligibleChannel(TbInspirationChannel channel) {
        boolean baseEligible = channel != null
                && "rss".equals(clean(channel.getSourceKind()))
                && Boolean.TRUE.equals(channel.getSubscriptionEnabled())
                && "executable_channel".equals(clean(channel.getEntryType()))
                && "active".equals(clean(channel.getLifecycleStatus()))
                && "ready".equals(clean(channel.getConfigStatus()))
                && "allowed".equals(clean(channel.getComplianceStatus()))
                && !"manual".equals(clean(channel.getCollectPolicy()))
                && !Boolean.TRUE.equals(channel.getManualRequired());
        if (!baseEligible) {
            return false;
        }
        if (!"on_follow".equals(clean(channel.getCollectPolicy()))) {
            return true;
        }
        return followMapper.selectCount(
                new LambdaQueryWrapper<TbInspirationUserFollow>()
                        .eq(TbInspirationUserFollow::getTargetType, "channel")
                        .eq(TbInspirationUserFollow::getTargetId, channel.getId())
                        .eq(TbInspirationUserFollow::getFollowScene, "subscription")
                        .eq(TbInspirationUserFollow::getFollowStatus, "active")
        ) > 0L;
    }

    private TbInspirationWebSubSubscription findByCallbackKey(String callbackKey) {
        String key = clean(callbackKey);
        if (key.isBlank()) {
            return null;
        }
        return subscriptionMapper.selectOne(
                new LambdaQueryWrapper<TbInspirationWebSubSubscription>()
                        .eq(TbInspirationWebSubSubscription::getCallbackKey, key)
                        .last("LIMIT 1")
        );
    }

    private String verificationDiagnostic(String mode, int leaseSeconds, String detail) {
        ObjectNode diagnostic = JsonPayloads.objectNode();
        diagnostic.put("action", "verification");
        diagnostic.put("mode", clean(mode));
        diagnostic.put("leaseSeconds", Math.max(0, leaseSeconds));
        diagnostic.put("detail", bounded(detail, 512));
        diagnostic.put("verifiedAt", utcNow().toString());
        return JsonPayloads.toJsonString(diagnostic);
    }

    private String callbackDiagnostic(String payloadDigest, HotspotRefreshVO refresh) {
        ObjectNode diagnostic = JsonPayloads.objectNode();
        diagnostic.put("action", "callback_accepted");
        diagnostic.put("payloadDigest", clean(payloadDigest));
        diagnostic.put("jobId", refresh == null || refresh.getJobId() == null ? 0L : refresh.getJobId());
        diagnostic.put("jobStatus", refresh == null ? "" : clean(refresh.getJobStatus()));
        diagnostic.put("acceptedAt", utcNow().toString());
        return JsonPayloads.toJsonString(diagnostic);
    }

    private String ignoredCallbackDiagnostic(String payloadDigest, String reason) {
        ObjectNode diagnostic = JsonPayloads.objectNode();
        diagnostic.put("action", "callback_ignored");
        diagnostic.put("payloadDigest", clean(payloadDigest));
        diagnostic.put("reason", clean(reason));
        diagnostic.put("acceptedAt", utcNow().toString());
        return JsonPayloads.toJsonString(diagnostic);
    }

    private String sha256(byte[] payload) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256")
                            .digest(payload == null ? new byte[0] : payload)
            );
        } catch (Exception ex) {
            throw new IllegalStateException("WebSub 回调摘要计算失败", ex);
        }
    }

    private int clamp(Integer value, int fallback, int min, int max) {
        int safeValue = value == null ? fallback : value;
        return Math.max(min, Math.min(max, safeValue));
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private String bounded(String value, int maxLength) {
        String text = clean(value);
        return text.length() <= maxLength ? text : text.substring(0, maxLength);
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).strip();
    }

    /**
     * WebSub 验证 HTTP 结果。
     */
    public record VerificationResult(int statusCode, String responseBody) {

        public static VerificationResult challenge(String challenge) {
            return new VerificationResult(200, JsonPayloads.valueOrEmpty(challenge));
        }

        public static VerificationResult noContent() {
            return new VerificationResult(204, "");
        }

        public static VerificationResult badRequest() {
            return new VerificationResult(400, "");
        }

        public static VerificationResult notFound() {
            return new VerificationResult(404, "");
        }

        public static VerificationResult conflict() {
            return new VerificationResult(409, "");
        }

        public static VerificationResult unavailable() {
            return new VerificationResult(503, "");
        }
    }

    /**
     * WebSub 通知 HTTP 结果。
     */
    public record CallbackResult(int statusCode) {

        public static CallbackResult accepted() {
            return new CallbackResult(204);
        }

        public static CallbackResult unauthorized() {
            return new CallbackResult(401);
        }

        public static CallbackResult notFound() {
            return new CallbackResult(404);
        }

        public static CallbackResult payloadTooLarge() {
            return new CallbackResult(413);
        }

        public static CallbackResult rateLimited() {
            return new CallbackResult(429);
        }

        public static CallbackResult unavailable() {
            return new CallbackResult(503);
        }
    }
}
