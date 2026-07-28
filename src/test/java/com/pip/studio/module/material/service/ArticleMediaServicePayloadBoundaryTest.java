package com.pip.studio.module.material.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ArticleMediaServicePayloadBoundaryTest {

    @Test
    void articleMediaServiceAndPayloadHelperDoNotUseFastjsonPayloadTypes() throws Exception {
        String serviceSource = Files.readString(Path.of("src/main/java/com/pip/studio/module/material/service/ArticleMediaService.java"));
        String payloadsSource = Files.readString(Path.of("src/main/java/com/pip/studio/module/material/service/MediaPayloads.java"));

        assertThat(serviceSource)
                .doesNotContain("import com.alibaba.fastjson2")
                .doesNotContain("JSONObject")
                .doesNotContain("JSONArray")
                .doesNotContain("JSON.")
                .doesNotContain("put(\"ok\", false)")
                .doesNotContain("payload.put(\"message\", message)");
        assertThat(payloadsSource)
                .doesNotContain("import com.alibaba.fastjson2")
                .doesNotContain("JSONObject")
                .doesNotContain("JSONArray")
                .doesNotContain("JSON.");
    }

    @Test
    void articleMediaServiceDoesNotDependOnContentOrUserPersistenceTypes() throws Exception {
        String serviceSource = Files.readString(Path.of("src/main/java/com/pip/studio/module/material/service/ArticleMediaService.java"));

        assertThat(serviceSource)
                .doesNotContain("com.pip.studio.module.content.entity")
                .doesNotContain("com.pip.studio.module.content.mapper")
                .doesNotContain("com.pip.studio.module.user.entity")
                .doesNotContain("com.pip.studio.module.user.mapper");
    }

    @Test
    void articleMediaServiceDoesNotCreateLocalThreadPools() throws Exception {
        String serviceSource = Files.readString(Path.of("src/main/java/com/pip/studio/module/material/service/ArticleMediaService.java"));

        assertThat(serviceSource)
                .doesNotContain("Executors.new")
                .doesNotContain("newCachedThreadPool")
                .doesNotContain("newFixedThreadPool")
                .doesNotContain("newSingleThreadExecutor")
                .doesNotContain("new Thread(")
                .doesNotContain("ThreadFactory");
    }
}
