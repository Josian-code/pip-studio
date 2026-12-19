package com.pip.studio.module.inspiration.service.subscription;

import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationSubscriptionDetailRow;
import com.pip.studio.module.inspiration.model.dto.InspirationSubscriptionItemRow;
import com.pip.studio.module.inspiration.model.form.InspirationSubscriptionListForm;
import com.pip.studio.module.inspiration.model.form.InspirationImageMediaListForm;
import com.pip.studio.module.inspiration.model.vo.InspirationImageMediaPageVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionDetailVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionItemVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionPageVO;
import com.pip.studio.module.material.service.ObjectStorageService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotViewedSourcePriorityService;
import com.pip.studio.module.inspiration.service.content.InspirationMediaCodec;
import com.pip.studio.module.inspiration.service.content.MediaPlaybackResolver;
import com.pip.studio.module.inspiration.service.content.MediaMetadataEnrichmentService;
import com.pip.studio.module.external.hotspot.MediaStreamClient;
import com.pip.studio.module.external.hotspot.OfficialOEmbedClient;
import com.pip.studio.module.inspiration.service.ops.InspirationExpiredItemMarkerService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationSubscriptionQueryServiceTest {

    @Mock
    private TbInspirationChannelItemMapper channelItemMapper;

    @Mock
    private WorkspaceService workspaceService;
    @Mock
    private ObjectStorageService objectStorageService;
    @Mock
    private HotspotViewedSourcePriorityService viewedSourcePriorityService;
    @Mock
    private InspirationExpiredItemMarkerService expiredItemMarkerService;

    @Test
    void listUsesLimitPlusOneAndReturnsStableNextCursor() {
        WorkspaceRequestContext context = context();
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelItemMapper.listSubscriptionTimeline(
                eq(10L),
                eq(20L),
                eq(301L),
                eq(101L),
                eq("image"),
                eq("agent"),
                any(),
                any(),
                eq(3), eq(false)
        )).thenReturn(List.of(
                row(9003L, LocalDateTime.of(2026, 7, 11, 12, 3), "A"),
                row(9002L, LocalDateTime.of(2026, 7, 11, 12, 2), "B"),
                row(9001L, LocalDateTime.of(2026, 7, 11, 12, 1), "C")
        ));
        InspirationSubscriptionListForm form = new InspirationSubscriptionListForm();
        form.setChannelId(301L);
        form.setPlatformId(101L);
        form.setInspirationType("image");
        form.setKeyword("agent");
        form.setLimit(2);

        InspirationSubscriptionPageVO result = service().list(context, form);

        assertThat(result.getItems()).hasSize(2);
        assertThat(result.getHasMore()).isTrue();
        assertThat(result.getNextCursorItemId()).isEqualTo(9002L);
        assertThat(result.getNextCursorFeedTime()).isEqualTo("2026-07-11T12:02");
        assertThat(result.getItems().getFirst())
                .extracting(
                        "itemId",
                        "channelId",
                        "inspirationType",
                        "title",
                        "platformLogoSourceUrl",
                        "industryJson",
                        "heatAvailable",
                        "rawHeatValue",
                        "metricJson",
                        "sourceUpdatedTime",
                        "lastSeenTime",
                        "unread"
                )
                .containsExactly(
                        9003L,
                        301L,
                        "image",
                        "A",
                        "https://assets.example/platform.svg",
                        "[{\"key\":\"design\",\"label\":\"设计\"}]",
                        true,
                        new BigDecimal("12800"),
                        "{\"views\":12800}",
                        LocalDateTime.of(2026, 7, 11, 13, 3),
                        LocalDateTime.of(2026, 7, 11, 14, 3),
                        true
                );
        verify(channelItemMapper).listSubscriptionTimeline(
                10L,
                20L,
                301L,
                101L,
                "image",
                "agent",
                null,
                null,
                3, false
        );
    }

    @Test
    void detailLoadsDatabaseBodyAfterReadableScopeQuery() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = detailRow();
        row.setInspirationType("article");
        row.setContentBody("<p>clean body</p>");
        when(channelItemMapper.selectReadableSubscriptionDetail(10L, 20L, 9003L)).thenReturn(row);

        InspirationSubscriptionDetailVO result = service().detail(context(), 9003L);

        assertThat(result)
                .extracting("itemId", "channelId", "contentFormat", "contentBody", "contentStatus", "contentSource", "unread")
                .containsExactly(9003L, 301L, "html", "<p>clean body</p>", "ready", "feed-content", true);
        verify(channelItemMapper).selectReadableSubscriptionDetail(10L, 20L, 9003L);
    }

    @Test
    void subscriptionImageDetailKeepsEveryStoredFeedImage() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = detailRow();
        row.setTitle("街拍中国精选");
        row.setSummary("街拍不仅是一种记录，更是一种观点表达。");
        row.setContentBody("<script>alert('unsafe')</script><p>街拍不仅是一种记录，更是一种观点表达。</p>"
                + java.util.stream.IntStream.rangeClosed(1, 10)
                .mapToObj(index -> "<img src='https://img.example.com/" + index + ".jpg'>")
                .collect(java.util.stream.Collectors.joining()));
        row.setMediaJson("""
                {"schemaVersion":2,"items":[
                  {"mediaKey":"m_1","type":"image","sourceUrl":"https://img.example.com/1.jpg"}
                ]}
                """);
        row.setMetaJson("""
                {"contentEvidence":{"status":"ready","source":"feed-content","contentSource":"description"}}
                """);
        when(channelItemMapper.selectReadableSubscriptionDetail(10L, 20L, 9003L)).thenReturn(row);

        InspirationSubscriptionDetailVO result = service().detail(context(), 9003L);

        assertThat(Jsoup.parseBodyFragment(result.getContentBody()).select("img")).hasSize(10);
        assertThat(result.getContentBody()).doesNotContain("script", "alert", "unsafe");
    }

    @Test
    void hotspotSourceDetailUsesTheSameTypedReaderWithoutAUserFollow() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = detailRow();
        row.setSourceKind("html");
        row.setCollectMode("html");
        row.setContentBody("<p>hotspot source body</p>");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 9003L)).thenReturn(row);

        InspirationSubscriptionDetailVO result = service().hotspotSourceDetail(context(), 101L, 9003L);

        assertThat(result)
                .extracting("itemId", "channelId", "contentFormat", "contentBody")
                .containsExactly(9003L, 301L, "html", "<p>hotspot source body</p>");
        verify(channelItemMapper).selectHotspotSourceDetail(101L, 9003L);
    }

    @Test
    void hotspotArticleUsesSanitizedFeedContentWithoutRequiringPageExtractor() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = detailRow();
        row.setInspirationType("article");
        row.setSourceKind("rss");
        row.setCollectMode("adapter");
        row.setContentBody("<nav>导航</nav><main><p>正文</p><aside>推荐</aside></main>");
        row.setContentSizeBytes(128L);
        row.setMetaJson("{\"contentEvidence\":{\"status\":\"failed\"}}");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 9003L)).thenReturn(row);

        InspirationSubscriptionDetailVO result = service().hotspotSourceDetail(context(), 101L, 9003L);

        assertThat(result.getContentBody())
                .contains("正文")
                .doesNotContain("导航", "推荐");
        assertThat(result)
                .extracting("contentStatus", "contentSource", "contentQuality")
                .containsExactly("ready", "feed-content", BigDecimal.ONE);
    }

    @Test
    void hotspotRssArticleWithOnlySummaryWaitsForPageContentInsteadOfPretendingItIsReadable() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = detailRow();
        row.setInspirationType("article");
        row.setSourceKind("rss");
        row.setCollectMode("adapter");
        row.setTitle("AP News 标题");
        row.setSummary("Feed 只提供了简短摘要。");
        row.setContentBody("");
        row.setContentStorageKey("");
        row.setMetaJson("{}");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 9003L)).thenReturn(row);

        InspirationSubscriptionDetailVO result = service().hotspotSourceDetail(context(), 101L, 9003L);

        assertThat(result)
                .extracting("contentBody", "contentFormat", "contentStatus", "contentSource")
                .containsExactly("", "none", "unavailable", "feed-summary");
    }

    @Test
    void hotlistRssUsesReadyPageExtractionEvidenceAfterFallbackCompletes() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = detailRow();
        row.setInspirationType("article");
        row.setSourceKind("rss");
        row.setCollectMode("adapter");
        row.setTitle("PubMed 标题");
        row.setSummary("Feed 摘要");
        row.setContentBody("<article><p>网页补齐后的完整论文摘要与研究结论。</p></article>");
        row.setMetaJson("{\"contentEvidence\":{\"status\":\"ready\",\"source\":\"page-browser\",\"quality\":0.92}}");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 9003L)).thenReturn(row);

        InspirationSubscriptionDetailVO result = service().hotspotSourceDetail(context(), 101L, 9003L);

        assertThat(result)
                .extracting("contentStatus", "contentSource", "contentQuality")
                .containsExactly("ready", "page-browser", new BigDecimal("0.92"));
        assertThat(result.getContentBody()).contains("研究结论");
    }

    @Test
    void hotspotArticleReturnsOnlyBodyWithoutRepeatedMetadataOrCover() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = detailRow();
        row.setInspirationType("article");
        row.setSourceKind("html");
        row.setCollectMode("html");
        row.setTitle("热点标题");
        row.setSummary("热点副标题");
        row.setAuthor("来源账号");
        row.setCoverSourceUrl("https://cdn.example.com/cover.jpg");
        row.setContentBody("""
                <article>
                  <h1>热点标题</h1>
                  <p>热点副标题</p>
                  <img src="https://cdn.example.com/cover.jpg">
                  <p>这是原始页面中真正需要展示的正文内容。</p>
                </article>
                """);
        row.setMetaJson("{\"contentEvidence\":{\"status\":\"ready\",\"source\":\"page-readability\"}}");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 9003L)).thenReturn(row);

        InspirationSubscriptionDetailVO result = service().hotspotSourceDetail(context(), 101L, 9003L);

        assertThat(result.getContentBody())
                .contains("真正需要展示的正文内容")
                .doesNotContain("热点标题", "热点副标题", "cover.jpg");
        assertThat(result.getContentStatus()).isEqualTo("ready");
    }

    @Test
    void hotspotArticleDoesNotTreatCoverOnlyHtmlAsReadableContent() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = detailRow();
        row.setInspirationType("article");
        row.setSourceKind("html");
        row.setCollectMode("html");
        row.setTitle("只有封面的热点");
        row.setCoverSourceUrl("https://cdn.example.com/cover.jpg");
        row.setContentBody("<figure><img src='https://cdn.example.com/cover.jpg'></figure>");
        row.setMetaJson("{\"contentEvidence\":{\"status\":\"ready\",\"source\":\"page-readability\"}}");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 9003L)).thenReturn(row);

        InspirationSubscriptionDetailVO result = service().hotspotSourceDetail(context(), 101L, 9003L);

        assertThat(result)
                .extracting("contentBody", "contentFormat", "contentSizeBytes", "contentStatus")
                .containsExactly("", "none", 0L, "unavailable");
    }

    @Test
    void zhihuHotspotUsesMeaningfulFeedSummaryAsReadableBody() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = detailRow();
        row.setInspirationType("social");
        row.setSourceKind("adapter");
        row.setCollectMode("adapter");
        row.setPlatformKey("zhihu");
        row.setTitle("知乎问题");
        row.setSummary("这是知乎热榜直接提供的完整问题背景和说明，可以站内阅读。");
        row.setContentBody("");
        row.setContentSizeBytes(0L);
        row.setMetaJson("{\"contentEvidence\":{\"status\":\"failed\"}}");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 9003L)).thenReturn(row);

        InspirationSubscriptionDetailVO result = service().hotspotSourceDetail(context(), 101L, 9003L);

        assertThat(result)
                .extracting("contentBody", "contentFormat", "contentStatus", "contentSource", "contentQuality")
                .containsExactly(
                        "这是知乎热榜直接提供的完整问题背景和说明，可以站内阅读。",
                        "text",
                        "ready",
                        "feed-summary",
                        BigDecimal.ONE
                );
    }

    @Test
    void hotspotArticleRejectsMetricOnlyPseudoContent() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = detailRow();
        row.setInspirationType("article");
        row.setSourceKind("json");
        row.setCollectMode("json");
        row.setTitle("公众号文章");
        row.setSummary("10.0万");
        row.setContentBody("10.0万");
        row.setContentSizeBytes(7L);
        row.setMetaJson("{}");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 9003L)).thenReturn(row);

        InspirationSubscriptionDetailVO result = service().hotspotSourceDetail(context(), 101L, 9003L);

        assertThat(result)
                .extracting("contentBody", "contentFormat", "contentSizeBytes", "contentStatus")
                .containsExactly("", "none", 0L, "unavailable");
    }

    @Test
    void hotspotArticleExposesReadabilityContent() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = detailRow();
        row.setInspirationType("article");
        row.setSourceKind("html");
        row.setCollectMode("html");
        row.setContentBody("<p>清洗后的网页正文</p>");
        row.setContentSizeBytes(36L);
        row.setMetaJson("{\"contentEvidence\":{\"status\":\"ready\",\"source\":\"page-readability\",\"quality\":0.9}}");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 9003L)).thenReturn(row);

        InspirationSubscriptionDetailVO result = service().hotspotSourceDetail(context(), 101L, 9003L);

        assertThat(result)
                .extracting("contentBody", "contentStatus", "contentSource", "contentQuality")
                .containsExactly("<p>清洗后的网页正文</p>", "ready", "page-readability", new BigDecimal("0.9"));
    }

    @Test
    void videoListAndDetailDeriveEmbeddedPlaybackFromEntryPage() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        String pageUrl = "https://www.bilibili.com/video/BV1RANn6bEAW";
        String coverUrl = "https://i1.hdslb.com/bfs/archive/poster.jpg";
        String mediaJson = """
                {"schemaVersion":2,"items":[{
                  "mediaKey":"m_cover","type":"image","sourceUrl":"%s",
                  "posterUrl":"%s","pageUrl":"%s"
                }]}
                """.formatted(coverUrl, coverUrl, pageUrl);
        InspirationSubscriptionItemRow item = row(
                9003L,
                LocalDateTime.of(2026, 7, 23, 8, 0),
                "B站视频"
        );
        item.setInspirationType("video");
        item.setSourceUrl(pageUrl);
        item.setCanonicalUrl(pageUrl);
        item.setCoverSourceUrl(coverUrl);
        item.setMediaJson(mediaJson);
        when(channelItemMapper.listSubscriptionTimeline(
                10L, 20L, null, null, "video", "", null, null, 31, false
        )).thenReturn(List.of(item));
        InspirationSubscriptionListForm form = new InspirationSubscriptionListForm();
        form.setInspirationType("video");

        InspirationSubscriptionItemVO listItem = service().list(context(), form).getItems().getFirst();

        assertThat(listItem.getMediaPreview()).singleElement().satisfies(media -> {
            assertThat(media.getType()).isEqualTo("video");
            assertThat(media.getPlaybackMode()).isEqualTo("embed");
            assertThat(media.getPlaybackAvailable()).isTrue();
            assertThat(media.getPlaybackUrl()).contains("player.bilibili.com", "muted=true");
        });

        InspirationSubscriptionDetailRow detail = detailRow();
        detail.setInspirationType("video");
        detail.setSourceUrl(pageUrl);
        detail.setCanonicalUrl(pageUrl);
        detail.setCoverSourceUrl(coverUrl);
        detail.setMediaJson(mediaJson);
        when(channelItemMapper.selectReadableSubscriptionDetail(10L, 20L, 9003L)).thenReturn(detail);

        InspirationSubscriptionDetailVO detailResult = service().detail(context(), 9003L);

        assertThat(detailResult.getMedia())
                .filteredOn(media -> "video".equals(media.getType()))
                .singleElement()
                .satisfies(media -> {
                    assertThat(media.getPlaybackMode()).isEqualTo("embed");
                    assertThat(media.getPlaybackAvailable()).isTrue();
                    assertThat(media.getPlaybackUrl()).contains("player.bilibili.com", "muted=true");
                });
    }

    @Test
    void bilibiliHotspotVideoIsReadableWithoutTextBody() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        String pageUrl = "https://www.bilibili.com/video/BV1RANn6bEAW";
        String coverUrl = "https://i1.hdslb.com/bfs/archive/poster.jpg";
        InspirationSubscriptionDetailRow row = detailRow();
        row.setInspirationType("video");
        row.setSourceKind("adapter");
        row.setCollectMode("adapter");
        row.setPlatformKey("bilibili");
        row.setPlatformName("哔哩哔哩");
        row.setTitle("B站热门视频");
        row.setSummary("视频简介");
        row.setContentBody("");
        row.setContentFormat("none");
        row.setSourceUrl(pageUrl);
        row.setCanonicalUrl(pageUrl);
        row.setCoverSourceUrl(coverUrl);
        row.setMediaJson(("""
                {"schemaVersion":2,"items":[{
                  "mediaKey":"m_cover","type":"image","sourceUrl":"%s",
                  "posterUrl":"%s","pageUrl":"%s"
                }]}
                """).formatted(coverUrl, coverUrl, pageUrl));
        row.setMetaJson("{\"contentEvidence\":{\"status\":\"failed\"}}");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 9003L)).thenReturn(row);

        InspirationSubscriptionDetailVO result = service().hotspotSourceDetail(context(), 101L, 9003L);

        assertThat(result)
                .extracting("contentBody", "contentFormat", "contentStatus", "contentSource")
                .containsExactly("", "none", "ready", "feed-media");
        assertThat(result.getMedia())
                .filteredOn(media -> "video".equals(media.getType()))
                .singleElement()
                .satisfies(media -> {
                    assertThat(media.getPlaybackAvailable()).isTrue();
                    assertThat(media.getPlaybackMode()).isEqualTo("embed");
                    assertThat(media.getPlaybackUrl()).contains("player.bilibili.com");
                });
    }

    @Test
    void previewChannelReturnsRecentPublicSamplesWithoutCreatingFollowState() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelItemMapper.listDiscoveryChannelPreview(301L, 6)).thenReturn(List.of(
                row(9003L, LocalDateTime.of(2026, 7, 11, 12, 3), "预览内容")
        ));

        List<InspirationSubscriptionItemVO> result = service().previewChannel(context(), 301L, 6);

        assertThat(result).singleElement()
                .extracting("itemId", "channelId", "title")
                .containsExactly(9003L, 301L, "预览内容");
        verify(channelItemMapper).listDiscoveryChannelPreview(301L, 6);
    }

    @Test
    void channelFirstPageRequestsBoundedViewingPriority() {
        WorkspaceRequestContext context = context();
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelItemMapper.listSubscriptionTimeline(
                eq(10L),
                eq(20L),
                eq(301L),
                any(),
                eq(""),
                eq(""),
                any(),
                any(),
                eq(31), eq(false)
        )).thenReturn(List.of());
        InspirationSubscriptionListForm form = new InspirationSubscriptionListForm();
        form.setChannelId(301L);
        InspirationSubscriptionQueryService service = service();

        service.listChannel(context, form);

        verify(viewedSourcePriorityService).prioritize(context, 301L);
    }

    @Test
    void detailReadsPrivateLargeBodyThroughWorkspaceBoundStorage() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = detailRow();
        row.setItemWorkspaceId(10L);
        row.setContentBody("");
        row.setContentStorageKey("pipfile/10/inspiration/2026/07/12/body.html");
        when(channelItemMapper.selectReadableSubscriptionDetail(10L, 20L, 9003L)).thenReturn(row);
        when(objectStorageService.readUtf8Text(
                eq(10L),
                eq("pipfile/10/inspiration/2026/07/12/body.html"),
                eq(5L * 1024L * 1024L)
        )).thenReturn("<p>stored body</p>");
        when(objectStorageService.resolvePublicReferences(10L, "<p>stored body</p>"))
                .thenReturn("<p>stored body</p>");

        InspirationSubscriptionDetailVO result = service().detail(context(), 9003L);

        assertThat(result.getContentBody()).isEqualTo("<p>stored body</p>");
    }

    @Test
    void detailRejectsUnknownOrUnreadableItem() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelItemMapper.selectReadableSubscriptionDetail(10L, 20L, 9999L)).thenReturn(null);

        assertThatThrownBy(() -> service().detail(context(), 9999L))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void detailReturnsEmptyContentStateForKnownRetentionMarker() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelItemMapper.selectReadableSubscriptionDetail(10L, 20L, 7001L)).thenReturn(null);
        when(expiredItemMarkerService.isExpired(7001L)).thenReturn(true);
        InspirationSubscriptionQueryService service = service();

        InspirationSubscriptionDetailVO result = service.detail(context(), 7001L);

        assertThat(result)
                .extracting("itemId", "contentStatus", "title")
                .containsExactly(7001L, "unavailable", "内容已过期");
    }

    @Test
    void imageMediaCursorContinuesInsideTheSameItemWithoutDuplicates() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        LocalDateTime feedTime = LocalDateTime.of(2026, 7, 11, 12, 3);
        InspirationSubscriptionItemRow item = row(9003L, feedTime, "双图条目");
        item.setMediaJson("""
                {"schemaVersion":2,"items":[
                  {"mediaKey":"m_a","type":"image","sourceUrl":"https://img.example/a.jpg"},
                  {"mediaKey":"m_b","type":"image","sourceUrl":"https://img.example/b.jpg"}
                ]}
                """);
        when(channelItemMapper.listSubscriptionTimeline(
                10L, 20L, 301L, null, "image", "", null, null, 40, false
        )).thenReturn(List.of(item));
        InspirationImageMediaListForm firstForm = new InspirationImageMediaListForm();
        firstForm.setChannelId(301L);
        firstForm.setLimit(1);

        InspirationImageMediaPageVO first = service().listImageMedia(context(), firstForm);

        assertThat(first.getItems()).singleElement()
                .extracting(value -> value.getMedia().getMediaKey())
                .isEqualTo("m_a");
        assertThat(first.getHasMore()).isTrue();
        assertThat(first.getNextCursorMediaKey()).isEqualTo("m_a");

        InspirationSubscriptionDetailRow cursorRow = detailRow();
        cursorRow.setItemId(9003L);
        cursorRow.setFeedTime(feedTime);
        cursorRow.setMediaJson(item.getMediaJson());
        when(channelItemMapper.selectReadableSubscriptionDetail(10L, 20L, 9003L)).thenReturn(cursorRow);
        when(channelItemMapper.listSubscriptionTimeline(
                10L, 20L, 301L, null, "image", "", feedTime, 9003L, 40, false
        )).thenReturn(List.of());
        InspirationImageMediaListForm secondForm = new InspirationImageMediaListForm();
        secondForm.setChannelId(301L);
        secondForm.setLimit(1);
        secondForm.setCursorFeedTime(first.getNextCursorFeedTime());
        secondForm.setCursorItemId(first.getNextCursorItemId());
        secondForm.setCursorMediaKey(first.getNextCursorMediaKey());

        InspirationImageMediaPageVO second = service().listImageMedia(context(), secondForm);

        assertThat(second.getItems()).singleElement()
                .extracting(value -> value.getMedia().getMediaKey())
                .isEqualTo("m_b");
        assertThat(second.getHasMore()).isFalse();
    }

    @Test
    void imageMediaReturnsScannedCursorWhenBoundedCandidateWindowContainsNoImages() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        LocalDateTime newest = LocalDateTime.of(2026, 7, 22, 12, 0);
        AtomicInteger batch = new AtomicInteger();
        when(channelItemMapper.listSubscriptionTimeline(
                eq(10L),
                eq(20L),
                eq(301L),
                eq(null),
                eq("image"),
                eq(""),
                nullable(LocalDateTime.class),
                nullable(Long.class),
                eq(40), eq(false)
        )).thenAnswer(invocation -> {
            int batchIndex = batch.getAndIncrement();
            return java.util.stream.IntStream.range(0, 40)
                    .mapToObj(index -> {
                        long offset = (long) batchIndex * 40L + index;
                        return row(20_000L - offset, newest.minusMinutes(offset), "无图条目");
                    })
                    .toList();
        });
        InspirationImageMediaListForm form = new InspirationImageMediaListForm();
        form.setChannelId(301L);
        form.setLimit(30);

        InspirationImageMediaPageVO result = service().listImageMedia(context(), form);

        assertThat(result.getItems()).isEmpty();
        assertThat(result.getHasMore()).isTrue();
        assertThat(result.getNextCursorItemId()).isEqualTo(19_521L);
        assertThat(result.getNextCursorFeedTime()).isEqualTo(newest.minusMinutes(479).toString());
        assertThat(result.getNextCursorMediaKey()).isEmpty();
        assertThat(batch).hasValue(12);
    }

    @Test
    void playbackReadsQuotedMediaAndRejectsUnknownKeysOrRevokedMembership() {
        var row = detailRow();
        row.setInspirationType("social");
        row.setMetaJson("""
                {"socialContext":{"quotedPost":{"media":[{"type":"video",
                "sourceUrl":"https://video.twimg.com/quote.mp4"}]}}}
                """);
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelItemMapper.selectReadableSubscriptionDetail(10L, 20L, 9003L)).thenReturn(row);
        String key = new InspirationMediaCodec().decode(
                "[{\"type\":\"video\",\"sourceUrl\":\"https://video.twimg.com/quote.mp4\"}]", "", "").getFirst().mediaKey();
        assertThat(service().playback(context(), 9003L, key).getSourceUrl()).isEqualTo("https://video.twimg.com/quote.mp4");
        assertThatThrownBy(() -> service().playback(context(), 9003L, "wrong-key")).isInstanceOf(BusinessException.class);
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(false);
        assertThatThrownBy(() -> service().playback(context(), 9003L, key)).isInstanceOf(BusinessException.class);
    }

    @Test
    void detailAndAuthorizedPlaybackResolveTheSameDiscoveredVideoFormat() {
        var row = detailRow();
        String page = "https://x.com/account/status/55";
        String high = "https://video.twimg.com/amplify_video/32/vid/avc1/1280x720/high.mp4";
        String low = high.replace("1280x720/high", "640x360/low");
        row.setInspirationType("video");
        row.setCanonicalUrl(page);
        row.setMediaJson("[{\"type\":\"video\",\"mediaKey\":\"registered\",\"sourceUrl\":\"" + high + "\"}]");
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelItemMapper.selectReadableSubscriptionDetail(10L, 20L, 9003L)).thenReturn(row);
        var client = mock(MediaStreamClient.class);
        when(client.videoFormats(page, high)).thenReturn(List.of(
                new MediaStreamClient.VideoFormat("amplify_video/32", high, 1280, 720),
                new MediaStreamClient.VideoFormat("amplify_video/32", low, 640, 360)));
        var queries = service(new MediaMetadataEnrichmentService(mock(OfficialOEmbedClient.class), client));
        assertThat(queries.playback(context(), 9003L, "registered").getSourceUrl()).isEqualTo(high);
        verifyNoInteractions(client);
        var media = queries.detail(context(), 9003L).getMedia();
        assertThat(media).hasSize(2);
        var selected = media.getLast();
        assertThat(selected.getPlaybackMode()).isEqualTo("direct");
        assertThat(queries.playback(context(), 9003L, selected.getMediaKey()).getSourceUrl()).isEqualTo(low);
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(false);
        assertThatThrownBy(() -> queries.playback(context(), 9003L, selected.getMediaKey()))
                .isInstanceOf(BusinessException.class);
    }

    private InspirationSubscriptionQueryService service() {
        return service(null);
    }

    private InspirationSubscriptionQueryService service(MediaMetadataEnrichmentService enrichment) {
        InspirationMediaCodec mediaCodec = new InspirationMediaCodec();
        MediaPlaybackResolver playbackResolver = new MediaPlaybackResolver();
        return new InspirationSubscriptionQueryService(
                channelItemMapper,
                workspaceService,
                objectStorageService,
                new InspirationSubscriptionReadModelAssembler(
                        objectStorageService,
                        mediaCodec,
                        playbackResolver
                ),
                viewedSourcePriorityService,
                mediaCodec,
                playbackResolver,
                enrichment,
                expiredItemMarkerService
        );
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .build();
    }

    private InspirationSubscriptionItemRow row(Long id, LocalDateTime feedTime, String title) {
        InspirationSubscriptionItemRow row = new InspirationSubscriptionItemRow();
        row.setItemId(id);
        row.setChannelId(301L);
        row.setChannelKey("design-feed");
        row.setChannelName("Design Feed");
        row.setInspirationType("image");
        row.setPlatformLogoSourceUrl("https://assets.example/platform.svg");
        row.setTitle(title);
        row.setSummary("");
        row.setAuthor("");
        row.setContentLanguage("zh-CN");
        row.setSourceUrl("https://example.com/" + id);
        row.setCanonicalUrl("");
        row.setCoverSourceUrl("");
        row.setCoverStorageKey("");
        row.setMediaJson("[]");
        row.setIndustryJson("[{\"key\":\"design\",\"label\":\"设计\"}]");
        row.setHeatAvailable(true);
        row.setRawHeatValue(new BigDecimal("12800"));
        row.setMetricJson("{\"views\":12800}");
        row.setSourceUpdatedTime(feedTime.plusHours(1));
        row.setFeedTime(feedTime);
        row.setLastSeenTime(feedTime.plusHours(2));
        row.setUnread(true);
        return row;
    }

    private InspirationSubscriptionDetailRow detailRow() {
        InspirationSubscriptionDetailRow row = new InspirationSubscriptionDetailRow();
        row.setItemId(9003L);
        row.setChannelId(301L);
        row.setChannelKey("design-feed");
        row.setChannelName("Design Feed");
        row.setInspirationType("image");
        row.setPlatformKey("design");
        row.setPlatformName("Design");
        row.setPlatformLogoSourceUrl("https://assets.example/platform.svg");
        row.setTitle("A");
        row.setSummary("summary");
        row.setContentFormat("html");
        row.setContentBody("");
        row.setContentSizeBytes(18L);
        row.setAuthor("author");
        row.setContentLanguage("zh-CN");
        row.setSourceUrl("https://example.com/a");
        row.setCanonicalUrl("https://example.com/a");
        row.setCoverSourceUrl("");
        row.setCoverStorageKey("");
        row.setMediaJson("[]");
        row.setIndustryJson("[{\"key\":\"design\",\"label\":\"设计\"}]");
        row.setHeatAvailable(true);
        row.setRawHeatValue(new BigDecimal("12800"));
        row.setMetricJson("{\"views\":12800}");
        row.setPublishedTime(LocalDateTime.of(2026, 7, 11, 12, 3));
        row.setFeedTime(LocalDateTime.of(2026, 7, 11, 12, 3));
        row.setLastSeenTime(LocalDateTime.of(2026, 7, 11, 14, 3));
        row.setPublishedTimeReliable(true);
        row.setUnread(true);
        return row;
    }
}
