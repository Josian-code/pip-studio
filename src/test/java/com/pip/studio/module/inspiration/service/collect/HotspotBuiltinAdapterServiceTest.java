package com.pip.studio.module.inspiration.service.collect;

import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotFailureEvidenceCandidateDTO;
import com.pip.studio.module.inspiration.support.HotspotTestFixtures;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 内置热点 adapter 路由测试。
 */
class HotspotBuiltinAdapterServiceTest {

    @Test
    void supportsOnlyRegisteredBuiltinAdapters() {
        HotspotBuiltinAdapterService service = new HotspotBuiltinAdapterService(mock(HotspotSourceFetchService.class));

        assertThat(service.supports("douyin_hot")).isTrue();
        assertThat(service.supports(" KUAISHOU_HOT ")).isTrue();
        assertThat(service.supports("xueqiu_hotstock")).isTrue();
        assertThat(service.supports("cls_hot")).isTrue();
        assertThat(service.supports("rss_hotlist_adapter")).isTrue();
        assertThat(service.supports("json_multi_source_adapter")).isTrue();
        assertThat(service.supports("xiaohongshu_hot")).isFalse();
        assertThat(service.supports("")).isFalse();
    }

    @Test
    void routesBuiltinAdapterThroughConfiguredJsonRuntime() {
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        HotspotBuiltinAdapterService service = new HotspotBuiltinAdapterService(fetchService);
        HotspotFetchChannelDTO channel = new HotspotFetchChannelDTO(
                "douyin-hot",
                "抖音热榜",
                "adapter",
                "https://www.douyin.com/",
                "{\"apiUrl\":\"https://www.douyin.com/hot\"}"
        );
        HotspotFetchedItem item = HotspotTestFixtures.sourceItem(
                "测试热点",
                "抖音热榜",
                "https://www.douyin.com/hot/1",
                "",
                1D,
                "",
                "",
                false,
                "",
                0,
                "",
                "{}",
                "",
                "",
                ""
        );
        when(fetchService.fetchResult(any(), eq(5))).thenAnswer(invocation ->
                HotspotFetchResult.success(invocation.getArgument(0), List.of(item), "", false)
        );

        List<HotspotFetchedItem> result = service.fetchResult("douyin_hot", channel, 5).items();

        assertThat(result).containsExactly(item);
        verify(fetchService).fetchResult(
                org.mockito.ArgumentMatchers.argThat(routed ->
                        "json".equals(routed.collectMode())
                                && "douyin-hot".equals(routed.sourceKey())
                                && routed.rawConfigJson().contains("apiUrl")
                ),
                eq(5)
        );
    }

    @Test
    void rejectsUnregisteredAdapterCode() {
        HotspotBuiltinAdapterService service = new HotspotBuiltinAdapterService(mock(HotspotSourceFetchService.class));

        assertThatThrownBy(() -> service.fetchResult("xiaohongshu_hot", new HotspotFetchChannelDTO("xhs"), 5))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("尚未接入");
    }

    @Test
    void convertsExplicitFullSnapshotRssFeedToRankedHotlist() {
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        HotspotBuiltinAdapterService service = new HotspotBuiltinAdapterService(fetchService);
        HotspotFetchChannelDTO channel = rssHotlistChannel();
        HotspotFetchedItem first = HotspotTestFixtures.sourceItem(
                "First",
                "Hacker News",
                "https://news.ycombinator.com/item?id=1",
                "",
                0D,
                "",
                "",
                false,
                "1",
                0,
                "",
                "{}",
                "",
                "",
                "digest-1"
        );
        HotspotFetchedItem second = HotspotTestFixtures.sourceItem(
                "Second",
                "Hacker News",
                "https://news.ycombinator.com/item?id=2",
                "",
                0D,
                "",
                "",
                false,
                "2",
                0,
                "",
                "{}",
                "",
                "",
                "digest-2"
        );
        when(fetchService.fetchResult(any(), eq(30))).thenAnswer(invocation ->
                HotspotFetchResult.success(invocation.getArgument(0), List.of(first, second), "", false)
        );

        HotspotFetchResult result = service.fetchResult("rss_hotlist_adapter", channel, 30);

        assertThat(result.partial()).isFalse();
        assertThat(result.items()).extracting(HotspotFetchedItem::rankNo).containsExactly(1, 2);
        assertThat(result.items()).allMatch(item -> item.rankConfidence() == 1D);
        assertThat(result.items()).allMatch(item ->
                HotspotFetchedItem.HEAT_SIGNAL_RANK_FALLBACK.equals(item.heatSignalType())
        );
        assertThat(result.diagnosticJson()).contains("\"snapshotComplete\":true");
        verify(fetchService).fetchResult(
                org.mockito.ArgumentMatchers.argThat(routed ->
                        "rss".equals(routed.collectMode())
                                && "rss".equals(routed.sourceKind())
                                && routed.hotlistEnabled()
                                && routed.subscriptionEnabled()
                ),
                eq(30)
        );
    }

