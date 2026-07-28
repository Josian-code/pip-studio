package com.pip.studio.module.content.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ContentPayloadsBoundaryTest {

    @Test
    void contentPayloadHelperDoesNotUseFastjson() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/content/service/ContentPayloads.java"));

        assertThat(source)
                .doesNotContain("import com.alibaba.fastjson2")
                .doesNotContain("JSONObject")
                .doesNotContain("JSONArray")
                .doesNotContain("JSON.");
    }

    @Test
    void contentServiceDoesNotDeleteLocalCoverFilesFromBusinessPayload() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/content/service/ContentService.java"));

        assertThat(source)
                .doesNotContain("deleteCoverFile")
                .doesNotContain("deleteCoverFiles")
                .doesNotContain("Path.of(cover")
                .doesNotContain("Files.deleteIfExists");
    }
}
