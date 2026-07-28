package com.pip.studio.module.inspiration.service.websub;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 高频轻量扫描 WebSub 技术状态；真实 Feed 轮询调度保持独立运行。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class HotspotWebSubReconciliationSchedulerService {

    private final HotspotWebSubLifecycleService lifecycleService;
    private final AtomicBoolean reconciling = new AtomicBoolean(false);

    /**
     * 多实例通过数据库 SKIP LOCKED 领取协议动作，单 JVM 避免重入。
     */
    @Scheduled(fixedDelay = 30_000L, initialDelay = 20_000L)
    public void reconcile() {
        if (!reconciling.compareAndSet(false, true)) {
            return;
        }
        try {
            lifecycleService.reconcileDueSubscriptions();
        } catch (Exception ex) {
            log.warn("WebSub 生命周期扫描失败，下一轮继续重试", ex);
        } finally {
            reconciling.set(false);
        }
    }
}
