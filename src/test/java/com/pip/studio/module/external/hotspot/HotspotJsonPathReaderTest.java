package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.util.JsonPayloads;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotJsonPathReaderTest {

    @Test
    void firstTextSupportsPipeCandidatesAndNestedArrayIndexes() throws Exception {
        JsonNode root = JsonPayloads.parseJson("""
                {
                  "meta": {
                    "authors": [
                      {"name": "Primary Author"}
                    ]
                  },
                  "fallback": "Fallback Author"
                }
                """);

        assertThat(firstText(root, "missing.name|meta.authors[0].name", "fallback"))
                .isEqualTo("Primary Author");
    }

    @Test
    void selectPathReadsEmbeddedJsonString() throws Exception {
        JsonNode root = JsonPayloads.parseJson("""
                {
                  "payload": "{\\"data\\":{\\"items\\":[{\\"title\\":\\"Embedded title\\"}]}}"
                }
                """);

        assertThat(firstText(root, "payload.data.items[0].title"))
                .isEqualTo("Embedded title");
    }

    @Test
    void firstTextFlattensArraysAndIgnoresObjects() throws Exception {
        JsonNode root = JsonPayloads.parseJson("""
                {
                  "summary": [
                    {"ignored": "object"},
                    "",
                    "First scalar"
                  ]
                }
                """);

        assertThat(firstText(root, "summary"))
                .isEqualTo("First scalar");
    }

    @Test
    void selectPathSupportsQuotedObjectKeysContainingDotsAndJsonArguments() throws Exception {
        JsonNode root = JsonPayloads.parseJson("""
                {
                  "defaultClient": {
                    "$ROOT_QUERY.visionHotRank({\\"page\\":\\"home\\"})": {
                      "items": [
                        {"id": "VisionHotRankItem:one"}
                      ]
                    },
                    "VisionHotRankItem:one": {
                      "name": "快手实时热榜"
                    }
                  }
                }
                """);

        assertThat(firstText(
                root,
                "defaultClient['$ROOT_QUERY.visionHotRank({\"page\":\"home\"})'].items[0].id"
        )).isEqualTo("VisionHotRankItem:one");
        assertThat(firstText(
                root,
                "defaultClient['VisionHotRankItem:one'].name"
        )).isEqualTo("快手实时热榜");
    }

    private String firstText(JsonNode node, String... paths) throws Exception {
        Class<?> readerClass = Class.forName("com.pip.studio.module.external.hotspot.HotspotJsonPathReader");
        Method method = readerClass.getMethod("firstText", JsonNode.class, String[].class);
        return (String) method.invoke(null, node, paths);
    }
}
