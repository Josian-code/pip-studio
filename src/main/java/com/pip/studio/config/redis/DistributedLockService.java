package com.pip.studio.config.redis;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * 跨实例短期互斥锁封装。
 *
 * <p>业务模块只依赖本封装，不直接持有 Redisson 客户端；锁只协调瞬时工作，
 * 不替代数据库事实、请求幂等或业务状态机。</p>
 */
@Component
public class DistributedLockService {
    private final ObjectProvider<RedissonClient> clients;

    public DistributedLockService(ObjectProvider<RedissonClient> clients) {
        this.clients = clients;
    }

    /**
     * 尝试获取一个带租约的锁。
     *
     * @param key 稳定且不包含秘密的锁键
     * @param waitMillis 等待时长，单位：毫秒
     * @param leaseMillis 租约时长，单位：毫秒
     * @return 获取成功时返回租约，未获取到时返回 {@code null}
     */
    public Lease tryAcquire(String key, long waitMillis, long leaseMillis) throws InterruptedException {
        if (key == null || key.isBlank() || waitMillis < 0 || leaseMillis <= waitMillis) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        RedissonClient client = clients.getIfAvailable();
        if (client == null) {
            throw new BusinessException(Code.SHARED_TOKEN_CACHE_UNAVAILABLE);
        }
        try {
            RLock lock = client.getLock(key);
            return lock.tryLock(waitMillis, leaseMillis, TimeUnit.MILLISECONDS) ? new Lease(lock) : null;
        } catch (InterruptedException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new BusinessException(Code.SHARED_TOKEN_CACHE_UNAVAILABLE);
        }
    }

    /** 不向业务层暴露 Redisson 锁对象的短期租约。 */
    public static final class Lease implements AutoCloseable {
        private final RLock lock;

        private Lease(RLock lock) {
            this.lock = lock;
        }

        @Override
        public void close() {
            try {
                if (lock.isHeldByCurrentThread()) {
                    lock.unlock();
                }
            } catch (RuntimeException ignored) {
                // 租约到期后由 Redis 回收，不能覆盖主流程结果。
            }
        }
    }
}
