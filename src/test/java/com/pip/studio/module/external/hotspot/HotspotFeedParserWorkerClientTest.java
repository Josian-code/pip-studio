package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotFeedParserWorker.WorkerParseRequest;
import com.pip.studio.module.external.hotspot.HotspotFeedParserWorker.WorkerParseResult;
import com.pip.studio.module.external.hotspot.config.HotspotFeedParserWorkerProperties;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotFeedParserWorkerClientTest {

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void springContextCreatesWorkerClientWithProductionConstructor() {
        new ApplicationContextRunner()
                .withBean(HotspotFeedParserWorkerProperties.class)
                .withBean(HotspotFeedParserWorkerClient.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(HotspotFeedParserWorkerClient.class);
                });
    }

    @Test
    void sendsVersionedPayloadAndMapsWorkerItemsThroughJavaSanitizers() throws Exception {
        AtomicReference<JsonNode> captured = new AtomicReference<>();
        AtomicReference<String> token = new AtomicReference<>("");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/parse", exchange -> {
            captured.set(JsonPayloads.parseJson(new String(
                    exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8
            )));
            token.set(exchange.getRequestHeaders().getFirst("X-Pip-Worker-Token"));
            respond(exchange, 200, """
                    {
                      "schemaVersion": "pip-hotspot-feedparser-response-v1",
                      "workerVersion": "1.0.0",
                      "engine": "feedparser",
                      "engineVersion": "6.0.12",
                      "bozo": true,
                      "bozoExceptionType": "CharacterEncodingOverride",
                      "bozoExceptionMessage": "encoding repaired",
                      "items": [
                        {
                          "title": "<b>Worker item</b>",
                          "url": "/posts/worker",
                          "externalId": "worker-1",
                          "description": "<p>Worker summary</p>",
                          "publishedAt": "2026-07-15T01:00:00Z",
                          "content": "<p>Safe body</p><video src='https://video.twimg.com/ext_tw_video/demo.mp4?tag=14' poster='https://pbs.twimg.com/ext_tw_video_thumb/demo.jpg'></video><script>alert(1)</script>",
                          "contentType": "text/html",
                          "authors": [
                            {"name": "Example Author", "url": "/authors/example"}
                          ],
                          "media": [
                            {
                              "type": "image",
                              "sourceUrl": "/images/worker.jpg",
                              "source": "media_thumbnail"
                            }
                          ]
                        }
                      ]
                    }
                    """);
        });
        server.start();

        HotspotFeedParserWorkerProperties properties = properties(server.getAddress().getPort());
        properties.setAuthToken("test-token");
        HotspotFeedParserWorkerClient client = new HotspotFeedParserWorkerClient(
                properties,
                Clock.systemUTC()
        );

        WorkerParseResult result = client.parse(new WorkerParseRequest(
                "example-feed",
                "Example Feed",
                "https://example.com/",
                "https://example.com/feed.xml",
                "application/rss+xml",
                0,
                "<rss/>".getBytes(StandardCharsets.UTF_8)
        ));

        assertThat(captured.get().path("schemaVersion").asText())
                .isEqualTo(HotspotFeedParserWorkerClient.REQUEST_SCHEMA_VERSION);
        assertThat(captured.get().path("payloadBase64").asText()).isNotBlank();
        assertThat(captured.get().path("limit").asInt()).isZero();
        assertThat(token.get()).isEqualTo("test-token");
        assertThat(result.engineVersion()).isEqualTo("6.0.12");
        assertThat(result.items()).singleElement()
                .satisfies(item -> {
                    assertThat(item.title()).isEqualTo("Worker item");
                    assertThat(item.url()).isEqualTo("https://example.com/posts/worker");
                    assertThat(item.imageUrl()).isEqualTo("https://example.com/images/worker.jpg");
                    assertThat(item.contentBody()).contains("Safe body");
                    assertThat(item.contentBody()).doesNotContain("script");
                    assertThat(item.author()).isEqualTo("Example Author");
                    assertThat(item.media())
                            .filteredOn(media -> "video".equals(media.type()))
                            .extracting(media -> media.sourceUrl())
                            .containsExactly("https://video.twimg.com/ext_tw_video/demo.mp4?tag=14");
                });
        assertThat(result.diagnosticJson())
                .contains("\"bozo\":true")
                .contains("\"bozoExceptionType\":\"CharacterEncodingOverride\"");
    }

    @Test
    void isUnavailableWhenDisabledOrBaseUrlIsInvalid() {
        HotspotFeedParserWorkerProperties properties = new HotspotFeedParserWorkerProperties();
        properties.setEnabled(false);
        properties.setBaseUrl("not-a-url");

        HotspotFeedParserWorkerClient client = new HotspotFeedParserWorkerClient(properties);

        assertThat(client.available()).isFalse();
    }

    private HotspotFeedParserWorkerProperties properties(int port) {
        HotspotFeedParserWorkerProperties properties = new HotspotFeedParserWorkerProperties();
        properties.setEnabled(true);
        properties.setBaseUrl("http://127.0.0.1:" + port);
        properties.setConnectTimeoutMillis(1000);
        properties.setResponseTimeoutMillis(2000);
        properties.setMaxConcurrentRequests(2);
        return properties;
    }

    private void respond(HttpExchange exchange, int statusCode, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
