package com.pip.studio.module.inspiration.service.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.pip.studio.config.redis.RedisConstant;
import com.pip.studio.module.inspiration.mapper.InspirationNewsAdminMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewBacklogRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewBreakdownRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewTrendRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewTriggerRow;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheTtlPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.redisson.api.RBucket;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class InspirationAdminOverviewQueryServiceTest {
    private static final Instant NOW = Instant.parse("2026-10-12T08:00:00Z");
    private static final String DEFAULT_KEY = RedisConstant.INSPIRATION_ADMIN_OVERVIEW + "24h:all";
    private final InspirationNewsAdminMapper mapper = mock(InspirationNewsAdminMapper.class);
    private final RedissonClient redis = mock(RedissonClient.class);
    private final RLock lock = mock(RLock.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<RedissonClient> clients = mock(ObjectProvider.class);
    private final Map<String, String> stored = new HashMap<>();
    private final Map<String, Long> ttlSeconds = new HashMap<>();
    private final HotspotCacheService cache = new HotspotCacheService(
            new ObjectMapper().registerModule(new JavaTimeModule()), clients, new HotspotCacheTtlPolicy());

    @BeforeEach
    void setUp() throws Exception {
        when(clients.getIfAvailable()).thenReturn(redis);
        when(redis.<String>getBucket(anyString())).thenAnswer(invocation -> bucket(invocation.getArgument(0)));
        when(redis.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(5L, TimeUnit.SECONDS)).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);

        var row = new InspirationAdminOverviewRow();
        row.setPlatformCount(12L);
        row.setChannelCount(28L);
        row.setCompletedRunCount(4L);
        row.setSuccessfulRunCount(3L);
        row.setTotalLatencyMillis(1200L);
        row.setLatestCollectFinishedTime(utcNow().minusMinutes(1));
        var trend = new InspirationAdminOverviewTrendRow();
        trend.setBucketTime(utcNow().minusMinutes(30));
        trend.setScheduledRunCount(4L);
        trend.setScheduledSuccessfulRunCount(3L);
        var backlog = new InspirationAdminOverviewBacklogRow();
        backlog.setCurrentBacklogCount(2L);
        var trigger = new InspirationAdminOverviewTriggerRow();
        trigger.setTriggerType("manual");
        trigger.setRunCount(2L);
        trigger.setSuccessfulRunCount(1L);
        var breakdown = new InspirationAdminOverviewBreakdownRow();
        breakdown.setDimension("lifecycle");
        breakdown.setSegment("active");
        breakdown.setChannelCount(28L);
        when(mapper.selectOverview(any(), any(), any())).thenReturn(row);
        when(mapper.listOverviewTrend(any(), any(), anyInt(), anyString())).thenReturn(List.of(trend));
        when(mapper.selectOverviewBacklog(any(), anyString())).thenReturn(backlog);
        when(mapper.listOverviewTriggerBreakdown(any(), any(), anyString())).thenReturn(List.of(trigger));
        when(mapper.listOverviewBreakdown()).thenReturn(List.of(breakdown));
    }

    @Test
    void repeatedRequestsAcrossInstancesReuseJsonSnapshotAndItsOriginalWindow() {
        var first = service(NOW).overview("24h", "all");
        var second = service(NOW.plusSeconds(3)).overview("24h", "all");

        assertThat(second).isEqualTo(first);
        assertThat(second.getAsOfTime()).isEqualTo(utcNow());
        assertThat(second.getWindowStart()).isEqualTo(utcNow().minusHours(24));
        assertThat(second.getSuccessRate()).isEqualByComparingTo("75.00");
        assertThat(second.getTrend()).hasSize(1);
        assertThat(second.getTriggerBreakdown()).hasSize(1);
        assertThat(second.getChannelBreakdown()).hasSize(1);
        assertThat(ttlSeconds).containsEntry(DEFAULT_KEY, 15L);
        verify(mapper).selectOverview(any(), any(), any());
        verify(mapper).listOverviewTrend(any(), any(), anyInt(), anyString());
        verify(mapper).selectOverviewBacklog(any(), anyString());
        verify(mapper).listOverviewTriggerBreakdown(any(), any(), anyString());
        verify(mapper).listOverviewBreakdown();
    }

    @Test
    void normalizesUnknownRangeAndScopeBeforeChoosingCacheKey() {
        var expected = service(NOW).overview("24h", "all");

        assertThat(service(NOW.plusSeconds(2)).overview(" unexpected ", null)).isEqualTo(expected);
        assertThat(service(NOW.plusSeconds(3)).overview(" 24h ", " all ")).isEqualTo(expected);
        assertThat(stored).containsOnlyKeys(DEFAULT_KEY);
        verify(mapper).selectOverview(any(), any(), any());
    }

    @Test
    void expiredEntryRebuildsUsingTheNewTimeWindow() {
        service(NOW).overview();
        stored.clear();
        LocalDateTime later = utcNow().plusSeconds(16);

        var refreshed = service(NOW.plusSeconds(16)).overview();

        assertThat(refreshed.getAsOfTime()).isEqualTo(later);
        assertThat(refreshed.getWindowStart()).isEqualTo(later.minusHours(24));
        verify(mapper).selectOverview(later.minusHours(24), later.minusHours(24), later);
        verify(mapper, times(2)).selectOverview(any(), any(), any());
    }

    @Test
    void keepsEveryRangeAndCollectionScopeInItsOwnCacheEntry() {
        for (String range : List.of("24h", "7d")) {
            for (String scope : List.of("all", "hotlist", "subscription")) {
                var first = service(NOW).overview(range, scope);
                var cached = service(NOW.plusSeconds(1)).overview(" " + range + " ", " " + scope + " ");
                assertThat(cached).isEqualTo(first);
                assertThat(cached.getRange()).isEqualTo(range);
                assertThat(cached.getCollectionScope()).isEqualTo(scope);
                LocalDateTime start = "7d".equals(range) ? utcNow().minusDays(7) : utcNow().minusHours(24);
                verify(mapper).listOverviewTrend(start, utcNow(), "7d".equals(range) ? 21_600 : 1_800, scope);
                verify(mapper).listOverviewTriggerBreakdown(start, utcNow(), scope);
            }
        }
        assertThat(stored).hasSize(6);
        verify(mapper, times(3)).selectOverview(utcNow().minusHours(24), utcNow().minusHours(24), utcNow());
        verify(mapper, times(3)).selectOverview(utcNow().minusDays(7), utcNow().minusHours(24), utcNow());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void rereadsSnapshotBuiltWhileWaitingWhetherLockWasAcquiredOrTimedOut(boolean acquired) throws Exception {
        var expected = service(NOW).overview();
        String serialized = stored.remove(DEFAULT_KEY);
        clearInvocations(mapper, lock);
        when(lock.tryLock(5L, TimeUnit.SECONDS)).thenAnswer(invocation -> {
            stored.put(DEFAULT_KEY, serialized);
            return acquired;
        });

        assertThat(service(NOW.plusSeconds(4)).overview()).isEqualTo(expected);
        verifyNoInteractions(mapper);
        verify(lock, times(acquired ? 1 : 0)).unlock();
    }

    @Test
    void lockTimeoutWithoutCacheDoesNotMultiplyDatabaseWork() throws Exception {
        when(lock.tryLock(5L, TimeUnit.SECONDS)).thenReturn(false);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service(NOW).overview())
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);
        verifyNoInteractions(mapper);
        verify(lock, never()).unlock();
    }

    @Test
    void unavailableRedisDoesNotPreventDatabaseResponse() {
        when(clients.getIfAvailable()).thenReturn(null);

        assertThat(service(NOW).overview().getPlatformCount()).isEqualTo(12L);
        verify(mapper).selectOverview(any(), any(), any());
        verifyNoInteractions(redis);
    }

    @Test
    void redisReadAndWriteFailureStillReturnsDatabaseResponseAndReleasesOwnedLock() {
        when(redis.<String>getBucket(anyString())).thenThrow(new IllegalStateException("Redis unavailable"));

        assertThat(service(NOW).overview().getChannelCount()).isEqualTo(28L);
        verify(mapper).selectOverview(any(), any(), any());
        verify(lock).unlock();
    }

    @Test
    void malformedCachedJsonFallsBackAndIsReplaced() {
        stored.put(DEFAULT_KEY, "{\"asOfTime\":null}");

        assertThat(service(NOW).overview().getPlatformCount()).isEqualTo(12L);
        assertThat(stored.get(DEFAULT_KEY)).doesNotContain("\"asOfTime\":null");
        verify(mapper).selectOverview(any(), any(), any());
    }

    @Test
    void failedDatabaseQueryIsNotCachedAndReleasesOwnedLock() {
        when(mapper.selectOverview(any(), any(), any())).thenThrow(new IllegalStateException("database unavailable"));

        assertThatThrownBy(() -> service(NOW).overview()).isInstanceOf(IllegalStateException.class);
        assertThat(stored).isEmpty();
        verify(lock).unlock();
    }

    @Test
    void overviewMapperCombinesFactCountsAndReusesPlatformStatsWithoutJoiningAwayEmptyChannels() throws Exception {
        var configuration = new org.apache.ibatis.session.Configuration();
        var path = java.nio.file.Path.of("src/main/resources/mapper/InspirationNewsAdminMapper.xml");
        try (var stream = java.nio.file.Files.newInputStream(path)) {
            new org.apache.ibatis.builder.xml.XMLMapperBuilder(stream, configuration, path.toString(),
                    configuration.getSqlFragments()).parse();
        }
        var bound = configuration.getMappedStatement(InspirationNewsAdminMapper.class.getName() + ".selectOverview")
                .getBoundSql(Map.of("windowStart", utcNow().minusDays(7),
                        "recentContentStart", utcNow().minusHours(24), "now", utcNow()));
        String sql = bound.getSql().replaceAll("\\s+", " ");

        assertThat(sql.split("FROM tb_hotspot_item", -1)).hasSize(2);
        assertThat(sql).contains("platform_stats AS MATERIALIZED")
                .contains("(SELECT platform_count FROM platform_stats) AS platform_count")
                .contains("(SELECT no_channel_platform_count FROM platform_stats) AS no_channel_platform_count")
                .contains("(SELECT platform_new_count FROM platform_stats) AS platform_new_count")
                .doesNotContain("CROSS JOIN platform_stats");
        assertThat(bound.getParameterMappings()).extracting("property")
                .contains("windowStart", "recentContentStart", "now");
    }

    private InspirationAdminOverviewQueryService service(Instant instant) {
        return new InspirationAdminOverviewQueryService(mapper, cache, Clock.fixed(instant, ZoneOffset.UTC));
    }

    @SuppressWarnings("unchecked")
    private RBucket<String> bucket(String key) {
        RBucket<String> bucket = mock(RBucket.class);
        when(bucket.get()).thenAnswer(invocation -> stored.get(key));
        doAnswer(invocation -> {
            stored.put(key, invocation.getArgument(0));
            ttlSeconds.put(key, invocation.getArgument(1));
            return null;
        }).when(bucket).set(anyString(), anyLong(), eq(TimeUnit.SECONDS));
        return bucket;
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);
    }
}
