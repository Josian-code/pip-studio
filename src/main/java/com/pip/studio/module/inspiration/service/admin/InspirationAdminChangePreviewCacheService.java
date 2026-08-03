package com.pip.studio.module.inspiration.service.admin;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.redis.RedisConstant;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminChangePreviewSnapshot;
import com.pip.studio.module.inspiration.service.cache.HotspotCacheService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 资讯选题后台高风险变更影响预览短缓存。
 */
@Service
@RequiredArgsConstructor
public class InspirationAdminChangePreviewCacheService {

    private static final Duration PREVIEW_TTL = Duration.ofMinutes(10);

    private final HotspotCacheService cacheService;

    /**
     * 保存不可变预览快照。
     *
     * @param snapshot 预览快照
     * @return 生成的预览 token
     */
    public String save(InspirationAdminChangePreviewSnapshot snapshot) {
        return save(snapshot, PREVIEW_TTL);
    }

    /**
     * 按版本化业务策略保存不可变预览快照。
     *
     * @param snapshot 预览快照
     * @param ttl      预览有效期
     * @return 生成的预览 token
     */
    public String save(InspirationAdminChangePreviewSnapshot snapshot, Duration ttl) {
        Duration safeTtl = ttl == null || ttl.isNegative() || ttl.isZero() ? PREVIEW_TTL : ttl;
        String token = UUID.randomUUID().toString();
        LocalDateTime now = LocalDateTime.now(java.time.Clock.systemUTC());
        snapshot.setPreviewToken(token);
        snapshot.setAsOfTime(now);
        snapshot.setExpiresTime(now.plus(safeTtl));
        cacheService.setJson(key(token), snapshot, safeTtl);
        return token;
    }

    /**
     * 校验预览 token 与当前对象和提交负载一致。
     *
     * @param token       预览 token
     * @param objectType  对象类型
     * @param objectId    对象 ID
     * @param version     对象版本
     * @param payloadHash 归一化提交负载 hash
     * @return 已校验快照
     */
    public InspirationAdminChangePreviewSnapshot require(
            String token,
            String objectType,
            Long objectId,
            Long version,
            String payloadHash
    ) {
        InspirationAdminChangePreviewSnapshot snapshot = cacheService.getJson(
                        key(token),
                        InspirationAdminChangePreviewSnapshot.class
                )
                .orElseThrow(() -> new BusinessException(Code.INSP_PREVIEW_EXPIRED));
        LocalDateTime now = LocalDateTime.now(java.time.Clock.systemUTC());
        if (snapshot.getExpiresTime() == null
                || !snapshot.getExpiresTime().isAfter(now)
                || !clean(snapshot.getObjectType()).equals(clean(objectType))
                || !equalsLong(snapshot.getObjectId(), objectId)
                || !equalsLong(snapshot.getObjectVersion(), version)
                || !clean(snapshot.getPayloadHash()).equals(clean(payloadHash))) {
            throw new BusinessException(Code.INSP_PREVIEW_EXPIRED);
        }
        return snapshot;
    }

    /**
     * 校验批量治理预览。批量快照的对象 ID 和版本固定为 0，实际目标版本保存在快照内容中。
     */
    public InspirationAdminChangePreviewSnapshot requireBatch(String token) {
        return require(token, "batch", 0L, 0L, "batch");
    }

    private String key(String token) {
        String value = clean(token);
        if (value.isBlank()) {
            throw new BusinessException(Code.INSP_PREVIEW_EXPIRED);
        }
        return RedisConstant.INSPIRATION_ADMIN_CHANGE_PREVIEW + value;
    }

    private boolean equalsLong(Long left, Long right) {
        return left != null && right != null && left.longValue() == right.longValue();
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
