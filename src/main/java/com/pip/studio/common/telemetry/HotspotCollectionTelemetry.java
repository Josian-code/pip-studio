package com.pip.studio.common.telemetry;

import com.pip.studio.common.enums.HotspotCollectTriggerTypeEnum;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 热点采集低基数指标和 Observation 统一入口。
 */
@Component
public class HotspotCollectionTelemetry {

    public static final String SCHEDULE = "hotspot.schedule";
    public static final String JOB_DEQUEUE = "hotspot.job.dequeue";
    public static final String LEASE_ACQUIRE = "hotspot.lease.acquire";
    public static final String FETCH = "hotspot.fetch";
    public static final String PARSE = "hotspot.parse";
    public static final String PERSIST = "hotspot.persist";
    public static final String OBSERVE = "hotspot.observe";
    public static final String HEAT_RECALCULATION = "hotspot.heat.recalculation";
    public static final String HEAT_DECAY = "hotspot.heat.decay";
    public static final String HEAT_FULL_RECALCULATION = "hotspot.heat.full_recalculation";
    public static final String HEAT_RANK_MATERIALIZATION = "hotspot.heat.rank_materialization";

    private static final Set<String> OPERATIONS = Set.of(
            SCHEDULE,
            JOB_DEQUEUE,
            LEASE_ACQUIRE,
            FETCH,
            PARSE,
            PERSIST,
            OBSERVE,
            HEAT_RECALCULATION,
            HEAT_DECAY,
            HEAT_FULL_RECALCULATION,
            HEAT_RANK_MATERIALIZATION
    );
    private static final Set<String> MODES = Set.of("rss", "json", "html", "adapter", "unknown");
    private static final Set<String> RESULTS = Set.of(
            "success",
            "failure",
            "blocked",
            "skipped",
            "canceled",
            "not_modified",
            "unknown"
    );

    private final MeterRegistry meterRegistry;
    private final ObservationRegistry observationRegistry;

    @Autowired
    public HotspotCollectionTelemetry(
            ObjectProvider<MeterRegistry> meterRegistryProvider,
            ObjectProvider<ObservationRegistry> observationRegistryProvider
    ) {
        this(
                meterRegistryProvider == null ? null : meterRegistryProvider.getIfAvailable(),
                observationRegistryProvider == null ? null : observationRegistryProvider.getIfAvailable()
        );
    }

    HotspotCollectionTelemetry(
            MeterRegistry meterRegistry,
            ObservationRegistry observationRegistry
    ) {
        this.meterRegistry = meterRegistry;
        this.observationRegistry = observationRegistry == null
                ? ObservationRegistry.NOOP
                : observationRegistry;
    }

    /**
     * 观察一个同步阶段，并记录阶段耗时和结果。标签仅允许低基数枚举值。
     */
    public <T> T observe(
            String operation,
            String collectMode,
            String triggerType,
            Supplier<T> action
    ) {
        String safeOperation = operation(operation);
        String safeMode = mode(collectMode);
        String safeTrigger = trigger(triggerType);
        Observation observation = Observation.createNotStarted(
                        safeOperation,
                        observationRegistry
                )
                .lowCardinalityKeyValue("mode", safeMode)
                .lowCardinalityKeyValue("trigger", safeTrigger)
                .start();
        long startedNanos = System.nanoTime();
        String result = "success";
        try (Observation.Scope ignored = observation.openScope()) {
            return action.get();
        } catch (RuntimeException | Error ex) {
            result = "failure";
            observation.error(ex);
            throw ex;
        } finally {
            observation.lowCardinalityKeyValue("result", result);
            observation.stop();
            recordMetrics(
                    safeOperation,
                    safeMode,
                    safeTrigger,
                    result,
                    System.nanoTime() - startedNanos,
                    0L
            );
        }
    }

    /**
     * 记录已经完成的逻辑阶段和条目数量，例如 observation 写入结果。
     */
    public void record(
            String operation,
            String collectMode,
            String triggerType,
            String result,
            long itemCount
    ) {
        String safeOperation = operation(operation);
        String safeMode = mode(collectMode);
        String safeTrigger = trigger(triggerType);
        String safeResult = result(result);
        Observation observation = Observation.createNotStarted(
                        safeOperation,
                        observationRegistry
                )
                .lowCardinalityKeyValue("mode", safeMode)
                .lowCardinalityKeyValue("trigger", safeTrigger)
                .lowCardinalityKeyValue("result", safeResult)
                .start();
        observation.stop();
        recordMetrics(
                safeOperation,
                safeMode,
                safeTrigger,
                safeResult,
                0L,
                Math.max(0L, itemCount)
        );
    }

