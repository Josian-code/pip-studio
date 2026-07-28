package com.pip.studio.module.content.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ContentStickerServicePayloadBoundaryTest {

    @Test
    void stickerPostServiceDoesNotUseFastjsonPayloadTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/content/service/ContentStickerService.java"));

        assertThat(source)
                .doesNotContain("import com.alibaba.fastjson2")
                .doesNotContain("JSONObject")
                .doesNotContain("JSONArray")
                .doesNotContain("JSON.");
    }

    @Test
    void stickerPostServiceDoesNotCallExternalProtocolsDirectly() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/content/service/ContentStickerService.java"));

        assertThat(source)
                .doesNotContain("import java.net.http.")
                .doesNotContain("import org.jsoup.")
                .doesNotContain("HttpClient")
                .doesNotContain("HttpRequest")
                .doesNotContain("HttpResponse")
                .doesNotContain("Jsoup.parse");
    }
}
