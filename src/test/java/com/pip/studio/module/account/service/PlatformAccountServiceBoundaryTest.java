package com.pip.studio.module.account.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class PlatformAccountServiceBoundaryTest {

    @Test
    void platformAccountServiceDoesNotImportWorkspacePersistenceTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/account/service/PlatformAccountService.java"));

        assertThat(source)
                .doesNotContain("import com.pip.studio.module.workspace.mapper.")
                .doesNotContain("import com.pip.studio.module.workspace.entity.");
    }
}
