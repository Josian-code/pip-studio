package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.service.ops.HotspotRedisKeyPolicy;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * 渠道采集分布式锁边界。
 *
 * <p>锁获取失败时保持原有 fail-closed 语义：跳过本次采集，等待后续调度重试。</p>
 */
@Component
@Slf4j
public class HotspotCollectLockService {

    private final ObjectProvider<RedissonClient> redissonClientProvider;

    public HotspotCollectLockService(ObjectProvider<RedissonClient> redissonClientProvider) {
        this.redissonClientProvider = redissonClientProvider;
    }

    public LockHandle acquire(TbInspirationChannel channel, int leaseSeconds) {
        RedissonClient redissonClient;
        try {
            redissonClient = redissonClientProvider == null ? null : redissonClientProvider.getIfAvailable();
        } catch (Exception ex) {
            log.warn(
                    "获取热点渠道采集锁 Redis 客户端失败，跳过本次渠道采集，channelKey={}",
                    channelKey(channel),
                    ex
            );
            return LockHandle.skipped();
        }
        if (redissonClient == null) {
            log.warn("热点渠道采集锁 Redis 客户端不可用，跳过本次渠道采集，channelKey={}", channelKey(channel));
            return LockHandle.skipped();
        }
        try {
            RLock lock = redissonClient.getLock(HotspotRedisKeyPolicy.channelLockKey(channelKey(channel)));
            boolean acquired = lock.tryLock(0L, Math.max(1, leaseSeconds), TimeUnit.SECONDS);
            return acquired ? new LockHandle(true, lock) : LockHandle.skipped();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return LockHandle.skipped();
        } catch (Exception ex) {
            log.warn("获取热点渠道采集锁失败，跳过本次渠道采集，channelKey={}", channelKey(channel), ex);
            return LockHandle.skipped();
        }
    }

    private String channelKey(TbInspirationChannel channel) {
        return channel == null || channel.getChannelKey() == null ? "" : channel.getChannelKey().trim();
    }

    public record LockHandle(boolean acquired, RLock lock) implements AutoCloseable {

        private static LockHandle skipped() {
            return new LockHandle(false, null);
        }

        @Override
        public void close() {
            if (lock == null) {
                return;
            }
            try {
                if (lock.isHeldByCurrentThread()) {
                    lock.unlock();
                }
            } catch (Exception ignored) {
                // Redisson 租约会兜底释放，数据库采集记录仍是最终事实。
            }
        }
    }
}
