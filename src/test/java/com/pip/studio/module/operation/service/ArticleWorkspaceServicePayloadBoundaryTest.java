package com.pip.studio.module.operation.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ArticleWorkspaceServicePayloadBoundaryTest {

    @Test
    void articleWorkspaceServiceDoesNotUseFastjsonPayloadTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/operation/service/ArticleWorkspaceService.java"));

        assertThat(source)
                .doesNotContain("import com.alibaba.fastjson2")
                .doesNotContain("JSONObject")
                .doesNotContain("JSONArray")
                .doesNotContain("JSON.")
                .doesNotContain("put(\"ok\", false)")
                .doesNotContain("payload.put(\"message\", message)");
    }

    @Test
    void articleWorkspaceServiceDoesNotImportCrossModulePersistenceTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/operation/service/ArticleWorkspaceService.java"));

        assertThat(source)
                .doesNotContain("import com.pip.studio.module.content.mapper.")
                .doesNotContain("import com.pip.studio.module.content.entity.")
                .doesNotContain("import com.pip.studio.module.execution.mapper.")
                .doesNotContain("import com.pip.studio.module.execution.entity.")
                .doesNotContain("import com.pip.studio.module.user.entity.")
                .doesNotContain("import com.pip.studio.module.workspace.entity.");
    }
}
