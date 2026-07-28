package com.pip.studio.module.publish.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class WechatDraftExecutionServiceBoundaryTest {

    @Test
    void wechatDraftExecutionServiceDoesNotDependOnCrossModulePersistenceTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/publish/service/WechatDraftExecutionService.java"));

        assertThat(source)
                .doesNotContain("com.pip.studio.module.content.entity")
                .doesNotContain("com.pip.studio.module.content.mapper")
                .doesNotContain("com.pip.studio.module.execution.entity")
                .doesNotContain("com.pip.studio.module.execution.mapper")
                .doesNotContain("com.pip.studio.module.user.entity")
                .doesNotContain("com.pip.studio.module.user.mapper");
    }
}
