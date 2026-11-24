package com.pip.studio.module.inspiration.service.ops;

import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryRelationMapper;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.function.LongSupplier;
import java.util.concurrent.TimeUnit;

/**
 * 热点保留清理服务。短事务分批回收来源事实，不修改用户采用记录、来源快照或人工分类。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class HotspotRetentionService {

    // 每批最多处理的事实数，限制行锁、SQL 参数和事务写入量。
    private static final int CLEANUP_BATCH_SIZE = 500;
    // 每个清理阶段单轮最多处理的批数，历史存量由后续轮次继续追赶。
    private static final int MAX_CLEANUP_BATCHES = 20;
    // 保留任务提前创建的未来观测分区天数。
    private static final int FUTURE_PARTITION_DAYS = 7;

    private final TbHotspotItemMapper itemMapper;
    private final TbInspirationChannelMapper channelMapper;
    private final TbInspirationChannelItemMapper channelItemMapper;
    private final TbInspirationItemObservationMapper observationMapper;
    private final TbInspirationCollectRecordMapper collectRecordMapper;
    private final TbInspirationIndustryRelationMapper itemIndustryMapper;
    private InspirationExpiredItemMarkerService expiredItemMarkerService;
    private Clock clock = Clock.systemUTC();
    /** 每个阶段最多连续启动批次五秒，各阶段都有推进机会；已启动批次受事务超时约束。 */
    private static final long PHASE_BUDGET_NANOS = TimeUnit.SECONDS.toNanos(5);
    /** 单批事务硬截止秒数，避免慢 SQL 长期占用维护线程和数据库连接。 */
    private static final int BATCH_TIMEOUT_SECONDS = 10;
    private LongSupplier nanoTime = System::nanoTime;

    void setNanoTime(LongSupplier nanoTime) {
        this.nanoTime = nanoTime;
    }

    private InspirationNewsConfigService configService;
    private TransactionTemplate transactionTemplate;
    private HotspotCacheService hotspotCacheService;

    /** 清理提交后统一失效热点列表和详情，每轮至多一次。 */
    @Autowired(required = false)
    public void setHotspotCacheService(HotspotCacheService service) {
        this.hotspotCacheService = service;
    }

    /** 每批独立提交，避免一次历史追赶持有跨批事务和锁。 */
    @Autowired
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        template.setTimeout(BATCH_TIMEOUT_SECONDS);
        this.transactionTemplate = template;
    }

    /** 清理开始时读取一次保留策略，所有批次使用同一份参数。 */
    @Autowired
    public void setConfigService(InspirationNewsConfigService service) {
        this.configService = service;
    }

    /**
     * 注入统一 UTC 时钟，保证保留窗口和观测分区边界不依赖服务器默认时区。
     *
     * @param clock 系统时钟
     */
    @Autowired(required = false)
    public void setClock(Clock clock) {
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    /** 注入已清理条目的短期过期标记能力。 */
    @Autowired(required = false)
    public void setExpiredItemMarkerService(InspirationExpiredItemMarkerService expiredItemMarkerService) {
        this.expiredItemMarkerService = expiredItemMarkerService;
    }

    /**
     * 按默认策略执行热点保留清理。
     *
     * @return 清理结果计数
     */
    public RetentionCleanupResult cleanupDefault() {
        return cleanupDefault(currentTime());
    }

    /**
     * 按默认策略执行热点保留清理。
     *
     * @param now 当前业务时间
     * @return 清理结果计数
     */
    public RetentionCleanupResult cleanupDefault(LocalDateTime now) {
        AtomicBoolean committedViewChanges = new AtomicBoolean();
        try {
            return cleanup(currentTimeOr(now), committedViewChanges);
        } finally {
            if (committedViewChanges.get() && hotspotCacheService != null) {
                hotspotCacheService.invalidateHotspotViewCaches();
            }
        }
    }

    private RetentionCleanupResult cleanup(LocalDateTime current, AtomicBoolean committedViewChanges) {
        var policy = configService == null ? InspirationConfigPolicy.effective("retention", null)
                : configService.effectiveConfig("retention");
        LocalDateTime observationCutoff = current.minusDays(policy.path("rawObservationDays").asInt());
        LocalDateTime collectRecordCutoff = current.minusDays(policy.path("collectRecordDays").asInt());
        LocalDateTime publicItemCutoff = current.minusDays(policy.path("publicHotspotDays").asInt());
        // 优先推进过期生命周期，让窗口外 active 热点退出重算脏索引。
        if (!expireHotspots(publicItemCutoff, current, committedViewChanges)) {
            return RetentionCleanupResult.lockSkipped();
        }
        Boolean futurePartitionsReady = partitionTransaction("create", () -> {
            ensureFutureObservationPartitions(current.toLocalDate());
            return true;
        });
        Integer observationPartitionsDeleted = partitionTransaction("drop", () ->
                observationMapper.dropExpiredPartitions(observationCutoff.toLocalDate()));
        int channelItemDeleted = 0;
        int publicItemDeleted = 0;
        int industryDeleted = 0;
        Long afterId = null;
        long phaseStarted = nanoTime.getAsLong();
        for (int batch = 0; batch < MAX_CLEANUP_BATCHES && withinBudget(batch, phaseStarted); batch++) {
            Long cursor = afterId;
            FactBatch result = lockedTransaction(() -> cleanupChannelItems(current, cursor));
            if (result == null) break;
            if (result.changed()) committedViewChanges.set(true);
            channelItemDeleted += result.deletedCount();
            industryDeleted += result.industryDeletedCount();
            if (result.candidateIds().size() < CLEANUP_BATCH_SIZE) break;
            afterId = maximumId(result.candidateIds());
        }
        phaseStarted = nanoTime.getAsLong();
        for (int batch = 0; batch < MAX_CLEANUP_BATCHES && withinBudget(batch, phaseStarted); batch++) {
            FactBatch result = lockedTransaction(() -> {
                List<Long> candidates = safe(itemMapper.listExpiredRetentionCandidates(
                        publicItemCutoff, current, CLEANUP_BATCH_SIZE));
                List<Long> deleted = candidates.isEmpty() ? List.of() : safe(itemMapper.physicalDeleteExpiredRetentionItems(
                        candidates, publicItemCutoff, current));
                return new FactBatch(candidates, deleted.size(), deleteAutomaticRelations("hotspot_item", deleted), !deleted.isEmpty());
            });
            if (result == null) break;
            if (result.changed()) committedViewChanges.set(true);
            publicItemDeleted += result.deletedCount();
            industryDeleted += result.industryDeletedCount();
            if (result.deletedCount() < CLEANUP_BATCH_SIZE) break;
        }
        int collectRecordDeleted = 0;
        phaseStarted = nanoTime.getAsLong();
        for (int batch = 0; batch < MAX_CLEANUP_BATCHES && withinBudget(batch, phaseStarted); batch++) {
            Integer deleted = lockedTransaction(() ->
                    collectRecordMapper.physicalDeleteExpired(collectRecordCutoff, CLEANUP_BATCH_SIZE));
            if (deleted == null) break;
            collectRecordDeleted += deleted;
            if (deleted < CLEANUP_BATCH_SIZE) break;
        }
        return new RetentionCleanupResult(
                publicItemDeleted,
                channelItemDeleted,
                industryDeleted,
                observationPartitionsDeleted == null ? 0 : observationPartitionsDeleted,
                collectRecordDeleted,
                0,
                futurePartitionsReady == null || observationPartitionsDeleted == null,
                false
        );
    }

    private boolean expireHotspots(LocalDateTime cutoff, LocalDateTime now, AtomicBoolean committedViewChanges) {
        Long afterId = null;
        long phaseStarted = nanoTime.getAsLong();
        for (int batch = 0; batch < MAX_CLEANUP_BATCHES && withinBudget(batch, phaseStarted); batch++) {
            Long cursor = afterId;
            List<Long> expired = lockedTransaction(() -> safe(itemMapper.expireOutsideRetentionWindow(
                    cutoff, now, cursor, CLEANUP_BATCH_SIZE)));
            if (expired == null) return batch > 0;
            if (!expired.isEmpty()) committedViewChanges.set(true);
            if (expired.size() < CLEANUP_BATCH_SIZE) return true;
            afterId = maximumId(expired);
        }
        return true;
    }

    private FactBatch cleanupChannelItems(LocalDateTime now, Long afterId) {
        List<Long> candidates = safe(channelItemMapper.listExpiredRetentionCandidates(now, afterId, CLEANUP_BATCH_SIZE))
                .stream().map(TbInspirationChannelItem::getId).filter(Objects::nonNull).toList();
        if (candidates.isEmpty()) return new FactBatch(List.of(), 0, 0, false);
        List<Long> expired = safe(channelItemMapper.markExpiredRetentionCandidates(candidates, now));
        List<Long> deleted = safe(channelItemMapper.physicalDeleteExpiredRetentionItems(candidates, now));
        int relations = deleteAutomaticRelations("channel_item", deleted);
        markExpiredItemsAfterCommit(java.util.stream.Stream.concat(expired.stream(), deleted.stream()).distinct().toList());
        // 网页正文与失败证据均可能按内容摘要共享对象。带 key 的已隐藏行保留为补偿凭据，
        // 在对象写入/删除有统一引用协调前，不删除对象，也不物理删除唯一的数据库 key。
        return new FactBatch(candidates, deleted.size(), relations, !expired.isEmpty() || !deleted.isEmpty());
    }

    private int deleteAutomaticRelations(String targetType, List<Long> deletedIds) {
        return deletedIds.isEmpty() ? 0 : itemIndustryMapper.physicalDeleteAutomaticForTargets(targetType, deletedIds);
    }

    private <T> T lockedTransaction(Supplier<T> operation) {
        Supplier<T> locked = () -> Boolean.TRUE.equals(channelMapper.tryLockRetentionCleanup()) ? operation.get() : null;
        return transactionTemplate == null ? locked.get() : transactionTemplate.execute(status -> locked.get());
    }

    private <T> T partitionTransaction(String operation, Supplier<T> work) {
        try {
            return lockedTransaction(() -> {
                observationMapper.limitPartitionLockWait();
                return work.get();
            });
        } catch (CannotAcquireLockException | QueryTimeoutException ex) {
            log.info("Deferred observation partition maintenance until next run. operation={}, reason={}",
                    operation, ex.getClass().getSimpleName());
            return null;
        }
    }

    private boolean withinBudget(int batch, long started) {
        return batch == 0 || nanoTime.getAsLong() - started < PHASE_BUDGET_NANOS;
    }

    private Long maximumId(List<Long> ids) {
        return ids.stream().max(Long::compareTo).orElseThrow();
    }

    private <T> List<T> safe(List<T> values) {
        return values == null ? List.of() : values;
    }

    private record FactBatch(List<Long> candidateIds, int deletedCount, int industryDeletedCount, boolean changed) { }

    private void ensureFutureObservationPartitions(LocalDate currentDate) {
        for (int dayOffset = 0; dayOffset <= FUTURE_PARTITION_DAYS; dayOffset++) {
            observationMapper.ensurePartition(currentDate.plusDays(dayOffset));
        }
    }

    private void markExpiredItemsAfterCommit(List<Long> itemIds) {
        if (expiredItemMarkerService == null || itemIds == null || itemIds.isEmpty()) {
            return;
        }
        Runnable marker = () -> expiredItemMarkerService.markExpired(itemIds);
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            marker.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                marker.run();
            }
        });
    }

    private LocalDateTime currentTime() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private LocalDateTime currentTimeOr(LocalDateTime now) {
        return now == null ? currentTime() : now;
    }

    /**
     * 热点保留清理结果。
     *
     * @param publicItemDeleted    物理删除的热点记录数，不包括仅过期的人工分类目标
     * @param channelItemDeleted   物理删除的渠道事实数，不包括保留对象凭据的已隐藏行
     * @param itemIndustryDeleted  随物理回收删除的自动行业关系数
     * @param observationPartitionsDeleted 清理的热点观测分区数
     * @param collectRecordDeleted 清理的渠道采集记录数
     * @param failureEvidenceObjectCount 已删除的失败证据对象数；共享引用协调落地前固定为零
     * @param skipped              是否因为其他实例已取得清理锁而跳过
     * @param partitionMaintenanceDeferred 是否有分区维护留待下轮执行
     */
    public record RetentionCleanupResult(
            int publicItemDeleted,
            int channelItemDeleted,
            int itemIndustryDeleted,
            int observationPartitionsDeleted,
            int collectRecordDeleted,
            int failureEvidenceObjectCount,
            boolean partitionMaintenanceDeferred,
            boolean skipped
    ) {
        private static RetentionCleanupResult lockSkipped() {
            return new RetentionCleanupResult(0, 0, 0, 0, 0, 0, true, true);
        }
    }
}
