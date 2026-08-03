package com.pip.studio.module.inspiration.service.query;

import com.pip.studio.module.audit.model.dto.AuditLogSummaryDTO;
import com.pip.studio.module.audit.service.AuditLogQueryService;
import com.pip.studio.module.external.hotspot.HotspotDependencyHealthClient;
import com.pip.studio.module.external.hotspot.config.HotspotBrowserWorkerProperties;
import com.pip.studio.module.external.hotspot.config.HotspotFeedParserWorkerProperties;
import com.pip.studio.module.external.hotspot.config.HotspotFetchProperties;
import com.pip.studio.module.external.hotspot.config.HotspotReadabilityWorkerProperties;
import com.pip.studio.module.external.hotspot.config.HotspotTrafilaturaWorkerProperties;
import com.pip.studio.module.external.hotspot.model.dto.HotspotDependencyProbeResult;
import com.pip.studio.module.inspiration.mapper.InspirationNewsAdminMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminBatchPolicyDTO;
import com.pip.studio.module.inspiration.service.channel.HotspotSubscriptionProviderProperties;
import com.pip.studio.module.inspiration.service.config.InspirationNewsConfigService;
import com.pip.studio.module.inspiration.service.websub.HotspotWebSubProperties;
import com.pip.studio.module.material.service.ObjectStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationNewsAdminQueryServiceSystemSettingsTest {

    @Mock
    private HotspotChannelGovernanceQueryService governanceQueryService;
    @Mock
    private AuditLogQueryService auditLogQueryService;
    @Mock
    private InspirationNewsAdminMapper adminMapper;
    @Mock
    private TbInspirationChannelMapper channelMapper;
    @Mock
    private TbInspirationPlatformMapper platformMapper;
    @Mock
    private InspirationNewsConfigService configService;
    @Mock
    private ObjectStorageService objectStorageService;
    @Mock
    private HotspotSubscriptionProviderProperties subscriptionProviderProperties;
    @Mock
    private HotspotWebSubProperties webSubProperties;
    @Mock
    private HotspotFetchProperties fetchProperties;
    @Mock
    private HotspotFeedParserWorkerProperties feedParserWorkerProperties;
    @Mock
    private HotspotReadabilityWorkerProperties readabilityWorkerProperties;
    @Mock
    private HotspotTrafilaturaWorkerProperties trafilaturaWorkerProperties;
    @Mock
    private HotspotBrowserWorkerProperties browserWorkerProperties;
    @Mock
    private HotspotDependencyHealthClient dependencyHealthClient;

    private InspirationNewsAdminQueryService service;

    @BeforeEach
    void setUp() {
        service = new InspirationNewsAdminQueryService(
                governanceQueryService,
                auditLogQueryService,
                adminMapper,
                channelMapper,
                platformMapper,
                configService,
                objectStorageService,
                subscriptionProviderProperties,
                webSubProperties,
                fetchProperties,
                feedParserWorkerProperties,
                readabilityWorkerProperties,
                trafilaturaWorkerProperties,
                browserWorkerProperties,
                dependencyHealthClient
        );
        service.setClock(Clock.fixed(Instant.parse("2026-08-03T04:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void dependenciesKeepDisabledAndHealthyStatesSeparate() {
        LocalDateTime checked = LocalDateTime.of(2026, 8, 3, 4, 0);
        when(subscriptionProviderProperties.getRsshubBaseUrl()).thenReturn("http://rsshub.internal");
        when(dependencyHealthClient.probeHttp("rsshub", "http://rsshub.internal/healthz"))
                .thenReturn(new HotspotDependencyProbeResult(
                        "healthy", "probe_http_ok", 12L, checked, checked.plusSeconds(20), "http"
                ));

        var dependencies = service.listDependencies();

        var rsshub = dependencies.stream()
                .filter(item -> "rsshub".equals(item.getDependencyKey()))
                .findFirst()
                .orElseThrow();
        var rssBridge = dependencies.stream()
                .filter(item -> "rss_bridge".equals(item.getDependencyKey()))
                .findFirst()
                .orElseThrow();
        assertThat(rsshub.getEnabled()).isTrue();
        assertThat(rsshub.getStatus()).isEqualTo("healthy");
        assertThat(rsshub.getResponseTimeMillis()).isEqualTo(12L);
        assertThat(rsshub.getExpiresTime()).isEqualTo(checked.plusSeconds(20));
        assertThat(rssBridge.getEnabled()).isFalse();
        assertThat(rssBridge.getStatus()).isEqualTo("disabled");
        assertThat(rssBridge.getReasonCode()).isEqualTo("dependency_disabled");
    }

    @Test
    void enabledWebSubWithIncompleteConfigurationIsDegraded() {
        LocalDateTime checked = LocalDateTime.of(2026, 8, 3, 4, 0);
        when(webSubProperties.isEnabled()).thenReturn(true);
        when(dependencyHealthClient.configured(false, "websub_config_incomplete"))
                .thenReturn(new HotspotDependencyProbeResult(
                        "degraded", "websub_config_incomplete", 0L,
                        checked, checked.plusSeconds(20), "config"
                ));

        var webSub = service.listDependencies().stream()
                .filter(item -> "websub".equals(item.getDependencyKey()))
                .findFirst()
                .orElseThrow();

        assertThat(webSub.getEnabled()).isTrue();
        assertThat(webSub.getStatus()).isEqualTo("degraded");
        assertThat(webSub.getReasonCode()).isEqualTo("websub_config_incomplete");
    }

    @Test
    void retentionWithoutExecutionEvidenceRemainsUnknownInsteadOfZero() {
        when(auditLogQueryService.latestSystemMaintenanceLog("inspiration_retention", "retention_cleanup"))
                .thenReturn(null);
        when(configService.currentPublishedProfile("retention")).thenReturn(null);

        var retention = service.retention();

        assertThat(retention).hasSize(5).allSatisfy(item -> {
            assertThat(item.getRetentionDays()).isEqualTo(7);
            assertThat(item.getLastCleanupStatus()).isEqualTo("unknown");
            assertThat(item.getLastCleanupDeletedCount()).isNull();
            assertThat(item.getNextCleanupTime()).isNull();
        });
    }

    @Test
    void retentionUsesActualFailureEvidenceAndKeepsMissingCountersUnknown() {
        LocalDateTime cleanupTime = LocalDateTime.of(2026, 8, 3, 3, 0);
        when(auditLogQueryService.latestSystemMaintenanceLog("inspiration_retention", "retention_cleanup"))
                .thenReturn(AuditLogSummaryDTO.builder()
                        .result("failed")
                        .code("retention_cleanup_failed")
                        .summaryJson("{\"channelItemDeleted\":4}")
                        .createTime(cleanupTime)
                        .build());
        when(configService.currentPublishedProfile("retention")).thenReturn(null);

        var retention = service.retention();
        var channelItems = retention.stream()
                .filter(item -> "channel_item".equals(item.getDataType()))
                .findFirst()
                .orElseThrow();
        var hotspotItems = retention.stream()
                .filter(item -> "hotspot_item".equals(item.getDataType()))
                .findFirst()
                .orElseThrow();

        assertThat(channelItems.getLastCleanupStatus()).isEqualTo("failed");
        assertThat(channelItems.getLastCleanupReason()).isEqualTo("retention_cleanup_failed");
        assertThat(channelItems.getLastCleanupDeletedCount()).isEqualTo(4L);
        assertThat(channelItems.getNextCleanupTime()).isEqualTo(cleanupTime.plusHours(1));
        assertThat(hotspotItems.getLastCleanupDeletedCount()).isNull();
    }

    @Test
    void batchPolicyReturnsThePublishedVersionedRuntimeSnapshot() {
        when(configService.currentAdminBatchPolicy()).thenReturn(new InspirationAdminBatchPolicyDTO(
                "collection-v2", 500, 600, 50, 4, 30, 3600, 2
        ));

        var policy = service.batchPolicy();

        assertThat(policy.getConfigVersion()).isEqualTo("collection-v2");
        assertThat(policy.getMaxTargets()).isEqualTo(500);
        assertThat(policy.getMaxConcurrency()).isEqualTo(4);
        assertThat(policy.getSource()).isEqualTo("已发布 collection 策略");
        assertThat(policy.getAsOfTime()).isEqualTo(LocalDateTime.of(2026, 8, 3, 4, 0));
    }
}
