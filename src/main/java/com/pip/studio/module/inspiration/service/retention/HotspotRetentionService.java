package com.pip.studio.module.inspiration.service.retention;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.entity.TbInspirationIndustryRelation;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryRelationMapper;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import com.pip.studio.module.inspiration.service.collect.HotspotFailureEvidenceService;
import com.pip.studio.module.material.service.ObjectStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 热点保留清理服务，只清理 v1.2.1 公共热点事实和采集观测数据。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class HotspotRetentionService {

    // 渠道内容事实默认保留天数。
    private static final long DEFAULT_PUBLIC_ITEM_RETENTION_DAYS = 7L;
    // 归一化热点未再次出现后的默认保留天数。
    private static final long DEFAULT_PUBLIC_ITEM_ABSENT_DAYS = 7L;
    // 热度观测分区默认保留天数。
    private static final long DEFAULT_OBSERVATION_RETENTION_DAYS = 7L;
    // 采集记录默认保留天数，与观测历史保持一致。
    private static final long DEFAULT_COLLECT_RECORD_RETENTION_DAYS = DEFAULT_OBSERVATION_RETENTION_DAYS;
    // 单次保留任务最多清理的失败证据对象数，避免对象存储故障拖慢数据库清理事务。
    private static final int FAILURE_EVIDENCE_CLEANUP_BATCH_SIZE = 1000;
    // 保留任务提前创建的未来观测分区天数。
    private static final int FUTURE_PARTITION_DAYS = 7;
    // 传给分区维护 SQL 的时间格式。
    private static final DateTimeFormatter SQL_TIMESTAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final TbHotspotItemMapper itemMapper;
    private final TbInspirationChannelMapper channelMapper;
    private final TbInspirationChannelItemMapper channelItemMapper;
    private final TbInspirationItemObservationMapper observationMapper;
    private final TbInspirationCollectRecordMapper collectRecordMapper;
    private final TbInspirationIndustryRelationMapper itemIndustryMapper;
    private final ObjectStorageService objectStorageService;
    private InspirationExpiredItemMarkerService expiredItemMarkerService;
    private Clock clock = Clock.systemUTC();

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
    @Transactional(rollbackFor = Exception.class)
    public RetentionCleanupResult cleanupDefault() {
        return cleanupDefault(currentTime());
    }

    /**
     * 按默认策略执行热点保留清理。
     *
     * @param now 当前业务时间
     * @return 清理结果计数
     */
    @Transactional(rollbackFor = Exception.class)
    public RetentionCleanupResult cleanupDefault(LocalDateTime now) {
        LocalDateTime current = now == null ? currentTime() : now;
        if (!Boolean.TRUE.equals(channelMapper.tryLockRetentionCleanup())) {
            return RetentionCleanupResult.lockSkipped();
        }
        LocalDateTime observationCutoff = current.minusDays(DEFAULT_OBSERVATION_RETENTION_DAYS);
        LocalDateTime collectRecordCutoff = current.minusDays(DEFAULT_COLLECT_RECORD_RETENTION_DAYS);
        LocalDateTime failureEvidenceCutoff = current.minus(HotspotFailureEvidenceService.EVIDENCE_TTL);
        LocalDateTime publicItemCutoff = current.minusDays(DEFAULT_PUBLIC_ITEM_RETENTION_DAYS);
        LocalDateTime publicItemAbsentCutoff = current.minusDays(DEFAULT_PUBLIC_ITEM_ABSENT_DAYS);

        String expiredItemIdSql = expiredPublicItemIdSql(publicItemCutoff, publicItemAbsentCutoff);
        List<TbInspirationChannelItem> expiredChannelItems = channelItemMapper.selectList(
                expiredChannelItemQuery(current).select("f_id", "f_content_storage_key")
        );
        List<Long> expiredChannelItemIds = expiredChannelItems.stream()
                .map(TbInspirationChannelItem::getId)
                .filter(id -> id != null)
                .toList();
        List<String> expiredContentStorageKeys = expiredChannelItems.stream()
                .map(TbInspirationChannelItem::getContentStorageKey)
                .filter(key -> key != null && !key.isBlank())
                .distinct()
                .toList();
        List<String> expiredFailureEvidenceStorageKeys =
                collectRecordMapper.selectExpiredFailureEvidenceStorageKeys(
                        failureEvidenceCutoff,
                        FAILURE_EVIDENCE_CLEANUP_BATCH_SIZE
                );

        LocalDate observationCutoffDate = observationCutoff.toLocalDate();
        int observationPartitionsDeleted = observationMapper.dropExpiredPartitions(observationCutoffDate);
        ensureFutureObservationPartitions(current.toLocalDate());
        int collectRecordDeleted = collectRecordMapper.physicalDeleteExpired(collectRecordCutoff);
        int channelItemIndustryDeleted = expiredChannelItemIds.isEmpty()
                ? 0
                : itemIndustryMapper.delete(new QueryWrapper<TbInspirationIndustryRelation>()
                .eq("f_target_type", "channel_item")
                .in("f_target_id", expiredChannelItemIds));
        int channelItemDeleted = channelItemMapper.delete(expiredChannelItemQuery(current));
        int hotspotItemIndustryDeleted = itemIndustryMapper.delete(hotspotItemChildQuery(expiredItemIdSql));
        int publicItemDeleted = itemMapper.delete(expiredPublicItemQuery(publicItemCutoff, publicItemAbsentCutoff));
        deleteContentObjectsAfterCommit(expiredContentStorageKeys);
        deleteContentObjectsAfterCommit(expiredFailureEvidenceStorageKeys);
        markExpiredItemsAfterCommit(expiredChannelItemIds);

        return new RetentionCleanupResult(
                publicItemDeleted,
                channelItemDeleted,
                channelItemIndustryDeleted + hotspotItemIndustryDeleted,
                observationPartitionsDeleted,
                collectRecordDeleted,
                expiredFailureEvidenceStorageKeys.size(),
                false
        );
    }

    private void ensureFutureObservationPartitions(LocalDate currentDate) {
        for (int dayOffset = 0; dayOffset <= FUTURE_PARTITION_DAYS; dayOffset++) {
            observationMapper.ensurePartition(currentDate.plusDays(dayOffset));
        }
    }

    private QueryWrapper<TbInspirationChannelItem> expiredChannelItemQuery(LocalDateTime current) {
        return new QueryWrapper<TbInspirationChannelItem>()
                .isNotNull("f_expire_time")
                .apply("f_expire_time < " + timestampLiteral(current));
    }

    private QueryWrapper<TbHotspotItem> expiredPublicItemQuery(LocalDateTime publicItemCutoff, LocalDateTime absentCutoff) {
        return new QueryWrapper<TbHotspotItem>()
                .apply("COALESCE(f_first_seen_time, f_create_time) < " + timestampLiteral(publicItemCutoff))
                .apply("COALESCE(f_last_seen_time, f_update_time, f_create_time) < " + timestampLiteral(absentCutoff))
                .in("f_display_status", "expired", "suppressed");
    }

    private QueryWrapper<TbInspirationIndustryRelation> hotspotItemChildQuery(String expiredItemIdSql) {
        return new QueryWrapper<TbInspirationIndustryRelation>()
                .eq("f_target_type", "hotspot_item")
                .apply("f_target_id IN (" + expiredItemIdSql + ")");
    }

    private void deleteContentObjectsAfterCommit(List<String> storageKeys) {
        if (storageKeys == null || storageKeys.isEmpty()) {
            return;
        }
        Runnable cleanup = () -> storageKeys.forEach(this::deleteContentObject);
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            cleanup.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                cleanup.run();
            }
        });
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

    private void deleteContentObject(String storageKey) {
        try {
            objectStorageService.deleteTrustedObject(storageKey);
        } catch (Exception ex) {
            log.warn("过期灵感正文对象清理失败，后续清理任务将继续补偿，storageKey={}", storageKey, ex);
        }
    }

    private String expiredPublicItemIdSql(LocalDateTime publicItemCutoff, LocalDateTime absentCutoff) {
        return """
                SELECT f_id
                FROM tb_hotspot_item
                WHERE f_deleted = 0
                  AND f_display_status IN ('expired', 'suppressed')
                  AND COALESCE(f_first_seen_time, f_create_time) < %s
                  AND COALESCE(f_last_seen_time, f_update_time, f_create_time) < %s
                """.formatted(timestampLiteral(publicItemCutoff), timestampLiteral(absentCutoff));
    }

    private String timestampLiteral(LocalDateTime value) {
        return "TIMESTAMP '" + value.format(SQL_TIMESTAMP_FORMATTER) + "'";
    }

    private LocalDateTime currentTime() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    /**
     * 热点保留清理结果。
     *
     * @param publicItemDeleted    清理的归一化热点记录数
     * @param channelItemDeleted   清理的过期渠道热点事实数
     * @param itemIndustryDeleted  清理的热点行业关系数
     * @param observationPartitionsDeleted 清理的热点观测分区数
     * @param collectRecordDeleted 清理的渠道采集记录数
     * @param failureEvidenceObjectCount 尝试清理的失败证据对象数
     * @param skipped              是否因为其他实例已取得清理锁而跳过
     */
    public record RetentionCleanupResult(
            int publicItemDeleted,
            int channelItemDeleted,
            int itemIndustryDeleted,
            int observationPartitionsDeleted,
            int collectRecordDeleted,
            int failureEvidenceObjectCount,
            boolean skipped
    ) {
        private static RetentionCleanupResult lockSkipped() {
            return new RetentionCleanupResult(0, 0, 0, 0, 0, 0, true);
        }
    }
}
