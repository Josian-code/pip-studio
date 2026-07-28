package com.pip.studio.module.material.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class TemplateServicePayloadBoundaryTest {

    @Test
    void templateServiceDoesNotUseFastjsonPayloadTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/material/service/TemplateService.java"));

        assertThat(source)
                .doesNotContain("import com.alibaba.fastjson2")
                .doesNotContain("JSONObject")
                .doesNotContain("JSONArray")
                .doesNotContain("JSON.");
    }

    @Test
    void templateServiceDoesNotDependOnUserOrWorkspacePersistenceTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/material/service/TemplateService.java"));

        assertThat(source)
                .doesNotContain("com.pip.studio.module.user.entity")
                .doesNotContain("com.pip.studio.module.user.mapper")
                .doesNotContain("com.pip.studio.module.workspace.entity");
    }

    @Test
    void templateServiceDoesNotCallExternalHttpDirectly() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/material/service/TemplateService.java"));

        assertThat(source)
                .doesNotContain("import java.net.http.")
                .doesNotContain("HttpClient")
                .doesNotContain("HttpRequest")
                .doesNotContain("HttpResponse")
                .doesNotContain("URI.create");
    }

    @Test
    void templateServiceDoesNotCreateLocalThreadPools() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/material/service/TemplateService.java"));

        assertThat(source)
                .doesNotContain("Executors.new")
                .doesNotContain("newFixedThreadPool")
                .doesNotContain("newCachedThreadPool")
                .doesNotContain("newSingleThreadExecutor")
                .doesNotContain("newScheduledThreadPool");
    }
}