    @Test
    void movesMetricOnlyRssDescriptionToRawHeat() {
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        HotspotBuiltinAdapterService service = new HotspotBuiltinAdapterService(fetchService);
        HotspotFetchChannelDTO channel = rssHotlistChannel();
        HotspotFetchedItem item = HotspotTestFixtures.sourceItem(
                "微信公众号文章",
                "微信 24h 热文榜",
                "https://mp.weixin.qq.com/s/example",
                "",
                0D,
                "10.0万",
                "",
                false,
                "wechat-1",
                0,
                "",
                "{}",
                "",
                "",
                "digest-wechat-1"
        );
        when(fetchService.fetchResult(any(), eq(30))).thenAnswer(invocation ->
                HotspotFetchResult.success(invocation.getArgument(0), List.of(
                        item,
                        sourceItem("Second", "https://example.com/second", "wechat-2", "")
                ), "", false)
        );

        HotspotFetchedItem result = service.fetchResult("rss_hotlist_adapter", channel, 30).items().getFirst();

        assertThat(result.description()).isEqualTo("微信公众号文章");
        assertThat(result.rawHeatText()).isEqualTo("10.0万");
        assertThat(result.rawHeatValue()).isEqualTo(100_000D);
        assertThat(result.metricType()).isEqualTo("heat");
        assertThat(result.heatSignalType()).isEqualTo(HotspotFetchedItem.HEAT_SIGNAL_REAL_METRIC);
        assertThat(result.contentFormat()).isEqualTo(HotspotFetchedItem.CONTENT_FORMAT_NONE);
        assertThat(result.contentBody()).isEmpty();
    }

    @Test
    void preservesNotModifiedRssHotlistWithoutValidatingEmptySnapshot() {
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        HotspotBuiltinAdapterService service = new HotspotBuiltinAdapterService(fetchService);
        HotspotFetchChannelDTO channel = rssHotlistChannel();
        HotspotFailureEvidenceCandidateDTO evidence = new HotspotFailureEvidenceCandidateDTO(
                "cached".getBytes(StandardCharsets.UTF_8),
                "application/xml"
        );
        HotspotFetchResult notModified = new HotspotFetchResult(
                channel.sourceKey(),
                channel.sourceName(),
                channel.channelId(),
                channel.sourceKind(),
                channel.hotlistEnabled(),
                channel.subscriptionEnabled(),
                channel.inspirationType(),
                "2026-07-21T01:00:00Z",
                List.of(),
                "generic-feed-v1",
                "config-v1",
                "default",
                "{\"requestTimeoutMillis\":3000}",
                "{}",
                false,
                false,
                "",
                "",
                "",
                "digest-304",
                "{\"parser\":\"feed\"}",
                true,
                304,
                0L,
                18L,
                evidence
        );
        when(fetchService.fetchResult(any(), eq(30))).thenReturn(notModified);

        HotspotFetchResult result = service.fetchResult("rss_hotlist_adapter", channel, 30);

        assertThat(result).isSameAs(notModified);
        assertThat(result.notModified()).isTrue();
        assertThat(result.statusCode()).isEqualTo(304);
        assertThat(result.items()).isEmpty();
        assertThat(result.durationMillis()).isEqualTo(18L);
        assertThat(result.failureEvidenceCandidate()).isSameAs(evidence);
    }

