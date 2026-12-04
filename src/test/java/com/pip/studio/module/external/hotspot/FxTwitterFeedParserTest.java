package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FxTwitterFeedParserTest {
    private HotspotFetchResult fetch(String kind, String body, int count) {
        var config = JsonPayloads.objectNode().put("feedUrl", "https://api.fxtwitter.com/2/trends")
                .put("fxTwitterFeed", kind).put("fxTwitterCount", count);
        var channel = new HotspotFetchChannelDTO("fx", "FxTwitter", "rss", "", config.toString());
        return FeedHotspotAdapter.withBodyLoader((url, referer) -> body).fetch(channel, 30);
    }

    @Test
    void parsesEmptyListsButRejectsFailuresAndUnexpectedShapes() {
        var empty = fetch("articles", "{\"code\":200,\"results\":[]}", 3);
        assertThat(empty.items()).isEmpty();
        assertThat(empty.partial()).isFalse();
        assertThat(JsonPayloads.parseJson(empty.diagnosticJson()).path("feedParsed").asBoolean()).isTrue();
        for (String body : new String[]{"{\"code\":503,\"results\":[]}", "{\"code\":200}", "invalid"}) {
            assertThatThrownBy(() -> fetch("articles", body, 3)).isInstanceOf(BusinessException.class);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"profile", "followers"})
    void retriesAnIntermittentFxTwitter404Once(String kind) {
        String base = "https://api.fxtwitter.com/2/profile/NASA";
        String url = base + ("followers".equals(kind) ? "/followers" : "?about_account=1");
        var config = JsonPayloads.objectNode().put("feedUrl", url).put("fxTwitterFeed", kind);
        var channel = new HotspotFetchChannelDTO("fx", "FxTwitter", "rss", "", config.toString());
        var missing = new HotspotFetchEvidenceException(new BusinessException(
                com.pip.studio.common.code.Code.HOTSPOT_SOURCE_REQUEST_FAILED), null, 404);
        var calls = new AtomicInteger();
        String user = "{\"id\":\"1\",\"screen_name\":\"NASA\"}";
        String body = "profile".equals(kind) ? "{\"code\":200,\"user\":" + user + "}"
                : "{\"code\":200,\"results\":[" + user + "]}";
        var adapter = FeedHotspotAdapter.withRequestLoader(request -> {
            int attempt = calls.incrementAndGet();
            assertThat(request.url()).isEqualTo(attempt % 2 == 0 && "profile".equals(kind) ? base : url);
            if (attempt != 2) throw missing;
            return new HotspotConfiguredRequest.Response(body, Map.of("ETag", java.util.List.of("v1")), request.url());
        });
        var recovered = adapter.fetch(channel, 20);
        assertThat(recovered.items()).hasSize(1);
        var checkpoint = JsonPayloads.parseJson(recovered.diagnosticJson()).path("outputCheckpoint");
        assertThat(checkpoint.path("resolvedFeedUrl").asText()).isEqualTo(url);
        assertThat(checkpoint.has("etag")).isEqualTo("followers".equals(kind));
        assertThat(calls.get()).isEqualTo(2);
        assertThatThrownBy(() -> adapter.fetch(channel, 20)).isSameAs(missing);
        assertThat(calls.get()).isEqualTo(4);
    }

    @Test
    void deduplicatesThreadAndFocalPostAndPreservesMediaOnlyReplies() {
        var result = fetch("conversation", """
                {"code":200,"status":{"id":"10","text":"original"},"thread":[{"id":"10","text":"original"},
                 {"id":"11","type":"tombstone"}],"replies":[{"id":"12","created_timestamp":1796349659,
                 "author":{"name":"NASA","screen_name":"NASA"},"media":{"videos":[
                 {"url":"https://video.twimg.com/a.mp4","thumbnail_url":"https://pbs.twimg.com/poster.jpg"}]}}]}
                """, 0);
        assertThat(result.items()).extracting(HotspotFetchedItem::externalId).containsExactly("10", "12");
        var video = result.items().get(1);
        assertThat(video.title()).contains("NASA");
        assertThat(video.publishedAt()).isEqualTo("2026-12-04T02:00:59Z");
        assertThat(video.media()).anyMatch(media -> "video".equals(media.type()) && media.sourceUrl().endsWith("a.mp4"));
        assertThat(video.imageUrl()).endsWith("poster.jpg");
        assertThatThrownBy(() -> fetch("status", "{\"code\":200,\"status\":{\"type\":\"tombstone\",\"id\":\"10\"}}", 1))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void keepsLongArticleTextAndPublicProfileDetails() {
        var article = fetch("articles", """
                {"code":200,"results":[{"id":"20","article":{"title":"Launch","preview_text":"Preview",
                "content":{"blocks":[{"text":"First paragraph"},{"text":"Last paragraph"}]}}}]}
                """, 1).items().getFirst();
        assertThat(article.title()).isEqualTo("Launch");
        assertThat(article.contentBody()).contains("First paragraph", "Last paragraph");
        var profile = fetch("profile", """
                {"code":200,"user":{"id":"1","screen_name":"NASA","followers":42,"about_account":{"based_in":"US"}}}
                """, 1).items().getFirst();
        assertThat(profile.externalId()).isEqualTo("1");
        assertThat(profile.contentBody()).contains("US", "42");
    }

    @Test
    void limitsOverfullListsAndEncodesTrendLinks() {
        var result = fetch("followers", """
                {"code":200,"results":[{"id":"1","screen_name":"One"},{"id":"2","screen_name":"Two"}]}
                """, 1);
        assertThat(result.items()).extracting(HotspotFetchedItem::externalId).containsExactly("1");
        var trend = fetch("trends", """
                {"code":200,"trends":[{"name":"#A & B","rank":"1","context":"Music"}]}
                """, 10).items().getFirst();
        assertThat(trend.url()).isEqualTo("https://x.com/search?q=%23A%20%26%20B");
        assertThat(trend.contentBody()).contains("1", "Music");
    }
}
