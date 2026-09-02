package com.pip.studio.module.inspiration.service.admin;

import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminChangePreviewSnapshot;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelUpdateForm;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminSubscriptionSummaryVO;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationAdminChannelManagementServiceTest {

    @Mock
    private TbInspirationChannelMapper channelMapper;
    @Mock
    private TbHotspotItemMapper hotspotItemMapper;
    @Mock
    private TbInspirationPlatformMapper platformMapper;
    @Mock
    private InspirationAdminCatalogQueryService queryService;
    @Mock
    private InspirationAdminChangePreviewCacheService previewCacheService;
    @Mock
    private InspirationAdminChannelConfigSchemaService configSchemaService;
    @Mock
    private HotspotCacheService hotspotCacheService;
    @Mock
    private HotspotIdentityService identityService;
    @Mock
    private AuditLogService auditLogService;

    @Test
    void previewKeepsProtectedSourceAndConfigFieldsWhenTheyAreOmitted() {
        TbInspirationChannel current = channel();
        InspirationAdminChannelUpdateForm form = updateForm();
        when(channelMapper.selectById(10L)).thenReturn(current);
        when(queryService.getSubscriptionSummary(10L))
                .thenReturn(InspirationAdminSubscriptionSummaryVO.builder()
                        .channelId(10L)
                        .subscriptionCount(5L)
                        .workspaceCount(2L)
                        .inspirationTypeCounts(Map.of("article", 5L))
                        .build());
        when(hotspotCacheService.queryHash(any())).thenReturn("payload-hash");
        when(previewCacheService.save(any())).thenReturn("preview-token");
        when(configSchemaService.mergePatch(any(), any(), any(), any()))
                .thenReturn("{\"route\":\"/rss\"}");

        var preview = service().preview(form);

        assertThat(form.getSourceUrl()).isEqualTo("https://feed.example/rss.xml");
        assertThat(form.getTemplateSchemaJson()).isEqualTo("{\"type\":\"object\"}");
        assertThat(form.getConfigJson()).isEqualTo("{\"route\":\"/rss\"}");
        assertThat(preview.getPreviewToken()).isEqualTo("preview-token");
        ArgumentCaptor<InspirationAdminChangePreviewSnapshot> captor =
                ArgumentCaptor.forClass(InspirationAdminChangePreviewSnapshot.class);
        verify(previewCacheService).save(captor.capture());
        assertThat(captor.getValue().getPayloadHash()).isEqualTo("payload-hash");
    }

    @Test
    void previewRejectsHeatWeightAboveOne() {
        TbInspirationChannel current = channel();
        InspirationAdminChannelUpdateForm form = updateForm();
        form.setHeatWeight(new BigDecimal("1.0001"));
        when(channelMapper.selectById(10L)).thenReturn(current);

        assertThatThrownBy(() -> service().preview(form))
                .isInstanceOf(BusinessException.class);
    }

    private InspirationAdminChannelManagementService service() {
        return new InspirationAdminChannelManagementService(
                channelMapper,
                hotspotItemMapper,
                platformMapper,
                queryService,
                previewCacheService,
                configSchemaService,
                hotspotCacheService,
                identityService,
                auditLogService
        );
    }

    private TbInspirationChannel channel() {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(10L);
        channel.setVersion(7L);
        channel.setSourceScope("system");
        channel.setPlatformId(1L);
        channel.setChannelKey("daily.rss");
        channel.setChannelName("Daily RSS");
        channel.setChannelDescription("Daily feed");
        channel.setIconSourceUrl("https://img.example/rss.png");
        channel.setIconStorageKey("channel/rss.png");
        channel.setSourceKind("rss");
        channel.setHotlistEnabled(false);
        channel.setSubscriptionEnabled(true);
        channel.setRecommendedInspirationType("article");
        channel.setEntryType("executable_channel");
        channel.setPrimaryHotlist(false);
        channel.setRegionOverride("global");
        channel.setLanguageOverride("zh-CN");
        channel.setTimezoneOverride("Asia/Shanghai");
        channel.setHotlistCatalogVisible(false);
        channel.setSubscriptionCatalogVisible(false);
        channel.setFollowable(false);
        channel.setCollectPolicy("always");
        channel.setCollectMode("rss");
        channel.setAdapterCode("rss");
        channel.setAuthMode("none");
        channel.setSourceUrl("https://feed.example/rss.xml");
        channel.setSourceUrlHash("source-hash");
        channel.setHomeUrl("https://feed.example");
        channel.setTemplateSchemaJson("{\"type\":\"object\"}");
        channel.setConfigSchemaVersion("inspiration-channel-v1");
        channel.setConfigJson("{\"route\":\"/rss\"}");
        channel.setConfigHash("config-hash");
        channel.setConfigStatus("ready");
        channel.setCredentialProfileKey("none");
        channel.setRefreshIntervalSeconds(300);
        channel.setPriority(100);
        channel.setLifecycleStatus("active");
        channel.setComplianceStatus("allowed");
        channel.setManualRequired(false);
        channel.setManualRequiredReason("none");
        channel.setHeatWeight(BigDecimal.ONE);
        channel.setSortWeight(0);
        channel.setMetaJson("{}");
        return channel;
    }

    private InspirationAdminChannelUpdateForm updateForm() {
        InspirationAdminChannelUpdateForm form = new InspirationAdminChannelUpdateForm();
        form.setChannelId(10L);
        form.setVersion(7L);
        form.setPlatformId(1L);
        form.setChannelName("Daily RSS Updated");
        form.setChannelDescription("Daily feed");
        form.setSourceKind("rss");
        form.setHotlistEnabled(false);
        form.setSubscriptionEnabled(true);
        form.setRecommendedInspirationType("article");
        form.setEntryType("executable_channel");
        form.setPrimaryHotlist(false);
        form.setHotlistCatalogVisible(false);
        form.setSubscriptionCatalogVisible(false);
        form.setFollowable(false);
        form.setCollectPolicy("always");
        form.setCollectMode("rss");
        form.setAdapterCode("rss");
        form.setHomeUrl("https://feed.example");
        form.setRefreshIntervalSeconds(300);
        form.setPriority(100);
        form.setLifecycleStatus("active");
        form.setComplianceStatus("allowed");
        form.setManualRequired(false);
        form.setManualRequiredReason("none");
        form.setHeatWeight(BigDecimal.ONE);
        form.setSortWeight(0);
        return form;
    }
}
