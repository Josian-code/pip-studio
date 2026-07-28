package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.util.JsonPayloads;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 热点发现协议 Golden Fixture 和新旧 Feed 差分测试。
 */
class HotspotGoldenFixtureTest {

    private static final String FIXTURE_ROOT = "hotspot-fixtures/";

    private final HotspotOfflineReplayEngine replayEngine = new HotspotOfflineReplayEngine();

    @Test
    void goldenManifestFixturesReplayWithoutNetwork() throws Exception {
        JsonNode manifest = JsonPayloads.parseJson(new String(
                resourceBytes("manifest.json"),
                StandardCharsets.UTF_8
        ));
        assertThat(manifest.path("schemaVersion").asText()).isEqualTo("hotspot-fixture-manifest-v1");
        assertThat(manifest.path("sanitized").asBoolean()).isTrue();
        assertThat(manifest.path("license").asText()).isEqualTo("synthetic-test-data");

        for (JsonNode fixture : manifest.path("fixtures")) {
            String id = fixture.path("id").asText();
            byte[] payload = fixturePayload(fixture);
            HotspotOfflineReplayEngine.ReplayResult result = replayEngine.replay(request(
                    fixture.path("mode").asText(),
                    HotspotOfflineReplayEngine.PARSER_CURRENT,
                    "",
                    fixture.path("endpointUrl").asText(),
                    "{}",
                    fixture.path("contentType").asText(),
                    payload
            ));
            assertThat(result.networkAccessed()).as(id).isFalse();
            if (fixture.path("expectedFailure").asBoolean(false)) {
                assertThat(result.success()).as(id).isFalse();
                continue;
            }
            assertThat(result.success()).as(id + " diagnostic=" + result.diagnosticJson()).isTrue();
            assertThat(result.items()).as(id).hasSize(fixture.path("expectedCount").asInt());
            assertThat(result.items().getFirst().title())
                    .as(id)
                    .isEqualTo(fixture.path("expectedTitle").asText());
        }
    }

    @Test
    void feedFixturesKeepLegacyDifferencesClassified() throws Exception {
        JsonNode manifest = JsonPayloads.parseJson(new String(
                resourceBytes("manifest.json"),
                StandardCharsets.UTF_8
        ));
        for (JsonNode fixture : manifest.path("fixtures")) {
            String expectation = fixture.path("legacyExpectation").asText();
            if ("not-applicable".equals(expectation)) {
                continue;
            }
            String id = fixture.path("id").asText();
            byte[] payload = fixturePayload(fixture);
            HotspotOfflineReplayEngine.ReplayResult current = replayEngine.replay(request(
                    "rss",
                    HotspotOfflineReplayEngine.PARSER_CURRENT,
                    "",
                    fixture.path("endpointUrl").asText(),
                    "{}",
                    fixture.path("contentType").asText(),
                    payload
            ));
            HotspotOfflineReplayEngine.ReplayResult legacy = replayEngine.replay(request(
                    "rss",
                    HotspotOfflineReplayEngine.PARSER_LEGACY,
                    "",
                    fixture.path("endpointUrl").asText(),
                    "{}",
                    fixture.path("contentType").asText(),
                    payload
            ));
            assertThat(current.success()).as(id + " current").isTrue();
            assertThat(legacy.success()).as(id + " legacy").isTrue();
            assertThat(current.items()).as(id + " current").isNotEmpty();
            assertThat(legacy.items()).as(id + " legacy").isNotEmpty();
            assertThat(current.items().getFirst().title())
                    .as(id)
                    .isEqualTo(legacy.items().getFirst().title());
            assertThat(expectation)
                    .as(id)
                    .isIn("equivalent", "legacy-extension-enrichment", "legacy-fallback", "new-parser-fix");
        }
    }

