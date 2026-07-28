package com.pip.studio.module.operation.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class MetricServiceBoundaryTest {

    @Test
    void metricServiceDoesNotImportCrossModulePersistenceTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/operation/service/MetricService.java"));

        assertThat(source)
                .doesNotContain("import com.pip.studio.module.content.mapper.")
                .doesNotContain("import com.pip.studio.module.content.entity.")
                .doesNotContain("import com.pip.studio.module.operation.entity.TbTopicIdea")
                .doesNotContain("import com.pip.studio.module.operation.mapper.TbTopicIdeaMapper")
                .doesNotContain("import com.pip.studio.module.publish.mapper.")
                .doesNotContain("import com.pip.studio.module.publish.entity.");
    }
}