    @Test
    void preservesRssHotlistTransportMetadataAfterRankingConversion() {
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        HotspotBuiltinAdapterService service = new HotspotBuiltinAdapterService(fetchService);
        HotspotFetchChannelDTO channel = rssHotlistChannel();
        HotspotFetchedItem first = sourceItem(
                "First",
                "https://news.ycombinator.com/item?id=1",
                "1",
                "2026-07-21T00:00:00Z"
        );
        HotspotFetchedItem second = sourceItem(
                "Second",
                "https://news.ycombinator.com/item?id=2",
                "2",
                "2026-07-21T00:01:00Z"
        );
        HotspotFetchResult transportResult = transportResult(
                channel,
                List.of(first, second),
                200,
                512L,
                37L,
                "digest-rss"
        );
        when(fetchService.fetchResult(any(), eq(30))).thenReturn(transportResult);

        HotspotFetchResult result = service.fetchResult("rss_hotlist_adapter", channel, 30);

        assertThat(result.items()).extracting(HotspotFetchedItem::rankNo).containsExactly(1, 2);
        assertThat(result.statusCode()).isEqualTo(200);
        assertThat(result.payloadBytes()).isEqualTo(512L);
        assertThat(result.durationMillis()).isEqualTo(37L);
        assertThat(result.failureEvidenceCandidate())
                .isSameAs(transportResult.failureEvidenceCandidate());
    }

    @Test
    void rejectsOrdinaryTimeOrderedFeedFromHotlistAdapter() {
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        HotspotBuiltinAdapterService service = new HotspotBuiltinAdapterService(fetchService);
        HotspotFetchChannelDTO channel = new HotspotFetchChannelDTO(
                "ordinary-feed",
                "普通时间流",
                "adapter",
                "https://example.com/",
                "{\"feedUrl\":\"https://example.com/feed.xml\"}",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                20,
                "",
                102L,
                "rss",
                true,
                true,
                "hotlist"
        );
        when(fetchService.fetchResult(any(), eq(20))).thenAnswer(invocation ->
                HotspotFetchResult.success(invocation.getArgument(0), List.of(), "", false)
        );

        assertThatThrownBy(() -> service.fetchResult("rss_hotlist_adapter", channel, 20))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("必须显式配置");
        verify(fetchService, never()).fetchResult(any(), eq(20));
    }

    @Test
    void validatesEveryConfiguredMultiSourceEndpoint() {
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        HotspotBuiltinAdapterService service = new HotspotBuiltinAdapterService(fetchService);
        HotspotFetchChannelDTO channel = multiSourceChannel();
        when(fetchService.hasExecutableConfig(any())).thenReturn(true);

        assertThat(service.hasExecutableConfig("json_multi_source_adapter", channel)).isTrue();
        verify(fetchService, org.mockito.Mockito.times(2)).hasExecutableConfig(
                org.mockito.ArgumentMatchers.argThat(source ->
                        "json".equals(source.collectMode())
                                && !source.rawConfigJson().contains("\"sources\"")
                                && source.rawConfigJson().contains("\"apiUrl\"")
                )
        );
    }

