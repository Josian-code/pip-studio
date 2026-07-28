package com.pip.studio.module.inspiration.service.retention;

import com.pip.studio.config.redis.RedisConstant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Collection;
import java.util.concurrent.TimeUnit;

/**
 * 已清理订阅条目的 Redis 短标记，只用于改善过期深链体验。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class InspirationExpiredItemMarkerService {

    private static final Duration MARKER_TTL = Duration.ofDays(7);

    private final ObjectProvider<RedissonClient> redissonClientProvider;

    /**
     * Best-effort 标记已完成数据库清理的条目，Redis 故障不能反向影响保留事务。
     */
    public void markExpired(Collection<Long> itemIds) {
        RedissonClient client = redissonClientProvider.getIfAvailable();
        if (client == null || itemIds == null || itemIds.isEmpty()) {
            return;
        }
        for (Long itemId : itemIds) {
            if (itemId == null) {
                continue;
            }
            try {
                client.getBucket(key(itemId)).set("expired", MARKER_TTL.toSeconds(), TimeUnit.SECONDS);
            } catch (Exception ex) {
                log.warn("订阅条目过期标记写入失败，itemId={}", itemId, ex);
            }
        }
    }

    /**
     * 判断条目是否已被保留任务明确清理；Redis 不可用时按未知处理。
     */
    public boolean isExpired(Long itemId) {
        RedissonClient client = redissonClientProvider.getIfAvailable();
        if (client == null || itemId == null) {
            return false;
        }
        try {
            return client.getBucket(key(itemId)).isExists();
        } catch (Exception ex) {
            log.debug("订阅条目过期标记读取失败，itemId={}", itemId, ex);
            return false;
        }
    }

    private String key(Long itemId) {
        return RedisConstant.INSPIRATION_EXPIRED_ITEM + itemId;
    }
}
