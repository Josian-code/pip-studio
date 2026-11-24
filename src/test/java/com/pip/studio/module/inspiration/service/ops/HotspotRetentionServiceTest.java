package com.pip.studio.module.inspiration.service.ops;

import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryRelationMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotspotRetentionServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 12, 8, 0);

    @Mock private TbHotspotItemMapper itemMapper;
    @Mock private TbInspirationChannelMapper channelMapper;
    @Mock private TbInspirationChannelItemMapper channelItemMapper;
    @Mock private TbInspirationItemObservationMapper observationMapper;
    @Mock private TbInspirationCollectRecordMapper collectRecordMapper;
    @Mock private TbInspirationIndustryRelationMapper itemIndustryMapper;
    @Mock private InspirationExpiredItemMarkerService expiredItemMarkerService;
    @Mock private HotspotCacheService hotspotCacheService;
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();

    @Test
    void cleanupReadsCurrentPolicyOnceForAllCutoffs() {
        var config = org.mockito.Mockito.mock(InspirationNewsConfigService.class);
        when(config.effectiveConfig("retention")).thenReturn(InspirationConfigPolicy.effective("retention", null)
                .put("publicHotspotDays", 3).put("rawObservationDays", 14).put("collectRecordDays", 30));
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true);
        var service = service();
        service.setConfigService(config);

        service.cleanupDefault(NOW);

        verify(config).effectiveConfig("retention");
        verify(itemMapper).expireOutsideRetentionWindow(NOW.minusDays(3), NOW, null, 500);
        verify(observationMapper).dropExpiredPartitions(NOW.minusDays(14).toLocalDate());
        verify(collectRecordMapper).physicalDeleteExpired(NOW.minusDays(30), 500);
        verify(collectRecordMapper, never()).selectExpiredFailureEvidenceStorageKeys(any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void cleanupDefaultUsesInjectedUtcClockWhenBusinessTimeIsMissing() {
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true);
        var service = service();
        service.setClock(Clock.fixed(Instant.parse("2026-07-15T01:00:00Z"), ZoneOffset.ofHours(8)));

        service.cleanupDefault();

        verify(observationMapper).dropExpiredPartitions(LocalDate.of(2026, 7, 8));
        verify(collectRecordMapper).physicalDeleteExpired(LocalDateTime.of(2026, 7, 8, 1, 0), 500);
        verify(observationMapper).ensurePartition(LocalDate.of(2026, 7, 15));
    }

    @Test
    void cleanupDefaultUsesSevenDayCutoffAndMaintainsFuturePartitions() {
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true);
        when(observationMapper.dropExpiredPartitions(NOW.minusDays(7).toLocalDate())).thenReturn(2);
        when(collectRecordMapper.physicalDeleteExpired(NOW.minusDays(7), 500)).thenReturn(3);

        var result = service().cleanupDefault(NOW);

        assertThat(result.observationPartitionsDeleted()).isEqualTo(2);
        assertThat(result.collectRecordDeleted()).isEqualTo(3);
        assertThat(result.skipped()).isFalse();
        for (int offset = 0; offset <= 7; offset++) {
            verify(observationMapper).ensurePartition(NOW.toLocalDate().plusDays(offset));
        }
        verifyNoInteractions(hotspotCacheService);
    }

    @Test
    void cleanupDefaultSkipsWhenAnotherInstanceOwnsDatabaseLock() {
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(false);

        var result = service().cleanupDefault(NOW);

        assertThat(result.skipped()).isTrue();
        verifyNoInteractions(itemMapper, channelItemMapper, observationMapper, collectRecordMapper, hotspotCacheService);
    }

    @Test
    void expiryLeavesDirtyRecalculationQueueBeforeMaintenanceAndDoesNotCountAsPhysicalDeletion() {
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true);
        when(itemMapper.expireOutsideRetentionWindow(NOW.minusDays(7), NOW, null, 500))
                .thenReturn(List.of(11L));
        when(observationMapper.dropExpiredPartitions(NOW.minusDays(7).toLocalDate())).thenAnswer(invocation -> {
            assertThat(transactions.commits).isEqualTo(2);
            return 0;
        });
        doAnswer(invocation -> {
            assertThat(transactions.commits).isEqualTo(6);
            return null;
        }).when(hotspotCacheService).invalidateHotspotViewCaches();

        var result = service().cleanupDefault(NOW);

        var ordered = inOrder(itemMapper, observationMapper, channelItemMapper);
        ordered.verify(itemMapper).expireOutsideRetentionWindow(NOW.minusDays(7), NOW, null, 500);
        ordered.verify(observationMapper).dropExpiredPartitions(NOW.minusDays(7).toLocalDate());
        ordered.verify(channelItemMapper).listExpiredRetentionCandidates(NOW, null, 500);
        ordered.verify(itemMapper).listExpiredRetentionCandidates(NOW.minusDays(7), NOW, 500);
        assertThat(result.publicItemDeleted()).isZero();
        assertThat(result.channelItemDeleted()).isZero();
        assertThat(result.itemIndustryDeleted()).isZero();
        verify(hotspotCacheService).invalidateHotspotViewCaches();
    }

    @Test
    void keyBearingSourceIsHiddenWithoutReportingPhysicalReclamationAndMarkerRunsAfterCommit() {
        var expired = channelItem(701L);
        expired.setContentStorageKey("shared/content-hash.html");
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true);
        when(channelItemMapper.listExpiredRetentionCandidates(NOW, null, 500)).thenReturn(List.of(expired));
        when(channelItemMapper.markExpiredRetentionCandidates(List.of(701L), NOW)).thenReturn(List.of(701L));
        doAnswer(invocation -> {
            assertThat(transactions.commits).isEqualTo(4);
            return null;
        }).when(expiredItemMarkerService).markExpired(List.of(701L));

        var result = service().cleanupDefault(NOW);

        assertThat(result.channelItemDeleted()).isZero();
        assertThat(result.failureEvidenceObjectCount()).isZero();
        assertThat(expired.getContentStorageKey()).isEqualTo("shared/content-hash.html");
        verify(expiredItemMarkerService).markExpired(List.of(701L));
        verifyNoInteractions(itemIndustryMapper);
        verify(hotspotCacheService).invalidateHotspotViewCaches();
    }

    @Test
    void onlyActuallyDeletedTargetsHaveAutomaticRelationsRemoved() {
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true);
        when(channelItemMapper.listExpiredRetentionCandidates(NOW, null, 500))
                .thenReturn(List.of(channelItem(701L), channelItem(702L)));
        when(channelItemMapper.markExpiredRetentionCandidates(List.of(701L, 702L), NOW)).thenReturn(List.of(701L));
        when(channelItemMapper.physicalDeleteExpiredRetentionItems(List.of(701L, 702L), NOW)).thenReturn(List.of(701L));
        when(itemMapper.listExpiredRetentionCandidates(NOW.minusDays(7), NOW, 500)).thenReturn(List.of(801L, 802L));
        when(itemMapper.physicalDeleteExpiredRetentionItems(List.of(801L, 802L), NOW.minusDays(7), NOW))
                .thenReturn(List.of(801L));
        when(itemIndustryMapper.physicalDeleteAutomaticForTargets("channel_item", List.of(701L))).thenReturn(2);
        when(itemIndustryMapper.physicalDeleteAutomaticForTargets("hotspot_item", List.of(801L))).thenReturn(1);

        var result = service().cleanupDefault(NOW);

        assertThat(result.channelItemDeleted()).isEqualTo(1);
        assertThat(result.publicItemDeleted()).isEqualTo(1);
        assertThat(result.itemIndustryDeleted()).isEqualTo(3);
        verify(itemIndustryMapper).physicalDeleteAutomaticForTargets("channel_item", List.of(701L));
        verify(itemIndustryMapper).physicalDeleteAutomaticForTargets("hotspot_item", List.of(801L));
        verify(expiredItemMarkerService).markExpired(List.of(701L));
        verify(hotspotCacheService).invalidateHotspotViewCaches();
    }

    @Test
    void eachPhaseIsBoundedAndEveryBatchUsesAnIndependentTransaction() {
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true);
        when(itemMapper.expireOutsideRetentionWindow(eq(NOW.minusDays(7)), eq(NOW), nullable(Long.class), eq(500)))
                .thenAnswer(invocation -> idsAfter(invocation.getArgument(2)));
        when(channelItemMapper.listExpiredRetentionCandidates(eq(NOW), nullable(Long.class), eq(500)))
                .thenAnswer(invocation -> idsAfter(invocation.getArgument(1)).stream().map(this::channelItem).toList());
        when(channelItemMapper.markExpiredRetentionCandidates(anyCollection(), eq(NOW)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(channelItemMapper.physicalDeleteExpiredRetentionItems(anyCollection(), eq(NOW)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(itemMapper.listExpiredRetentionCandidates(NOW.minusDays(7), NOW, 500)).thenReturn(idsAfter(null));
        when(itemMapper.physicalDeleteExpiredRetentionItems(anyCollection(), eq(NOW.minusDays(7)), eq(NOW)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(collectRecordMapper.physicalDeleteExpired(NOW.minusDays(7), 500)).thenReturn(500);

        var result = service().cleanupDefault(NOW);

        assertThat(result.publicItemDeleted()).isEqualTo(10_000);
        assertThat(result.channelItemDeleted()).isEqualTo(10_000);
        assertThat(result.collectRecordDeleted()).isEqualTo(10_000);
        verify(itemMapper, times(20)).expireOutsideRetentionWindow(any(), eq(NOW), nullable(Long.class), eq(500));
        verify(itemMapper).expireOutsideRetentionWindow(NOW.minusDays(7), NOW, 9_500L, 500);
        verify(channelItemMapper, times(20)).listExpiredRetentionCandidates(eq(NOW), nullable(Long.class), eq(500));
        verify(channelItemMapper).listExpiredRetentionCandidates(NOW, 9_500L, 500);
        verify(itemMapper, times(20)).listExpiredRetentionCandidates(NOW.minusDays(7), NOW, 500);
        verify(collectRecordMapper, times(20)).physicalDeleteExpired(NOW.minusDays(7), 500);
        assertThat(transactions.commits).isEqualTo(82);
        assertThat(transactions.propagations).hasSize(82)
                .allMatch(value -> value == TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        verify(hotspotCacheService).invalidateHotspotViewCaches();
    }

    @Test
    void retainedObjectCredentialsAdvanceTheSourceCursorEvenWhenNothingCanBePhysicallyDeleted() {
        List<Long> firstIds = idsAfter(null);
        List<TbInspirationChannelItem> retained = firstIds.stream().map(id -> {
            var item = channelItem(id);
            item.setContentStorageKey("shared/content-hash.html");
            return item;
        }).toList();
        var last = channelItem(501L);
        last.setContentStorageKey("shared/content-hash.html");
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true);
        when(channelItemMapper.listExpiredRetentionCandidates(NOW, null, 500)).thenReturn(retained);
        when(channelItemMapper.listExpiredRetentionCandidates(NOW, 500L, 500)).thenReturn(List.of(last));
        when(channelItemMapper.markExpiredRetentionCandidates(firstIds, NOW)).thenReturn(firstIds);
        when(channelItemMapper.markExpiredRetentionCandidates(List.of(501L), NOW)).thenReturn(List.of(501L));

        var result = service().cleanupDefault(NOW);

        assertThat(result.channelItemDeleted()).isZero();
        assertThat(result.failureEvidenceObjectCount()).isZero();
        verify(channelItemMapper).listExpiredRetentionCandidates(NOW, 500L, 500);
        verify(channelItemMapper, times(2)).listExpiredRetentionCandidates(eq(NOW), nullable(Long.class), eq(500));
        verify(expiredItemMarkerService).markExpired(firstIds);
        verify(expiredItemMarkerService).markExpired(List.of(501L));
        verifyNoInteractions(itemIndustryMapper);
        verify(collectRecordMapper, never()).selectExpiredFailureEvidenceStorageKeys(any(), org.mockito.ArgumentMatchers.anyInt());
        assertThat(retained).allSatisfy(item -> assertThat(item.getContentStorageKey())
                .isEqualTo("shared/content-hash.html"));
        verify(hotspotCacheService).invalidateHotspotViewCaches();
    }

    @Test
    void losingTheLockAfterCommittedExpirySkipsRemainingWritesAndStillInvalidatesCache() {
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true, false);
        when(itemMapper.expireOutsideRetentionWindow(NOW.minusDays(7), NOW, null, 500))
                .thenReturn(idsAfter(null));

        var result = service().cleanupDefault(NOW);

        assertThat(result.skipped()).isFalse();
        assertThat(result.publicItemDeleted()).isZero();
        assertThat(result.observationPartitionsDeleted()).isZero();
        verify(itemMapper, never()).listExpiredRetentionCandidates(any(), any(), org.mockito.ArgumentMatchers.anyInt());
        verifyNoInteractions(channelItemMapper, observationMapper, collectRecordMapper, expiredItemMarkerService);
        verify(hotspotCacheService).invalidateHotspotViewCaches();
    }

    @Test
    void earlierCommittedExpiryInvalidatesCacheEvenWhenALaterBatchFails() {
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true);
        when(itemMapper.expireOutsideRetentionWindow(NOW.minusDays(7), NOW, null, 500)).thenReturn(List.of(11L));
        when(observationMapper.dropExpiredPartitions(any())).thenThrow(new IllegalStateException("partition maintenance failed"));

        assertThatThrownBy(() -> service().cleanupDefault(NOW)).isInstanceOf(IllegalStateException.class);

        assertThat(transactions.commits).isEqualTo(2);
        assertThat(transactions.rollbacks).isEqualTo(1);
        verify(hotspotCacheService).invalidateHotspotViewCaches();
    }

    @Test
    void busyPartitionRollsBackOnlyItsOwnPhaseAndRetriesNextRun() {
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true);
        when(observationMapper.dropExpiredPartitions(NOW.minusDays(7).toLocalDate()))
                .thenThrow(new org.springframework.dao.CannotAcquireLockException("lock timeout"))
                .thenThrow(new org.springframework.dao.QueryTimeoutException("statement canceled"))
                .thenReturn(1);
        when(collectRecordMapper.physicalDeleteExpired(NOW.minusDays(7), 500)).thenReturn(3);
        var service = service();

        for (int run = 0; run < 2; run++) {
            var deferred = service.cleanupDefault(NOW);
            assertThat(deferred.partitionMaintenanceDeferred()).isTrue();
            assertThat(deferred.observationPartitionsDeleted()).isZero();
            assertThat(deferred.collectRecordDeleted()).isEqualTo(3);
        }
        var retried = service.cleanupDefault(NOW);
        assertThat(retried.partitionMaintenanceDeferred()).isFalse();
        assertThat(retried.observationPartitionsDeleted()).isEqualTo(1);
        assertThat(transactions.rollbacks).isEqualTo(2);
        verify(observationMapper, times(6)).limitPartitionLockWait();
    }

    @Test
    void failedFirstBatchDoesNotInvalidateCacheOrPublishExpiryMarkers() {
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true);
        when(itemMapper.expireOutsideRetentionWindow(NOW.minusDays(7), NOW, null, 500))
                .thenThrow(new IllegalStateException("write failed"));

        assertThatThrownBy(() -> service().cleanupDefault(NOW)).isInstanceOf(IllegalStateException.class);

        assertThat(transactions.commits).isZero();
        assertThat(transactions.rollbacks).isEqualTo(1);
        verifyNoInteractions(hotspotCacheService, expiredItemMarkerService);
    }

    @Test
    void aFailedSourceBatchDoesNotPublishRolledBackExpiryMarkersOrInvalidateUnchangedViews() {
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true);
        when(channelItemMapper.listExpiredRetentionCandidates(NOW, null, 500))
                .thenReturn(List.of(channelItem(701L)));
        when(channelItemMapper.markExpiredRetentionCandidates(List.of(701L), NOW)).thenReturn(List.of(701L));
        when(channelItemMapper.physicalDeleteExpiredRetentionItems(List.of(701L), NOW))
                .thenThrow(new IllegalStateException("source deletion failed"));

        assertThatThrownBy(() -> service().cleanupDefault(NOW)).isInstanceOf(IllegalStateException.class)
                .hasMessage("source deletion failed");

        assertThat(transactions.commits).isEqualTo(3);
        assertThat(transactions.rollbacks).isEqualTo(1);
        verifyNoInteractions(hotspotCacheService, expiredItemMarkerService, itemIndustryMapper, collectRecordMapper);
    }

    @Test
    void aLaterSourceBatchFailureKeepsEarlierCommitMarkersAndInvalidatesCacheOnce() {
        List<Long> firstIds = idsAfter(null);
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true);
        when(channelItemMapper.listExpiredRetentionCandidates(NOW, null, 500))
                .thenReturn(firstIds.stream().map(this::channelItem).toList());
        when(channelItemMapper.markExpiredRetentionCandidates(firstIds, NOW)).thenReturn(firstIds);
        when(channelItemMapper.physicalDeleteExpiredRetentionItems(firstIds, NOW)).thenReturn(List.of());
        when(channelItemMapper.listExpiredRetentionCandidates(NOW, 500L, 500))
                .thenReturn(List.of(channelItem(501L)));
        when(channelItemMapper.markExpiredRetentionCandidates(List.of(501L), NOW)).thenReturn(List.of(501L));
        when(channelItemMapper.physicalDeleteExpiredRetentionItems(List.of(501L), NOW))
                .thenThrow(new IllegalStateException("later source deletion failed"));

        assertThatThrownBy(() -> service().cleanupDefault(NOW)).isInstanceOf(IllegalStateException.class)
                .hasMessage("later source deletion failed");

        assertThat(transactions.commits).isEqualTo(4);
        assertThat(transactions.rollbacks).isEqualTo(1);
        verify(expiredItemMarkerService).markExpired(firstIds);
        verify(expiredItemMarkerService, never()).markExpired(List.of(501L));
        verify(hotspotCacheService).invalidateHotspotViewCaches();
        verifyNoInteractions(itemIndustryMapper, collectRecordMapper);
    }

    @Test
    void slowBatchYieldsEachPhaseAndEveryTransactionHasTimeout() {
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true);
        when(itemMapper.expireOutsideRetentionWindow(NOW.minusDays(7), NOW, null, 500))
                .thenReturn(idsAfter(null));
        when(channelItemMapper.listExpiredRetentionCandidates(NOW, null, 500))
                .thenReturn(idsAfter(null).stream().map(this::channelItem).toList());
        when(itemMapper.listExpiredRetentionCandidates(NOW.minusDays(7), NOW, 500)).thenReturn(idsAfter(null));
        when(itemMapper.physicalDeleteExpiredRetentionItems(idsAfter(null), NOW.minusDays(7), NOW))
                .thenReturn(idsAfter(null));
        when(collectRecordMapper.physicalDeleteExpired(NOW.minusDays(7), 500)).thenReturn(500);
        var service = service();
        var ticks = new java.util.concurrent.atomic.AtomicLong();
        service.setNanoTime(() -> ticks.getAndAdd(java.util.concurrent.TimeUnit.SECONDS.toNanos(6)));

        var result = service.cleanupDefault(NOW);

        verify(itemMapper, times(1)).expireOutsideRetentionWindow(any(), any(), nullable(Long.class), eq(500));
        verify(channelItemMapper, times(1)).listExpiredRetentionCandidates(any(), nullable(Long.class), eq(500));
        verify(itemMapper, times(1)).listExpiredRetentionCandidates(any(), any(), eq(500));
        verify(collectRecordMapper, times(1)).physicalDeleteExpired(any(), eq(500));
        assertThat(result.publicItemDeleted()).isEqualTo(500);
        assertThat(result.collectRecordDeleted()).isEqualTo(500);
        assertThat(transactions.timeouts).isNotEmpty().containsOnly(10);
    }

    private List<Long> idsAfter(Long afterId) {
        long start = afterId == null ? 1 : afterId + 1;
        return LongStream.range(start, start + 500).boxed().toList();
    }

    private TbInspirationChannelItem channelItem(Long id) {
        var item = new TbInspirationChannelItem();
        item.setId(id);
        return item;
    }

    private HotspotRetentionService service() {
        var service = new HotspotRetentionService(itemMapper, channelMapper, channelItemMapper,
                observationMapper, collectRecordMapper, itemIndustryMapper);
        service.setTransactionManager(transactions);
        service.setExpiredItemMarkerService(expiredItemMarkerService);
        service.setHotspotCacheService(hotspotCacheService);
        return service;
    }

    /** Exercises Spring's real synchronization/commit ordering without a database connection. */
    private static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {
        private final List<Integer> propagations = new ArrayList<>();
        private final List<Integer> timeouts = new ArrayList<>();
        private int commits;
        private int rollbacks;

        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) {
            propagations.add(definition.getPropagationBehavior());
            timeouts.add(definition.getTimeout());
        }
        @Override protected void doCommit(DefaultTransactionStatus status) { commits++; }
        @Override protected void doRollback(DefaultTransactionStatus status) { rollbacks++; }
    }
}
