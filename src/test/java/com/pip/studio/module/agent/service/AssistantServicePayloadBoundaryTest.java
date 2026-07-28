package com.pip.studio.module.agent.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AssistantServicePayloadBoundaryTest {

    @Test
    void assistantServiceDoesNotImportCrossModulePersistenceTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/agent/service/AssistantService.java"));

        assertThat(source)
                .doesNotContain("import com.pip.studio.module.content.mapper.")
                .doesNotContain("import com.pip.studio.module.content.entity.")
                .doesNotContain("import com.pip.studio.module.inspiration.mapper.")
                .doesNotContain("import com.pip.studio.module.inspiration.entity.")
                .doesNotContain("import com.pip.studio.module.execution.mapper.")
                .doesNotContain("import com.pip.studio.module.execution.entity.")
                .doesNotContain("import com.pip.studio.module.user.mapper.")
                .doesNotContain("import com.pip.studio.module.user.entity.")
                .doesNotContain("import com.pip.studio.module.workspace.mapper.")
                .doesNotContain("import com.pip.studio.module.workspace.entity.");
    }
}
