package com.pip.studio.module.inspiration.service.hotspot;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 全局热点热度重算调度入口。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HotspotHeatRecalculationSchedulerService {

    /**
     * 全局热度重算固定间隔，单位毫秒。
     */
    private static final long RECALCULATION_INTERVAL_MILLIS = 5L * 60L * 1000L;
    /**
     * 应用启动后首次全局热度重算等待时间，单位毫秒。
     */
    private static final long RECALCULATION_INITIAL_DELAY_MILLIS = 30L * 1000L;

    private final HotspotHeatRecalculationService recalculationService;
    private final AtomicBoolean recalculating = new AtomicBoolean(false);

    /**
     * 每 5 分钟重算一次活跃热点。多实例互斥和同时间窗幂等由 PostgreSQL 事务锁与热点计算时间共同保证。
     */
    @Scheduled(
            fixedDelay = RECALCULATION_INTERVAL_MILLIS,
            initialDelay = RECALCULATION_INITIAL_DELAY_MILLIS
    )
    public void recalculateGlobalHeat() {
        if (!recalculating.compareAndSet(false, true)) {
            return;
        }
        try {
            HotspotHeatRecalculationService.RecalculationResult result =
                    recalculationService.recalculateScheduled();
            if (!result.skipped()) {
                log.info(
                        "Global hotspot heat recalculation completed: updated={}, calculatedAt={}.",
                        result.updatedCount(),
                        result.calculatedAt()
                );
            }
        } catch (Exception ex) {
            log.warn("Global hotspot heat recalculation failed; the next window will retry.", ex);
        } finally {
            recalculating.set(false);
        }
    }
}
