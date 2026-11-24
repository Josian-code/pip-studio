package com.pip.studio.module.inspiration.service.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.telemetry.HotspotCollectionTelemetry;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.entity.TbInspirationItemObservation;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotHeatSourceLinkRow;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import javax.sql.DataSource;

/**
 * 受数据库脏标记驱动的热点增量重算器。
 */
@Service
@RequiredArgsConstructor
public class HotspotIncrementalHeatRecalculationService {

    private static final long ACTIVE_WINDOW_DAYS = 7L;
    private static final int BATCH_SIZE = 500;
    // 每次调度最多六批，达到时间预算后不再启动新批次；不扩大采集或重算并发。
    private static final int SCHEDULED_MAX_BATCHES = 6;
    private static final long SCHEDULED_BUDGET_NANOS = java.time.Duration.ofSeconds(20).toNanos();
    // 仅为公平扫描提示，候选仍以数据库脏标记为准；重启或其他实例接管不会丢任务。
    private Long scheduledAfterId;
    private static final int DEFAULT_TOP_N = 30;
    private static final int MAX_RANK = 100;
    private static final int OBSERVATION_BATCH_SIZE = 500;
    private static final String NONE = "none";

    private final TbHotspotItemMapper hotspotItemMapper;
    private final TbInspirationChannelItemMapper channelItemMapper;
    private final TbInspirationChannelMapper channelMapper;
    private final TbInspirationPlatformMapper platformMapper;
    private final TbInspirationItemObservationMapper observationMapper;
    private final HotspotTrendSnapshotCalculator calculator;
    private final HotspotCacheService hotspotCacheService;
    private final Clock clock;
    private TransactionTemplate transactionTemplate;
    private PlatformTransactionManager transactionManager;
    private DataSource dataSource;
    private HotspotCollectionTelemetry telemetry;
    private com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService configService;

    /** 注入下一轮重算的批量上限，不改变热度算法或历史观测。 */
    @Autowired
    public void setConfigService(com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService service) {
        this.configService = service;
    }

    private int batchSize() {
        return configService == null ? BATCH_SIZE : configService.integer("heat", "recalculationBatchSize");
    }

    private static final String COORDINATOR_LOCK_KEY =
            "pip-studio:inspiration:global-heat-recalculation";

