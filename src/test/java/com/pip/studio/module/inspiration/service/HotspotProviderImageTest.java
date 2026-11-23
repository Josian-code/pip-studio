package com.pip.studio.module.inspiration.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotProviderImageTest {
    @Test
    void standaloneAndFullComposePullTheSameOfficialImagesWithoutBuilding() throws Exception {
        for (var provider : Map.of("rsshub", "diygod/rsshub", "rss-bridge", "rssbridge/rss-bridge").entrySet()) {
            String service = provider.getKey();
            JsonNode full = serviceIn("docker/docker-compose.yml", service);
            JsonNode standalone = serviceIn("docker/" + service + "/docker-compose.yml", service);
            assertThat(full.path("image").asText()).matches(provider.getValue() + "@sha256:[0-9a-f]{64}");
            assertThat(standalone.get("image")).isEqualTo(full.get("image"));
            assertThat(full.has("build") || standalone.has("build")).isFalse();
        }
    }

    private JsonNode serviceIn(String path, String service) throws Exception {
        Object compose = new Yaml().load(Files.readString(Path.of(path)));
        return new ObjectMapper().valueToTree(compose).path("services").path(service);
    }
}
