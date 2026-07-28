package com.pip.studio.module.inspiration.service.expansion;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.service.cache.HotspotCacheService;
import com.pip.studio.module.inspiration.service.cache.HotspotCacheTtlPolicy;
import com.pip.studio.module.inspiration.service.cache.HotspotRedisKeyPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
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
        cacheService.setJson(key(payload.workspaceId(), payload.userId(), payload.sessionId()), payload, ttlPolicy.expansionSessionTtl());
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
        return cacheService.getJson(key(workspaceId, userId, sessionId), ExpansionSessionPayload.class)
                .orElseThrow(() -> new BusinessException(Code.HOTSPOT_EXPANSION_SESSION_EXPIRED));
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
        return LocalDateTime.now().plus(ttlPolicy.expansionSessionTtl()).toString();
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
