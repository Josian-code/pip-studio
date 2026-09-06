package com.pip.studio.module.inspiration.service.admin;

import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.mapper.InspirationNewsAdminMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelAdminDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelAdminListDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminChannelItemRow;
import com.pip.studio.module.inspiration.service.content.InspirationMediaCodec;
import com.pip.studio.module.inspiration.service.content.MediaPlaybackResolver;
import com.pip.studio.module.inspiration.service.hotspot.HotspotChannelGovernanceQueryService;
import com.pip.studio.module.inspiration.service.subscription.InspirationSubscriptionSourceScopePolicy;
import com.pip.studio.module.material.service.ObjectStorageService;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class InspirationAdminCatalogQueryServiceTest {
    private final HotspotChannelGovernanceQueryService governance = mock(HotspotChannelGovernanceQueryService.class);
    private final InspirationNewsAdminMapper mapper = mock(InspirationNewsAdminMapper.class);
    private final ObjectStorageService storage = mock(ObjectStorageService.class);
    private final InspirationAdminCatalogQueryService service = new InspirationAdminCatalogQueryService(
            governance, mapper, storage, Clock.systemUTC(), new InspirationMediaCodec(),
            new MediaPlaybackResolver(), new InspirationSubscriptionSourceScopePolicy());

    @Test
    void childListsCheckExistenceWithoutLoadingFullChannelStatistics() {
        when(mapper.existsChannel(10L)).thenReturn(true);
        when(mapper.listChannelItems(10L, "", "", 10, 0)).thenReturn(List.of());
        when(mapper.countChannelItems(10L, "", "")).thenReturn(0L);
        assertThat(service.listChannelItems(10L, "", "", 10, 0).getTotalCount()).isZero();
        var summary = new com.pip.studio.module.inspiration.model.dto.InspirationAdminSubscriptionSummaryRow();
        summary.setChannelId(10L);
        when(mapper.selectSubscriptionSummary(10L)).thenReturn(summary);
        assertThat(service.getSubscriptionSummary(10L).getChannelId()).isEqualTo(10L);
        verifyNoInteractions(governance);
        verify(mapper, times(2)).existsChannel(10L);
        assertThatThrownBy(() -> service.listChannelItems(99L, "", "", 10, 0))
                .isInstanceOf(BusinessException.class);
        verify(mapper, never()).listChannelItems(eq(99L), anyString(), anyString(), anyInt(), anyInt());
    }

    @Test
    void mapperBindsJobFiltersForBothRowsAndTotalsAndPaginatesInstances() throws Exception {
        var configuration = new org.apache.ibatis.session.Configuration();
        var path = java.nio.file.Path.of("src/main/resources/mapper/InspirationNewsAdminMapper.xml");
        try (var stream = java.nio.file.Files.newInputStream(path)) {
            new org.apache.ibatis.builder.xml.XMLMapperBuilder(stream, configuration, path.toString(),
                    configuration.getSqlFragments()).parse();
        }
        String namespace = InspirationNewsAdminMapper.class.getName() + ".";
        var parameters = new java.util.HashMap<String, Object>();
        parameters.put("channelId", 10L);
        parameters.put("jobId", 99L);
        parameters.put("limit", 20);
        parameters.put("offset", 40);
        for (String id : List.of("listRuns", "countRuns")) {
            var bound = configuration.getMappedStatement(namespace + id).getBoundSql(parameters);
            assertThat(bound.getSql()).contains("r.f_job_id = ?", "r.f_channel_id = ?");
            assertThat(bound.getParameterMappings()).extracting("property").contains("jobId", "channelId");
        }
        var instances = configuration.getMappedStatement(namespace + "listChannelInstances").getBoundSql(parameters);
        assertThat(instances.getSql()).contains("c.f_template_channel_id = ?", "LIMIT ? OFFSET ?");
        assertThat(instances.getParameterMappings()).extracting("property").containsExactly("channelId", "limit", "offset");
    }

    @Test
    void countsAndSourceSummaryComeFromTheRealChannelRow() {
        channel("executable_channel");
        var result = service.getChannel(10L);
        assertThat(result.getSubscriptionCount()).isEqualTo(8);
        assertThat(result.getSubscriptionWorkspaceCount()).isEqualTo(3);
        assertThat(result.getSourceUrlSummary()).isEqualTo("https://example.com/feed?[redacted]");
    }

    @Test
    void previewHandlesAbsentUrlsAndRendersHtmlAsTextOnly() {
        channel("executable_channel");
        var item = item();
        item.setCanonicalUrl("/relative");
        item.setContentFormat("html");
        item.setContentBody("<p>Readable</p><script>secret()</script><style>.hidden{}</style>");
        when(mapper.selectChannelItem(10L, 11L)).thenReturn(item);
        var result = service.getChannelItem(10L, 11L);
        assertThat(result.getContentText()).contains("Readable").doesNotContain("<", "secret", ".hidden");
        assertThat(result.getContentPreviewStatus()).isEqualTo("ready");
        assertThat(result.getMedia()).isEmpty();
        verifyNoInteractions(storage);
    }

    @Test
    void workspaceBodyUsesScopedStorageAndUnavailableBodyDoesNotHideMedia() {
        channel("executable_channel");
        var item = item();
        item.setWorkspaceId(88L);
        item.setContentStorageKey("workspaces/88/body.html");
        item.setMediaJson("""
                [{"type":"video","sourceUrl":"https://cdn.example.com/clip.mp4","mimeType":"video/mp4"},
                 {"type":"image","sourceUrl":"https://cdn.example.com/image?access_token=private"}]
                """);
        when(mapper.selectChannelItem(10L, 11L)).thenReturn(item);
        when(storage.readUtf8Text(88L, item.getContentStorageKey(), 1024L * 1024))
                .thenThrow(new IllegalStateException("offline"));
        var result = service.getChannelItem(10L, 11L);
        assertThat(result.getItemId()).isEqualTo(11);
        assertThat(result.getContentPreviewStatus()).isEqualTo("unavailable");
        assertThat(result.getMedia().getFirst().getPlaybackMode()).isEqualTo("direct");
        assertThat(result.getMediaJson()).doesNotContain("access_token", "private");
        verify(storage, never()).readTrustedUtf8Text(anyString(), anyLong());
    }

    @Test
    void templateInstancesUseBoundedDatabasePaginationAndRejectExecutableParents() {
        channel("route_template");
        when(mapper.listChannelInstances(10L, 100, 0)).thenReturn(List.of());
        when(mapper.countChannelInstances(10L)).thenReturn(1292L);
        assertThat(service.listChannelInstances(10L, 1000, -1).getTotalCount()).isEqualTo(1292);
        verify(mapper).listChannelInstances(10L, 100, 0);
        channel("executable_channel");
        assertThatThrownBy(() -> service.listChannelInstances(10L, 10, 0))
                .isInstanceOf(BusinessException.class);
    }

    private void channel(String entryType) {
        when(governance.listAdminChannels(any())).thenReturn(HotspotChannelAdminListDTO.builder()
                .items(List.of(HotspotChannelAdminDTO.builder().channelId(10L).entryType(entryType)
                        .sourceUrl("https://example.com/feed?token=secret").contentType("article")
                        .subscriptionCount(8L).subscriptionWorkspaceCount(3L).build())).total(1L).build());
    }

    private InspirationAdminChannelItemRow item() {
        var row = new InspirationAdminChannelItemRow();
        row.setItemId(11L);
        row.setChannelId(10L);
        row.setMediaJson("[]");
        return row;
    }
}
