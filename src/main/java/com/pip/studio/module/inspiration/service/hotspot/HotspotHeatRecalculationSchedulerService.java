package com.pip.studio.module.inspiration.service.hotspot;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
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

    private static final long DECAY_INTERVAL_MILLIS = 30L * 60L * 1000L;
    private static final long DECAY_INITIAL_DELAY_MILLIS = 60L * 1000L;

    private final HotspotIncrementalHeatRecalculationService recalculationService;
    private final AtomicBoolean recalculating = new AtomicBoolean(false);
    private HotspotObservationRankMaterializationService rankMaterializationService;

    /**
     * 注入独立的观测排名物化服务；保留可选注入便于最小运行配置和单元测试。
     *
     * @param service 观测排名物化服务
     */
    @Autowired(required = false)
    public void setRankMaterializationService(HotspotObservationRankMaterializationService service) {
        this.rankMaterializationService = service;
    }

    /**
     * 每 5 分钟处理数据库脏标记中的有限候选。多实例互斥由 PostgreSQL 事务锁保证。
     */
    @Scheduled(
            scheduler = "inspirationMaintenanceScheduler",
            fixedDelay = RECALCULATION_INTERVAL_MILLIS,
            initialDelay = RECALCULATION_INITIAL_DELAY_MILLIS
    )
    public void recalculateGlobalHeat() {
        if (!recalculating.compareAndSet(false, true)) {
            return;
        }
        try {
            HotspotIncrementalHeatRecalculationService.RecalculationResult result =
                    recalculationService.recalculateScheduled();
            if (!result.skipped()) {
                log.info(
                        "Incremental hotspot heat recalculation completed: candidates={}, updated={}, calculatedAt={}.",
                        result.candidateCount(),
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

    /**
     * 低频标记掉榜和陈旧来源，推进时间衰减，不扫描仍在榜的全部热点。
     */
    @Scheduled(
            scheduler = "inspirationMaintenanceScheduler",
            fixedDelay = DECAY_INTERVAL_MILLIS,
            initialDelay = DECAY_INITIAL_DELAY_MILLIS
    )
    public void recalculateDecay() {
        if (!recalculating.compareAndSet(false, true)) {
            return;
        }
        try {
            HotspotIncrementalHeatRecalculationService.RecalculationResult result =
                    recalculationService.recalculateDecay();
            if (!result.skipped()) {
                log.info(
                        "Hotspot heat decay recalculation completed: candidates={}, updated={}, calculatedAt={}.",
                        result.candidateCount(),
                        result.updatedCount(),
                        result.calculatedAt()
                );
            }
        } catch (Exception ex) {
            log.warn("Hotspot heat decay recalculation failed; the next window will retry.", ex);
        } finally {
            recalculating.set(false);
        }
    }

    /**
     * 每 5 分钟处理已经关闭的观测窗口排名，不参与采集事务和热度分计算。
     */
    @Scheduled(
            scheduler = "inspirationMaintenanceScheduler",
            fixedDelay = RECALCULATION_INTERVAL_MILLIS,
            initialDelay = RECALCULATION_INITIAL_DELAY_MILLIS + 15_000L
    )
    public void materializeObservationHeatRanks() {
        if (rankMaterializationService == null) {
            return;
        }
        try {
            HotspotObservationRankMaterializationService.MaterializationResult result =
                    rankMaterializationService.materializeScheduled();
            if (!result.skipped()) {
                log.info(
                        "Hotspot observation heat rank materialization completed: windows={}, updated={}, calculatedAt={}",
                        result.processedWindows(),
                        result.updatedCount(),
                        result.calculatedAt()
                );
            }
        } catch (Exception ex) {
            log.warn("Hotspot observation heat rank materialization failed; the next window will retry.", ex);
        }
    }
}
