package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheTtlPolicy;
import com.pip.studio.module.inspiration.service.ops.HotspotRedisKeyPolicy;
import com.pip.studio.module.inspiration.model.dto.SubscriptionExpansionSessionDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * 热点 AI 发散临时会话服务，负责把未选择的发散结果放入 Redis，避免临时输出膨胀 PostgreSQL。
 */
@Service
@RequiredArgsConstructor
public class HotspotExpansionSessionService {

    private final HotspotCacheService cacheService;
    private final HotspotCacheTtlPolicy ttlPolicy;

    /**
     * 创建新的发散 session ID。
     *
     * @return session ID
     */
    public String newSessionId() {
        return UUID.randomUUID().toString();
    }

    /**
     * 写入热点发散 session。
     *
     * @param payload session 载荷
     */
    public void save(ExpansionSessionPayload payload) {
        if (payload == null || payload.workspaceId() == null || payload.userId() == null || blank(payload.sessionId()).isBlank()) {
            throw new BusinessException(Code.HOTSPOT_EXPANSION_INVALID);
        }
        Duration remaining = remaining(payload.expiresAt());
        String sessionKey = key(payload.workspaceId(), payload.userId(), payload.sessionId());
        cacheService.setJson(sessionKey, payload, remaining);
        if (!payload.equals(cacheService.getJson(sessionKey, ExpansionSessionPayload.class).orElse(null))) {
            throw new BusinessException(Code.HOTSPOT_EXPANSION_INVALID, "临时方向会话保存失败");
        }
    }

    /**
     * 读取热点发散 session。
     *
     * @param workspaceId 工作空间 ID
     * @param userId      用户 ID
     * @param sessionId   session ID
     * @return session 载荷
     */
    public ExpansionSessionPayload require(Long workspaceId, Long userId, String sessionId) {
        if (workspaceId == null || userId == null || blank(sessionId).isBlank()) {
            throw new BusinessException(Code.HOTSPOT_EXPANSION_SESSION_EXPIRED);
        }
        var payload = cacheService.getJson(key(workspaceId, userId, sessionId), ExpansionSessionPayload.class)
                .orElseThrow(() -> new BusinessException(Code.HOTSPOT_EXPANSION_SESSION_EXPIRED));
        remaining(payload.expiresAt());
        if (!workspaceId.equals(payload.workspaceId()) || !userId.equals(payload.userId())
                || !sessionId.equals(payload.sessionId())) {
            throw new BusinessException(Code.HOTSPOT_EXPANSION_SESSION_EXPIRED);
        }
        return payload;
    }

    /** 订阅发散复用同一空间/操作者/UUID 隔离与绝对 TTL，不将订阅 ID 冒充热点 ID。 */
    public void saveSubscription(SubscriptionExpansionSessionDTO payload) {
        saveManaged(payload);
    }

    /** 热点和订阅共用私有会话 TTL，但各自的来源身份必须由读取端校验。 */
    public void saveManaged(SubscriptionExpansionSessionDTO payload) {
        if (payload == null || payload.workspaceId() == null || payload.operatorUserId() == null
                || blank(payload.sessionId()).isBlank() || payload.source() == null
                || payload.source().reference() == null || payload.request() == null
                || payload.textInput() == null) {
            throw new BusinessException(Code.HOTSPOT_EXPANSION_INVALID);
        }
        String sessionKey = key(payload.workspaceId(), payload.operatorUserId(), payload.sessionId());
        cacheService.setJson(sessionKey, payload, remaining(payload.expiresAt()));
        if (!payload.equals(cacheService.getJson(sessionKey, SubscriptionExpansionSessionDTO.class).orElse(null))) {
            throw new BusinessException(Code.HOTSPOT_EXPANSION_INVALID, "临时方向会话保存失败");
        }
    }

    /** 只读订阅私有会话；类型、归属或过期不符时拒绝，不刷新截止时间。 */
    public SubscriptionExpansionSessionDTO requireSubscription(Long workspaceId, Long operatorUserId, String sessionId) {
        return requireManaged(workspaceId, operatorUserId, sessionId, false);
    }

