package com.pip.studio.module.inspiration.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 平台和渠道来源场景分类的证据、聚合和关键平台回归契约。
 */
class HotspotSourceClassificationTest {

    private static final Path SOURCE_CLASSIFICATION = Path.of(
            "docs/product-planning/data/hotspot-reference-coverage/source-classification.json");
    private static final Path PLATFORM_CLASSIFICATION = Path.of(
            "docs/product-planning/data/hotspot-reference-coverage/platform-topic-classification.json");
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Test
    void sourceClassificationUsesChannelFirstEvidenceAndChineseCategoryNames() throws Exception {
        JsonNode root = OBJECT_MAPPER.readTree(SOURCE_CLASSIFICATION.toFile());
        Map<String, String> categories = StreamSupport.stream(
                        root.path("categoryDefinitions").spliterator(), false)
                .collect(java.util.stream.Collectors.toMap(
                        item -> item.path("key").asText(),
                        item -> item.path("label").asText()
                ));

        assertThat(root.path("schemaVersion").asText())
                .isEqualTo("hotspot-source-classification-v2");
        assertThat(root.path("classifierVersion").asText())
                .isEqualTo("channel-first-evidence-v3");
        assertThat(root.path("channelCount").asInt()).isEqualTo(6047);
        assertThat(root.path("reviewRequiredChannelCount").asInt()).isEqualTo(2293);
        assertThat(categories)
                .containsEntry("comic", "漫画")
                .containsEntry("anime", "动漫")
                .containsEntry("game", "游戏");
        assertThat(categories.values())
                .allMatch(label -> !label.matches(".*[A-Za-z].*"));
    }

    @Test
    void everyRetainedHotlistChannelHasAnEvidenceBackedCategory() throws Exception {
        JsonNode root = OBJECT_MAPPER.readTree(SOURCE_CLASSIFICATION.toFile());
        List<JsonNode> hotlistChannels = StreamSupport.stream(
                        root.path("channels").spliterator(), false)
                .filter(this::hasHotlistInventoryKey)
                .toList();

        assertThat(hotlistChannels).hasSize(64);
        assertThat(hotlistChannels)
                .allMatch(channel -> !"pending_review".equals(
                        channel.path("classification").path("categoryKey").asText()));
    }

    @Test
    void representativeProductsUseTheirVerifiedContentScenes() throws Exception {
        JsonNode channels = OBJECT_MAPPER.readTree(SOURCE_CLASSIFICATION.toFile()).path("channels");

        assertChannelCategory(channels, "toutiao-hot", "今日头条", "news");
        assertChannelCategory(channels, "qq-news-hot", "腾讯新闻", "news");
        assertChannelCategory(channels,
                "catalog-hot-kugou-music-ranking-c65999f15c7e", "kugou", "music");
        assertCanonicalPlatformCategory(channels, "全民K歌", "music");
        assertCanonicalPlatformCategory(channels, "腾讯频道", "social");
        assertCanonicalPlatformCategory(channels, "禁漫天堂", "comic");
        assertCanonicalPlatformCategory(channels, "巴卡漫画", "comic");
        assertCanonicalPlatformCategory(channels, "拷贝漫画", "comic");
        assertCanonicalPlatformCategory(channels, "AGE 动漫", "anime");
    }

    @Test
    void platformClassificationAggregatesCanonicalPlatformsFromTheirChannels() throws Exception {
        JsonNode root = OBJECT_MAPPER.readTree(PLATFORM_CLASSIFICATION.toFile());
        JsonNode platforms = root.path("platforms");

        assertThat(root.path("schemaVersion").asText())
                .isEqualTo("hotspot-platform-topic-classification-v3");
        assertThat(root.path("classifierVersion").asText())
                .isEqualTo("channel-first-evidence-v3");
        assertThat(root.path("platformCount").asInt()).isEqualTo(4494);
        assertThat(root.path("reviewRequiredCount").asInt()).isEqualTo(1474);
        assertPlatformCategory(platforms, "toutiao", "news");
        assertPlatformCategory(platforms, "qq-news", "news");
        assertPlatformCategory(platforms, "qq-karaoke", "music");
        assertPlatformCategory(platforms, "qq-channel", "social");
        assertPlatformCategory(platforms, "18comic", "comic");
        assertPlatformCategory(platforms, "copymanga", "comic");
        assertPlatformCategory(platforms, "agefans", "anime");
    }

    private boolean hasHotlistInventoryKey(JsonNode channel) {
        if (channel.path("inventoryKey").asText().startsWith("HOTLIST:")) {
            return true;
        }
        return StreamSupport.stream(channel.path("inventoryKeys").spliterator(), false)
                .anyMatch(item -> item.asText().startsWith("HOTLIST:"));
    }

    private void assertChannelCategory(
            JsonNode channels,
            String channelKey,
            String canonicalPlatformName,
            String expectedCategory
    ) {
        JsonNode channel = find(channels, "channelKey", channelKey);
        assertThat(channel)
                .as(channelKey)
                .isNotNull();
        assertThat(channel.path("canonicalPlatformName").asText())
                .isEqualTo(canonicalPlatformName);
        assertThat(categoryKeys(channel)).contains(expectedCategory);
    }

    private void assertCanonicalPlatformCategory(
            JsonNode channels,
            String canonicalPlatformName,
            String expectedCategory
    ) {
        List<JsonNode> matched = StreamSupport.stream(channels.spliterator(), false)
                .filter(channel -> canonicalPlatformName.equals(
                        channel.path("canonicalPlatformName").asText()))
                .toList();

        assertThat(matched)
                .as(canonicalPlatformName)
                .isNotEmpty()
                .allMatch(channel -> categoryKeys(channel).contains(expectedCategory));
    }

    private void assertPlatformCategory(
            JsonNode platforms,
            String platformKey,
            String expectedCategory
    ) {
        JsonNode platform = find(platforms, "platformKey", platformKey);
        assertThat(platform)
                .as(platformKey)
                .isNotNull();
        assertThat(toTextSet(platform.path("categoryKeys")))
                .contains(expectedCategory);
    }

    private JsonNode find(JsonNode items, String field, String value) {
        return StreamSupport.stream(items.spliterator(), false)
                .filter(item -> value.equals(item.path(field).asText()))
                .findFirst()
                .orElse(null);
    }

    private Set<String> categoryKeys(JsonNode channel) {
        return toTextSet(channel.path("classification").path("categoryKeys"));
    }

    private Set<String> toTextSet(JsonNode items) {
        return StreamSupport.stream(items.spliterator(), false)
                .map(JsonNode::asText)
                .collect(java.util.stream.Collectors.toSet());
    }
}
