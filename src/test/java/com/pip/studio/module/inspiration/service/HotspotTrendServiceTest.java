package com.pip.studio.module.inspiration.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.config.redis.RedisConstant;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.entity.TbInspirationItemObservation;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotHeatRankRow;
import com.pip.studio.module.inspiration.model.form.HotspotTrendForm;
import com.pip.studio.module.inspiration.model.vo.HotspotTrendVO;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotItemIdentityService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotTrendService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotspotTrendServiceTest {

    @Mock
    private HotspotCacheService cacheService;

    @Mock
    private HotspotItemIdentityService itemIdentityService;

    @Mock
    private TbInspirationItemObservationMapper observationMapper;

    @Mock
    private TbHotspotItemMapper hotspotItemMapper;

    @BeforeEach
    void initMyBatisMetadata() {
        if (TableInfoHelper.getTableInfo(TbInspirationItemObservation.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbInspirationItemObservation.class);
        }
    }

    @Test
    void finalTrendCacheSeparatesRangeAndChannelWhileRecheckingIdentity() {
        TbHotspotItem item = new TbHotspotItem();
        item.setId(101L); item.setHotspotKey("cached");
        when(itemIdentityService.resolveRequired(eq(101L), any(), any(), any())).thenReturn(item);
        when(observationMapper.listTrendObservations(eq(101L), any(), any(), any()))
                .thenReturn(List.of(observation(1L, "2026-07-06T12:00", new BigDecimal("75"))));
        var values = new java.util.HashMap<String, HotspotTrendVO>();
        when(cacheService.queryHash(any())).thenAnswer(call -> call.getArgument(0).toString());
        when(cacheService.getJson(org.mockito.ArgumentMatchers.anyString(), eq(HotspotTrendVO.class)))
                .thenAnswer(call -> Optional.ofNullable(values.get(call.getArgument(0))));
        org.mockito.Mockito.doAnswer(call -> {
            values.put(call.getArgument(0), call.getArgument(1)); return null;
        }).when(cacheService).setJson(org.mockito.ArgumentMatchers.anyString(), any(HotspotTrendVO.class), eq(Duration.ofSeconds(15)));
        org.mockito.Mockito.doCallRealMethod().when(cacheService).getOrBuild(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                eq(HotspotTrendVO.class), any(), any());
        var service = serviceWithObservation();
        var form = new HotspotTrendForm();
        form.setItemId(101L); form.setTimeRange("24h");
        HotspotTrendVO first = service.trend(form);
        assertThat(service.trend(form)).isSameAs(first);
        form.setTimeRange("6h"); service.trend(form);
        form.setRankScope("channel"); form.setChannelKey("a"); service.trend(form);
        form.setChannelKey("b"); service.trend(form);
        assertThat(values).hasSize(4);
        verify(observationMapper, org.mockito.Mockito.times(4)).listTrendObservations(eq(101L), any(), any(), any());
        verify(itemIdentityService, org.mockito.Mockito.times(5)).resolveRequired(eq(101L), any(), any(), any());
    }

    @Test
    void appendPointTrimsSixHourWindowToSeventyTwoPointsAndUsesTtl() {
        List<HotspotTrendService.TrendCachePoint> existing = new ArrayList<>();
        for (int i = 0; i < 72; i++) {
            existing.add(new HotspotTrendService.TrendCachePoint("2026-07-05T00:" + i, "hn", i, 10D + i, 10D + i, 0D, 0, "stable", false, "", "heat-v1"));
        }
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_6H + "hotspot:ai", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.of(new HotspotTrendService.TrendCachePayload(existing)));
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_24H + "hotspot:ai", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.empty());
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_7D + "hotspot:ai", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.empty());

        service().appendPoint(new HotspotTrendService.TrendPointInput(
                "hotspot:ai",
                "hn",
                "2026-07-05T01:20",
                1,
                120D,
                120D,
                null,
                -3,
                "",
                "heat-v1"
        ));

        ArgumentCaptor<HotspotTrendService.TrendCachePayload> payloadCaptor = ArgumentCaptor.forClass(HotspotTrendService.TrendCachePayload.class);
        verify(cacheService).setJson(eq(RedisConstant.HOTSPOT_TREND_6H + "hotspot:ai"), payloadCaptor.capture(), eq(Duration.ofHours(12)));
        HotspotTrendService.TrendCachePayload payload = payloadCaptor.getValue();
        assertThat(payload.points()).hasSize(72);
        assertThat(payload.points().getFirst().capturedAt()).isEqualTo("2026-07-05T00:1");
        assertThat(payload.points().getLast().heatScore()).isEqualTo(120D);
    }

    @Test
    void appendPointDetectsSurgeWhenHeatRisesQuickly() {
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_6H + "hotspot:ai", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.of(new HotspotTrendService.TrendCachePayload(List.of(
                        new HotspotTrendService.TrendCachePoint("2026-07-05T01:00", "hn", 8, 10D, 10D, 0D, 0, "stable", false, "", "heat-v1")
                ))));
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_24H + "hotspot:ai", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.empty());
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_7D + "hotspot:ai", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.empty());

        service().appendPoint(new HotspotTrendService.TrendPointInput(
                "hotspot:ai",
                "hn",
                "2026-07-05T01:05",
                2,
                95D,
                95D,
                null,
                -6,
                "",
                "heat-v1"
        ));

        ArgumentCaptor<HotspotTrendService.TrendCachePayload> payloadCaptor = ArgumentCaptor.forClass(HotspotTrendService.TrendCachePayload.class);
        verify(cacheService).setJson(eq(RedisConstant.HOTSPOT_TREND_6H + "hotspot:ai"), payloadCaptor.capture(), eq(Duration.ofHours(12)));
        HotspotTrendService.TrendCachePoint latest = payloadCaptor.getValue().points().getLast();
        assertThat(latest.heatDelta()).isEqualTo(85D);
        assertThat(latest.trendStatus()).isEqualTo("burst");
        assertThat(latest.surge()).isTrue();
        assertThat(latest.surgeReason()).contains("85");
    }

    @Test
    void appendPointDefaultsMissingHeatVersionToHeatV7() {
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_6H + "hotspot:v3", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.empty());
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_24H + "hotspot:v3", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.empty());
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_7D + "hotspot:v3", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.empty());

        service().appendPoint(new HotspotTrendService.TrendPointInput(
                "hotspot:v3",
                "weibo-hot",
                "2026-07-05T01:05",
                1,
                1000000D,
                980D,
                null,
                0,
                "",
                ""
        ));

        ArgumentCaptor<HotspotTrendService.TrendCachePayload> payloadCaptor = ArgumentCaptor.forClass(HotspotTrendService.TrendCachePayload.class);
        verify(cacheService).setJson(eq(RedisConstant.HOTSPOT_TREND_6H + "hotspot:v3"), payloadCaptor.capture(), eq(Duration.ofHours(12)));
        assertThat(payloadCaptor.getValue().points().getLast().heatVersion()).isEqualTo("heat-v8");
    }

    @Test
    void appendPointUsesInjectedUtcClockWhenCapturedAtIsMissing() {
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_6H + "hotspot:utc", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.empty());
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_24H + "hotspot:utc", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.empty());
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_7D + "hotspot:utc", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.empty());
        HotspotTrendService service = service();
        service.setClock(Clock.fixed(Instant.parse("2026-07-15T01:00:00Z"), ZoneOffset.ofHours(8)));

        service.appendPoint(new HotspotTrendService.TrendPointInput(
                "hotspot:utc",
                "weibo-hot",
                "",
                1,
                100D,
                95D,
                null,
                0,
                "",
                ""
        ));

        ArgumentCaptor<HotspotTrendService.TrendCachePayload> payloadCaptor =
                ArgumentCaptor.forClass(HotspotTrendService.TrendCachePayload.class);
        verify(cacheService).setJson(
                eq(RedisConstant.HOTSPOT_TREND_6H + "hotspot:utc"),
                payloadCaptor.capture(),
                eq(Duration.ofHours(12))
        );
        assertThat(payloadCaptor.getValue().points().getLast().capturedAt())
                .isEqualTo("2026-07-15T01:00:00Z");
    }

    @Test
    void appendPointPreservesObservationStatusForOffBoardCurvePoint() {
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_6H + "hotspot:off-board", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.empty());
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_24H + "hotspot:off-board", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.empty());
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_7D + "hotspot:off-board", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.empty());

        service().appendPoint(new HotspotTrendService.TrendPointInput(
                "hotspot:off-board",
                "weibo-hot",
                "2026-07-05T01:10",
                null,
                1280000D,
                47.5D,
                -32.5D,
                0,
                "falling",
                "heat-v8",
                "off_board",
                "missing_from_successful_fetch",
                1
        ));

        ArgumentCaptor<HotspotTrendService.TrendCachePayload> payloadCaptor = ArgumentCaptor.forClass(HotspotTrendService.TrendCachePayload.class);
        verify(cacheService).setJson(eq(RedisConstant.HOTSPOT_TREND_6H + "hotspot:off-board"), payloadCaptor.capture(), eq(Duration.ofHours(12)));
        HotspotTrendService.TrendCachePoint latest = payloadCaptor.getValue().points().getLast();
        assertThat(latest.observationStatus()).isEqualTo("off_board");
        assertThat(latest.observationReason()).isEqualTo("missing_from_successful_fetch");
        assertThat(latest.missCount()).isEqualTo(1);

        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_24H + "hotspot:off-board", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.of(payloadCaptor.getValue()));

        HotspotTrendVO result = service().trend("hotspot:off-board", "24h");

        assertThat(result.getPoints().getFirst().getObservationStatus()).isEqualTo("off_board");
        assertThat(result.getPoints().getFirst().getObservationReason()).isEqualTo("missing_from_successful_fetch");
        assertThat(result.getPoints().getFirst().getMissCount()).isEqualTo(1);
    }

    @Test
    void trendReturnsUnknownEmptyPayloadWhenRedisMissing() {
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_24H + "hotspot:missing", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.empty());

        HotspotTrendVO result = service().trend("hotspot:missing", "24h");

        assertThat(result.getHotspotKey()).isEqualTo("hotspot:missing");
        assertThat(result.getTimeRange()).isEqualTo("24h");
        assertThat(result.getTrendStatus()).isEqualTo("unknown");
        assertThat(result.getCacheStatus()).isEqualTo("empty");
        assertThat(result.getPoints()).isEmpty();
    }

    @Test
    void trendFallsBackToTwentyFourHoursForUnsupportedTrendWindow() {
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_24H + "hotspot:custom", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.empty());

        HotspotTrendVO result = service().trend("hotspot:custom", "12h");

        assertThat(result.getTimeRange()).isEqualTo("24h");
        assertThat(result.getCacheStatus()).isEqualTo("empty");
        assertThat(result.getHeatVersion()).isEqualTo("heat-v8");
        verify(cacheService).getJson(RedisConstant.HOTSPOT_TREND_24H + "hotspot:custom", HotspotTrendService.TrendCachePayload.class);
    }

    @Test
    void hotspotTrendUsesTheUnifiedObservationHeat() {
        TbHotspotItem item = new TbHotspotItem();
        item.setId(101L);
        item.setHotspotKey("hotspot:global");
        when(itemIdentityService.resolveOptional(null, "hotspot:global", null, null)).thenReturn(Optional.of(item));
        TbInspirationItemObservation latest = observation(2L, "2026-07-06T12:05", new BigDecimal("75"));
        TbInspirationItemObservation earliest = observation(1L, "2026-07-06T12:00", new BigDecimal("50"));
        when(observationMapper.listTrendObservations(
                eq(101L), eq(""), any(), any()
        )).thenReturn(List.of(latest, earliest));

        HotspotTrendVO result = serviceWithObservation().trend("hotspot:global", "24h");

        assertThat(result.getPoints()).extracting("heatScore").containsExactly(50D, 75D);
        assertThat(result.getPoints()).extracting("heatDelta").containsExactly(0D, 25D);
        assertThat(result.getTrendStatus()).isEqualTo("burst");
    }

    @Test
    void hotspotTrendKeepsFlatHeatAsStableEvenWhenObservationRanksChange() {
        TbHotspotItem item = new TbHotspotItem();
        item.setId(101L);
        item.setHotspotKey("hotspot:flat-rank-change");
        when(itemIdentityService.resolveOptional(null, "hotspot:flat-rank-change", null, null))
                .thenReturn(Optional.of(item));
        TbInspirationItemObservation latest = observation(2L, "2026-07-06T12:05", new BigDecimal("75"));
        latest.setRankNo(20);
        TbInspirationItemObservation earliest = observation(1L, "2026-07-06T12:00", new BigDecimal("75"));
        earliest.setRankNo(2);
        when(observationMapper.listTrendObservations(eq(101L), eq(""), any(), any()))
                .thenReturn(List.of(latest, earliest));

        HotspotTrendVO result = serviceWithObservation().trend("hotspot:flat-rank-change", "24h");

        assertThat(result.getPoints()).extracting("heatScore").containsExactly(75D, 75D);
        assertThat(result.getPoints()).extracting("heatDelta").containsExactly(0D, 0D);
        assertThat(result.getTrendStatus()).isEqualTo("stable");
    }

    @Test
    void hotspotTrendUsesStoredGlobalHeatRanksInsteadOfSourceRanks() {
        TbHotspotItem item = new TbHotspotItem();
        item.setId(101L);
        item.setHotspotKey("hotspot:global-rank");
        when(itemIdentityService.resolveOptional(null, "hotspot:global-rank", null, null))
                .thenReturn(Optional.of(item));
        TbInspirationItemObservation latest = observation(2L, "2026-07-06T12:05", new BigDecimal("75"));
        latest.setRankNo(1);
        latest.setHeatRankNo(4);
        TbInspirationItemObservation earliest = observation(1L, "2026-07-06T12:00", new BigDecimal("70"));
        earliest.setRankNo(1);
        earliest.setHeatRankNo(9);
        when(observationMapper.listTrendObservations(eq(101L), eq(""), any(), any()))
                .thenReturn(List.of(latest, earliest));

        HotspotTrendVO result = serviceWithObservation().trend("hotspot:global-rank", "24h");

        assertThat(result.getPoints()).extracting("heatRankNo").containsExactly(9, 4);
        assertThat(result.getPoints()).extracting("rankDelta").containsExactly(0, 5);
    }

    @Test
    void hotspotTrendAppendsCurrentGlobalFactSoLatestPointMatchesTheListScore() {
        TbHotspotItem item = new TbHotspotItem();
        item.setId(101L);
        item.setHotspotKey("hotspot:global-current");
        item.setHeatScore(new BigDecimal("81.4"));
        item.setHeatScoreTime(LocalDateTime.parse("2026-07-06T12:10"));
        when(itemIdentityService.resolveOptional(null, "hotspot:global-current", null, null))
                .thenReturn(Optional.of(item));
        when(observationMapper.listTrendObservations(
                eq(101L), eq(""), any(), any()
        )).thenReturn(List.of(observation(1L, "2026-07-06T12:00", new BigDecimal("78.4"))));
        HotspotHeatRankRow currentRank = new HotspotHeatRankRow();
        currentRank.setHotspotItemId(101L);
        currentRank.setHeatRankNo(6);
        currentRank.setHeatScore(new BigDecimal("81.4"));
        when(hotspotItemMapper.listGlobalHeatRanks(eq(List.of(101L)), any()))
                .thenReturn(List.of(currentRank));

        HotspotTrendVO result = serviceWithObservationAndGlobalRank().trend("hotspot:global-current", "24h");

        assertThat(result.getPoints()).extracting("heatScore").containsExactly(78.4D, 81.4D);
        assertThat(result.getPoints().getLast().getCapturedAt()).isEqualTo("2026-07-06T12:10:00Z");
        assertThat(result.getPoints().getLast().getHeatRankNo()).isEqualTo(6);
    }

    @Test
    void hotspotTrendUsesChannelHeatRanksForPlatformScope() {
        TbHotspotItem item = new TbHotspotItem();
        item.setId(101L);
        item.setHotspotKey("hotspot:channel-rank");
        item.setHeatScore(new BigDecimal("81.4"));
        item.setHeatScoreTime(LocalDateTime.parse("2026-07-06T12:10"));
        when(itemIdentityService.resolveRequired(101L, "", "hacker-news", "")).thenReturn(item);
        TbInspirationItemObservation latest = observation(2L, "2026-07-06T12:05", new BigDecimal("78.4"));
        latest.setHeatRankNo(3);
        when(observationMapper.listTrendObservations(eq(101L), eq("hacker-news"), any(), any()))
                .thenReturn(List.of(latest));
        when(hotspotItemMapper.findChannelHeatRankNo(eq(101L), eq("hacker-news"), any()))
                .thenReturn(2);
        HotspotTrendForm form = new HotspotTrendForm();
        form.setItemId(101L);
        form.setChannelKey("hacker-news");
        form.setRankScope("channel");

        HotspotTrendVO result = serviceWithObservationAndGlobalRank().trend(form);

        assertThat(result.getRankScope()).isEqualTo("channel");
        assertThat(result.getPoints()).extracting("heatRankNo").containsExactly(3, 2);
    }

    @Test
    void trendReturnsCurrentCachePointStatusesInResponse() {
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_24H + "hotspot:current", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.of(new HotspotTrendService.TrendCachePayload(List.of(
                        new HotspotTrendService.TrendCachePoint(
                                "2026-07-06T12:00",
                                "hacker-news",
                                3,
                                91D,
                                91D,
                                0D,
                                0,
                                "stable",
                                false,
                                "",
                                "heat-v1"
                        ),
                        new HotspotTrendService.TrendCachePoint(
                                "2026-07-06T12:05",
                                "hacker-news",
                                1,
                                130D,
                                130D,
                                60D,
                                -5,
                                "burst",
                                true,
                                "heat delta 60 in short trend window",
                                "heat-v1"
                        )
                ))));

        HotspotTrendVO result = service().trend("hotspot:current", "24h");

        assertThat(result.getTrendStatus()).isEqualTo("burst");
        assertThat(result.getPoints()).extracting("trendStatus").containsExactly("stable", "burst");
    }

    @Test
    void trendFormResolvesItemIdToHotspotKeyBeforeReadingRedisTrend() {
        TbHotspotItem item = new TbHotspotItem();
        item.setItemFingerprint("url:trend-101");
        when(itemIdentityService.resolveRequired(101L, "", "", "")).thenReturn(item);
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_24H + "url:trend-101", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.of(new HotspotTrendService.TrendCachePayload(List.of(
                        new HotspotTrendService.TrendCachePoint(
                                "2026-07-06T12:00",
                                "hacker-news",
                                3,
                                91D,
                                91D,
                                28D,
                                -4,
                                "burst",
                                false,
                                "",
                                "heat-v1"
                        )
                ))));
        HotspotTrendForm form = new HotspotTrendForm();
        form.setItemId(101L);
        form.setTimeRange("24h");

        HotspotTrendVO result = service().trend(form);

        assertThat(result.getHotspotKey()).isEqualTo("url:trend-101");
        assertThat(result.getTrendStatus()).isEqualTo("burst");
        assertThat(result.getCacheStatus()).isEqualTo("fresh");
        assertThat(result.getPoints()).hasSize(1);
        verify(itemIdentityService).resolveRequired(101L, "", "", "");
    }

    @Test
    void trendFormResolvesSourceKeyAndUrlToHotspotKeyBeforeReadingRedisTrend() {
        TbHotspotItem item = new TbHotspotItem();
        item.setItemFingerprint("url:trend-source-url");
        when(itemIdentityService.resolveRequired(null, "", "hacker-news", "https://example.com/openai-agent")).thenReturn(item);
        when(cacheService.getJson(RedisConstant.HOTSPOT_TREND_6H + "url:trend-source-url", HotspotTrendService.TrendCachePayload.class))
                .thenReturn(Optional.of(new HotspotTrendService.TrendCachePayload(List.of(
                        new HotspotTrendService.TrendCachePoint(
                                "2026-07-06T12:00",
                                "hacker-news",
                                1,
                                130D,
                                130D,
                                60D,
                                -5,
                                "burst",
                                true,
                                "heat delta 60 in short trend window",
                                "heat-v1"
                        )
                ))));
        HotspotTrendForm form = new HotspotTrendForm();
        form.setChannelKey("hacker-news");
        form.setUrl("https://example.com/openai-agent");
        form.setTimeRange("6h");

        HotspotTrendVO result = service().trend(form);

        assertThat(result.getHotspotKey()).isEqualTo("url:trend-source-url");
        assertThat(result.getTrendStatus()).isEqualTo("burst");
        assertThat(result.getSurge()).isTrue();
        assertThat(result.getPoints().getFirst().getTrendStatus()).isEqualTo("burst");
        assertThat(result.getCacheStatus()).isEqualTo("fresh");
        verify(itemIdentityService).resolveRequired(null, "", "hacker-news", "https://example.com/openai-agent");
    }

    private HotspotTrendService service() {
        return new HotspotTrendService(cacheService, itemIdentityService);
    }

    private HotspotTrendService serviceWithObservation() {
        return new HotspotTrendService(cacheService, itemIdentityService, observationMapper);
    }

    private HotspotTrendService serviceWithObservationAndGlobalRank() {
        return new HotspotTrendService(cacheService, itemIdentityService, observationMapper, hotspotItemMapper);
    }

    private TbInspirationItemObservation observation(Long id, String time, BigDecimal heat) {
        TbInspirationItemObservation observation = new TbInspirationItemObservation();
        observation.setId(id);
        observation.setHotspotItemId(101L);
        observation.setCapturedTime(LocalDateTime.parse(time));
        observation.setHeatScore(heat);
        observation.setTrendStatus("rising");
        return observation;
    }

}
