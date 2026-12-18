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
