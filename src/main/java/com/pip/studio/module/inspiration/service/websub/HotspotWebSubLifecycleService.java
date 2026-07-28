package com.pip.studio.module.inspiration.service.websub;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotWebSubHubClient;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationUserFollow;
import com.pip.studio.module.inspiration.entity.TbInspirationWebSubSubscription;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationUserFollowMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationWebSubSubscriptionMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * WebSub hub/topic 发现状态同步、订阅、续期和取消生命周期服务。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class HotspotWebSubLifecycleService {

    private static final String STATUS_DISCOVERED = "discovered";
    private static final String STATUS_SUBSCRIBING = "subscribing";
    private static final String STATUS_SUBSCRIBED = "subscribed";
    private static final String STATUS_UNSUBSCRIBING = "unsubscribing";
    private static final String STATUS_UNSUBSCRIBED = "unsubscribed";
    private static final String STATUS_FAILED = "failed";
    private static final String VERIFICATION_UNVERIFIED = "unverified";
    private static final String VERIFICATION_PENDING = "pending";
    private static final String VERIFICATION_FAILED = "failed";
    private static final int MAX_RECONCILE_BATCH_SIZE = 500;
    private static final int MAX_RETRY_SECONDS = 3600;

    private final TbInspirationWebSubSubscriptionMapper subscriptionMapper;
    private final TbInspirationChannelMapper channelMapper;
    private final TbInspirationUserFollowMapper followMapper;
    private final HotspotWebSubSecretProvider secretProvider;
    private final HotspotWebSubHubClient hubClient;
    private final HotspotWebSubProperties properties;
    private Clock clock = Clock.systemUTC();

    @Autowired(required = false)
    public void setClock(Clock clock) {
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    /**
     * 将一次完整 Feed 抓取发现的 hub/topic 同步为独立技术状态。
     */
    @Transactional(rollbackFor = Exception.class)
    public void synchronizeDiscovery(
            TbInspirationChannel channel,
            HotspotFetchResult fetchResult
    ) {
        if (!secretProvider.operational()
                || channel == null
                || channel.getId() == null
                || !"rss".equals(clean(channel.getSourceKind()))
                || !Boolean.TRUE.equals(channel.getSubscriptionEnabled())
                || fetchResult == null) {
            return;
        }
        JsonNode discovery = JsonPayloads.parseJson(fetchResult.diagnosticJson()).path("webSub");
        boolean discoveryComplete = discovery.path("discoveryComplete").asBoolean(false);
        String topicUrl = clean(discovery.path("topicUrl").asText(""));
        List<String> hubUrls = jsonTextValues(discovery.path("hubUrls"));
        Set<SubscriptionIdentity> activeIdentities = new HashSet<>();
        if (!topicUrl.isBlank()) {
            for (String hubUrl : hubUrls) {
                SubscriptionIdentity identity = new SubscriptionIdentity(
                        channel.getId(),
                        sha256(hubUrl),
                        sha256(topicUrl)
                );
                activeIdentities.add(identity);
                ensureDiscoveredSubscription(channel.getId(), hubUrl, topicUrl);
            }
        }
        if (discoveryComplete) {
            markObsoleteSubscriptions(channel.getId(), activeIdentities);
        }
    }

    /**
     * 多实例领取并执行到期的订阅、续期、验证重试和取消动作。
     *
     * @return 本轮领取数量
     */
    public int reconcileDueSubscriptions() {
        if (!secretProvider.operational()) {
            return 0;
        }
        LocalDateTime now = utcNow();
        int batchSize = Math.max(
                1,
                Math.min(MAX_RECONCILE_BATCH_SIZE, properties.getReconcileBatchSize())
        );
        subscriptionMapper.markIneligibleSubscriptionsDue(now, batchSize);
        LocalDateTime reservedUntil = now.plusSeconds(Math.max(10, properties.getActionClaimSeconds()));
        List<Long> ids = subscriptionMapper.claimDueSubscriptionIds(
                now,
                reservedUntil,
                batchSize
        );
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        for (Long id : ids) {
            reconcileOne(id);
        }
        return ids.size();
    }

    /**
     * 记录 hub 主动拒绝订阅或取消验证。
     */
    public void markVerificationDenied(
            TbInspirationWebSubSubscription subscription,
            String mode,
            String reason
    ) {
        if (subscription == null || subscription.getId() == null) {
            return;
        }
        LocalDateTime now = utcNow();
        boolean activeLease = subscription.getLeaseExpiresAt() != null
                && subscription.getLeaseExpiresAt().isAfter(now);
        subscription.setStatus("unsubscribe".equals(clean(mode))
                ? STATUS_UNSUBSCRIBING
                : (activeLease ? STATUS_SUBSCRIBED : STATUS_FAILED));
        subscription.setVerificationStatus("denied");
        subscription.setFailureCount(safeFailureCount(subscription) + 1);
        subscription.setLastErrorCode("hub_denied_" + clean(mode));
        subscription.setLastErrorMessage(bounded(reason, 1024));
        subscription.setLastVerificationTime(now);
        subscription.setNextActionTime(now.plusSeconds(retryDelaySeconds(subscription.getFailureCount())));
        subscription.setDiagnosticJson(diagnosticJson(
                "verification_denied",
                clean(mode),
                0,
                reason
        ));
        subscriptionMapper.updateById(subscription);
    }

    private void reconcileOne(Long id) {
        TbInspirationWebSubSubscription subscription = id == null
                ? null
                : subscriptionMapper.selectById(id);
        if (subscription == null || subscription.getId() == null) {
            return;
        }
        TbInspirationChannel channel = channelMapper.selectById(subscription.getChannelId());
        boolean unsubscribe = STATUS_UNSUBSCRIBING.equals(clean(subscription.getStatus()))
                || !eligibleChannel(channel);
        if (unsubscribe && neverRequested(subscription)) {
            markUnsubscribedWithoutHubRequest(subscription);
            return;
        }
        requestHubAction(subscription, unsubscribe ? "unsubscribe" : "subscribe");
    }

    private void requestHubAction(
            TbInspirationWebSubSubscription subscription,
            String mode
    ) {
        boolean activeLease = subscription.getLeaseExpiresAt() != null
                && subscription.getLeaseExpiresAt().isAfter(utcNow());
        String actionStatus = "unsubscribe".equals(mode)
                ? STATUS_UNSUBSCRIBING
                : STATUS_SUBSCRIBING;
        LocalDateTime requestedAt = utcNow();
        subscription.setStatus(actionStatus);
        subscription.setVerificationStatus(VERIFICATION_PENDING);
        subscription.setLastRequestTime(requestedAt);
        subscription.setNextActionTime(
                requestedAt.plusSeconds(Math.max(30, properties.getVerificationTimeoutSeconds()))
        );
        subscription.setLastErrorCode("none");
        subscription.setLastErrorMessage("");
        subscription.setDiagnosticJson(diagnosticJson("request_started", mode, 0, ""));
        subscriptionMapper.updateById(subscription);

        String secret = secretProvider.resolveSecret(subscription.getSecretRef());
        String callbackUrl = secretProvider.callbackUrl(subscription.getCallbackKey());
        if (secret.isBlank() || callbackUrl.isBlank()) {
            markRequestFailure(
                    subscription,
                    "secret_unavailable",
                    "WebSub 派生签名密钥不可用",
                    activeLease
            );
            return;
        }
        try {
            HotspotWebSubHubClient.HubRequestResult result = hubClient.request(
                    subscription.getHubUrl(),
                    mode,
                    subscription.getTopicUrl(),
                    callbackUrl,
                    secret,
                    Math.max(300, properties.getRequestedLeaseSeconds())
            );
            LocalDateTime nextActionTime = requestedAt.plusSeconds(
                    Math.max(30, properties.getVerificationTimeoutSeconds())
            );
            subscriptionMapper.markRequestAccepted(
                    subscription.getId(),
                    actionStatus,
                    requestedAt,
                    nextActionTime,
                    diagnosticJson(
                            "request_accepted",
                            mode,
                            result.statusCode(),
                            ""
                    )
            );
        } catch (Exception ex) {
            markRequestFailure(
                    subscription,
                    "hub_request_failed",
                    JsonPayloads.valueOrEmpty(ex.getMessage()),
                    activeLease
            );
        }
    }

    private void markRequestFailure(
            TbInspirationWebSubSubscription subscription,
            String errorCode,
            String errorMessage,
            boolean activeLease
    ) {
        TbInspirationWebSubSubscription current = subscriptionMapper.selectById(subscription.getId());
        if (current == null
                || STATUS_SUBSCRIBED.equals(clean(current.getStatus()))
                || STATUS_UNSUBSCRIBED.equals(clean(current.getStatus()))) {
            return;
        }
        int failureCount = safeFailureCount(current) + 1;
        LocalDateTime now = utcNow();
        current.setStatus(STATUS_UNSUBSCRIBING.equals(clean(current.getStatus()))
                ? STATUS_UNSUBSCRIBING
                : (activeLease ? STATUS_SUBSCRIBED : STATUS_FAILED));
        current.setVerificationStatus(VERIFICATION_FAILED);
        current.setFailureCount(failureCount);
        current.setLastErrorCode(bounded(errorCode, 128));
        current.setLastErrorMessage(bounded(errorMessage, 1024));
        current.setNextActionTime(now.plusSeconds(retryDelaySeconds(failureCount)));
        current.setDiagnosticJson(diagnosticJson(
                "request_failed",
                "",
                0,
                errorMessage
        ));
        subscriptionMapper.updateById(current);
        log.warn("WebSub hub 请求失败，subscriptionId={}，channelId={}，errorCode={}",
                current.getId(), current.getChannelId(), current.getLastErrorCode());
    }

    private void ensureDiscoveredSubscription(Long channelId, String hubUrl, String topicUrl) {
        String hubHash = sha256(hubUrl);
        String topicHash = sha256(topicUrl);
        TbInspirationWebSubSubscription existing = findEffectiveSubscription(
                channelId,
                hubHash,
                topicHash
        );
        if (existing != null) {
            if (STATUS_FAILED.equals(clean(existing.getStatus()))) {
                existing.setStatus(STATUS_DISCOVERED);
                existing.setVerificationStatus(VERIFICATION_UNVERIFIED);
                existing.setNextActionTime(utcNow());
                existing.setLastErrorCode("none");
                existing.setLastErrorMessage("");
                subscriptionMapper.updateById(existing);
            }
            return;
        }
        String callbackKey = UUID.randomUUID().toString().replace("-", "");
        TbInspirationWebSubSubscription created = new TbInspirationWebSubSubscription();
        created.setId(IdWorker.getId());
        created.setChannelId(channelId);
        created.setHubUrl(clean(hubUrl));
        created.setHubUrlHash(hubHash);
        created.setTopicUrl(clean(topicUrl));
        created.setTopicUrlHash(topicHash);
        created.setCallbackKey(callbackKey);
        created.setSecretRef(secretProvider.secretReference(callbackKey));
        created.setStatus(STATUS_DISCOVERED);
        created.setVerificationStatus(VERIFICATION_UNVERIFIED);
        created.setLeaseSeconds(0);
        created.setNextActionTime(utcNow());
        created.setFailureCount(0);
        created.setLastErrorCode("none");
        created.setLastErrorMessage("");
        created.setDiagnosticJson(diagnosticJson("discovered", "", 0, ""));
        try {
            subscriptionMapper.insert(created);
        } catch (DuplicateKeyException ignored) {
            // 多实例同时发现同一 hub/topic 时由唯一索引收敛。
        }
    }

    private void markObsoleteSubscriptions(
            Long channelId,
            Set<SubscriptionIdentity> activeIdentities
    ) {
        List<TbInspirationWebSubSubscription> subscriptions = subscriptionMapper.selectList(
                new LambdaQueryWrapper<TbInspirationWebSubSubscription>()
                        .eq(TbInspirationWebSubSubscription::getChannelId, channelId)
                        .ne(TbInspirationWebSubSubscription::getStatus, STATUS_UNSUBSCRIBED)
        );
        for (TbInspirationWebSubSubscription subscription : subscriptions) {
            SubscriptionIdentity identity = new SubscriptionIdentity(
                    subscription.getChannelId(),
                    subscription.getHubUrlHash(),
                    subscription.getTopicUrlHash()
            );
            if (activeIdentities.contains(identity)
                    || STATUS_UNSUBSCRIBING.equals(clean(subscription.getStatus()))) {
                continue;
            }
            subscription.setStatus(STATUS_UNSUBSCRIBING);
            subscription.setVerificationStatus(VERIFICATION_PENDING);
            subscription.setNextActionTime(utcNow());
            subscription.setDiagnosticJson(diagnosticJson(
                    "discovery_removed",
                    "unsubscribe",
                    0,
                    ""
            ));
            subscriptionMapper.updateById(subscription);
        }
    }

    private TbInspirationWebSubSubscription findEffectiveSubscription(
            Long channelId,
            String hubHash,
            String topicHash
    ) {
        return subscriptionMapper.selectOne(
                new LambdaQueryWrapper<TbInspirationWebSubSubscription>()
                        .eq(TbInspirationWebSubSubscription::getChannelId, channelId)
                        .eq(TbInspirationWebSubSubscription::getHubUrlHash, hubHash)
                        .eq(TbInspirationWebSubSubscription::getTopicUrlHash, topicHash)
                        .ne(TbInspirationWebSubSubscription::getStatus, STATUS_UNSUBSCRIBED)
                        .last("LIMIT 1")
        );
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

    private boolean neverRequested(TbInspirationWebSubSubscription subscription) {
        return subscription.getLastRequestTime() == null
                && (STATUS_DISCOVERED.equals(clean(subscription.getStatus()))
                || STATUS_UNSUBSCRIBING.equals(clean(subscription.getStatus())));
    }

    private void markUnsubscribedWithoutHubRequest(TbInspirationWebSubSubscription subscription) {
        LocalDateTime now = utcNow();
        subscription.setStatus(STATUS_UNSUBSCRIBED);
        subscription.setVerificationStatus("verified");
        subscription.setLeaseSeconds(0);
        subscription.setLeaseExpiresAt(null);
        subscription.setRenewAt(null);
        subscription.setNextActionTime(now);
        subscription.setLastSuccessTime(now);
        subscription.setFailureCount(0);
        subscription.setLastErrorCode("none");
        subscription.setLastErrorMessage("");
        subscription.setDiagnosticJson(diagnosticJson(
                "unsubscribed_without_request",
                "unsubscribe",
                0,
                ""
        ));
        subscriptionMapper.updateById(subscription);
    }

    private List<String> jsonTextValues(JsonNode value) {
        if (value == null || !value.isArray()) {
            return List.of();
        }
        ArrayList<String> result = new ArrayList<>();
        value.forEach(item -> {
            String text = clean(item.asText(""));
            if (!text.isBlank() && !result.contains(text)) {
                result.add(text);
            }
        });
        return List.copyOf(result);
    }

    private int retryDelaySeconds(int failureCount) {
        int base = Math.max(10, properties.getRetryBaseSeconds());
        int exponent = Math.max(0, Math.min(6, failureCount - 1));
        return Math.min(MAX_RETRY_SECONDS, base * (1 << exponent));
    }

    private int safeFailureCount(TbInspirationWebSubSubscription subscription) {
        return subscription == null || subscription.getFailureCount() == null
                ? 0
                : Math.max(0, subscription.getFailureCount());
    }

    private String diagnosticJson(
            String action,
            String mode,
            int statusCode,
            String detail
    ) {
        ObjectNode diagnostic = JsonPayloads.objectNode();
        diagnostic.put("action", clean(action));
        diagnostic.put("mode", clean(mode));
        diagnostic.put("statusCode", Math.max(0, statusCode));
        diagnostic.put("detail", bounded(detail, 512));
        diagnostic.put("updatedAt", utcNow().toString());
        return JsonPayloads.toJsonString(diagnostic);
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256")
                            .digest(clean(value).getBytes(StandardCharsets.UTF_8))
            );
        } catch (Exception ex) {
            throw new IllegalStateException("WebSub 地址摘要计算失败", ex);
        }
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

    private record SubscriptionIdentity(
            Long channelId,
            String hubUrlHash,
            String topicUrlHash
    ) {
    }
}
