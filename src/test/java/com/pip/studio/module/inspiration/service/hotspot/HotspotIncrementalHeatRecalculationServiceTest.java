package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotHeatSourceLinkRow;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotspotIncrementalHeatRecalculationServiceTest {

    private static final LocalDateTime CALCULATED_AT = LocalDateTime.of(2026, 7, 19, 8, 0);
    private static final LocalDateTime CUTOFF_TIME = CALCULATED_AT.minusDays(7);

    @Mock
    private TbHotspotItemMapper hotspotItemMapper;

    @Mock
    private TbInspirationChannelItemMapper channelItemMapper;

    @Mock
    private TbInspirationChannelMapper channelMapper;

    @Mock
    private TbInspirationPlatformMapper platformMapper;

    @Mock
    private TbInspirationItemObservationMapper observationMapper;

    @Mock
    private HotspotCacheService hotspotCacheService;

    @Test
    void scheduledRecalculationUsesTheCurrentConfiguredBatchSize() {
        var config = org.mockito.Mockito.mock(com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService.class);
        when(config.integer("heat", "recalculationBatchSize")).thenReturn(1000);
        when(hotspotItemMapper.tryLockGlobalHeatRecalculation()).thenReturn(true);
        when(hotspotItemMapper.listHeatRecalculationCandidates(CUTOFF_TIME, 1000)).thenReturn(List.of());
        var service = service();
        service.setConfigService(config);
        assertThat(service.recalculateScheduled(CALCULATED_AT, false).skipReason()).isEqualTo("no_candidates");
        verify(hotspotItemMapper).listHeatRecalculationCandidates(CUTOFF_TIME, 1000);
    }

    @Test
    void scheduledRecalculationSkipsWithoutCandidates() {
        when(hotspotItemMapper.tryLockGlobalHeatRecalculation()).thenReturn(true);
        when(hotspotItemMapper.listHeatRecalculationCandidates(
                CUTOFF_TIME,
                500
        )).thenReturn(List.of());

        HotspotIncrementalHeatRecalculationService.RecalculationResult result = service()
                .recalculateScheduled(CALCULATED_AT, false);

        assertThat(result.skipped()).isTrue();
        assertThat(result.skipReason()).isEqualTo("no_candidates");
        verify(hotspotItemMapper, never()).clearHeatRecalculationDirty(any());
        verify(hotspotCacheService, never()).invalidateHotspotViewCaches();
    }

    @Test
    void fullBackfillCanUpdateNonDirtyRowsWithoutRequiringDirtyFlag() {
        TbHotspotItem hotspot = candidate();
        hotspot.setRefreshTime(0L);
        when(hotspotItemMapper.tryLockGlobalHeatRecalculation()).thenReturn(true);
        when(hotspotItemMapper.listAllHeatRecalculationCandidates(
                CUTOFF_TIME,
                500,
                null
        )).thenReturn(List.of(hotspot));
        when(hotspotItemMapper.updateIncrementalHeat(any(), eq(CALCULATED_AT), eq(false)))
                .thenReturn(1);

        HotspotIncrementalHeatRecalculationService.RecalculationResult result = service()
                .recalculateAll(CALCULATED_AT);

        assertThat(result.skipped()).isFalse();
        assertThat(result.candidateCount()).isEqualTo(1);
        assertThat(result.updatedCount()).isEqualTo(1);
        verify(hotspotItemMapper).updateIncrementalHeat(any(), eq(CALCULATED_AT), eq(false));
    }

    @Test
    void missingSourceLinksConvergeToSuppressedAndClearTheDirtyFlag() {
        TbHotspotItem hotspot = candidate();
        when(hotspotItemMapper.tryLockGlobalHeatRecalculation()).thenReturn(true);
        when(hotspotItemMapper.listHeatRecalculationCandidates(
                CUTOFF_TIME,
                500
        )).thenReturn(List.of(hotspot));
        when(hotspotItemMapper.listHeatSourceLinks(Set.of(hotspot.getId()))).thenReturn(List.of());
        when(hotspotItemMapper.updateIncrementalHeat(
                any(),
                eq(CALCULATED_AT),
                eq(true)
        )).thenReturn(1);

        HotspotIncrementalHeatRecalculationService.RecalculationResult result = service()
                .recalculateScheduled(CALCULATED_AT, false);

        assertThat(result.skipped()).isFalse();
        assertThat(result.candidateCount()).isEqualTo(1);
        assertThat(result.updatedCount()).isEqualTo(1);
        ArgumentCaptor<List<TbHotspotItem>> facts = ArgumentCaptor.forClass(List.class);
        verify(hotspotItemMapper).updateIncrementalHeat(
                facts.capture(),
                eq(CALCULATED_AT),
                eq(true)
        );
        assertThat(facts.getValue()).singleElement().satisfies(item -> {
            assertThat(item.getHeatScore()).isZero();
            assertThat(item.getDisplayStatus()).isEqualTo("suppressed");
            assertThat(item.getSuppressionReason()).isEqualTo("no_executable_hotlist_source");
        });
    }

    @Test
    void optimisticVersionConflictDoesNotClearTheDirtyFlag() {
        TbHotspotItem hotspot = candidate();
        HotspotHeatSourceLinkRow link = new HotspotHeatSourceLinkRow();
        link.setHotspotItemId(hotspot.getId());
        link.setChannelItemId(101L);
        link.setChannelId(201L);

        TbInspirationChannelItem channelItem = new TbInspirationChannelItem();
        channelItem.setId(101L);
        channelItem.setChannelId(201L);
        channelItem.setCurrentRankNo(1);
        channelItem.setCurrentRawHeatValue(new BigDecimal("100"));
        channelItem.setHeatScore(new BigDecimal("70"));
        channelItem.setLastSeenTime(CALCULATED_AT);
        channelItem.setPresenceStatus("active");

        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(201L);
        channel.setPlatformId(301L);
        channel.setCollectMode("adapter");
        channel.setRefreshIntervalSeconds(1800);
        channel.setHeatWeight(BigDecimal.ONE);

        TbInspirationPlatform platform = new TbInspirationPlatform();
        platform.setId(301L);
        platform.setHeatWeight(BigDecimal.ONE);
        platform.setCatalogVisible(true);

        when(hotspotItemMapper.tryLockGlobalHeatRecalculation()).thenReturn(true);
        when(hotspotItemMapper.listHeatRecalculationCandidates(
                CUTOFF_TIME,
                500
        )).thenReturn(List.of(hotspot));
        when(hotspotItemMapper.listHeatSourceLinks(Set.of(hotspot.getId()))).thenReturn(List.of(link));
        when(channelItemMapper.listHeatRecalculationItems(Set.of(201L), CUTOFF_TIME, CALCULATED_AT))
                .thenReturn(List.of(channelItem));
        when(channelMapper.selectBatchIds(any())).thenReturn(List.of(channel));
        when(platformMapper.selectBatchIds(any())).thenReturn(List.of(platform));
        when(observationMapper.listLatestHeatObservations(Set.of(101L), CUTOFF_TIME.toLocalDate(), CALCULATED_AT))
                .thenReturn(List.of());
        when(hotspotItemMapper.updateIncrementalHeat(
                any(),
                eq(CALCULATED_AT),
                eq(true)
        )).thenReturn(0);

        HotspotIncrementalHeatRecalculationService.RecalculationResult result = service()
                .recalculateScheduled(CALCULATED_AT, false);

        assertThat(result.updatedCount()).isZero();
        verify(hotspotItemMapper).updateIncrementalHeat(
                any(),
                eq(CALCULATED_AT),
                eq(true)
        );
        verify(hotspotItemMapper, never()).clearHeatRecalculationDirty(any());
    }

    @Test
    void disabledSourceIsMaterializedAsSuppressedInsteadOfRemainingDirty() {
        TbHotspotItem hotspot = candidate();
        HotspotHeatSourceLinkRow link = new HotspotHeatSourceLinkRow();
        link.setHotspotItemId(hotspot.getId());
        link.setChannelItemId(101L);
        link.setChannelId(201L);

        TbInspirationChannelItem channelItem = new TbInspirationChannelItem();
        channelItem.setId(101L);
        channelItem.setChannelId(201L);
        channelItem.setCurrentRankNo(1);
        channelItem.setCurrentRawHeatValue(new BigDecimal("100"));
        channelItem.setHeatScore(new BigDecimal("70"));
        channelItem.setLastSeenTime(CALCULATED_AT);
        channelItem.setPresenceStatus("active");

        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(201L);
        channel.setPlatformId(301L);
        channel.setHotlistEnabled(false);
        channel.setLifecycleStatus("paused");
        channel.setEntryType("executable_channel");
        channel.setConfigStatus("ready");
        channel.setComplianceStatus("allowed");
        channel.setCollectPolicy("always");
        channel.setManualRequired(false);

        TbInspirationPlatform platform = new TbInspirationPlatform();
        platform.setId(301L);
        platform.setCatalogVisible(true);

        when(hotspotItemMapper.tryLockGlobalHeatRecalculation()).thenReturn(true);
        when(hotspotItemMapper.listHeatRecalculationCandidates(
                CUTOFF_TIME,
                500
        )).thenReturn(List.of(hotspot));
        when(hotspotItemMapper.listHeatSourceLinks(Set.of(hotspot.getId()))).thenReturn(List.of(link));
        when(channelItemMapper.listHeatRecalculationItems(Set.of(201L), CUTOFF_TIME, CALCULATED_AT))
                .thenReturn(List.of(channelItem));
        when(channelMapper.selectBatchIds(any())).thenReturn(List.of(channel));
        when(platformMapper.selectBatchIds(any())).thenReturn(List.of(platform));
        when(observationMapper.listLatestHeatObservations(Set.of(101L), CUTOFF_TIME.toLocalDate(), CALCULATED_AT))
                .thenReturn(List.of());
        when(hotspotItemMapper.updateIncrementalHeat(any(), eq(CALCULATED_AT),
                eq(true))).thenReturn(1);

        HotspotIncrementalHeatRecalculationService.RecalculationResult result = service()
                .recalculateScheduled(CALCULATED_AT, false);

        assertThat(result.updatedCount()).isEqualTo(1);
        ArgumentCaptor<List<TbHotspotItem>> facts = ArgumentCaptor.forClass(List.class);
        verify(hotspotItemMapper).updateIncrementalHeat(
                facts.capture(),
                eq(CALCULATED_AT),
                eq(true)
        );
        assertThat(facts.getValue()).singleElement().satisfies(item -> {
            assertThat(item.getHeatScore()).isZero();
            assertThat(item.getDisplayStatus()).isEqualTo("suppressed");
            assertThat(item.getSuppressionReason()).isEqualTo("no_executable_hotlist_source");
        });
    }

    @Test
    void hiddenPlatformStillContributesToHeatRecalculation() {
        TbHotspotItem hotspot = candidate();
        HotspotHeatSourceLinkRow link = new HotspotHeatSourceLinkRow();
        link.setHotspotItemId(hotspot.getId());
        link.setChannelItemId(101L);
        link.setChannelId(201L);

        TbInspirationChannelItem channelItem = new TbInspirationChannelItem();
        channelItem.setId(101L);
        channelItem.setChannelId(201L);
        channelItem.setCurrentRankNo(1);
        channelItem.setCurrentRawHeatValue(new BigDecimal("100"));
        channelItem.setHeatScore(new BigDecimal("70"));
        channelItem.setLastSeenTime(CALCULATED_AT);
        channelItem.setPresenceStatus("active");

        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(201L);
        channel.setPlatformId(301L);
        channel.setHotlistEnabled(true);
        channel.setLifecycleStatus("active");
        channel.setEntryType("executable_channel");
        channel.setConfigStatus("ready");
        channel.setComplianceStatus("allowed");
        channel.setCollectPolicy("always");
        channel.setManualRequired(false);
        channel.setRefreshIntervalSeconds(1800);
        channel.setHeatWeight(BigDecimal.ONE);

        TbInspirationPlatform platform = new TbInspirationPlatform();
        platform.setId(301L);
        platform.setCatalogVisible(false);
        platform.setHeatWeight(BigDecimal.ONE);

        when(hotspotItemMapper.tryLockGlobalHeatRecalculation()).thenReturn(true);
        when(hotspotItemMapper.listHeatRecalculationCandidates(CUTOFF_TIME, 500))
                .thenReturn(List.of(hotspot));
        when(hotspotItemMapper.listHeatSourceLinks(Set.of(hotspot.getId())))
                .thenReturn(List.of(link));
        when(channelItemMapper.listHeatRecalculationItems(Set.of(201L), CUTOFF_TIME, CALCULATED_AT))
                .thenReturn(List.of(channelItem));
        when(channelMapper.selectBatchIds(any())).thenReturn(List.of(channel));
        when(platformMapper.selectBatchIds(any())).thenReturn(List.of(platform));
        when(observationMapper.listLatestHeatObservations(Set.of(101L), CUTOFF_TIME.toLocalDate(), CALCULATED_AT))
                .thenReturn(List.of());
        when(hotspotItemMapper.updateIncrementalHeat(any(), eq(CALCULATED_AT), eq(true)))
                .thenReturn(1);

        HotspotIncrementalHeatRecalculationService.RecalculationResult result = service()
                .recalculateScheduled(CALCULATED_AT, false);

        assertThat(result.updatedCount()).isEqualTo(1);
        ArgumentCaptor<List<TbHotspotItem>> facts = ArgumentCaptor.forClass(List.class);
        verify(hotspotItemMapper).updateIncrementalHeat(facts.capture(), eq(CALCULATED_AT), eq(true));
        assertThat(facts.getValue()).singleElement().satisfies(item -> {
            assertThat(item.getHeatScore()).isPositive();
            assertThat(item.getDisplayStatus()).isEqualTo("active");
            assertThat(item.getSuppressionReason()).isEqualTo("none");
        });
    }

    private HotspotIncrementalHeatRecalculationService service() {
        return new HotspotIncrementalHeatRecalculationService(
                hotspotItemMapper,
                channelItemMapper,
                channelMapper,
                platformMapper,
                observationMapper,
                new HotspotTrendSnapshotCalculator(),
                hotspotCacheService,
                Clock.fixed(Instant.parse("2026-07-19T08:00:00Z"), ZoneOffset.UTC)
        );
    }

    private TbHotspotItem candidate() {
        TbHotspotItem hotspot = new TbHotspotItem();
        hotspot.setId(1L);
        hotspot.setVersion(7L);
        hotspot.setRefreshTime(1L);
        hotspot.setDisplayStatus("active");
        hotspot.setLastSeenTime(CALCULATED_AT);
        hotspot.setHeatScore(new BigDecimal("1"));
        hotspot.setSourceChannelItemIdsJson("[101]");
        hotspot.setMergeEvidenceJson("{}");
        return hotspot;
    }
}
