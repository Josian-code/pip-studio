package com.pip.studio.module.inspiration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * v1.2.1 热点重构生产代码防回退契约。
 */
class HotspotV121RefactorContractTest {

    @Test
    void refreshOrchestrationShouldUseChannelCollectRecordModel() throws IOException {
        String source = read("src/main/java/com/pip/studio/module/inspiration/service/hotspot/HotspotRefreshOrchestrationService.java");

        assertThat(source)
                .contains("TbInspirationChannelMapper")
                .contains("TbInspirationCollectRecordMapper")
                .contains("channel_key")
                .contains("collect_mode")
                .doesNotContain("TbHotspotSourceMapper")
                .doesNotContain("TbHotspotSourceHealthMapper")
                .doesNotContain("TbHotspotCollectRunMapper")
                .doesNotContain("HotspotSourceQualityService")
                .doesNotContain("HotspotSourceRiskService")
                .doesNotContain("JOB_TYPE_HOTSPOT_WORKER_COLLECT");
    }

    @Test
    void removedHotspotPersistenceServicesShouldNotExist() {
        List<String> removedServices = List.of(
                "src/main/java/com/pip/studio/module/inspiration/service/worker/HotspotWorkerAdminService.java",
                "src/main/java/com/pip/studio/module/inspiration/service/worker/HotspotWorkerRuntimeService.java",
                "src/main/java/com/pip/studio/module/inspiration/service/worker/HotspotWorkerIngestService.java",
                "src/main/java/com/pip/studio/module/inspiration/service/topic/HotspotTopicService.java",
                "src/main/java/com/pip/studio/module/inspiration/service/enrichment/HotspotEnrichmentService.java",
                "src/main/java/com/pip/studio/module/execution/service/HotspotEnrichmentJobService.java",
                "src/main/java/com/pip/studio/module/inspiration/service/source/HotspotSourceAdminService.java",
                "src/main/java/com/pip/studio/module/inspiration/service/source/HotspotSourceQualityService.java",
                "src/main/java/com/pip/studio/module/inspiration/service/source/HotspotSourceRiskService.java"
        );

        for (String file : removedServices) {
            assertThat(Files.exists(Path.of(file)))
                    .as(file)
                    .isFalse();
        }
    }

    @Test
    void hotspotControllerShouldNotExposeRemovedRoutes() throws IOException {
        String source = read("src/main/java/com/pip/studio/module/inspiration/controller/HotspotController.java");

        assertThat(source)
                .contains("/hotspot/filter")
                .contains("/hotspot/channel/list")
                .contains("/hotspot/channel/status")
                .doesNotContain("/hotspot/topic")
                .doesNotContain("/hotspot/worker")
                .doesNotContain("/hotspot/article/snapshot")
                .doesNotContain("/hotspot/enrichment/generate");
    }

    @Test
    void systemHotlistShouldNotWaitForAUserSubscriptionBeforeCollection() throws IOException {
        String mapper = read("src/main/resources/mapper/TbInspirationChannelMapper.xml");
        String hotlistSeed = read("sql/inspiration/04_channel_hotlist.sql");
        String availabilityOverrides = read("tools/hotspot-channel-availability-overrides.mjs");
        String canonicalGenerator = read("tools/hotspot-canonical-catalog-generator.mjs");

        assertThat(mapper)
                .contains("channel.f_hotlist_enabled = true\n                  OR channel.f_collect_policy != 'on_follow'")
                .contains("WHEN channel.f_last_collect_record_id IS NULL THEN 0")
                .contains("eligible.first_collect_priority ASC");
        assertThat(hotlistSeed)
                .doesNotContain("true, true, 'on_follow', 'adapter', 'rss_hotlist_adapter'")
                .doesNotContain("DELETE FROM tb_inspiration_channel target");
        assertThat(availabilityOverrides)
                .contains("channel.f_hotlist_enabled ? \"always\" : \"on_follow\"")
                .contains("enforceHotlistCollectionPolicy");
        assertThat(canonicalGenerator)
                .contains("channel.f_hotlist_enabled && channel.f_collect_policy === \"on_follow\"")
                .contains("function channelGroup(channel)")
                .contains("if (channel.f_hotlist_enabled) return \"hotlist\";");
    }

    @Test
    void trustedListContentMappingsShouldRemainInCanonicalCatalogAndHotlistSeed() throws IOException {
        String catalog = read(
                "docs/product-planning/data/hotspot-reference-coverage/canonical-channel-catalog.json"
        );
        String hotlistSeed = read("sql/inspiration/04_channel_hotlist.sql");

        assertThat(catalog)
                .contains("\"f_channel_key\": \"zhihu-hot\"")
                .contains("\"contentPath\": \"target.excerpt\"")
                .contains("\"f_channel_key\": \"catalog-hot-baidu-tv-ranking-a9564fa95294\"")
                .contains("\"contentSelector\": \"[class*='desc_']\"");
        // PostgreSQL jsonb can serialize keys in a different order. Check each mapping on its own row.
        assertThat(hotlistSeed.lines().filter(row -> row.contains("'zhihu-hot'")).toList())
                .singleElement().asString()
                .contains("\"contentPath\":\"target.excerpt\"", "\"contentFormat\":\"text\"");
        assertThat(hotlistSeed.lines().filter(row -> row.contains("'catalog-hot-baidu-tv-ranking-a9564fa95294'")).toList())
                .singleElement().asString()
                .contains("\"contentSelector\":\"[class*=''desc_'']\"", "\"contentFormat\":\"text\"");
    }

    @Test
    void canonicalCatalogHashShouldMatchCanonicalPayload() throws IOException, NoSuchAlgorithmException {
        JsonNode catalog = JsonPayloads.parseJson(read(
                "docs/product-planning/data/hotspot-reference-coverage/canonical-channel-catalog.json"
        ));
        assertThat(catalog).isNotNull();

        ObjectNode payload = JsonPayloads.objectNode();
        payload.set("schemaVersion", catalog.path("schemaVersion"));
        payload.set("platforms", catalog.path("platforms"));
        payload.set("channels", catalog.path("channels"));
        String actualHash = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(
                        JsonPayloads.toJsonString(payload).getBytes(StandardCharsets.UTF_8)
                )
        );

        assertThat(catalog.path("catalogHash").asText()).isEqualTo(actualHash);
    }

    private String read(String relativePath) throws IOException {
        return Files.readString(Path.of(relativePath), StandardCharsets.UTF_8);
    }
}
