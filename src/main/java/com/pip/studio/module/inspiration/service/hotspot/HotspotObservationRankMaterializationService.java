package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.common.telemetry.HotspotCollectionTelemetry;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.function.Supplier;

/**
 * 按已关闭采集窗口异步物化观测表全网热度排名。
 */
@Service
@RequiredArgsConstructor
public class HotspotObservationRankMaterializationService {

    /** 观测排名合并窗口大小，单位分钟。 */
    private static final int WINDOW_MINUTES = 5;
    /** 单次最多领取的窗口数量，避免一次任务追赶过多历史窗口。 */
    private static final int WINDOW_BATCH_SIZE = 24;
    /** 历史观测保留窗口天数。 */
    private static final long RETENTION_DAYS = 7L;

    private final TbInspirationItemObservationMapper observationMapper;
    private final HotspotCacheService hotspotCacheService;
    private final Clock clock;
    private TransactionTemplate transactionTemplate;
    private HotspotCollectionTelemetry telemetry;

    /**
     * 注入短事务模板；每个采集窗口独立提交，避免排名物化持有长事务。
     *
     * @param transactionManager Spring 事务管理器
     */
    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        if (transactionManager == null) {
            return;
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.transactionTemplate = template;
    }

    @Autowired(required = false)
    public void setTelemetry(HotspotCollectionTelemetry telemetry) {
        this.telemetry = telemetry;
    }

    /**
     * 物化最近已关闭窗口的全网热度排名。
     *
     * @return 本轮物化结果
     */
    public MaterializationResult materializeScheduled() {
        return materializeScheduled(currentTime());
    }

    /**
     * 按指定时间执行排名物化，供调度器和确定性测试复用。
     *
     * @param referenceTime UTC 参考时间
     * @return 本轮物化结果
     */
    public MaterializationResult materializeScheduled(LocalDateTime referenceTime) {
        LocalDateTime calculatedAt = normalize(referenceTime);
        LocalDateTime closedBefore = windowStart(calculatedAt);
        LocalDateTime cutoffTime = calculatedAt.minusDays(RETENTION_DAYS);
        long startedNanos = System.nanoTime();
        long readDurationNanos = 0L;
        long writeDurationNanos = 0L;
        long oldestDirtyAgeSeconds = 0L;
        int candidateCount = 0;
        int updatedCount = 0;
        int processedWindows = 0;
        int conflictCount = 0;
        int failureCount = 0;
        String telemetryResult = "success";
        try {
            long readStartedNanos = System.nanoTime();
            List<LocalDateTime> windows = safe(transaction(
                    () -> observationMapper.listPendingHeatRankWindows(
                            cutoffTime,
                            closedBefore,
                            WINDOW_MINUTES,
                            WINDOW_BATCH_SIZE
                    )
            ));
            readDurationNanos = System.nanoTime() - readStartedNanos;
            candidateCount = windows.size();
            if (windows.isEmpty()) {
                telemetryResult = "skipped";
                return MaterializationResult.skipped(calculatedAt, "no_pending_windows");
            }
            oldestDirtyAgeSeconds = ageSeconds(windows.getFirst(), calculatedAt);

            for (LocalDateTime pendingWindow : windows) {
                if (pendingWindow == null) {
                    continue;
                }
                long writeStartedNanos = System.nanoTime();
                int updated = transaction(() -> materializeWindow(pendingWindow));
                writeDurationNanos += System.nanoTime() - writeStartedNanos;
                if (updated < 0) {
                    telemetryResult = "blocked";
                    conflictCount = 1;
                    return MaterializationResult.lockSkipped(
                            calculatedAt,
                            processedWindows,
                            updatedCount
                    );
                }
                processedWindows++;
                updatedCount += updated;
                if (updated > 0) {
                    hotspotCacheService.invalidateHotspotViewCaches();
                }
            }
            return MaterializationResult.completed(calculatedAt, processedWindows, updatedCount);
        } catch (RuntimeException | Error ex) {
            telemetryResult = "failure";
            failureCount = 1;
            throw ex;
        } finally {
            recordHeatTask(
                    telemetryResult,
                    System.nanoTime() - startedNanos,
                    candidateCount,
                    processedWindows,
                    updatedCount,
                    conflictCount,
                    failureCount,
                    conflictCount,
                    oldestDirtyAgeSeconds,
                    readDurationNanos,
                    writeDurationNanos
            );
        }
    }

    private int materializeWindow(LocalDateTime windowStart) {
        if (!Boolean.TRUE.equals(observationMapper.tryLockHeatRankMaterialization())) {
            return -1;
        }
        return observationMapper.materializeHeatRanks(
                windowStart,
                windowStart.plusMinutes(WINDOW_MINUTES)
        );
    }

    private <T> T transaction(Supplier<T> operation) {
        if (transactionTemplate == null) {
            return operation.get();
        }
        T value = transactionTemplate.execute(status -> operation.get());
        return value;
    }

    private LocalDateTime currentTime() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private LocalDateTime normalize(LocalDateTime value) {
        return (value == null ? currentTime() : value).withNano(0);
    }

    private LocalDateTime windowStart(LocalDateTime value) {
        int minute = value.getMinute();
        return value.withMinute(minute - minute % WINDOW_MINUTES)
                .withSecond(0)
                .withNano(0);
    }

    private long ageSeconds(LocalDateTime value, LocalDateTime referenceTime) {
        if (value == null || referenceTime == null || value.isAfter(referenceTime)) {
            return 0L;
        }
        return Math.max(0L, Duration.between(value, referenceTime).toSeconds());
    }

    private void recordHeatTask(
            String result,
            long durationNanos,
            long candidateCount,
            long calculatedCount,
            long updatedCount,
            long conflictCount,
            long failureCount,
            long retryCount,
            long oldestDirtyAgeSeconds,
            long readDurationNanos,
            long writeDurationNanos
    ) {
        if (telemetry == null) {
            return;
        }
        telemetry.recordHeatTask(
                HotspotCollectionTelemetry.HEAT_RANK_MATERIALIZATION,
                result,
                durationNanos,
                candidateCount,
                calculatedCount,
                updatedCount,
                conflictCount,
                failureCount,
                retryCount,
                oldestDirtyAgeSeconds,
                readDurationNanos,
                0L,
                writeDurationNanos
        );
    }

    private <T> List<T> safe(List<T> values) {
        return values == null ? List.of() : values;
    }

    /**
     * 排名物化结果。
     *
     * @param calculatedAt 任务时间
     * @param processedWindows 已处理窗口数
     * @param updatedCount 更新观测数
     * @param skipped 是否跳过
     * @param skipReason 跳过原因
     */
    public record MaterializationResult(
            LocalDateTime calculatedAt,
            int processedWindows,
            int updatedCount,
            boolean skipped,
            String skipReason
    ) {
        private static MaterializationResult completed(
                LocalDateTime calculatedAt,
                int processedWindows,
                int updatedCount
        ) {
            return new MaterializationResult(
                    calculatedAt,
                    processedWindows,
                    updatedCount,
                    false,
                    "none"
            );
        }

        private static MaterializationResult skipped(LocalDateTime calculatedAt, String reason) {
            return new MaterializationResult(calculatedAt, 0, 0, true, reason);
        }

        private static MaterializationResult lockSkipped(
                LocalDateTime calculatedAt,
                int processedWindows,
                int updatedCount
        ) {
            return new MaterializationResult(
                    calculatedAt,
                    processedWindows,
                    updatedCount,
                    true,
                    "lock_busy"
            );
        }
    }
}