    @Test
    void jsonAndHtmlStructureDriftIsVisibleAndRecoverableByConfigChange() throws Exception {
        String jsonBeforeConfig = """
                {
                  "itemsPath": "data.items",
                  "externalIdPath": "id",
                  "titlePath": "title",
                  "urlPath": "url",
                  "hotPath": "heat"
                }
                """;
        HotspotOfflineReplayEngine.ReplayResult jsonBefore = replayEngine.replay(request(
                "json",
                HotspotOfflineReplayEngine.PARSER_CURRENT,
                "",
                "https://fixture.example/json",
                jsonBeforeConfig,
                "application/json",
                resourceBytes("json-drift-before.json")
        ));
        HotspotOfflineReplayEngine.ReplayResult jsonDrifted = replayEngine.replay(request(
                "json",
                HotspotOfflineReplayEngine.PARSER_CURRENT,
                "",
                "https://fixture.example/json",
                jsonBeforeConfig,
                "application/json",
                resourceBytes("json-drift-after.json")
        ));
        String jsonAfterConfig = """
                {
                  "itemsPath": "payload.entries",
                  "externalIdPath": "id",
                  "titlePath": "name",
                  "urlPath": "link",
                  "hotPath": "score"
                }
                """;
        HotspotOfflineReplayEngine.ReplayResult jsonRecovered = replayEngine.replay(request(
                "json",
                HotspotOfflineReplayEngine.PARSER_CURRENT,
                "",
                "https://fixture.example/json",
                jsonAfterConfig,
                "application/json",
                resourceBytes("json-drift-after.json")
        ));
        assertThat(jsonBefore.items()).hasSize(1);
        assertThat(jsonDrifted.items()).isEmpty();
        assertThat(jsonRecovered.items()).hasSize(1);

        String htmlBeforeConfig = """
                {
                  "itemSelector": ".ranking-item",
                  "titleSelector": ".title",
                  "urlSelector": ".title",
                  "urlAttribute": "href",
                  "hotSelector": ".heat"
                }
                """;
        HotspotOfflineReplayEngine.ReplayResult htmlBefore = replayEngine.replay(request(
                "html",
                HotspotOfflineReplayEngine.PARSER_CURRENT,
                "",
                "https://fixture.example/ranking",
                htmlBeforeConfig,
                "text/html",
                resourceBytes("html-drift-before.html")
        ));
        HotspotOfflineReplayEngine.ReplayResult htmlDrifted = replayEngine.replay(request(
                "html",
                HotspotOfflineReplayEngine.PARSER_CURRENT,
                "",
                "https://fixture.example/ranking",
                htmlBeforeConfig,
                "text/html",
                resourceBytes("html-drift-after.html")
        ));
        String htmlAfterConfig = """
                {
                  "itemSelector": ".trend-row",
                  "titleSelector": ".headline",
                  "urlSelector": ".headline",
                  "urlAttribute": "href",
                  "hotSelector": ".score"
                }
                """;
        HotspotOfflineReplayEngine.ReplayResult htmlRecovered = replayEngine.replay(request(
                "html",
                HotspotOfflineReplayEngine.PARSER_CURRENT,
                "",
                "https://fixture.example/ranking",
                htmlAfterConfig,
                "text/html",
                resourceBytes("html-drift-after.html")
        ));
        assertThat(htmlBefore.items()).hasSize(1);
        assertThat(htmlDrifted.items()).isEmpty();
        assertThat(htmlRecovered.items()).hasSize(1);
    }

    @Test
    void standardAdapterEvidenceCanReplayOffline() throws Exception {
        HotspotOfflineReplayEngine.ReplayResult result = replayEngine.replay(request(
                "adapter",
                HotspotOfflineReplayEngine.PARSER_CURRENT,
                HotspotOfflineReplayEngine.STANDARD_ADAPTER_REPLAY,
                "https://offline.invalid/adapter",
                "{}",
                "application/json",
                resourceBytes("adapter-standard-items.json")
        ));

        assertThat(result.success()).isTrue();
        assertThat(result.networkAccessed()).isFalse();
        assertThat(result.items()).singleElement()
                .extracting(HotspotFetchedItem::title)
                .isEqualTo("Adapter discovery item");
    }

    private HotspotOfflineReplayEngine.ReplayRequest request(
            String mode,
            String parserVersion,
            String adapterCode,
            String endpointUrl,
            String rawConfigJson,
            String contentType,
            byte[] payload
    ) {
        return new HotspotOfflineReplayEngine.ReplayRequest(
                mode,
                parserVersion,
                adapterCode,
                "fixture-" + mode,
                "Fixture " + mode,
                endpointUrl,
                endpointUrl,
                rawConfigJson,
                contentType,
                "UTC",
                30,
                payload
        );
    }

    private byte[] fixturePayload(JsonNode fixture) throws Exception {
        byte[] bytes = resourceBytes(fixture.path("file").asText());
        return "base64".equals(fixture.path("payloadEncoding").asText())
                ? Base64.getDecoder().decode(new String(bytes, StandardCharsets.US_ASCII).strip())
                : bytes;
    }

    private byte[] resourceBytes(String fileName) throws Exception {
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(FIXTURE_ROOT + fileName)) {
            assertThat(input).as(fileName).isNotNull();
            return input.readAllBytes();
        }
    }
}
