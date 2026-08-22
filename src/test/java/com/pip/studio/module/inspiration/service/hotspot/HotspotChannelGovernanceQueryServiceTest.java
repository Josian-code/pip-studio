package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelAdminListDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelAdminDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelAdminQuery;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelGovernanceRow;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformListDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformQuery;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformSummaryRow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotspotChannelGovernanceQueryServiceTest {

    @Mock
    private TbInspirationPlatformMapper platformMapper;

    @Mock
    private TbInspirationChannelMapper channelMapper;

    @Mock
    private TbInspirationChannelItemMapper channelItemMapper;

    @Mock
    private TbInspirationCollectRecordMapper collectRecordMapper;

    @Mock
    private TbInspirationItemObservationMapper observationMapper;

    @Test
    void listAdminPlatformsUsesInjectedUtcClockWhenQueryTimeIsMissing() {
        LocalDateTime now = LocalDateTime.of(2026, 7, 15, 1, 0);
        LocalDateTime runSince = now.minusHours(24);
        LocalDateTime itemSince = now.minusDays(7);
        when(platformMapper.listAdminPlatformSummaries(
                "", "", "", "", "", "", "", "", "", "", "", "", now, runSince, itemSince, 20, 0
        )).thenReturn(List.of());
        when(platformMapper.countAdminPlatformSummaries(
                "", "", "", "", "", "", "", "", "", "", "", "", now, runSince, itemSince
        )).thenReturn(0L);
        HotspotChannelGovernanceQueryService service = service();
        service.setClock(Clock.fixed(Instant.parse("2026-07-15T01:00:00Z"), ZoneOffset.ofHours(8)));

        InspirationNewsPlatformListDTO result = service.listAdminPlatforms(
                InspirationNewsPlatformQuery.builder().build()
        );

        assertThat(result.getTotal()).isZero();
        verify(platformMapper).listAdminPlatformSummaries(
                "", "", "", "", "", "", "", "", "", "", "", "", now, runSince, itemSince, 20, 0
        );
    }

    @Test
    void listAdminPlatformsUsesDatabaseAggregationAndPhysicalPagination() {
        LocalDateTime now = LocalDateTime.of(2026, 7, 8, 12, 0, 0);
        InspirationNewsPlatformSummaryRow daily = platformSummary("daily", "Daily Hot", "risk");
        InspirationNewsPlatformSummaryRow bbc = platformSummary("bbc", "BBC", "normal");
        LocalDateTime runSince = now.minusHours(24);
        LocalDateTime itemSince = now.minusDays(7);
        when(platformMapper.listAdminPlatformSummaries(
                "", "", "", "", "", "", "", "", "", "", "", "", now, runSince, itemSince, 10, 20
        )).thenReturn(List.of(daily, bbc));
        when(platformMapper.countAdminPlatformSummaries(
                "", "", "", "", "", "", "", "", "", "", "", "", now, runSince, itemSince
        )).thenReturn(502L);

        InspirationNewsPlatformListDTO result = service().listAdminPlatforms(InspirationNewsPlatformQuery.builder()
                .limit(10)
                .offset(20)
                .now(now)
                .build());

        assertThat(result.getTotal()).isEqualTo(502L);
        assertThat(result.getLimit()).isEqualTo(10);
        assertThat(result.getOffset()).isEqualTo(20);
        assertThat(result.getItems()).extracting(InspirationNewsPlatformDTO::getPlatformKey)
                .containsExactly("daily", "bbc");
        InspirationNewsPlatformDTO first = result.getItems().getFirst();
        assertThat(first.getChannelKeys()).containsExactly("daily-news", "daily-video");
        assertThat(first.getCollectModes()).containsExactly("adapter", "json");
        assertThat(first.getActiveHotspotCount()).isEqualTo(3);
        assertThat(first.getCoverCoverageRate()).isEqualTo(67);
        assertThat(first.getHeatVersion()).isEqualTo("heat-v8");
    }

    @Test
    void listAdminPlatformsPassesAggregatedCollectionStatusToDatabase() {
        LocalDateTime now = LocalDateTime.of(2026, 7, 8, 12, 0, 0);
        LocalDateTime runSince = now.minusHours(24);
        LocalDateTime itemSince = now.minusDays(7);
        InspirationNewsPlatformSummaryRow daily = platformSummary("daily", "Daily Hot", "risk");
        when(platformMapper.listAdminPlatformSummaries(
                "", "", "", "", "", "", "", "", "", "", "risk", "", now, runSince, itemSince, 10, 0
        )).thenReturn(List.of(daily));
        when(platformMapper.countAdminPlatformSummaries(
                "", "", "", "", "", "", "", "", "", "", "risk", "", now, runSince, itemSince
        )).thenReturn(1L);

        InspirationNewsPlatformListDTO result = service().listAdminPlatforms(InspirationNewsPlatformQuery.builder()
                .collectionStatus("risk")
                .limit(10)
                .offset(0)
                .now(now)
                .build());

        assertThat(result.getTotal()).isEqualTo(1L);
        assertThat(result.getItems()).extracting(InspirationNewsPlatformDTO::getPlatformKey)
                .containsExactly("daily");
        assertThat(result.getItems().getFirst().getCollectionStatus()).isEqualTo("risk");
    }

    @Test
    void listAdminPlatformsKeepsPlatformWithoutChannelsAndMapsPlatformFacts() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 1, 2, 0);
        LocalDateTime runSince = now.minusHours(24);
        LocalDateTime itemSince = now.minusDays(7);
        InspirationNewsPlatformSummaryRow row = new InspirationNewsPlatformSummaryRow();
        row.setPlatformId(101L);
        row.setPlatformKey("empty-platform");
        row.setPlatformName("Empty Platform");
        row.setPlatformType("media");
        row.setDefaultRegion("global");
        row.setDefaultLanguage("en");
        row.setDefaultTimezone("UTC");
        row.setAliasJson("[\"Empty News\"]");
        row.setCatalogVisible(false);
        row.setLifecycleStatus("active");
        row.setVersion(3L);
        row.setUpdateTime(now.minusMinutes(5));
        row.setChannelKeysJson("[]");
        row.setCollectModesJson("[]");
        row.setChannelTypesJson("[\"media\"]");
        row.setChannelCount(0);
        row.setExecutableChannelCount(0);
        row.setTemplateChannelCount(0);
        row.setConfiguredHotlistChannelCount(0);
        row.setAvailableHotlistChannelCount(0);
        row.setConfiguredSubscriptionChannelCount(0);
        row.setAvailableSubscriptionChannelCount(0);
        row.setAbnormalChannelCount(0);
        row.setCollectionStatus("no_channels");
        row.setFavoriteUserCount(0L);
        row.setFavoriteWorkspaceCount(0L);
        row.setSubscriptionCount(0L);
        row.setSubscriptionWorkspaceCount(0L);
        when(platformMapper.listAdminPlatformSummaries(
                "empty-platform", "", "", "", "", "", "", "", "", "", "no_channels", "", now, runSince, itemSince, 30, 0
        )).thenReturn(List.of(row));
        when(platformMapper.countAdminPlatformSummaries(
                "empty-platform", "", "", "", "", "", "", "", "", "", "no_channels", "", now, runSince, itemSince
        )).thenReturn(1L);

        InspirationNewsPlatformListDTO result = service().listAdminPlatforms(InspirationNewsPlatformQuery.builder()
                .platformKey("empty-platform")
                .collectionStatus("no_channels")
                .limit(30)
                .offset(0)
                .now(now)
                .build());

        assertThat(result.getTotal()).isEqualTo(1L);
        InspirationNewsPlatformDTO platform = result.getItems().getFirst();
        assertThat(platform.getPlatformId()).isEqualTo(101L);
        assertThat(platform.getPlatformType()).isEqualTo("media");
        assertThat(platform.getAliases()).containsExactly("Empty News");
        assertThat(platform.getCatalogVisible()).isFalse();
        assertThat(platform.getVersion()).isEqualTo(3L);
        assertThat(platform.getChannelCount()).isZero();
        assertThat(platform.getExecutableChannelCount()).isZero();
        assertThat(platform.getConfiguredHotlistChannelCount()).isZero();
        assertThat(platform.getAvailableSubscriptionChannelCount()).isZero();
        assertThat(platform.getCollectionStatus()).isEqualTo("no_channels");
    }

    @Test
    void listAdminChannelsUsesDatabaseLimitOffsetAndCount() {
        LocalDateTime now = LocalDateTime.of(2026, 7, 15, 6, 0);
        HotspotChannelGovernanceRow row = new HotspotChannelGovernanceRow();
        row.setChannelId(11L);
        row.setChannelKey("daily-news");
        row.setChannelName("Daily News");
        row.setPlatformKey("daily");
        row.setPlatformName("Daily Hot");
        row.setRegion("global");
        row.setLanguage("zh-CN");
        row.setRegionOverride("domestic");
        row.setLanguageOverride("zh-Hans");
        row.setTimezoneOverride("Asia/Shanghai");
        row.setContentType("media");
        row.setCollectMode("json");
        row.setAuthMode("none");
        row.setEntryType("executable_channel");
        row.setCollectPolicy("on_follow");
        row.setConfigStatus("ready");
        row.setLifecycleStatus("active");
        row.setComplianceStatus("allowed");
        row.setConfigJson("{}");
        row.setSourceKind("rss");
        row.setHotlistEnabled(false);
        row.setSubscriptionEnabled(true);
        row.setRefreshIntervalSeconds(300);
        row.setNextCollectTime(now.plusMinutes(5));
        row.setManualRequired(true);
        row.setManualRequiredReason("连续失败等待人工恢复");
        row.setManualRequiredTime(now.minusMinutes(1));
        row.setLastCollectRecordId(7001L);
        row.setLastSuccessTime(now.minusMinutes(5));
        row.setMetaJson("""
                {
                  "collectionRuntime": {
                    "activationStatus": "failed",
                    "algorithmVersion": "adaptive-v1",
                    "changeIntervalEwmaSeconds": 180,
                    "decisionTime": "2026-07-15T05:59:00Z",
                    "effectiveIntervalSeconds": 600,
                    "previousIntervalSeconds": 300,
                    "reasonCode": "failure_backoff",
                    "sourceHintSeconds": 120,
                    "unchangedStreak": 2
                  }
                }
                """);
        row.setLastDiagnosticJson("""
                {
                  "failureEvidence": {
                    "storageKey": "pipfile/1/hotspot/failure-evidence/evidence.evidence",
                    "contentType": "application/rss+xml",
                    "sizeBytes": 4096,
                    "expiresAt": "2026-07-16T06:00:00Z"
                  }
                }
                """);
        row.setLastStatus("succeeded");
        when(channelMapper.listGovernanceChannels(
                null, null, "daily", "active", "global", "json", "", "", "", "", "", "", "", "", "", "", "news", 25, 50
        )).thenReturn(List.of(row));
        when(channelMapper.countGovernanceChannels(
                null, null, "daily", "active", "global", "json", "", "", "", "", "", "", "", "", "", "", "news"
        )).thenReturn(501L);

        HotspotChannelGovernanceQueryService service = service();
        service.setClock(Clock.fixed(Instant.parse("2026-07-15T06:00:00Z"), ZoneOffset.UTC));
        HotspotChannelAdminListDTO result = service.listAdminChannels(HotspotChannelAdminQuery.builder()
                .platformKey("daily")
                .status("active")
                .region("global")
                .collectMode("json")
                .keyword("news")
                .limit(25)
                .offset(50)
                .build());

        assertThat(result.getTotal()).isEqualTo(501L);
        assertThat(result.getItems()).hasSize(1);
        HotspotChannelAdminDTO item = result.getItems().getFirst();
        assertThat(item.getChannelKey()).isEqualTo("daily-news");
        assertThat(item.getCollectPolicy()).isEqualTo("on_follow");
        assertThat(item.getRegionOverride()).isEqualTo("domestic");
        assertThat(item.getLanguageOverride()).isEqualTo("zh-Hans");
        assertThat(item.getTimezoneOverride()).isEqualTo("Asia/Shanghai");
        assertThat(item.getAdaptiveRefreshAlgorithmVersion()).isEqualTo("adaptive-v1");
        assertThat(item.getRefreshReasonCode()).isEqualTo("failure_backoff");
        assertThat(item.getEffectiveRefreshIntervalSeconds()).isEqualTo(600);
        assertThat(item.getDataStalenessSeconds()).isEqualTo(300);
        assertThat(item.getDataStalenessStatus()).isEqualTo("fresh");
        assertThat(item.getActivationStatus()).isEqualTo("failed");
        assertThat(item.getFollowBlockReasonCode()).isEqualTo("manual_required");
        assertThat(item.getManualRequired()).isTrue();
        assertThat(item.getFailureEvidenceAvailable()).isTrue();
        assertThat(item.getFailureEvidenceContentType()).isEqualTo("application/rss+xml");
        assertThat(item.getFailureEvidenceSizeBytes()).isEqualTo(4096L);
        assertThat(item.getRecoveryAvailable()).isTrue();
        verify(channelMapper).listGovernanceChannels(
                null, null, "daily", "active", "global", "json", "", "", "", "", "", "", "", "", "", "", "news", 25, 50
        );
    }

    private InspirationNewsPlatformSummaryRow platformSummary(String key, String name, String collectionStatus) {
        InspirationNewsPlatformSummaryRow row = new InspirationNewsPlatformSummaryRow();
        row.setPlatformId(1L);
        row.setPlatformKey(key);
        row.setPlatformName(name);
        row.setPlatformType("media");
        row.setDefaultRegion("global");
        row.setDefaultLanguage("zh-CN");
        row.setDefaultTimezone("Asia/Shanghai");
        row.setAliasJson("[]");
        row.setCatalogVisible(true);
        row.setLifecycleStatus("active");
        row.setVersion(1L);
        row.setChannelKeysJson("[\"daily-news\",\"daily-video\"]");
        row.setCollectModesJson("[\"adapter\",\"json\"]");
        row.setChannelTypesJson("[\"media\"]");
        row.setChannelCount(2);
        row.setExecutableChannelCount(2);
        row.setTemplateChannelCount(0);
        row.setConfiguredHotlistChannelCount(1);
        row.setAvailableHotlistChannelCount(1);
        row.setConfiguredSubscriptionChannelCount(1);
        row.setAvailableSubscriptionChannelCount(1);
        row.setAbnormalChannelCount(1);
        row.setActiveChannelCount(1);
        row.setRestrictedChannelCount(1);
        row.setCollectableChannelCount(1);
        row.setHealthStatus("warning");
        row.setQualityScore(88);
        row.setQualityLevel("warning");
        row.setQualityReason("本次采集失败；采集正常");
        row.setCollectionStatus(collectionStatus);
        row.setLastRunStatus("failed");
        row.setActiveHotspotCount(3);
        row.setCoverCoverageRate(67);
        row.setPublishedAtCoverageRate(67);
        row.setHeatEvidenceCoverageRate(67);
        row.setOpenRiskCount("risk".equals(collectionStatus) ? 1 : 0);
        row.setHighestRiskLevel("risk".equals(collectionStatus) ? "high" : "none");
        return row;
    }

    private HotspotChannelGovernanceQueryService service() {
        return new HotspotChannelGovernanceQueryService(
                platformMapper,
                channelMapper,
                channelItemMapper,
                collectRecordMapper,
                observationMapper
        );
    }
}
