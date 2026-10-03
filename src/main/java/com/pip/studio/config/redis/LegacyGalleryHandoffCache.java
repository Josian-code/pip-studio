package com.pip.studio.config.redis;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/** 旧图片组短期交接的共享 Redis 存储；没有本机缓存或静默降级。 */
@Component
@RequiredArgsConstructor
public class LegacyGalleryHandoffCache {
    private final ObjectProvider<RedissonClient> clients;

    /**
     * 写入有界 JSON，超时后自然失效；调用方负责校验内容和身份。
     * @param workspaceId 空间 ID
     * @param operatorUserId 操作者 ID
     * @param id 服务端随机 UUID
     * @param json 已校验的交接快照
     * @param ttl 固定短期限
     */
    public void put(Long workspaceId, Long operatorUserId, String id, String json, Duration ttl) {
        try {
            redis().<String>getBucket(key(workspaceId, operatorUserId, id))
                    .set(json, ttl.toSeconds(), TimeUnit.SECONDS);
        } catch (BusinessException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new BusinessException(Code.CONTENT_GALLERY_HANDOFF_UNAVAILABLE);
        }
    }

    /**
     * 只读获取指定操作者的短期快照，不延长 TTL。
     * @param workspaceId 空间 ID
     * @param operatorUserId 操作者 ID
     * @param id 服务端随机 UUID
     * @return 原 JSON；过期时为空
     */
    public String get(Long workspaceId, Long operatorUserId, String id) {
        try {
            return redis().<String>getBucket(key(workspaceId, operatorUserId, id)).get();
        } catch (BusinessException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new BusinessException(Code.CONTENT_GALLERY_HANDOFF_UNAVAILABLE);
        }
    }

    private String key(Long workspaceId, Long operatorUserId, String id) {
        return RedisConstant.CONTENT_LEGACY_GALLERY_HANDOFF + workspaceId + ":" + operatorUserId + ":" + id;
    }

    private RedissonClient redis() {
        var client = clients.getIfAvailable();
        if (client == null) throw new BusinessException(Code.CONTENT_GALLERY_HANDOFF_UNAVAILABLE);
        return client;
    }
}
