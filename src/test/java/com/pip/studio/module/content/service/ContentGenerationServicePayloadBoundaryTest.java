package com.pip.studio.module.content.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ContentGenerationServicePayloadBoundaryTest {

    @Test
    void articleGenerationServiceDoesNotUseFastjsonPayloadTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/content/service/ContentGenerationService.java"));

        assertThat(source)
                .doesNotContain("import com.alibaba.fastjson2")
                .doesNotContain("JSONObject")
                .doesNotContain("JSONArray")
                .doesNotContain("JSON.")
                .doesNotContain("put(\"ok\", false)")
                .doesNotContain("payload.put(\"message\", message)");
    }

    @Test
    void articleGenerationServiceDoesNotImportExecutionPersistenceTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/content/service/ContentGenerationService.java"));

        assertThat(source)
                .doesNotContain("import com.pip.studio.module.execution.entity.")
                .doesNotContain("import com.pip.studio.module.execution.mapper.");
    }

    @Test
    void articleGenerationServiceDoesNotCallExternalHttpDirectly() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/content/service/ContentGenerationService.java"));

        assertThat(source)
                .doesNotContain("import java.net.http.")
                .doesNotContain("HttpClient")
                .doesNotContain("HttpRequest")
                .doesNotContain("HttpResponse");
    }

    @Test
    void articleGenerationServiceDoesNotPersistUploadLocalFilePathInPayload() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/content/service/ContentGenerationService.java"));

        assertThat(source)
                .doesNotContain("\"file_path\"")
                .doesNotContain("readSourceTextFile")
                .doesNotContain("saveUpload(")
                .doesNotContain("transferTo(")
                .doesNotContain("Files.readString")
                .doesNotContain("Path.of");
    }
}
