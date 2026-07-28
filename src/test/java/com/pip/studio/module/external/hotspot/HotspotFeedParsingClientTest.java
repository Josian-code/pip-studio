package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.config.HotspotFeedParserWorkerProperties;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotFeedParsingClientTest {

    @Test
    void springContextCreatesFeedParsingClientWithProductionConstructor() {
        new ApplicationContextRunner()
                .withBean(HotspotFeedParserWorkerProperties.class)
                .withBean(HotspotFeedParserWorker.class, () -> new StubWorker(List.of()))
                .withBean(HotspotFeedParsingClient.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(HotspotFeedParsingClient.class);
                });
    }

    @Test
    void romeParserKeepsAllSubscriptionEntriesWhenCollectionIsUnbounded() {
        HotspotFeedParsingClient client = new HotspotFeedParsingClient(new StubWorker(List.of()), true);
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><rss version=\"2.0\"><channel>");
        for (int index = 1; index <= 105; index++) {
            xml.append("<item><title>Item ")
                    .append(index)
                    .append("</title><link>https://example.com/items/")
                    .append(index)
                    .append("</link><guid>item-")
                    .append(index)
                    .append("</guid></item>");
        }
        xml.append("</channel></rss>");

        HotspotFeedParsingClient.ParseResult result = client.parse(
                channel("{}"),
                xml.toString().getBytes(StandardCharsets.UTF_8),
                "application/rss+xml",
                "Example",
                "https://example.com/",
                "https://example.com/feed.xml",
                0
        );

        assertThat(result.items()).hasSize(105);
        assertThat(result.items().getFirst().title()).isEqualTo("Item 1");
        assertThat(result.items().getLast().title()).isEqualTo("Item 105");
    }

    @Test
    void fallsBackToWorkerAndKeepsRomeFailureEvidence() {
        StubWorker worker = new StubWorker(List.of(item(
                "Worker recovered item",
                "https://example.com/recovered",
                "worker-recovered"
        )));
        HotspotFeedParsingClient client = new HotspotFeedParsingClient(worker, true);

        HotspotFeedParsingClient.ParseResult result = client.parse(
                channel("{}"),
                "<rss><channel><item><title>broken".getBytes(StandardCharsets.UTF_8),
                "application/rss+xml",
                "Example",
                "https://example.com/",
                "https://example.com/feed.xml",
                30
        );

        assertThat(result.items()).singleElement()
                .extracting(HotspotFetchedItem::title)
                .isEqualTo("Worker recovered item");
        JsonNode diagnostic = JsonPayloads.parseJson(result.diagnosticJson());
        assertThat(diagnostic.path("primaryEngine").asText()).isEqualTo("rome");
        assertThat(diagnostic.path("selectedEngine").asText()).isEqualTo("feedparser");
        assertThat(diagnostic.path("fallbackAttempted").asBoolean()).isTrue();
        assertThat(diagnostic.path("fallbackSucceeded").asBoolean()).isTrue();
        assertThat(diagnostic.path("primaryFailure").path("engine").asText()).isEqualTo("rome");
        assertThat(worker.calls()).isEqualTo(1);
    }

    @Test
    void shadowWorkerOnlyProducesDiagnosticAndDoesNotReplaceRomeItems() {
        StubWorker worker = new StubWorker(List.of(item(
                "Shadow candidate title",
                "https://example.com/shadow",
                "shadow-id"
        )));
        HotspotFeedParsingClient client = new HotspotFeedParsingClient(worker, true);
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <item>
                      <title>ROME primary title</title>
                      <link>https://example.com/primary</link>
                      <guid>primary-id</guid>
                    </item>
                  </channel>
                </rss>
                """;

        HotspotFeedParsingClient.ParseResult result = client.parse(
                channel("""
                        {
                          "feedParserPolicy": {
                            "primary": "rome",
                            "fallback": "feedparser",
                            "shadow": "feedparser"
                          }
                        }
                        """),
                xml.getBytes(StandardCharsets.UTF_8),
                "application/rss+xml",
                "Example",
                "https://example.com/",
                "https://example.com/feed.xml",
                30
        );

        assertThat(result.items()).singleElement()
                .satisfies(item -> {
                    assertThat(item.title()).isEqualTo("ROME primary title");
                    assertThat(item.externalId()).isEqualTo("primary-id");
                });
        JsonNode shadow = JsonPayloads.parseJson(result.diagnosticJson()).path("shadow");
        assertThat(shadow.path("attempted").asBoolean()).isTrue();
        assertThat(shadow.path("succeeded").asBoolean()).isTrue();
        assertThat(shadow.path("engine").asText()).isEqualTo("feedparser");
        assertThat(shadow.path("difference").path("differenceCount").asInt()).isPositive();
        assertThat(shadow.path("candidateReady").asBoolean()).isFalse();
        assertThat(shadow.path("rollbackRecommended").asBoolean()).isFalse();
        assertThat(worker.calls()).isEqualTo(1);
    }

    @Test
    void feedparserPrimaryRecommendsRollbackWhenRomeShadowDiffers() {
        StubWorker worker = new StubWorker(List.of(item(
                "Worker primary title",
                "https://example.com/worker",
                "worker-id"
        )));
        HotspotFeedParsingClient client = new HotspotFeedParsingClient(worker, true);
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <item>
                      <title>ROME shadow title</title>
                      <link>https://example.com/rome</link>
                      <guid>rome-id</guid>
                    </item>
                  </channel>
                </rss>
                """;

        HotspotFeedParsingClient.ParseResult result = client.parse(
                channel("""
                        {
                          "feedParserPolicy": {
                            "primary": "feedparser",
                            "fallback": "rome",
                            "shadow": "rome"
                          }
                        }
                        """),
                xml.getBytes(StandardCharsets.UTF_8),
                "application/rss+xml",
                "Example",
                "https://example.com/",
                "https://example.com/feed.xml",
                30
        );

        assertThat(result.items()).singleElement()
                .extracting(HotspotFetchedItem::title)
                .isEqualTo("Worker primary title");
        JsonNode diagnostic = JsonPayloads.parseJson(result.diagnosticJson());
        assertThat(diagnostic.path("selectedEngine").asText()).isEqualTo("feedparser");
        assertThat(diagnostic.path("shadow").path("rollbackRecommended").asBoolean()).isTrue();
    }

    private HotspotFetchChannelDTO channel(String rawConfigJson) {
        return new HotspotFetchChannelDTO(
                "example-feed",
                "Example",
                "rss",
                "https://example.com/",
                rawConfigJson
        );
    }

    private static HotspotFetchedItem item(String title, String url, String externalId) {
        return HotspotFetchedItem.sourceItem(
                title,
                "Example",
                url,
                "",
                0D,
                title,
                "",
                externalId,
                0,
                "",
                "{}",
                "",
                "",
                ""
        );
    }

    private static final class StubWorker implements HotspotFeedParserWorker {

        private final List<HotspotFetchedItem> items;
        private final AtomicInteger calls = new AtomicInteger();

        private StubWorker(List<HotspotFetchedItem> items) {
            this.items = items;
        }

        @Override
        public boolean available() {
            return true;
        }

        @Override
        public WorkerParseResult parse(WorkerParseRequest request) {
            calls.incrementAndGet();
            return new WorkerParseResult(
                    "6.0.12",
                    "1.0.0",
                    items,
                    "{\"bozo\":false}"
            );
        }

        private int calls() {
            return calls.get();
        }
    }
}
