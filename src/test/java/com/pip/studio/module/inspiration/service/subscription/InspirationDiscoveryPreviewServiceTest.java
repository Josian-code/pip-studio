package com.pip.studio.module.inspiration.service.subscription;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.redis.RedisConstant;
import com.pip.studio.module.external.hotspot.HotspotFailureEvidencePayload;
import com.pip.studio.module.external.hotspot.HotspotFetchEvidenceException;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceAuthorDTO;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.model.dto.InspirationDiscoveryPreviewSnapshot;
import com.pip.studio.module.inspiration.model.dto.InspirationSubscriptionItemRow;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionItemVO;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotBuiltinAdapterService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotSourceFetchService;
import com.pip.studio.module.inspiration.service.content.InspirationMediaCodec;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationDiscoveryPreviewServiceTest {

    @Mock
    private InspirationSubscriptionQueryService subscriptionQueryService;
    @Mock
    private TbInspirationChannelMapper channelMapper;
    @Mock
    private TbInspirationPlatformMapper platformMapper;
    @Mock
    private HotspotSourceFetchService sourceFetchService;
    @Mock
    private HotspotBuiltinAdapterService builtinAdapterService;
    @Mock
    private HotspotCacheService cacheService;
    @Mock
    private WorkspaceService workspaceService;

    @Test
    void persistedSamplesSkipCacheAndLiveFetch() {
        WorkspaceRequestContext context = context();
        InspirationSubscriptionItemVO persisted = previewVO("已采集样本");
        prepareCatalog(context, channel("rss"));
        when(subscriptionQueryService.previewChannel(context, 501L, 6)).thenReturn(List.of(persisted));

        List<InspirationSubscriptionItemVO> result = service().preview(context, 501L, 6);

        assertThat(result).containsExactly(persisted);
        verifyNoInteractions(cacheService, sourceFetchService, builtinAdapterService);
    }

    @Test
    void cacheHitSkipsLiveFetch() {
        WorkspaceRequestContext context = context();
        TbInspirationChannel channel = channel("rss");
        prepareCatalog(context, channel);
        when(subscriptionQueryService.previewChannel(context, 501L, 6)).thenReturn(List.of());
        when(cacheService.queryHash(any())).thenReturn("cfg");
        when(cacheService.getJson(
                RedisConstant.INSPIRATION_DISCOVERY_PREVIEW + "501:cfg",
                InspirationDiscoveryPreviewSnapshot.class
        )).thenReturn(Optional.of(snapshot()));
        InspirationSubscriptionItemVO cached = previewVO("缓存样本");
        when(subscriptionQueryService.toPreviewVO(eq(context), any())).thenReturn(cached);

        List<InspirationSubscriptionItemVO> result = service().preview(context, 501L, 6);

        assertThat(result).containsExactly(cached);
        verifyNoInteractions(sourceFetchService, builtinAdapterService);
    }

    @Test
    void cacheMissFetchesWithoutCheckpointAndMapsPreviewFields() {
        WorkspaceRequestContext context = context();
        TbInspirationChannel channel = channel("rss");
        channel.setFetchCheckpointJson("{\"etag\":\"old-etag\"}");
        prepareCatalog(context, channel);
        when(subscriptionQueryService.previewChannel(context, 501L, 6)).thenReturn(List.of());
        when(cacheService.queryHash(any())).thenReturn("cfg");
        when(cacheService.getJson(anyString(), eq(InspirationDiscoveryPreviewSnapshot.class)))
                .thenReturn(Optional.empty());
        when(sourceFetchService.fetchResult(any(), eq(12))).thenReturn(fetchResult(List.of(fetchedItem())));
        InspirationSubscriptionItemVO live = previewVO("实时样本");
        when(subscriptionQueryService.toPreviewVO(eq(context), any())).thenReturn(live);

        List<InspirationSubscriptionItemVO> result = service().preview(context, 501L, 6);

        assertThat(result).containsExactly(live);
        ArgumentCaptor<HotspotFetchChannelDTO> fetchCaptor = ArgumentCaptor.forClass(HotspotFetchChannelDTO.class);
        verify(sourceFetchService).fetchResult(fetchCaptor.capture(), eq(12));
        assertThat(fetchCaptor.getValue().rawConfigJson())
                .contains("https://example.com/feed.xml")
                .doesNotContain("fetchCheckpoint", "old-etag");
        assertThat(fetchCaptor.getValue().inspirationType()).isEqualTo("image");

        ArgumentCaptor<InspirationSubscriptionItemRow> rowCaptor =
                ArgumentCaptor.forClass(InspirationSubscriptionItemRow.class);
        verify(subscriptionQueryService).toPreviewVO(eq(context), rowCaptor.capture());
        InspirationSubscriptionItemRow row = rowCaptor.getValue();
        assertThat(row.getItemId()).isNull();
        assertThat(row.getChannelId()).isEqualTo(501L);
        assertThat(row.getInspirationType()).isEqualTo("image");
        assertThat(row.getTitle()).isEqualTo("实时预览");
        assertThat(row.getContentAvailable()).isTrue();
        assertThat(row.getCoverSourceUrl()).isEqualTo("https://example.com/cover.jpg");
        assertThat(row.getMediaJson()).contains("https://example.com/cover.jpg");
        assertThat(row.getPublishedTime()).isEqualTo(LocalDateTime.of(2026, 7, 29, 2, 0));
        verify(cacheService).setJson(
                eq(RedisConstant.INSPIRATION_DISCOVERY_PREVIEW + "501:cfg"),
                any(InspirationDiscoveryPreviewSnapshot.class),
                eq(java.time.Duration.ofMinutes(30))
        );
    }

    @Test
    void summaryOnlyLivePreviewIsNotMarkedReadable() {
        WorkspaceRequestContext context = context();
        TbInspirationChannel channel = channel("rss");
        prepareCatalog(context, channel);
        when(subscriptionQueryService.previewChannel(context, 501L, 6)).thenReturn(List.of());
        when(cacheService.queryHash(any())).thenReturn("cfg");
        when(cacheService.getJson(anyString(), eq(InspirationDiscoveryPreviewSnapshot.class)))
                .thenReturn(Optional.empty());
        when(sourceFetchService.fetchResult(any(), eq(12)))
                .thenReturn(fetchResult(List.of(fetchedItem("实时摘要"))));
        when(subscriptionQueryService.toPreviewVO(eq(context), any())).thenReturn(previewVO("实时样本"));

        service().preview(context, 501L, 6);

        ArgumentCaptor<InspirationSubscriptionItemRow> rowCaptor =
                ArgumentCaptor.forClass(InspirationSubscriptionItemRow.class);
        verify(subscriptionQueryService).toPreviewVO(eq(context), rowCaptor.capture());
        assertThat(rowCaptor.getValue().getContentAvailable()).isFalse();
    }

    @Test
    void adapterChannelUsesBuiltinAdapter() {
        WorkspaceRequestContext context = context();
        TbInspirationChannel channel = channel("adapter");
        channel.setAdapterCode("rss_hotlist_adapter");
        prepareCatalog(context, channel);
        when(subscriptionQueryService.previewChannel(context, 501L, 6)).thenReturn(List.of());
        when(cacheService.queryHash(any())).thenReturn("cfg");
        when(cacheService.getJson(anyString(), eq(InspirationDiscoveryPreviewSnapshot.class)))
                .thenReturn(Optional.empty());
        when(builtinAdapterService.supports("rss_hotlist_adapter")).thenReturn(true);
        when(builtinAdapterService.fetchResult(eq("rss_hotlist_adapter"), any(), eq(12)))
                .thenReturn(fetchResult(List.of(fetchedItem())));
        when(subscriptionQueryService.toPreviewVO(eq(context), any())).thenReturn(previewVO("adapter"));

        service().preview(context, 501L, 6);

        verify(builtinAdapterService).fetchResult(eq("rss_hotlist_adapter"), any(), eq(12));
        verify(sourceFetchService, never()).fetchResult(any(), anyInt());
    }

    @Test
    void emptyLiveFetchReturnsExplicitBusinessError() {
        WorkspaceRequestContext context = context();
        prepareCatalog(context, channel("rss"));
        when(subscriptionQueryService.previewChannel(context, 501L, 6)).thenReturn(List.of());
        when(cacheService.queryHash(any())).thenReturn("cfg");
        when(cacheService.getJson(anyString(), eq(InspirationDiscoveryPreviewSnapshot.class)))
                .thenReturn(Optional.empty());
        when(sourceFetchService.fetchResult(any(), eq(12))).thenReturn(fetchResult(List.of()));

        assertThatThrownBy(() -> service().preview(context, 501L, 6))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("没有返回可用数据");
        verify(cacheService, never()).setJson(anyString(), any(), any());
    }

    @Test
    void upstreamServiceUnavailableReturnsPreviewBusinessError() {
        WorkspaceRequestContext context = context();
        prepareCatalog(context, channel("rss"));
        when(subscriptionQueryService.previewChannel(context, 501L, 6)).thenReturn(List.of());
        when(cacheService.queryHash(any())).thenReturn("cfg");
        when(cacheService.getJson(anyString(), eq(InspirationDiscoveryPreviewSnapshot.class)))
                .thenReturn(Optional.empty());
        when(sourceFetchService.fetchResult(any(), eq(12))).thenThrow(new HotspotFetchEvidenceException(
                new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED),
                new HotspotFailureEvidencePayload(new byte[0], ""),
                503
        ));

        assertThatThrownBy(() -> service().preview(context, 501L, 6))
                .isInstanceOf(BusinessException.class)
                .hasMessage("频道上游服务暂时不可用，请稍后重试");
        verify(cacheService, never()).setJson(anyString(), any(), any());
    }

    @Test
    void maintenanceChannelCannotTriggerLivePreview() {
        WorkspaceRequestContext context = context();
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        TbInspirationChannel channel = channel("rss");
        channel.setManualRequired(true);
        when(channelMapper.selectById(501L)).thenReturn(channel);

        assertThatThrownBy(() -> service().preview(context, 501L, 6))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("维护中");
        verifyNoInteractions(sourceFetchService, builtinAdapterService);
    }

    private InspirationDiscoveryPreviewService service() {
        return new InspirationDiscoveryPreviewService(
                subscriptionQueryService,
                channelMapper,
                platformMapper,
                sourceFetchService,
                builtinAdapterService,
                cacheService,
                new InspirationMediaCodec(),
                workspaceService
        );
    }

    private void prepareCatalog(WorkspaceRequestContext context, TbInspirationChannel channel) {
        when(workspaceService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(channelMapper.selectById(501L)).thenReturn(channel);
        when(platformMapper.selectById(101L)).thenReturn(platform());
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .build();
    }

    private TbInspirationChannel channel(String collectMode) {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(501L);
        channel.setPlatformId(101L);
        channel.setSourceScope("system");
        channel.setSourceKind("rss");
        channel.setChannelKey("example-feed");
        channel.setChannelName("示例订阅");
        channel.setSubscriptionEnabled(true);
        channel.setSubscriptionCatalogVisible(true);
        channel.setFollowable(true);
        channel.setEntryType("executable_channel");
        channel.setLifecycleStatus("active");
        channel.setConfigStatus("ready");
        channel.setComplianceStatus("allowed");
        channel.setManualRequired(false);
        channel.setCollectMode(collectMode);
        channel.setHomeUrl("https://example.com");
        channel.setConfigHash("config-v1");
        channel.setConfigJson("{\"requestConfig\":{\"feedUrl\":\"https://example.com/feed.xml\"},"
                + "\"platformKey\":\"example\",\"collectionMode\":\"subscription\"}");
        channel.setRecommendedInspirationType("image");
        channel.setHotlistEnabled(false);
        return channel;
    }

    private TbInspirationPlatform platform() {
        TbInspirationPlatform platform = new TbInspirationPlatform();
        platform.setId(101L);
        platform.setPlatformKey("example");
        platform.setPlatformName("示例平台");
        platform.setLogoSourceUrl("https://example.com/logo.png");
        platform.setLifecycleStatus("active");
        return platform;
    }

    private InspirationSubscriptionItemVO previewVO(String title) {
        return InspirationSubscriptionItemVO.builder()
                .channelId(501L)
                .channelKey("example-feed")
                .channelName("示例订阅")
                .inspirationType("image")
                .title(title)
                .build();
    }

    private InspirationDiscoveryPreviewSnapshot snapshot() {
        return new InspirationDiscoveryPreviewSnapshot(
                "2026-07-29T03:00:00Z",
                List.of(new InspirationDiscoveryPreviewSnapshot.Item(
                        "缓存样本",
                        "摘要",
                        "作者",
                        "zh-CN",
                        "https://example.com/cached",
                        "https://example.com/cached",
                        "https://example.com/cached.jpg",
                        "feed",
                        "2026-07-29T02:00:00Z",
                        "",
                        "2026-07-29T03:00:00Z",
                        true,
                        "",
                        0D,
                        "{}",
                        false,
                        List.of()
                ))
        );
    }

    private HotspotFetchResult fetchResult(List<HotspotFetchedItem> items) {
        return new HotspotFetchResult(
                "example-feed",
                "示例订阅",
                "2026-07-29T03:00:00Z",
                items,
                false,
                false,
                "",
                "",
                "",
                "",
                "{}"
        );
    }

    private HotspotFetchedItem fetchedItem() {
        return fetchedItem("<p>正文</p>");
    }

    private HotspotFetchedItem fetchedItem(String contentBody) {
        return new HotspotFetchedItem(
                "实时预览",
                "示例订阅",
                "example",
                "example-feed",
                "example-feed",
                "subscription",
                "",
                "global",
                "zh-CN",
                "image",
                "item-1",
                "https://example.com/post/1",
                "https://example.com/post/1",
                "https://example.com/post/1",
                "https://example.com/post/1",
                "https://example.com/cover.jpg",
                "feed",
                1D,
                "",
                0D,
                0D,
                HotspotFetchedItem.HEAT_SIGNAL_MISSING_METRIC,
                0D,
                "实时摘要",
                "2026-07-29T02:00:00Z",
                "",
                "feed",
                "second",
                1D,
                "2026-07-29T03:00:00Z",
                "2026-07-29T03:00:00Z",
                "UTC",
                false,
                "item-1",
                0,
                0D,
                0,
                "",
                "unknown",
                "",
                0D,
                "{}",
                "作者",
                "",
                "{}",
                "{}",
                "digest",
                "html",
                contentBody,
                "2026-07-29T02:30:00Z",
                List.of(new HotspotSourceAuthorDTO("作者", "", "")),
                List.of(new HotspotSourceMediaDTO(
                        "image",
                        "https://example.com/cover.jpg",
                        "feed",
                        "image/jpeg",
                        "",
                        0L,
                        0L,
                        1200,
                        800
                )),
                HotspotFetchedItem.SOURCE_LIFECYCLE_ACTIVE
        );
    }
}
