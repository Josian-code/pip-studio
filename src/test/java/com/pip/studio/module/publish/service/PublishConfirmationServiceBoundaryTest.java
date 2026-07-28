package com.pip.studio.module.publish.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class PublishConfirmationServiceBoundaryTest {

    @Test
    void publishConfirmationServiceDoesNotDependOnOtherModulePersistenceTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/publish/service/PublishConfirmationService.java"));

        assertThat(source)
                .doesNotContain("com.pip.studio.module.user.mapper.TbUserMapper")
                .doesNotContain("com.pip.studio.module.user.entity.")
                .doesNotContain("com.pip.studio.module.content.mapper.")
                .doesNotContain("com.pip.studio.module.content.entity.")
                .doesNotContain("com.pip.studio.module.execution.mapper.")
                .doesNotContain("com.pip.studio.module.execution.entity.")
                .doesNotContain("com.pip.studio.module.workspace.entity.");
    }

    @Test
    void publishConfirmationServiceDoesNotReadLocalFilePathFromPayload() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/publish/service/PublishConfirmationService.java"));

        assertThat(source)
                .doesNotContain("\"file_path\"")
                .doesNotContain("readTextFile")
                .doesNotContain("Files.readString")
                .doesNotContain("Path.of");
    }
}