    /**
     * 记录热点热度任务的低基数运行指标。计数项使用 Counter，年龄使用 Summary，避免把任务明细放进 metric tag。
     */
    public void recordHeatTask(
            String task,
            String result,
            long durationNanos,
            long candidateCount,
            long calculatedCount,
            long updatedCount,
            long conflictCount,
            long failureCount,
            long retryCount,
            long oldestDirtyAgeSeconds
    ) {
        recordHeatTask(
                task,
                result,
                durationNanos,
                candidateCount,
                calculatedCount,
                updatedCount,
                conflictCount,
                failureCount,
                retryCount,
                oldestDirtyAgeSeconds,
                0L,
                0L,
                0L
        );
    }

    /**
     * 记录热度任务总耗时及读、算、写三个阶段耗时。
     */
    public void recordHeatTask(
            String task,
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
            long calculationDurationNanos,
            long writeDurationNanos
    ) {
        String safeTask = operation(task);
        String safeResult = result(result);
        if (meterRegistry == null) {
            return;
        }
        String[] tags = {"result", safeResult};
        Timer.builder(safeTask)
                .description("热点热度任务耗时")
                .tags(tags)
                .register(meterRegistry)
                .record(Math.max(0L, durationNanos), TimeUnit.NANOSECONDS);
        recordHeatTimer(safeTask + ".read", tags, readDurationNanos);
        recordHeatTimer(safeTask + ".calculate", tags, calculationDurationNanos);
        recordHeatTimer(safeTask + ".write", tags, writeDurationNanos);
        recordHeatCounter(safeTask + ".candidates", tags, candidateCount);
        recordHeatCounter(safeTask + ".calculated", tags, calculatedCount);
        recordHeatCounter(safeTask + ".updated", tags, updatedCount);
        recordHeatCounter(safeTask + ".conflicts", tags, conflictCount);
        recordHeatCounter(safeTask + ".failures", tags, failureCount);
        recordHeatCounter(safeTask + ".retries", tags, retryCount);
        DistributionSummary.builder(safeTask + ".oldest_dirty_age_seconds")
                .description("热点热度任务最老待处理数据年龄")
                .baseUnit("seconds")
                .tags(tags)
                .register(meterRegistry)
                .record(Math.max(0L, oldestDirtyAgeSeconds));
    }

    private void recordHeatTimer(String name, String[] tags, long durationNanos) {
        if (durationNanos <= 0L) {
            return;
        }
        Timer.builder(name)
                .description("热点热度任务阶段耗时")
                .tags(tags)
                .register(meterRegistry)
                .record(durationNanos, TimeUnit.NANOSECONDS);
    }

    private void recordHeatCounter(String name, String[] tags, long value) {
        if (value <= 0L) {
            return;
        }
        Counter.builder(name)
                .tags(tags)
                .register(meterRegistry)
                .increment(value);
    }

    private void recordMetrics(
            String operation,
            String mode,
            String trigger,
            String result,
            long durationNanos,
            long itemCount
    ) {
        if (meterRegistry == null) {
            return;
        }
        String[] tags = {
                "mode", mode,
                "trigger", trigger,
                "result", result
        };
        Timer.builder(operation)
                .description("热点采集阶段耗时")
                .tags(tags)
                .register(meterRegistry)
                .record(Math.max(0L, durationNanos), TimeUnit.NANOSECONDS);
        Counter.builder(operation + ".count")
                .description("热点采集阶段执行次数")
                .tags(tags)
                .register(meterRegistry)
                .increment();
        if (itemCount > 0L) {
            DistributionSummary.builder(operation + ".items")
                    .description("热点采集阶段处理条目数")
                    .baseUnit("items")
                    .tags(tags)
                    .register(meterRegistry)
                    .record(itemCount);
        }
    }

    private String operation(String value) {
        String operation = clean(value);
        if (!OPERATIONS.contains(operation)) {
            throw new IllegalArgumentException("Unsupported hotspot telemetry operation");
        }
        return operation;
    }

    private String mode(String value) {
        String mode = clean(value).toLowerCase();
        return MODES.contains(mode) ? mode : "unknown";
    }

    private String trigger(String value) {
        String trigger = clean(value).toLowerCase();
        return HotspotCollectTriggerTypeEnum.allowedValues().contains(trigger)
                ? trigger
                : "unknown";
    }

    private String result(String value) {
        String result = clean(value).toLowerCase();
        return RESULTS.contains(result) ? result : "unknown";
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
