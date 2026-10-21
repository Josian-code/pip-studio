package com.pip.studio.module.inspiration.service.ops;

import com.pip.studio.config.redis.RedisConstant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Collection;
import org.redisson.api.BatchOptions;
import org.redisson.api.RBatch;

/**
 * 已清理订阅条目的 Redis 短标记，只用于改善过期深链体验。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class InspirationExpiredItemMarkerService {

    private static final int MARKER_BATCH_SIZE = 200;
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
        RBatch batch = null;
        int pending = 0;
        for (Long itemId : itemIds) {
            if (itemId == null) continue;
            try {
                if (batch == null) batch = client.createBatch(BatchOptions.defaults().skipResult());
                batch.getBucket(key(itemId)).setAsync("expired", MARKER_TTL);
                if (++pending == MARKER_BATCH_SIZE) {
                    executeMarkers(batch, pending);
                    batch = null;
                    pending = 0;
                }
            } catch (Exception ex) {
                log.warn("订阅条目过期标记入队失败，itemId={}", itemId, ex);
            }
        }
        if (batch != null) executeMarkers(batch, pending);
    }

    private void executeMarkers(RBatch batch, int count) {
        try {
            batch.execute();
        } catch (Exception ex) {
            log.warn("订阅条目过期标记批量写入失败，count={}", count, ex);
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
