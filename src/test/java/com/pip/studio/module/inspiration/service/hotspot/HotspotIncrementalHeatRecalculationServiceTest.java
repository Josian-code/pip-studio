package com.pip.studio.module.inspiration.service.hotspot;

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
import com.pip.studio.module.inspiration.model.dto.HotspotHeatChannelCapacityRow;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
    void manualBackfillQueuesTheActiveWindow() {
        when(hotspotItemMapper.queueHeatBackfill(CUTOFF_TIME)).thenReturn(12);
        assertThat(service().queueHeatBackfill()).isEqualTo(12);
    }

    @Test
    void scheduledDrainIsBoundedAndContinuesAfterLastIdInsteadOfRevisitingBusyLowIds() {
        var config = org.mockito.Mockito.mock(com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService.class);
        when(config.integer("heat", "recalculationBatchSize")).thenReturn(1);
        when(hotspotItemMapper.tryLockGlobalHeatRecalculation()).thenReturn(true);
        TbHotspotItem first = candidate();
        first.setId(1L);
        when(hotspotItemMapper.listHeatRecalculationCandidates(CUTOFF_TIME, 1)).thenReturn(List.of(first));
        when(hotspotItemMapper.listHeatRecalculationCandidatesAfter(eq(CUTOFF_TIME), eq(1), any()))
                .thenAnswer(call -> {
                    TbHotspotItem next = candidate();
                    next.setId(((Long) call.getArgument(2)) + 1L);
                    return List.of(next);
                });
        when(hotspotItemMapper.updateIncrementalHeat(any(), eq(CALCULATED_AT), eq(true))).thenReturn(1);
        var service = service();
        service.setConfigService(config);
        assertThat(service.recalculateScheduled(CALCULATED_AT, false).candidateCount()).isEqualTo(6);
        assertThat(service.recalculateScheduled(CALCULATED_AT, false).candidateCount()).isEqualTo(6);
        verify(hotspotItemMapper).listHeatRecalculationCandidates(CUTOFF_TIME, 1);
        verify(hotspotItemMapper).listHeatRecalculationCandidatesAfter(CUTOFF_TIME, 1, 6L);
        verify(hotspotItemMapper).listHeatRecalculationCandidatesAfter(CUTOFF_TIME, 1, 11L);
        verify(hotspotItemMapper, org.mockito.Mockito.times(2)).findOldestHeatRecalculationDirtyTime(CUTOFF_TIME);
        verify(hotspotCacheService, org.mockito.Mockito.times(2)).invalidateHotspotViewCaches();
    }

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
        when(channelItemMapper.listHeatRecalculationItems(Set.of(201L), Set.of(101L), CUTOFF_TIME, CALCULATED_AT))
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
        when(channelItemMapper.listHeatRecalculationItems(Set.of(201L), Set.of(101L), CUTOFF_TIME, CALCULATED_AT))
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
        when(channelItemMapper.listHeatRecalculationItems(Set.of(201L), Set.of(101L), CUTOFF_TIME, CALCULATED_AT))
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

    @ParameterizedTest
    @CsvSource(value = {
            "[5,100]|100|0.2000",
            "[5,\"10.9\"]|10|0.2222",
            "[5,0,-1,\"bad\",null]|30|0.2000",
            "[5,1000]|100|0.2000"
    }, delimiter = '|')
    void narrowSourcesKeepChannelRankingPercentilesHistoricalCapacityAndReferencedOffBoardEvidence(
            String capacityValues, int expectedTopN, BigDecimal expectedMomentum) {
        var activeHotspot = candidate();
        var offBoardHotspot = candidate();
        offBoardHotspot.setId(2L);
        offBoardHotspot.setSourceChannelItemIdsJson("[102]");
        var active = heatItem(101L, "active", 2, "200");
        var offBoard = heatItem(102L, "off_board", 5, "50");
        offBoard.setLastSeenTime(CALCULATED_AT.minusHours(1));
        var contextWithHistory = heatItem(103L, "active", 2, "300");
        var contextWithMissingMetric = heatItem(104L, "active", 1, "0");
        var channel = new TbInspirationChannel();
        channel.setId(201L);
        channel.setPlatformId(301L);
        channel.setCollectMode("adapter");
        channel.setHotlistEnabled(true);
        channel.setLifecycleStatus("active");
        channel.setEntryType("executable_channel");
        channel.setConfigStatus("ready");
        channel.setComplianceStatus("allowed");
        channel.setCollectPolicy("always");
        channel.setRefreshIntervalSeconds(1800);
        channel.setHeatWeight(BigDecimal.ONE);
        var platform = new TbInspirationPlatform();
        platform.setId(301L);
        platform.setHeatWeight(BigDecimal.ONE);
        var capacity = new HotspotHeatChannelCapacityRow();
        capacity.setChannelId(201L);
        capacity.setSourceTopNsJson(capacityValues);

        when(hotspotItemMapper.tryLockGlobalHeatRecalculation()).thenReturn(true);
        when(hotspotItemMapper.listHeatRecalculationCandidates(CUTOFF_TIME, 500))
                .thenReturn(List.of(activeHotspot, offBoardHotspot));
        when(hotspotItemMapper.listHeatSourceLinks(Set.of(1L, 2L)))
                .thenReturn(List.of(heatLink(1L, 101L), heatLink(2L, 102L)));
        when(channelItemMapper.listHeatRecalculationItems(
                Set.of(201L), Set.of(101L, 102L), CUTOFF_TIME, CALCULATED_AT))
                .thenReturn(List.of(active, offBoard, contextWithHistory, contextWithMissingMetric));
        when(channelItemMapper.listHeatRecalculationCapacities(Set.of(201L), CUTOFF_TIME, CALCULATED_AT))
                .thenReturn(List.of(capacity));
        when(channelMapper.selectBatchIds(any())).thenReturn(List.of(channel));
        when(platformMapper.selectBatchIds(any())).thenReturn(List.of(platform));
        when(observationMapper.listLatestHeatObservations(
                Set.of(101L, 102L, 103L, 104L), CUTOFF_TIME.toLocalDate(), CALCULATED_AT))
                .thenReturn(List.of(heatObservation(101L, 2, "200"), heatObservation(101L, 4, "150"),
                        heatObservation(103L, 1, "300"), heatObservation(104L, 1, "100")));
        when(hotspotItemMapper.updateIncrementalHeat(any(), eq(CALCULATED_AT), eq(true))).thenReturn(2);

        assertThat(service().recalculateScheduled(CALCULATED_AT, false).updatedCount()).isEqualTo(2);

        var calculator = new HotspotTrendSnapshotCalculator();
        var activeScore = calculator.calculateHeatScore(new HotspotTrendSnapshotCalculator.HeatNormalizationInput(
                BigDecimal.ZERO, 3, expectedTopN, BigDecimal.ONE, 1, null, null));
        var expectedActive = calculator.aggregateHeatScore(List.of(new HotspotTrendSnapshotCalculator.PlatformEvidence(
                301L, 201L, activeScore.score(), CALCULATED_AT, 1800,
                BigDecimal.ONE, BigDecimal.ONE, activeScore.rankScore(), BigDecimal.ONE,
                new BigDecimal("0.5"), expectedMomentum, true)), CALCULATED_AT);
        var expectedOffBoard = calculator.aggregateHeatScore(List.of(new HotspotTrendSnapshotCalculator.PlatformEvidence(
                301L, 201L, new BigDecimal("20"), offBoard.getLastSeenTime(), 1800,
                BigDecimal.ONE, BigDecimal.ONE, new BigDecimal("20"), BigDecimal.ONE,
                BigDecimal.ZERO, BigDecimal.ZERO, false)), CALCULATED_AT);
        assertThat(activeHotspot.getHeatScore()).isEqualByComparingTo(expectedActive.score());
        assertThat(offBoardHotspot.getHeatScore()).isPositive().isEqualByComparingTo(expectedOffBoard.score());
        assertThat(offBoardHotspot.getDisplayStatus()).isEqualTo("active");
    }

    private TbInspirationChannelItem heatItem(long id, String presence, int rank, String rawHeat) {
        var item = new TbInspirationChannelItem();
        item.setId(id);
        item.setChannelId(201L);
        item.setPresenceStatus(presence);
        item.setCurrentRankNo(rank);
        item.setCurrentRawHeatValue(new BigDecimal(rawHeat));
        item.setHeatScore(new BigDecimal("20"));
        item.setLastSeenTime(CALCULATED_AT);
        item.setMetaJson("{\"heatEvidence\":{\"sourceTopN\":5,\"rankScore\":20}}");
        return item;
    }

    private HotspotHeatSourceLinkRow heatLink(long hotspotId, long itemId) {
        var link = new HotspotHeatSourceLinkRow();
        link.setHotspotItemId(hotspotId);
        link.setChannelItemId(itemId);
        link.setChannelId(201L);
        return link;
    }

    private TbInspirationItemObservation heatObservation(long itemId, int rank, String rawHeat) {
        var observation = new TbInspirationItemObservation();
        observation.setChannelItemId(itemId);
        observation.setRankNo(rank);
        observation.setRawHeatValue(new BigDecimal(rawHeat));
        return observation;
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
