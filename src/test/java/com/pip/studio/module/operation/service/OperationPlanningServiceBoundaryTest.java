package com.pip.studio.module.operation.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class OperationPlanningServiceBoundaryTest {

    @Test
    void operationPlanningServiceDoesNotImportCrossModulePersistenceTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/operation/service/OperationPlanningService.java"));

        assertThat(source)
                .doesNotContain("com.pip.studio.module.content.mapper.")
                .doesNotContain("com.pip.studio.module.content.entity.")
                .doesNotContain("com.pip.studio.module.execution.mapper.")
                .doesNotContain("com.pip.studio.module.execution.entity.");
    }
}