    @Test
    void aggregatesDeduplicatesSortsAndPreservesMultiSourceTransportEvidence() {
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        HotspotBuiltinAdapterService service = new HotspotBuiltinAdapterService(fetchService);
        HotspotFetchChannelDTO channel = multiSourceChannel();
        HotspotFetchedItem olderDuplicate = sourceItem(
                "较早重复内容",
                "https://example.com/items/1",
                "1",
                "2026-07-16T08:00:00Z"
        );
        HotspotFetchedItem newerDuplicate = sourceItem(
                "较新重复内容",
                "https://example.com/items/1",
                "1",
                "2026-07-17T08:00:00Z"
        );
        HotspotFetchedItem newest = sourceItem(
                "最新内容",
                "https://example.com/items/2",
                "2",
                "2026-07-17T09:00:00Z"
        );
        AtomicInteger callIndex = new AtomicInteger();
        when(fetchService.fetchResult(any(), eq(2))).thenAnswer(invocation -> {
            HotspotFetchChannelDTO source = invocation.getArgument(0);
            if (callIndex.getAndIncrement() == 0) {
                return transportResult(source, List.of(olderDuplicate), 200, 120L, 15L, "digest-a");
            }
            return transportResult(source, List.of(newerDuplicate, newest), 200, 180L, 25L, "digest-b");
        });

        HotspotFetchResult result = service.fetchResult("json_multi_source_adapter", channel, 2);

        assertThat(result.items()).extracting(HotspotFetchedItem::title)
                .containsExactly("最新内容", "较新重复内容");
        assertThat(result.partial()).isFalse();
        assertThat(result.statusCode()).isEqualTo(200);
        assertThat(result.payloadBytes()).isEqualTo(300L);
        assertThat(result.durationMillis()).isEqualTo(40L);
        assertThat(result.rawPayloadDigest()).hasSize(64);
        assertThat(result.diagnosticJson())
                .contains("\"adapterCode\":\"json_multi_source_adapter\"")
                .contains("\"sourceCount\":2")
                .contains("\"successCount\":2")
                .contains("\"failureCount\":0")
                .contains("\"itemCount\":2")
                .contains("\"sourceTransports\"");
    }

    @Test
    void preservesAllMultiSourceItemsWhenLimitIsZero() {
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        HotspotBuiltinAdapterService service = new HotspotBuiltinAdapterService(fetchService);
        HotspotFetchChannelDTO channel = multiSourceChannel();
        HotspotFetchedItem oldest = sourceItem(
                "最早内容",
                "https://example.com/items/1",
                "1",
                "2026-07-17T06:00:00Z"
        );
        HotspotFetchedItem middle = sourceItem(
                "中间内容",
                "https://example.com/items/2",
                "2",
                "2026-07-17T07:00:00Z"
        );
        HotspotFetchedItem newest = sourceItem(
                "最新内容",
                "https://example.com/items/3",
                "3",
                "2026-07-17T08:00:00Z"
        );
        AtomicInteger callIndex = new AtomicInteger();
        when(fetchService.fetchResult(any(), eq(0))).thenAnswer(invocation -> {
            HotspotFetchChannelDTO source = invocation.getArgument(0);
            return transportResult(
                    source,
                    callIndex.getAndIncrement() == 0 ? List.of(oldest, middle) : List.of(newest),
                    200,
                    100L,
                    10L,
                    "digest-" + callIndex.get()
            );
        });

        HotspotFetchResult result = service.fetchResult("json_multi_source_adapter", channel, 0);

        assertThat(result.items()).extracting(HotspotFetchedItem::title)
                .containsExactly("最新内容", "中间内容", "最早内容");
        verify(fetchService, org.mockito.Mockito.times(2)).fetchResult(any(), eq(0));
    }

    @Test
    void returnsPartialResultWhenOneMultiSourceEndpointFails() {
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        HotspotBuiltinAdapterService service = new HotspotBuiltinAdapterService(fetchService);
        HotspotFetchChannelDTO channel = multiSourceChannel();
        AtomicInteger callIndex = new AtomicInteger();
        when(fetchService.fetchResult(any(), eq(5))).thenAnswer(invocation -> {
            if (callIndex.getAndIncrement() == 0) {
                throw new BusinessException(
                        com.pip.studio.common.code.Code.HOTSPOT_SOURCE_REQUEST_FAILED,
                        "first endpoint failed"
                );
            }
            HotspotFetchChannelDTO source = invocation.getArgument(0);
            return transportResult(
                    source,
                    List.of(sourceItem(
                            "可用内容",
                            "https://example.com/items/2",
                            "2",
                            "2026-07-17T09:00:00Z"
                    )),
                    200,
                    80L,
                    12L,
                    "digest-b"
            );
        });

        HotspotFetchResult result = service.fetchResult("json_multi_source_adapter", channel, 5);

        assertThat(result.partial()).isTrue();
        assertThat(result.retryable()).isTrue();
        assertThat(result.items()).extracting(HotspotFetchedItem::title).containsExactly("可用内容");
        assertThat(result.diagnosticJson())
                .contains("\"successCount\":1")
                .contains("\"failureCount\":1");
    }

