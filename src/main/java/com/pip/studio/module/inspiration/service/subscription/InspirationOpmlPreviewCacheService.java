package com.pip.studio.module.inspiration.service.subscription;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.redis.RedisConstant;
import com.pip.studio.module.inspiration.model.dto.InspirationOpmlPreviewSnapshot;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * OPML 预览短期缓存。预览令牌必须绑定 Workspace 和用户，不能跨租户复用。
 */
@Service
@RequiredArgsConstructor
public class InspirationOpmlPreviewCacheService {

    public static final Duration TTL = Duration.ofMinutes(30);
    public static final Duration IMPORT_TTL = Duration.ofHours(24);

    private final ObjectMapper objectMapper;
    private final ObjectProvider<RedissonClient> redissonClientProvider;

    /**
     * 保存预览快照。Redis 不可用时拒绝继续，避免返回一个无法导入的假令牌。
     */
    public void save(InspirationOpmlPreviewSnapshot snapshot) {
        RedissonClient client = requireClient();
        try {
            client.<String>getBucket(key(
                            snapshot.workspaceId(),
                            snapshot.userId(),
                            snapshot.token()
                    ))
                    .set(objectMapper.writeValueAsString(snapshot), TTL.toSeconds(), TimeUnit.SECONDS);
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.SERVER_CONNECT_FAIL, "OPML 预览缓存写入失败", ex);
        }
    }

    /**
     * 读取并校验预览快照归属。
     */
    public InspirationOpmlPreviewSnapshot require(Long workspaceId, Long userId, String token) {
        RedissonClient client = requireClient();
        try {
            RBucket<String> bucket = client.getBucket(key(workspaceId, userId, token));
            String payload = bucket.get();
            if (payload == null || payload.isBlank()) {
                throw new BusinessException(Code.INSPIRATION_OPML_PREVIEW_EXPIRED);
            }
            InspirationOpmlPreviewSnapshot snapshot =
                    objectMapper.readValue(payload, InspirationOpmlPreviewSnapshot.class);
            if (!workspaceId.equals(snapshot.workspaceId())
                    || !userId.equals(snapshot.userId())
                    || !token.equals(snapshot.token())) {
                throw new BusinessException(Code.ACCESS_DENIED);
            }
            return snapshot;
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.INSPIRATION_OPML_PREVIEW_EXPIRED, ex);
        }
    }

    /**
     * OPML 已提交异步 Job 后延长快照寿命，避免排队期间预览令牌提前过期。
     */
    public void retainForImport(InspirationOpmlPreviewSnapshot snapshot) {
        if (snapshot == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        RedissonClient client = requireClient();
        try {
            boolean retained = client.getBucket(key(
                            snapshot.workspaceId(),
                            snapshot.userId(),
                            snapshot.token()
                    ))
                    .expire(IMPORT_TTL.toSeconds(), TimeUnit.SECONDS);
            if (!retained) {
                throw new BusinessException(Code.INSPIRATION_OPML_PREVIEW_EXPIRED);
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.SERVER_CONNECT_FAIL, "OPML 导入快照续期失败", ex);
        }
    }

    private RedissonClient requireClient() {
        RedissonClient client = redissonClientProvider.getIfAvailable();
        if (client == null) {
            throw new BusinessException(Code.SERVER_CONNECT_FAIL, "OPML 导入需要 Redis 服务");
        }
        return client;
    }

    private String key(Long workspaceId, Long userId, String token) {
        String safeToken = token == null ? "" : token.trim();
        if (workspaceId == null || userId == null || !safeToken.matches("[A-Za-z0-9_-]{16,64}")) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return RedisConstant.INSPIRATION_OPML_PREVIEW
                + workspaceId
                + ":"
                + userId
                + ":"
                + safeToken;
    }
}
