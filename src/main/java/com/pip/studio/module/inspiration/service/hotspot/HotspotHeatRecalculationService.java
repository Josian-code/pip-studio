package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import org.springframework.beans.factory.annotation.Autowired;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.function.Supplier;

/**
 * 全局热点热度重算服务，独立于渠道采集推进掉榜新鲜度衰减、跨平台共振和统一热度更新。
 */
@Service
@RequiredArgsConstructor
public class HotspotHeatRecalculationService {

    /**
     * 当前热点事实参与全网热度计算的滚动窗口天数。
     */
    private static final long ACTIVE_HOTSPOT_WINDOW_DAYS = 7L;
    /**
     * 全局热度重算时间窗分钟数。新鲜度最短宽限期为 10 分钟，5 分钟重算可兼顾时效和写入成本。
     */
    private static final int RECALCULATION_WINDOW_MINUTES = 5;

    private final TbHotspotItemMapper hotspotItemMapper;
    private final HotspotCacheService hotspotCacheService;
    private final Clock clock;
    private HotspotIncrementalHeatRecalculationService incrementalService;
    private TransactionTemplate legacyTransactionTemplate;

    /**
     * 注入新的增量重算实现。旧 SQL 仅作为人工兼容入口保留。
     *
     * @param service 增量热度重算服务
     */
    @Autowired(required = false)
    public void setIncrementalService(HotspotIncrementalHeatRecalculationService service) {
        this.incrementalService = service;
    }

    /**
     * 旧 SQL 兼容入口只在短事务内执行；正常调度不会进入该路径。
     */
    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        if (transactionManager == null) {
            return;
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.legacyTransactionTemplate = template;
    }

    /**
     * 执行调度触发的全局热度重算。同一时间窗只允许一个实例实际执行。
     *
     * @return 本次重算结果
     */
    public RecalculationResult recalculateScheduled() {
        return recalculateScheduled(currentTime());
    }

    /**
     * 按指定 UTC 时间执行调度重算，供调度器和确定性测试复用。
     *
     * @param calculatedAt 本轮计算时间
     * @return 本次重算结果
     */
    public RecalculationResult recalculateScheduled(LocalDateTime calculatedAt) {
        if (incrementalService != null) {
            return adapt(incrementalService.recalculateScheduled(calculatedAt, false));
        }
        return inLegacyTransaction(() -> {
            LocalDateTime calculationTime = normalizedTime(calculatedAt);
            LocalDateTime windowStart = windowStart(calculationTime);
            LocalDateTime cutoffTime = calculationTime.minusDays(ACTIVE_HOTSPOT_WINDOW_DAYS);
            if (!Boolean.TRUE.equals(hotspotItemMapper.tryLockGlobalHeatRecalculation())) {
                return RecalculationResult.lockSkipped(calculationTime);
            }
            if (!Boolean.TRUE.equals(hotspotItemMapper.hasGlobalHeatRecalculationDue(
                    cutoffTime,
                    windowStart,
                    HotspotTrendSnapshotCalculator.HEAT_ALGORITHM_VERSION
            ))) {
                return RecalculationResult.windowSkipped(calculationTime);
            }
            return executeRecalculation(cutoffTime, calculationTime);
        });
    }

    /**
     * 立即强制重算全部活跃热点，用于算法发布后的回填和人工修复。
     *
     * @return 本次重算结果
     */
    public RecalculationResult forceRecalculate() {
        if (incrementalService != null) {
            return adapt(incrementalService.recalculateAll(currentTime()));
        }
        return inLegacyTransaction(() -> {
            LocalDateTime calculationTime = currentTime();
            if (!Boolean.TRUE.equals(hotspotItemMapper.tryLockGlobalHeatRecalculation())) {
                return RecalculationResult.lockSkipped(calculationTime);
            }
            return executeRecalculation(
                    calculationTime.minusDays(ACTIVE_HOTSPOT_WINDOW_DAYS),
                    calculationTime
            );
        });
    }

    private RecalculationResult executeRecalculation(
            LocalDateTime cutoffTime,
            LocalDateTime calculatedAt
    ) {
        int updatedCount = hotspotItemMapper.recalculateGlobalHeat(
                cutoffTime,
                calculatedAt,
                HotspotTrendSnapshotCalculator.HEAT_ALGORITHM_VERSION
        );
        if (updatedCount > 0) {
            invalidateViewCachesAfterCommit();
        }
        return RecalculationResult.completed(calculatedAt, updatedCount);
    }

    private void invalidateViewCachesAfterCommit() {
        Runnable invalidation = hotspotCacheService::invalidateHotspotViewCaches;
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            invalidation.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                invalidation.run();
            }
        });
    }

    private LocalDateTime currentTime() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private <T> T inLegacyTransaction(Supplier<T> operation) {
        if (legacyTransactionTemplate == null) {
            return operation.get();
        }
        return legacyTransactionTemplate.execute(status -> operation.get());
    }

    private RecalculationResult adapt(
            HotspotIncrementalHeatRecalculationService.RecalculationResult result
    ) {
        return new RecalculationResult(
                result.calculatedAt(),
                result.updatedCount(),
                result.skipped(),
                result.skipReason()
        );
    }

    private LocalDateTime normalizedTime(LocalDateTime value) {
        return value == null ? currentTime() : value.withNano(0);
    }

    private LocalDateTime windowStart(LocalDateTime value) {
        int minute = value.getMinute();
        int windowMinute = minute - minute % RECALCULATION_WINDOW_MINUTES;
        return value.withMinute(windowMinute).withSecond(0).withNano(0);
    }

    /**
     * 全局热度重算结果。
     *
     * @param calculatedAt 本轮计算时间
     * @param updatedCount 更新热点数量
     * @param skipped 是否跳过
     * @param skipReason 跳过原因
     */
    public record RecalculationResult(
            LocalDateTime calculatedAt,
            int updatedCount,
            boolean skipped,
            String skipReason
    ) {
        private static RecalculationResult completed(LocalDateTime calculatedAt, int updatedCount) {
            return new RecalculationResult(calculatedAt, updatedCount, false, "none");
        }

        private static RecalculationResult lockSkipped(LocalDateTime calculatedAt) {
            return new RecalculationResult(calculatedAt, 0, true, "lock_busy");
        }

        private static RecalculationResult windowSkipped(LocalDateTime calculatedAt) {
            return new RecalculationResult(calculatedAt, 0, true, "window_completed");
        }
    }
}
