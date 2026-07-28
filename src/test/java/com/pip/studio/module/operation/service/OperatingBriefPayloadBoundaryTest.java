package com.pip.studio.module.operation.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class OperatingBriefPayloadBoundaryTest {

    @Test
    void operatingBriefServiceDoesNotUseFastjsonPayloadTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/operation/service/OperatingBriefService.java"));

        assertThat(source)
                .doesNotContain("com.alibaba.fastjson2")
                .doesNotContain("JSONObject")
                .doesNotContain("JSONArray");
    }

    @Test
    void operatingBriefServiceDoesNotImportCrossModulePersistenceTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/operation/service/OperatingBriefService.java"));

        assertThat(source)
                .doesNotContain("com.pip.studio.module.content.mapper.")
                .doesNotContain("com.pip.studio.module.content.entity.")
                .doesNotContain("com.pip.studio.module.inspiration.mapper.")
                .doesNotContain("com.pip.studio.module.inspiration.entity.");
    }
}
