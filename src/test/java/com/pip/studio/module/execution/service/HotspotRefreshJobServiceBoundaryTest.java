package com.pip.studio.module.execution.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotRefreshJobServiceBoundaryTest {

    @Test
    void hotspotRefreshJobServiceDoesNotImportCrossModulePersistenceTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/execution/service/HotspotRefreshJobService.java"));

        assertThat(source)
                .doesNotContain("import com.pip.studio.module.user.mapper.")
                .doesNotContain("import com.pip.studio.module.user.entity.")
                .doesNotContain("import com.pip.studio.module.inspiration.mapper.")
                .doesNotContain("import com.pip.studio.module.inspiration.entity.");
    }

    @Test
    void executionModuleDoesNotKeepLegacyHotspotRefreshTaskTypeRegistered() throws Exception {
        assertThat(Files.readString(Path.of("src/main/java/com/pip/studio/module/execution/service/JobService.java")))
                .doesNotContain("\"hotspot_refresh\"");
        assertThat(Files.readString(Path.of("src/main/java/com/pip/studio/module/execution/service/JobCenterService.java")))
                .doesNotContain("\"hotspot_refresh\"");
        assertThat(Files.readString(Path.of("src/main/java/com/pip/studio/module/execution/service/JobPlatformFactService.java")))
                .doesNotContain("\"hotspot_refresh\"");
    }
}
