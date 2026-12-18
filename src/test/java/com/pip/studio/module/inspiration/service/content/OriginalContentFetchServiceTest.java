package com.pip.studio.module.inspiration.service.content;

import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationCreationRefDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationSubscriptionDetailRow;
import com.pip.studio.module.inspiration.model.vo.InspirationContentFetchVO;
import com.pip.studio.module.material.service.ObjectStorageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OriginalContentFetchServiceTest {

    @Mock private TbInspirationChannelItemMapper channelItemMapper;
    @Mock private TbHotspotItemMapper hotspotItemMapper;
    @Mock private WorkspaceService workspaceService;
    @Mock private ObjectStorageService objectStorageService;
    @Test
    void ordinarySubscriptionReusesExistingFeedArticleContent() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = new InspirationSubscriptionDetailRow();
        row.setItemId(501L);
        row.setTitle("文章标题");
        row.setSummary("摘要");
        row.setSourceKind("rss");
        row.setCollectMode("rss");
        row.setContentBody("这是 Feed 已经提供的真实文章正文，包含完整事实和上下文。");
        row.setContentSizeBytes(128L);
        row.setMetaJson("{}");
        when(channelItemMapper.selectReadableSubscriptionDetail(10L, 20L, 501L)).thenReturn(row);

        InspirationContentFetchVO result = service().submit(context(), 501L);

        assertThat(result.getContentStatus()).isEqualTo("ready");
        assertThat(result.getExistingContent()).isTrue();
    }

    @Test
    void hotlistRssWithFeedBodyReusesFeedWithoutCreatingPageFetchJob() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = new InspirationSubscriptionDetailRow();
        row.setItemId(501L);
        row.setTitle("AP News 标题");
        row.setSummary("AP News 摘要");
        row.setSourceKind("rss");
        row.setCollectMode("rss");
        row.setContentBody("这是 Feed 已经提供的完整新闻正文，包含足够上下文供用户阅读。");
        row.setMetaJson("{}");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 501L)).thenReturn(row);

        InspirationContentFetchVO result = service().submitHotspotSource(context(), 101L, 501L);

        assertThat(result.getContentStatus()).isEqualTo("ready");
        assertThat(result.getExistingContent()).isTrue();
    }

    @Test
    void hotspotOnlyReferenceResolvesReadableSourceWithoutChangingSubmittedIdentity() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        TbHotspotItem hotspot = new TbHotspotItem();
        hotspot.setId(101L);
        hotspot.setSourceChannelItemIdsJson("[501,502]");
        when(hotspotItemMapper.selectById(101L)).thenReturn(hotspot);

        InspirationSubscriptionDetailRow row = new InspirationSubscriptionDetailRow();
        row.setItemId(502L);
        row.setTitle("热点来源");
        row.setInspirationType("article");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 501L)).thenReturn(null);
        when(channelItemMapper.selectHotspotSourceDetail(101L, 502L)).thenReturn(row);

        InspirationCreationRefDTO result = service().creationReference(context(), 101L, null);

        assertThat(result.hotspotItemId()).isEqualTo(101L);
        assertThat(result.channelItemId()).isNull();
        assertThat(result.title()).isEqualTo("热点来源");
        verify(channelItemMapper, org.mockito.Mockito.times(2)).selectHotspotSourceDetail(101L, 502L);
    }

    @Test
    void summaryOnlyHotlistUsesFeedWithoutExternalRequests() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        var row = new InspirationSubscriptionDetailRow();
        row.setItemId(501L);
        row.setTitle("标题");
        row.setSummary("来自订阅源的摘要");
        row.setSourceKind("rss");
        row.setCollectMode("rss");
        row.setMetaJson("{}");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 501L)).thenReturn(row);
        var status = service().submitHotspotSource(context(), 101L, 501L);
        assertThat(status.getExistingContent()).isTrue();
        assertThat(status.getRetryAfterSeconds()).isZero();
        org.mockito.Mockito.verifyNoInteractions(objectStorageService);
    }

    private OriginalContentFetchService service() {
        return new OriginalContentFetchService(
                channelItemMapper,
                hotspotItemMapper,
                workspaceService,
                new InspirationMediaCodec(),
                objectStorageService
        );
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder().workspaceId(10L).operatorUserId(20L).build();
    }

}