    @Test
    void throwsLastBusinessFailureWhenEveryMultiSourceEndpointFails() {
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        HotspotBuiltinAdapterService service = new HotspotBuiltinAdapterService(fetchService);
        HotspotFetchChannelDTO channel = multiSourceChannel();
        AtomicInteger callIndex = new AtomicInteger();
        when(fetchService.fetchResult(any(), eq(5))).thenAnswer(invocation -> {
            int index = callIndex.incrementAndGet();
            throw new BusinessException(
                    com.pip.studio.common.code.Code.HOTSPOT_SOURCE_REQUEST_FAILED,
                    "endpoint-" + index
            );
        });

        assertThatThrownBy(() -> service.fetchResult("json_multi_source_adapter", channel, 5))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("endpoint-2");
    }

    private HotspotFetchChannelDTO multiSourceChannel() {
        return new HotspotFetchChannelDTO(
                "multi-source",
                "多端点订阅",
                "adapter",
                "https://example.com/",
                """
                        {
                          "sourceName":"多端点订阅",
                          "itemsPath":"items",
                          "externalIdPath":"id",
                          "titlePath":"title",
                          "urlPath":"url",
                          "publishedAtPath":"date_published",
                          "sources":[
                            {"apiUrl":"https://example.com/a.json"},
                            {"apiUrl":"https://example.com/b.json"}
                          ]
                        }
                        """,
                "example",
                "latest",
                "stream",
                "",
                "global",
                "zh-CN",
                "article",
                20,
                "UTC",
                201L,
                "json",
                false,
                true,
                ""
        );
    }

    private HotspotFetchChannelDTO rssHotlistChannel() {
        return new HotspotFetchChannelDTO(
                "hn-rss-hotlist",
                "Hacker News RSS 热榜",
                "adapter",
                "https://news.ycombinator.com/",
                """
                        {
                          "feedUrl":"https://hnrss.org/frontpage",
                          "feedKind":"hotlist",
                          "rankingOrder":"feed_order",
                          "snapshotMode":"full",
                          "minimumSnapshotItemCount":2
                        }
                        """,
                "hacker-news",
                "frontpage",
                "hot_list",
                "realtime",
                "global",
                "en",
                "article",
                30,
                "UTC",
                101L,
                "rss",
                true,
                true,
                "hotlist"
        );
    }

    private HotspotFetchedItem sourceItem(String title, String url, String externalId, String publishedAt) {
        return HotspotTestFixtures.sourceItem(
                title,
                "多端点订阅",
                url,
                "",
                0D,
                "",
                publishedAt,
                false,
                externalId,
                0,
                "",
                "{}",
                "",
                "",
                "digest-" + externalId
        );
    }

    private HotspotFetchResult transportResult(
            HotspotFetchChannelDTO channel,
            List<HotspotFetchedItem> items,
            int statusCode,
            long payloadBytes,
            long durationMillis,
            String digest
    ) {
        return new HotspotFetchResult(
                channel.sourceKey(),
                channel.sourceName(),
                channel.channelId(),
                channel.sourceKind(),
                channel.hotlistEnabled(),
                channel.subscriptionEnabled(),
                channel.inspirationType(),
                "2026-07-17T10:00:00Z",
                items,
                "generic-json-v1",
                "config-v1",
                "default",
                "{\"requestTimeoutMillis\":3000}",
                "{\"title\":1}",
                false,
                false,
                "",
                "",
                "",
                digest,
                "{\"parser\":\"json\"}",
                false,
                statusCode,
                payloadBytes,
                durationMillis,
                new HotspotFailureEvidenceCandidateDTO(
                        ("evidence-" + digest).getBytes(StandardCharsets.UTF_8),
                        "application/json"
                )
        );
    }
}