    /**
     * 注入独立事务模板。读算阶段不持有写事务，最终更新使用短事务乐观提交。
     */
    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        if (transactionManager == null) {
            return;
        }
        this.transactionManager = transactionManager;
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.transactionTemplate = template;
    }

    /**
     * 注入数据源，用会话级 advisory lock 覆盖读取、计算和提交的整个协调窗口。
     */
    @Autowired(required = false)
    public void setDataSource(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Autowired(required = false)
    public void setTelemetry(HotspotCollectionTelemetry telemetry) {
        this.telemetry = telemetry;
    }

    public RecalculationResult recalculateScheduled() {
        return recalculateScheduled(currentTime(), false);
    }

    public RecalculationResult recalculateDecay() {
        return recalculateScheduled(currentTime(), true);
    }

    public RecalculationResult recalculateScheduled(LocalDateTime calculatedAt, boolean markDecay) {
        LocalDateTime calculationTime = calculatedAt == null ? currentTime() : calculatedAt.withNano(0);
        LocalDateTime cutoffTime = calculationTime.minusDays(ACTIVE_WINDOW_DAYS);
        String task = markDecay
                ? HotspotCollectionTelemetry.HEAT_DECAY
                : HotspotCollectionTelemetry.HEAT_RECALCULATION;
        long startedNanos = System.nanoTime();
        long readDurationNanos = 0L;
        long calculationDurationNanos = 0L;
        long writeDurationNanos = 0L;
        long oldestDirtyAgeSeconds = 0L;
        int candidateCount = 0;
        int calculatedCount = 0;
        int updatedCount = 0;
        int conflictCount = 0;
        int failureCount = 0;
        String result = "success";
        try (CoordinatorLock coordinatorLock = acquireCoordinatorLock()) {
            if (!coordinatorLock.acquired()) {
                result = "blocked";
                return RecalculationResult.skipped(calculationTime, "lock_busy");
            }
            int limit = batchSize();
            Long cursor = scheduledAfterId;
            for (int batch = 0; batch < SCHEDULED_MAX_BATCHES; batch++) {
                if (batch > 0 && System.nanoTime() - startedNanos >= SCHEDULED_BUDGET_NANOS) {
                    break;
                }
                long readStartedNanos = System.nanoTime();
                Long afterId = cursor;
                boolean decay = markDecay && batch == 0;
                boolean readOldest = batch == 0;
                CandidateBatch candidateBatch = inTransaction(
                        () -> loadCandidates(calculationTime, cutoffTime, decay, afterId, limit, readOldest)
                );
                // 上一轮已经到尾部时从头开始一次；同轮不回绕，避免冲突候选被反复处理。
                if (candidateBatch.candidates().isEmpty() && batch == 0 && cursor != null) {
                    cursor = null;
                    candidateBatch = inTransaction(
                            () -> loadCandidates(calculationTime, cutoffTime, false, null, limit, true)
                    );
                }
                readDurationNanos += System.nanoTime() - readStartedNanos;
                List<TbHotspotItem> candidates = candidateBatch.candidates();
                if (batch == 0) {
                    oldestDirtyAgeSeconds = ageSeconds(candidateBatch.oldestDirtyTime(), calculationTime);
                }
                if (candidates.isEmpty()) {
                    scheduledAfterId = null;
                    break;
                }
                candidateCount += candidates.size();
                BatchCalculation calculation = calculateBatch(candidates, calculationTime, cutoffTime);
                readDurationNanos += calculation.readDurationNanos();
                calculationDurationNanos += calculation.calculationDurationNanos();
                calculatedCount += candidates.size();
                long writeStartedNanos = System.nanoTime();
                BatchPersistResult persisted = inTransaction(
                        () -> persistBatch(calculation, calculationTime, true, false)
                );
                writeDurationNanos += System.nanoTime() - writeStartedNanos;
                updatedCount += persisted.updatedCount();
                conflictCount += persisted.conflictCount();
                cursor = candidates.getLast().getId();
                scheduledAfterId = cursor;
                if (candidates.size() < limit) {
                    scheduledAfterId = null;
                    break;
                }
            }
            coordinatorLock.commit();
            if (candidateCount == 0) {
                result = "skipped";
                return RecalculationResult.skipped(calculationTime, "no_candidates");
            }
            return RecalculationResult.completed(calculationTime, candidateCount, updatedCount);
        } catch (RuntimeException | Error ex) {
            result = "failure";
            failureCount = 1;
            throw ex;
        } finally {
            if (updatedCount > 0) {
                invalidateAfterCommit();
            }
            recordHeatTask(
                    task,
                    result,
                    System.nanoTime() - startedNanos,
                    candidateCount,
                    calculatedCount,
                    updatedCount,
                    conflictCount,
                    failureCount,
                    conflictCount,
                    oldestDirtyAgeSeconds,
                    readDurationNanos,
                    calculationDurationNanos,
                    writeDurationNanos
            );
        }
    }

    /**
     * 低频人工全量回填入口，按主键游标分批复用同一 Java 热度计算器。
     */
    public RecalculationResult recalculateAll(LocalDateTime calculatedAt) {
        int batchSize = batchSize();
        LocalDateTime calculationTime = calculatedAt == null ? currentTime() : calculatedAt.withNano(0);
        LocalDateTime cutoffTime = calculationTime.minusDays(ACTIVE_WINDOW_DAYS);
        long startedNanos = System.nanoTime();
        long readDurationNanos = 0L;
        long calculationDurationNanos = 0L;
        long writeDurationNanos = 0L;
        int candidateCount = 0;
        int calculatedCount = 0;
        int updatedCount = 0;
        int conflictCount = 0;
        int failureCount = 0;
        String result = "success";
        try {
            Long afterId = null;
            while (true) {
                try (CoordinatorLock coordinatorLock = acquireCoordinatorLock()) {
                    if (!coordinatorLock.acquired()) {
                        if (candidateCount == 0) {
                            result = "blocked";
                            return RecalculationResult.skipped(calculationTime, "lock_busy");
                        }
                        coordinatorLock.commit();
                        return RecalculationResult.completed(calculationTime, candidateCount, updatedCount);
                    }
                    Long cursor = afterId;
                    long readStartedNanos = System.nanoTime();
                    List<TbHotspotItem> candidates = safe(inTransaction(
                            () -> hotspotItemMapper.listAllHeatRecalculationCandidates(
                                    cutoffTime,
                                    batchSize,
                                    cursor
                            )
                    ));
                    readDurationNanos += System.nanoTime() - readStartedNanos;
                    if (candidates.isEmpty()) {
                        coordinatorLock.commit();
                        return RecalculationResult.completed(calculationTime, candidateCount, updatedCount);
                    }
                    BatchCalculation calculation = calculateBatch(candidates, calculationTime, cutoffTime);
                    readDurationNanos += calculation.readDurationNanos();
                    calculationDurationNanos += calculation.calculationDurationNanos();
                    calculatedCount += candidates.size();
                    long writeStartedNanos = System.nanoTime();
                    BatchPersistResult persisted = inTransaction(
                            () -> persistBatch(calculation, calculationTime, false)
                    );
                    writeDurationNanos += System.nanoTime() - writeStartedNanos;
                    updatedCount += persisted.updatedCount();
                    conflictCount += persisted.conflictCount();
                    candidateCount += candidates.size();
                    afterId = candidates.getLast().getId();
                    if (candidates.size() < batchSize) {
                        coordinatorLock.commit();
                        return RecalculationResult.completed(calculationTime, candidateCount, updatedCount);
                    }
                    coordinatorLock.commit();
                }
            }
        } catch (RuntimeException | Error ex) {
            result = "failure";
            failureCount = 1;
            throw ex;
        } finally {
            recordHeatTask(
                    HotspotCollectionTelemetry.HEAT_FULL_RECALCULATION,
                    result,
                    System.nanoTime() - startedNanos,
                    candidateCount,
                    calculatedCount,
                    updatedCount,
                    conflictCount,
                    failureCount,
                    conflictCount,
                    0L,
                    readDurationNanos,
                    calculationDurationNanos,
                    writeDurationNanos
            );
        }
    }

    private CandidateBatch loadCandidates(
            LocalDateTime calculatedAt,
            LocalDateTime cutoffTime,
            boolean markDecay,
            Long afterId,
            int limit,
            boolean readOldest
    ) {
        if (markDecay) {
            hotspotItemMapper.markDecayHotspotsDirty(calculatedAt, cutoffTime);
        }
        return new CandidateBatch(
                safe(afterId == null
                        ? hotspotItemMapper.listHeatRecalculationCandidates(cutoffTime, limit)
                        : hotspotItemMapper.listHeatRecalculationCandidatesAfter(cutoffTime, limit, afterId)),
                readOldest ? hotspotItemMapper.findOldestHeatRecalculationDirtyTime(cutoffTime) : null
        );
    }

    private BatchCalculation calculateBatch(
            List<TbHotspotItem> candidates,
            LocalDateTime calculatedAt,
            LocalDateTime cutoffTime
    ) {
        long readStartedNanos = System.nanoTime();
        Set<Long> candidateIds = candidates.stream()
                .map(TbHotspotItem::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        List<HotspotHeatSourceLinkRow> candidateLinks = candidateIds.isEmpty()
                ? List.of()
                : safe(hotspotItemMapper.listHeatSourceLinks(candidateIds));
        Set<Long> channelIds = candidateLinks.stream()
                .map(HotspotHeatSourceLinkRow::getChannelId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<Long> candidateItemIds = candidateLinks.stream()
                .map(HotspotHeatSourceLinkRow::getChannelItemId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        List<HotspotHeatSourceLinkRow> contextLinks = candidateLinks;
        Map<Long, TbInspirationChannelItem> items = loadItems(channelIds, candidateItemIds, cutoffTime, calculatedAt);
        Map<Long, Integer> channelCapacities = loadChannelCapacities(channelIds, cutoffTime, calculatedAt);
        Map<Long, TbInspirationChannel> channels = loadChannels(channelIds);
        Map<Long, TbInspirationPlatform> platforms = loadPlatforms(channels.values());
        Map<Long, List<TbInspirationItemObservation>> observations = loadObservations(
                items.keySet(),
                cutoffTime,
                calculatedAt
        );
        long readDurationNanos = System.nanoTime() - readStartedNanos;
        long calculationStartedNanos = System.nanoTime();
        Map<Long, List<HotspotHeatSourceLinkRow>> linksByHotspot = contextLinks.stream()
                .filter(row -> row.getHotspotItemId() != null)
                .collect(Collectors.groupingBy(
                        HotspotHeatSourceLinkRow::getHotspotItemId,
                        LinkedHashMap::new,
                        Collectors.toList()
                ));

        Map<Long, SourceSignal> signalsByItem = buildSignals(
                items, channels, platforms, observations, channelCapacities, candidateItemIds
        ).values().stream()
                .flatMap(Collection::stream)
                .collect(Collectors.toMap(signal -> signal.item().getId(), signal -> signal, (left, right) -> left));
        List<TbHotspotItem> changed = new ArrayList<>();
        List<TbHotspotItem> unchanged = new ArrayList<>();
        for (TbHotspotItem hotspot : candidates) {
            List<HotspotHeatSourceLinkRow> links = linksByHotspot.getOrDefault(hotspot.getId(), List.of());
            List<HotspotTrendSnapshotCalculator.PlatformEvidence> evidence = new ArrayList<>();
            for (HotspotHeatSourceLinkRow link : links) {
                SourceSignal signal = signalsByItem.get(link.getChannelItemId());
                if (signal == null) {
                    continue;
                }
                evidence.add(new HotspotTrendSnapshotCalculator.PlatformEvidence(
                        signal.platform().getId(),
                        signal.channel().getId(),
                        signal.sourceHeatScore(),
                        signal.item().getLastSeenTime(),
                        positiveInterval(signal.channel().getRefreshIntervalSeconds()),
                        signal.platformWeight(),
                        signal.channelWeight(),
                        signal.rankScore(),
                        signal.credibility(),
                        signal.metricPercentile(),
                        signal.momentum(),
                        signal.onBoard(),
                        signal.channel().getSourceUrlHash()
                ));
            }
            HotspotTrendSnapshotCalculator.AggregatedHeatScore aggregate =
                    calculator.aggregateHeatScore(evidence, calculatedAt);
            BigDecimal heatScore = scale(nonNegative(aggregate.score()));
            BigDecimal previousHeat = scale(nonNegative(hotspot.getHeatScore()));
            boolean heatUnchanged = same(previousHeat, heatScore);
            HotspotTrendSnapshotCalculator.TrendSnapshot trend = heatUnchanged
                    ? null
                    : calculator.calculate(
                    new HotspotTrendSnapshotCalculator.PreviousSnapshot(previousHeat, null),
                    new HotspotTrendSnapshotCalculator.CurrentSnapshot(heatScore, null)
            );
            BigDecimal heatChange = heatUnchanged
                    ? round(hotspot.getHeatChange())
                    : round(trend.heatDelta());
            String trendStatus = heatUnchanged
                    ? clean(hotspot.getTrendStatus()).isBlank() ? "stable" : hotspot.getTrendStatus()
                    : trend.trendStatus();
            String mergeEvidence = mergeEvidence(hotspot, aggregate);
            String previousVersion = JsonPayloads.parseJson(hotspot.getMergeEvidenceJson()).path("heatVersion").asText();
            if (!previousVersion.isEmpty() && !HotspotTrendSnapshotCalculator.HEAT_ALGORITHM_VERSION.equals(previousVersion)) {
                heatChange = BigDecimal.ZERO;
                trendStatus = "stable";
            }
            boolean hasUsableEvidence = aggregate.platformCount() > 0;
            String displayStatus = hasUsableEvidence ? "active" : "suppressed";
            String suppressionReason = hasUsableEvidence ? "none" : "no_executable_hotlist_source";
            boolean businessChanged = businessChanged(
                    hotspot,
                    heatScore,
                    heatChange,
                    aggregate,
                    trendStatus,
                    mergeEvidence,
                    displayStatus,
                    suppressionReason
            );
            hotspot.setHeatScore(heatScore);
            hotspot.setHeatChange(heatChange);
            hotspot.setHeatScoreTime(calculatedAt);
            hotspot.setChannelCoverageCount(aggregate.channelCount());
            hotspot.setPlatformCoverageCount(aggregate.platformCount());
            hotspot.setTrendStatus(trendStatus);
            hotspot.setDisplayStatus(displayStatus);
            hotspot.setSuppressionReason(suppressionReason);
            hotspot.setMergeEvidenceJson(mergeEvidence);
            if (businessChanged) {
                changed.add(hotspot);
            } else {
                unchanged.add(hotspot);
            }
        }

        return new BatchCalculation(
                changed,
                unchanged,
                readDurationNanos,
                System.nanoTime() - calculationStartedNanos
        );
    }

    private BatchPersistResult persistBatch(
            BatchCalculation calculation,
            LocalDateTime calculatedAt,
            boolean requireDirty
    ) {
        return persistBatch(calculation, calculatedAt, requireDirty, true);
    }

    private BatchPersistResult persistBatch(BatchCalculation calculation, LocalDateTime calculatedAt,
                                           boolean requireDirty, boolean invalidate) {
        int updated = 0;
        if (calculation.changed().isEmpty() && calculation.unchanged().isEmpty()) {
            return new BatchPersistResult(0, 0);
        }
        if (!calculation.changed().isEmpty()) {
            updated = hotspotItemMapper.updateIncrementalHeat(
                    calculation.changed(),
                    calculatedAt,
                    requireDirty
            );
        }
        List<TbHotspotItem> dirtyUnchanged = calculation.unchanged().stream()
                .filter(item -> Long.valueOf(1L).equals(item.getRefreshTime()))
                .toList();
        int cleared = dirtyUnchanged.isEmpty()
                ? 0
                : hotspotItemMapper.clearHeatRecalculationDirty(dirtyUnchanged);
        int conflicts = Math.max(0, calculation.changed().size() - updated)
                + Math.max(0, dirtyUnchanged.size() - cleared);
        if (updated > 0 && invalidate) {
            invalidateAfterCommit();
        }
        return new BatchPersistResult(updated, conflicts);
    }

    private <T> T inTransaction(java.util.function.Supplier<T> operation) {
        if (transactionTemplate == null || TransactionSynchronizationManager.isActualTransactionActive()) {
            return operation.get();
        }
        T value = transactionTemplate.execute(status -> operation.get());
        return value;
    }

    private record BatchCalculation(
            List<TbHotspotItem> changed,
            List<TbHotspotItem> unchanged,
            long readDurationNanos,
            long calculationDurationNanos
    ) {
    }

    private record BatchPersistResult(int updatedCount, int conflictCount) {
    }

    private record CandidateBatch(
            List<TbHotspotItem> candidates,
            LocalDateTime oldestDirtyTime
    ) {
    }

    private CoordinatorLock acquireCoordinatorLock() {
        if (dataSource == null) {
            if (transactionManager != null) {
                TransactionStatus status = transactionManager.getTransaction(
                        new DefaultTransactionDefinition(TransactionDefinition.PROPAGATION_REQUIRES_NEW)
                );
                try {
                    if (Boolean.TRUE.equals(hotspotItemMapper.tryLockGlobalHeatRecalculation())) {
                        return CoordinatorLock.transactionScoped(transactionManager, status);
                    }
                    transactionManager.rollback(status);
                    return new CoordinatorLock(false, null, null, null);
                } catch (RuntimeException | Error ex) {
                    transactionManager.rollback(status);
                    throw ex;
                }
            }
            // ponytail: test-only fallback when no transaction infrastructure is available.
            return new CoordinatorLock(Boolean.TRUE.equals(inTransaction(
                    hotspotItemMapper::tryLockGlobalHeatRecalculation
            )), null, null, null);
        }
        Connection connection = null;
        try {
            connection = dataSource.getConnection();
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT pg_try_advisory_lock(hashtext(?))"
            )) {
                statement.setString(1, COORDINATOR_LOCK_KEY);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (resultSet.next() && resultSet.getBoolean(1)) {
                        return new CoordinatorLock(true, connection, null, null);
                    }
                }
            }
            connection.close();
        } catch (Exception ignored) {
            if (connection != null) {
                try {
                    connection.close();
                } catch (Exception ignoredClose) {
                    // no-op
                }
            }
            return new CoordinatorLock(false, null, null, null);
        }
        return new CoordinatorLock(false, null, null, null);
    }

    private static final class CoordinatorLock implements AutoCloseable {
        private final boolean acquired;
        private final Connection connection;
        private final PlatformTransactionManager transactionManager;
        private final TransactionStatus transactionStatus;
        private boolean completed;

        private CoordinatorLock(
                boolean acquired,
                Connection connection,
                PlatformTransactionManager transactionManager,
                TransactionStatus transactionStatus
        ) {
            this.acquired = acquired;
            this.connection = connection;
            this.transactionManager = transactionManager;
            this.transactionStatus = transactionStatus;
        }

        private static CoordinatorLock transactionScoped(
                PlatformTransactionManager transactionManager,
                TransactionStatus transactionStatus
        ) {
            return new CoordinatorLock(true, null, transactionManager, transactionStatus);
        }

        private boolean acquired() {
            return acquired;
        }

        private void commit() {
            if (transactionStatus == null || completed) {
                return;
            }
            transactionManager.commit(transactionStatus);
            completed = true;
        }

        @Override
        public void close() {
            if (transactionStatus != null && !completed) {
                transactionManager.rollback(transactionStatus);
                return;
            }
            if (connection == null) {
                return;
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT pg_advisory_unlock(hashtext(?))"
            )) {
                statement.setString(1, COORDINATOR_LOCK_KEY);
                statement.execute();
            } catch (Exception ignored) {
                // 关闭连接会释放会话锁，避免阻塞后续重算。
            } finally {
                try {
                    connection.close();
                } catch (Exception ignored) {
                    // no-op
                }
            }
        }
    }

    private Map<Long, TbInspirationChannelItem> loadItems(
            Set<Long> channelIds,
            Set<Long> candidateItemIds,
            LocalDateTime cutoffTime,
            LocalDateTime calculatedAt
    ) {
        if (channelIds.isEmpty()) {
            return Map.of();
        }
        return safe(channelItemMapper.listHeatRecalculationItems(
                channelIds, candidateItemIds, cutoffTime, calculatedAt
        )).stream()
                .filter(item -> item.getId() != null)
                .collect(Collectors.toMap(TbInspirationChannelItem::getId, item -> item, (left, right) -> left));
    }

    /** 历史非在榜条目只提供容量标量；仍用 Jackson asInt 保持原有转换和默认值语义。 */
    private Map<Long, Integer> loadChannelCapacities(
            Set<Long> channelIds,
            LocalDateTime cutoffTime,
            LocalDateTime calculatedAt
    ) {
        if (channelIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Integer> result = new HashMap<>();
        for (var row : safe(channelItemMapper.listHeatRecalculationCapacities(channelIds, cutoffTime, calculatedAt))) {
            if (row.getChannelId() == null) {
                continue;
            }
            int maximum = 0;
            for (JsonNode value : JsonPayloads.parseJson(row.getSourceTopNsJson())) {
                int configured = value.asInt(0);
                maximum = Math.max(maximum, configured > 0 ? Math.min(MAX_RANK, configured) : DEFAULT_TOP_N);
            }
            result.put(row.getChannelId(), maximum > 0 ? maximum : DEFAULT_TOP_N);
        }
        return result;
    }

    private Map<Long, TbInspirationChannel> loadChannels(Set<Long> channelIds) {
        if (channelIds.isEmpty()) {
            return Map.of();
        }
        return safe(channelMapper.selectBatchIds(channelIds)).stream()
                .filter(channel -> channel.getId() != null)
                .collect(Collectors.toMap(TbInspirationChannel::getId, channel -> channel));
    }

    private Map<Long, TbInspirationPlatform> loadPlatforms(Collection<TbInspirationChannel> channels) {
        Set<Long> platformIds = channels.stream()
                .map(TbInspirationChannel::getPlatformId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (platformIds.isEmpty()) {
            return Map.of();
        }
        return safe(platformMapper.selectBatchIds(platformIds)).stream()
                .filter(platform -> platform.getId() != null)
                .collect(Collectors.toMap(TbInspirationPlatform::getId, platform -> platform));
    }

    private Map<Long, List<TbInspirationItemObservation>> loadObservations(
            Set<Long> channelItemIds,
            LocalDateTime cutoffTime,
            LocalDateTime calculatedAt
    ) {
        if (channelItemIds.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = new ArrayList<>(channelItemIds);
        Map<Long, List<TbInspirationItemObservation>> result = new LinkedHashMap<>();
        for (int from = 0; from < ids.size(); from += OBSERVATION_BATCH_SIZE) {
            Set<Long> batch = new LinkedHashSet<>(ids.subList(
                    from,
                    Math.min(ids.size(), from + OBSERVATION_BATCH_SIZE)
            ));
            for (TbInspirationItemObservation observation : safe(
                    observationMapper.listLatestHeatObservations(batch, cutoffTime.toLocalDate(), calculatedAt)
            )) {
                if (observation.getChannelItemId() != null) {
                    result.computeIfAbsent(observation.getChannelItemId(), ignored -> new ArrayList<>())
                            .add(observation);
                }
            }
        }
        return result;
    }

    private Map<Long, List<SourceSignal>> buildSignals(
            Map<Long, TbInspirationChannelItem> items,
            Map<Long, TbInspirationChannel> channels,
            Map<Long, TbInspirationPlatform> platforms,
            Map<Long, List<TbInspirationItemObservation>> observations,
            Map<Long, Integer> channelCapacities,
            Set<Long> candidateItemIds
    ) {
        Map<Long, List<SourceSignal>> result = new LinkedHashMap<>();
        Map<Long, List<TbInspirationChannelItem>> byChannel = items.values().stream()
                .filter(item -> item.getChannelId() != null)
                .collect(Collectors.groupingBy(
                        TbInspirationChannelItem::getChannelId,
                        LinkedHashMap::new,
                        Collectors.toList()
                ));
        for (Map.Entry<Long, List<TbInspirationChannelItem>> entry : byChannel.entrySet()) {
            TbInspirationChannel channel = channels.get(entry.getKey());
            if (!isExecutableHotlistChannel(channel)) {
                continue;
            }
            TbInspirationPlatform platform = platforms.get(channel.getPlatformId());
            if (!isExistingPlatform(platform)) {
                continue;
            }
            List<RankedItem> ranked = rankItems(entry.getValue(), observations);
            int activeCount = (int) ranked.stream()
                    .filter(item -> "active".equals(item.item().getPresenceStatus()))
                    .count();
            int maxConfiguredTopN = ranked.stream()
                    .mapToInt(item -> evidenceInt(item.item(), "sourceTopN", DEFAULT_TOP_N))
                    .max()
                    .orElse(DEFAULT_TOP_N);
            maxConfiguredTopN = Math.max(maxConfiguredTopN,
                    channelCapacities.getOrDefault(entry.getKey(), maxConfiguredTopN));
            int sourceTopN = Math.min(MAX_RANK, Math.max(maxConfiguredTopN, activeCount));
            boolean recoverRank = requiresRankRecovery(ranked);
            Map<Long, BigDecimal> percentiles = metricPercentiles(ranked);
            List<SourceSignal> signals = new ArrayList<>();
            for (RankedItem rankedItem : ranked) {
                TbInspirationChannelItem item = rankedItem.item();
                if (!candidateItemIds.contains(item.getId())) {
                    continue;
                }
                int effectiveRank = rankedItem.declaredRank();
                if ("active".equals(item.getPresenceStatus()) && recoverRank) {
                    effectiveRank = rankedItem.returnedPosition();
                }
                boolean onBoard = "active".equals(item.getPresenceStatus())
                        && effectiveRank > 0
                        && effectiveRank <= MAX_RANK;
                BigDecimal rankScore = onBoard
                        ? calculator.calculateHeatScore(new HotspotTrendSnapshotCalculator.HeatNormalizationInput(
                        BigDecimal.ZERO,
                        effectiveRank,
                        sourceTopN,
                        BigDecimal.ONE,
                        1,
                        null,
                        null
                )).rankScore()
                        : evidenceDecimal(item, "rankScore", BigDecimal.ZERO);
                if (rankScore.compareTo(BigDecimal.ZERO) <= 0) {
                    rankScore = nonNegative(item.getHeatScore());
                }
                BigDecimal platformWeight = positiveWeight(platform.getHeatWeight());
                BigDecimal channelWeight = positiveWeight(channel.getHeatWeight());
                BigDecimal credibility = channelCredibility(channel);
                HotspotTrendSnapshotCalculator.HeatScoreCalculation score =
                        calculator.calculateHeatScoreFromRankScore(
                                rankScore,
                                sourceTopN,
                                platformWeight,
                                channelWeight,
                                credibility
                        );
                BigDecimal latestRank = decimal(rankedItem.latestRank());
                BigDecimal previousRank = decimal(rankedItem.previousRank());
                BigDecimal momentum = momentum(latestRank, previousRank, sourceTopN, item.getPresenceStatus());
                signals.add(new SourceSignal(
                        item,
                        channel,
                        platform,
                        score.score().multiply(evidenceDecimal(item, "historicalMetricFactor", BigDecimal.ONE)),
                        score.rankScore(),
                        platformWeight,
                        channelWeight,
                        credibility,
                        percentiles.getOrDefault(item.getId(), BigDecimal.ZERO),
                        momentum,
                        onBoard
                ));
            }
            result.put(entry.getKey(), signals);
        }
        return result;
    }

    private boolean isExecutableHotlistChannel(TbInspirationChannel channel) {
        return channel != null
                && !Integer.valueOf(1).equals(channel.getDeleted())
                && Boolean.TRUE.equals(channel.getHotlistEnabled())
                && "active".equals(clean(channel.getLifecycleStatus()))
                && "executable_channel".equals(clean(channel.getEntryType()))
                && "ready".equals(clean(channel.getConfigStatus()))
                && "allowed".equals(clean(channel.getComplianceStatus()))
                && !"manual".equals(clean(channel.getCollectPolicy()))
                && !Boolean.TRUE.equals(channel.getManualRequired());
    }

    private boolean isExistingPlatform(TbInspirationPlatform platform) {
        return platform != null
                && !Integer.valueOf(1).equals(platform.getDeleted());
    }

    private List<RankedItem> rankItems(
            List<TbInspirationChannelItem> items,
            Map<Long, List<TbInspirationItemObservation>> observations
    ) {
        List<RankedItem> ranked = new ArrayList<>();
        for (TbInspirationChannelItem item : items) {
            List<TbInspirationItemObservation> history = observations.getOrDefault(item.getId(), List.of());
            int declared = validRank(item.getCurrentRankNo()) > 0
                    ? item.getCurrentRankNo()
                    : history.isEmpty() ? 0 : validRank(history.getFirst().getRankNo()) > 0 ? history.getFirst().getRankNo() : 0;
            BigDecimal latestRaw = item.getCurrentRawHeatValue() != null
                    && item.getCurrentRawHeatValue().compareTo(BigDecimal.ZERO) > 0
                    ? item.getCurrentRawHeatValue()
                    : history.isEmpty() ? BigDecimal.ZERO : nonNegative(history.getFirst().getRawHeatValue());
            int latestRank = history.isEmpty() ? declared : validRank(history.getFirst().getRankNo()) > 0
                    ? history.getFirst().getRankNo() : declared;
            int previousRank = history.size() < 2 || validRank(history.get(1).getRankNo()) <= 0
                    ? 0
                    : history.get(1).getRankNo();
            ranked.add(new RankedItem(item, declared, 0, latestRank, previousRank, latestRaw));
        }
        List<RankedItem> ordered = ranked.stream()
                .sorted(Comparator
                        .comparingInt((RankedItem item) -> item.declaredRank() <= 0 ? Integer.MAX_VALUE : item.declaredRank())
                        .thenComparingInt(item -> item.latestRank() <= 0 ? Integer.MAX_VALUE : item.latestRank())
                        .thenComparing(item -> item.item().getLastSeenTime(), Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(item -> item.item().getId()))
                .toList();
        Map<Long, Integer> positions = new HashMap<>();
        int activePosition = 0;
        for (RankedItem item : ordered) {
            if ("active".equals(item.item().getPresenceStatus())) {
                positions.put(item.item().getId(), ++activePosition);
            }
        }
        return ordered.stream()
                .map(item -> new RankedItem(
                        item.item(),
                        item.declaredRank(),
                        positions.getOrDefault(item.item().getId(), 0),
                        item.latestRank(),
                        item.previousRank(),
                        item.latestRaw()
                ))
                .toList();
    }

    private boolean requiresRankRecovery(List<RankedItem> ranked) {
        List<RankedItem> active = ranked.stream()
                .filter(item -> "active".equals(item.item().getPresenceStatus()))
                .toList();
        Set<Integer> declared = active.stream()
                .map(RankedItem::declaredRank)
                .filter(rank -> rank > 0)
                .collect(Collectors.toSet());
        return active.size() != declared.size() || declared.size() != active.stream()
                .filter(item -> item.declaredRank() > 0)
                .count();
    }

    private Map<Long, BigDecimal> metricPercentiles(List<RankedItem> ranked) {
        List<RankedItem> metricItems = ranked.stream()
                .filter(item -> "active".equals(item.item().getPresenceStatus()))
                .filter(item -> item.latestRaw().compareTo(BigDecimal.ZERO) > 0)
                .sorted(Comparator.comparing(RankedItem::latestRaw).thenComparing(item -> item.item().getId()))
                .toList();
        Map<Long, BigDecimal> result = new HashMap<>();
        if (metricItems.size() <= 1) {
            metricItems.forEach(item -> result.put(item.item().getId(), new BigDecimal("0.5000")));
            return result;
        }
        int denominator = metricItems.size() - 1;
        BigDecimal previous = null;
        int firstIndex = 0;
        for (int index = 0; index < metricItems.size(); index++) {
            BigDecimal value = metricItems.get(index).latestRaw();
            if (previous == null || value.compareTo(previous) != 0) {
                firstIndex = index;
                previous = value;
            }
            result.put(metricItems.get(index).item().getId(),
                    BigDecimal.valueOf((double) firstIndex / denominator).setScale(4, RoundingMode.HALF_UP));
        }
        return result;
    }

    private BigDecimal momentum(
            BigDecimal latestRank,
            BigDecimal previousRank,
            int sourceTopN,
            String presenceStatus
    ) {
        if (!"active".equals(presenceStatus)
                || latestRank.compareTo(BigDecimal.ZERO) <= 0
                || previousRank.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal denominator = BigDecimal.valueOf(Math.max(1, Math.min(10, sourceTopN - 1)));
        return previousRank.subtract(latestRank)
                .divide(denominator, 4, RoundingMode.HALF_UP)
                .max(BigDecimal.ZERO)
                .min(BigDecimal.ONE);
    }

    private boolean businessChanged(
            TbHotspotItem hotspot,
            BigDecimal heatScore,
            BigDecimal heatChange,
            HotspotTrendSnapshotCalculator.AggregatedHeatScore aggregate,
            String trendStatus,
            String mergeEvidence,
            String displayStatus,
            String suppressionReason
    ) {
        return !same(hotspot.getHeatScore(), heatScore)
                || !same(hotspot.getHeatChange(), heatChange)
                || !Objects.equals(hotspot.getChannelCoverageCount(), aggregate.channelCount())
                || !Objects.equals(hotspot.getPlatformCoverageCount(), aggregate.platformCount())
                || !Objects.equals(hotspot.getTrendStatus(), trendStatus)
                || !Objects.equals(hotspot.getDisplayStatus(), displayStatus)
                || !Objects.equals(hotspot.getSuppressionReason(), suppressionReason)
                || !sameJson(hotspot.getMergeEvidenceJson(), mergeEvidence);
    }

    private boolean sameJson(String left, String right) {
        JsonNode leftNode = JsonPayloads.parseJson(left);
        JsonNode rightNode = JsonPayloads.parseJson(right);
        return sameJsonNode(leftNode, rightNode);
    }

    private boolean sameJsonNode(JsonNode left, JsonNode right) {
        if (left == right) {
            return true;
        }
        if (left == null || right == null || left.isNull() || right.isNull()) {
            return left == null ? right == null : right != null && left.isNull() && right.isNull();
        }
        if (left.isNumber() && right.isNumber()) {
            return left.decimalValue().compareTo(right.decimalValue()) == 0;
        }
        if (left.isObject() && right.isObject()) {
            if (left.size() != right.size()) {
                return false;
            }
            java.util.Iterator<String> fields = left.fieldNames();
            while (fields.hasNext()) {
                String field = fields.next();
                if (!sameJsonNode(left.get(field), right.get(field))) {
                    return false;
                }
            }
            return true;
        }
        if (left.isArray() && right.isArray()) {
            if (left.size() != right.size()) {
                return false;
            }
            for (int index = 0; index < left.size(); index++) {
                if (!sameJsonNode(left.get(index), right.get(index))) {
                    return false;
                }
            }
            return true;
        }
        return left.equals(right);
    }

    private String mergeEvidence(
            TbHotspotItem hotspot,
            HotspotTrendSnapshotCalculator.AggregatedHeatScore aggregate
    ) {
        JsonNode parsed = JsonPayloads.parseJson(hotspot.getMergeEvidenceJson());
        ObjectNode evidence = parsed != null && parsed.isObject()
                ? ((ObjectNode) parsed).deepCopy()
                : JsonPayloads.objectNode();
        evidence.put("channelCount", defaultInt(aggregate.channelCount()));
        evidence.put("platformCount", defaultInt(aggregate.platformCount()));
        evidence.put("heatScore", scale(aggregate.score()));
        evidence.put("resonanceFactor", scale(aggregate.resonanceFactor()));
        evidence.put("mergeConfidence", scale(aggregate.mergeConfidence()));
        evidence.put("timeAlignment", scale(aggregate.timeAlignment()));
        evidence.put("metricPercentile", scale(aggregate.metricPercentile()));
        evidence.put("momentum", scale(aggregate.momentum()));
        evidence.set("platformContributions", platformContributions(aggregate.platformContributions()));
        evidence.put("heatVersion", HotspotTrendSnapshotCalculator.HEAT_ALGORITHM_VERSION);
        return JsonPayloads.toJsonString(evidence);
    }

    private ArrayNode platformContributions(
            List<HotspotTrendSnapshotCalculator.PlatformContribution> contributions
    ) {
        ArrayNode array = JsonNodeFactory.instance.arrayNode();
        List<HotspotTrendSnapshotCalculator.PlatformContribution> ordered = contributions == null
                ? List.of()
                : contributions.stream()
                .sorted(Comparator
                        .comparing(
                                HotspotTrendSnapshotCalculator.PlatformContribution::platformId,
                                Comparator.nullsLast(Long::compareTo)
                        )
                        .thenComparing(
                                HotspotTrendSnapshotCalculator.PlatformContribution::channelId,
                                Comparator.nullsLast(Long::compareTo)
                        ))
                .toList();
        for (HotspotTrendSnapshotCalculator.PlatformContribution contribution : ordered) {
            ObjectNode item = array.addObject();
            putNullable(item, "platformId", contribution.platformId());
            putNullable(item, "channelId", contribution.channelId());
            item.put("freshnessFactor", scale(contribution.freshnessFactor()));
            item.put("contribution", scale(contribution.contribution()));
            item.put("platformWeight", scale(contribution.platformWeight()));
            item.put("channelWeight", scale(contribution.channelWeight()));
            item.put("mergeConfidence", scale(contribution.mergeConfidence()));
            item.put("metricPercentile", scale(contribution.metricPercentile()));
            item.put("momentum", scale(contribution.momentum()));
            if (contribution.lastSeenTime() == null) {
                item.putNull("lastSeenTime");
            } else {
                item.put("lastSeenTime", contribution.lastSeenTime().toString());
            }
            if (contribution.refreshIntervalSeconds() == null) {
                item.putNull("refreshIntervalSeconds");
            } else {
                item.put("refreshIntervalSeconds", contribution.refreshIntervalSeconds());
            }
        }
        return array;
    }

    private BigDecimal channelCredibility(TbInspirationChannel channel) {
        JsonNode meta = JsonPayloads.parseJson(channel.getMetaJson());
        JsonNode configured = meta == null ? null : meta.get("heatCredibility");
        if (configured != null && configured.isNumber()) {
            return configured.decimalValue().max(new BigDecimal("0.5000")).min(BigDecimal.ONE);
        }
        return switch (clean(channel.getCollectMode())) {
            case "adapter" -> BigDecimal.ONE;
            case "json" -> new BigDecimal("0.9700");
            case "html" -> new BigDecimal("0.9000");
            case "rss" -> new BigDecimal("0.8500");
            default -> new BigDecimal("0.8000");
        };
    }

    private int evidenceInt(TbInspirationChannelItem item, String name, int fallback) {
        JsonNode evidence = heatEvidence(item);
        int value = evidence == null ? 0 : evidence.path(name).asInt(0);
        return value > 0 ? Math.min(MAX_RANK, value) : fallback;
    }

    private BigDecimal evidenceDecimal(TbInspirationChannelItem item, String name, BigDecimal fallback) {
        JsonNode evidence = heatEvidence(item);
        JsonNode value = evidence == null ? null : evidence.get(name);
        return value != null && value.isNumber() ? value.decimalValue() : fallback;
    }

    private JsonNode heatEvidence(TbInspirationChannelItem item) {
        JsonNode meta = JsonPayloads.parseJson(item == null ? null : item.getMetaJson());
        return meta == null ? null : meta.get("heatEvidence");
    }

    private void putNullable(ObjectNode node, String name, Long value) {
        if (value == null) {
            node.putNull(name);
        } else {
            node.put(name, value);
        }
    }

    private int validRank(Integer value) {
        return value == null || value < 1 || value > MAX_RANK ? 0 : value;
    }

    private int positiveInterval(Integer value) {
        return value == null || value <= 0 ? 1800 : value;
    }

    private BigDecimal positiveWeight(BigDecimal value) {
        return value == null || value.compareTo(BigDecimal.ZERO) <= 0 ? BigDecimal.ONE : value;
    }

    private BigDecimal nonNegative(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value.max(BigDecimal.ZERO).min(BigDecimal.valueOf(100));
    }

    private BigDecimal scale(BigDecimal value) {
        return nonNegative(value).setScale(4, RoundingMode.HALF_UP);
    }

    private BigDecimal round(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(4, RoundingMode.HALF_UP);
    }

    private BigDecimal decimal(int value) {
        return BigDecimal.valueOf(Math.max(0, value));
    }

    private boolean same(BigDecimal left, BigDecimal right) {
        return left == null ? right == null : right != null && left.compareTo(right) == 0;
    }

    private int defaultInt(Integer value) {
        return value == null ? 0 : value;
    }

    private String clean(String value) {
        return value == null ? "" : value.trim().toLowerCase();
    }

    private LocalDateTime currentTime() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private long ageSeconds(LocalDateTime value, LocalDateTime referenceTime) {
        if (value == null || referenceTime == null || value.isAfter(referenceTime)) {
            return 0L;
        }
        return Math.max(0L, Duration.between(value, referenceTime).toSeconds());
    }

    private void recordHeatTask(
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
        if (telemetry == null) {
            return;
        }
        telemetry.recordHeatTask(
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
                readDurationNanos,
                calculationDurationNanos,
                writeDurationNanos
        );
    }

    private void invalidateAfterCommit() {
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

    private <T> List<T> safe(List<T> values) {
        return values == null ? List.of() : values;
    }

    private record RankedItem(
            TbInspirationChannelItem item,
            int declaredRank,
            int returnedPosition,
            int latestRank,
            int previousRank,
            BigDecimal latestRaw
    ) {
    }

    private record SourceSignal(
            TbInspirationChannelItem item,
            TbInspirationChannel channel,
            TbInspirationPlatform platform,
            BigDecimal sourceHeatScore,
            BigDecimal rankScore,
            BigDecimal platformWeight,
            BigDecimal channelWeight,
            BigDecimal credibility,
            BigDecimal metricPercentile,
            BigDecimal momentum,
            boolean onBoard
    ) {
    }

    public record RecalculationResult(
            LocalDateTime calculatedAt,
            int candidateCount,
            int updatedCount,
            boolean skipped,
            String skipReason
    ) {
        private static RecalculationResult completed(LocalDateTime time, int candidates, int updated) {
            return new RecalculationResult(time, candidates, updated, false, NONE);
        }

        private static RecalculationResult skipped(LocalDateTime time, String reason) {
            return new RecalculationResult(time, 0, 0, true, reason);
        }
    }
}
