package com.pip.studio.module.inspiration.service.ops;

import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryRelationMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import com.pip.studio.module.material.service.ObjectStorageService;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotspotRetentionServiceTest {

    @Mock
    private TbHotspotItemMapper itemMapper;
    @Mock
    private TbInspirationChannelMapper channelMapper;
    @Mock
    private TbInspirationChannelItemMapper channelItemMapper;
    @Mock
    private TbInspirationItemObservationMapper observationMapper;
    @Mock
    private TbInspirationCollectRecordMapper collectRecordMapper;
    @Mock
    private TbInspirationIndustryRelationMapper itemIndustryMapper;
    @Mock
    private ObjectStorageService objectStorageService;
    @Mock
    private InspirationExpiredItemMarkerService expiredItemMarkerService;

    @Test
    void cleanupReadsCurrentPolicyOnceForAllCutoffs() {
        var config = org.mockito.Mockito.mock(InspirationNewsConfigService.class);
        when(config.effectiveConfig("retention")).thenReturn(InspirationConfigPolicy.effective("retention", null)
                .put("rawObservationDays", 14).put("collectRecordDays", 30).put("failureEvidenceDays", 3));
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true);
        var service = service();
        service.setConfigService(config);
        LocalDateTime now = LocalDateTime.of(2026, 9, 5, 12, 0);
        service.cleanupDefault(now);
        verify(config).effectiveConfig("retention");
        verify(observationMapper).dropExpiredPartitions(now.minusDays(14).toLocalDate());
        verify(collectRecordMapper).physicalDeleteExpired(now.minusDays(30));
        verify(collectRecordMapper).selectExpiredFailureEvidenceStorageKeys(now.minusDays(3), 1000);
    }

    @Test
    void cleanupDefaultUsesInjectedUtcClockWhenBusinessTimeIsMissing() {
        LocalDateTime now = LocalDateTime.of(2026, 7, 15, 1, 0);
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true);
        HotspotRetentionService service = service();
        service.setClock(Clock.fixed(Instant.parse("2026-07-15T01:00:00Z"), ZoneOffset.ofHours(8)));

        service.cleanupDefault();

        verify(observationMapper).dropExpiredPartitions(LocalDate.of(2026, 7, 8));
        verify(collectRecordMapper).physicalDeleteExpired(now.minusDays(7));
        verify(observationMapper).ensurePartition(LocalDate.of(2026, 7, 15));
    }

    @Test
    void cleanupDefaultUsesSevenDayCutoffAndMaintainsFuturePartitions() {
        LocalDateTime now = LocalDateTime.of(2026, 7, 12, 8, 0);
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true);
        when(observationMapper.dropExpiredPartitions(LocalDate.of(2026, 7, 5))).thenReturn(2);
        when(collectRecordMapper.physicalDeleteExpired(LocalDateTime.of(2026, 7, 5, 8, 0))).thenReturn(3);

        HotspotRetentionService.RetentionCleanupResult result = service().cleanupDefault(now);

        assertThat(result.observationPartitionsDeleted()).isEqualTo(2);
        assertThat(result.collectRecordDeleted()).isEqualTo(3);
        assertThat(result.skipped()).isFalse();
        for (int dayOffset = 0; dayOffset <= 7; dayOffset++) {
            verify(observationMapper).ensurePartition(LocalDate.of(2026, 7, 12).plusDays(dayOffset));
        }
    }

    @Test
    void cleanupDefaultSkipsWhenAnotherInstanceOwnsDatabaseLock() {
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(false);

        HotspotRetentionService.RetentionCleanupResult result = service().cleanupDefault(
                LocalDateTime.of(2026, 7, 12, 8, 0)
        );

        assertThat(result.skipped()).isTrue();
        verify(observationMapper, never()).dropExpiredPartitions(LocalDate.of(2026, 7, 5));
        verify(collectRecordMapper, never()).physicalDeleteExpired(LocalDateTime.of(2026, 7, 5, 8, 0));
    }

    @Test
    void cleanupDefaultUsesRollingExpiryAndDeletesContentObjectAfterCommit() {
        LocalDateTime now = LocalDateTime.of(2026, 7, 12, 8, 0);
        TbInspirationChannelItem expired = new TbInspirationChannelItem();
        expired.setId(701L);
        expired.setContentStorageKey(
                "pipfile/1101000000000101/inspiration/subscription-content/2026/07/01/article.html"
        );
        when(channelMapper.tryLockRetentionCleanup()).thenReturn(true);
        when(channelItemMapper.selectList(any())).thenReturn(List.of(expired));

        TransactionSynchronizationManager.initSynchronization();
        try {
            HotspotRetentionService service = service();
            service.setExpiredItemMarkerService(expiredItemMarkerService);
            service.cleanupDefault(now);

            verify(objectStorageService, never()).deleteTrustedObject(any());
            verify(expiredItemMarkerService, never()).markExpired(any());
            ArgumentCaptor<Wrapper<TbInspirationChannelItem>> queryCaptor = ArgumentCaptor.forClass(Wrapper.class);
            verify(channelItemMapper).delete(queryCaptor.capture());
            assertThat(queryCaptor.getValue().getSqlSegment())
                    .contains("f_expire_time");
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(TransactionSynchronization::afterCommit);
            verify(objectStorageService).deleteTrustedObject(expired.getContentStorageKey());
            verify(expiredItemMarkerService).markExpired(List.of(701L));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private HotspotRetentionService service() {
        return new HotspotRetentionService(
                itemMapper,
                channelMapper,
                channelItemMapper,
                observationMapper,
                collectRecordMapper,
                itemIndustryMapper,
                objectStorageService
        );
    }
}
