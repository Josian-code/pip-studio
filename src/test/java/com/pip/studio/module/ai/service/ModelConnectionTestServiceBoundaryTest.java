package com.pip.studio.module.ai.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ModelConnectionTestServiceBoundaryTest {

    @Test
    void modelConnectionTestServiceDoesNotImportCrossModulePersistenceTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/ai/service/ModelConnectionTestService.java"));

        assertThat(source)
                .doesNotContain("import com.pip.studio.module.user.mapper.")
                .doesNotContain("import com.pip.studio.module.user.entity.")
                .doesNotContain("import com.pip.studio.module.workspace.mapper.")
                .doesNotContain("import com.pip.studio.module.workspace.entity.")
                .doesNotContain("import io.agentscope.");
    }
}