    /** 按预期来源类型读取冻结输入，防止同一请求键在热点与订阅间串用。 */
    public SubscriptionExpansionSessionDTO requireManaged(Long workspaceId, Long operatorUserId, String sessionId,
            boolean hotspot) {
        if (workspaceId == null || operatorUserId == null || blank(sessionId).isBlank()) {
            throw new BusinessException(Code.HOTSPOT_EXPANSION_SESSION_EXPIRED);
        }
        var payload = cacheService.getJson(key(workspaceId, operatorUserId, sessionId), SubscriptionExpansionSessionDTO.class)
                .orElseThrow(() -> new BusinessException(Code.HOTSPOT_EXPANSION_SESSION_EXPIRED));
        remaining(payload.expiresAt());
        if (!java.util.Objects.equals(payload.workspaceId(), workspaceId)
                || !java.util.Objects.equals(payload.operatorUserId(), operatorUserId)
                || !java.util.Objects.equals(payload.sessionId(), sessionId)
                || payload.source() == null || payload.source().reference() == null
                || payload.source().reference().channelItemId() == null
                || (payload.source().reference().hotspotItemId() != null) != hotspot
                || !java.util.Objects.equals(payload.request().hotspotItemId(),
                    payload.source().reference().hotspotItemId())) {
            throw new BusinessException(Code.HOTSPOT_EXPANSION_SESSION_EXPIRED);
        }
        return payload;
    }

    /**
     * 构造 Redis key。
     *
     * @param workspaceId 工作空间 ID
     * @param userId      用户 ID
     * @param sessionId   session ID
     * @return Redis key
     */
    public String key(Long workspaceId, Long userId, String sessionId) {
        return HotspotRedisKeyPolicy.expansionSessionKey(workspaceId, userId, sessionId);
    }

    /**
     * 生成默认过期时间。
     *
     * @return ISO 时间字符串
     */
    public String defaultExpiresAt() {
        return Instant.now().plus(ttlPolicy.expansionSessionTtl()).toString();
    }

    private Duration remaining(String expiresAt) {
        try {
            Instant deadline;
            try {
                deadline = Instant.parse(expiresAt);
            } catch (java.time.format.DateTimeParseException legacy) {
                // 旧会话使用本机 LocalDateTime；只在其原始 Redis TTL 内保留可采用性。
                deadline = LocalDateTime.parse(expiresAt).atZone(ZoneId.systemDefault()).toInstant();
            }
            Duration remaining = Duration.between(Instant.now(), deadline);
            if (remaining.getSeconds() < 1 || remaining.compareTo(ttlPolicy.expansionSessionTtl()) > 0) {
                throw new BusinessException(Code.HOTSPOT_EXPANSION_SESSION_EXPIRED);
            }
            return remaining;
        } catch (java.time.format.DateTimeParseException | NullPointerException exception) {
            throw new BusinessException(Code.HOTSPOT_EXPANSION_SESSION_EXPIRED);
        }
    }

    private String blank(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    /**
     * 热点发散 Redis session 载荷。
     */
    public record ExpansionSessionPayload(
            String sessionId,
            Long workspaceId,
            Long userId,
            Long itemId,
            Long targetAccountId,
            String targetPlatformKey,
            String contentForm,
            String personaSnapshotJson,
            String preferenceSnapshotJson,
            String requestJson,
            String generationStatus,
            Long commandId,
            Long jobId,
            String createdAt,
            String expiresAt,
            String errorCode,
            String errorMessage,
            List<ExpansionSessionItemPayload> items
    ) {
    }

    /**
     * 热点发散 Redis session 中的临时选题包。
     */
    public record ExpansionSessionItemPayload(
            Long sessionItemId,
            String topicTitle,
            String angleType,
            String recommendedPlatformKey,
            String contentForm,
            String targetAudience,
            String coreViewpoint,
            List<String> outline,
            List<String> referenceLinks,
            List<String> riskTips,
            Integer sortWeight
    ) {
    }
}
