package com.pip.studio.module.execution.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class JobCenterServicePayloadBoundaryTest {

    @Test
    void jobCenterServiceAndPayloadHelperDoNotUseFastjsonPayloadTypes() throws Exception {
        String taskCenterSource = Files.readString(Path.of("src/main/java/com/pip/studio/module/execution/service/JobCenterService.java"));
        String payloadsSource = Files.readString(Path.of("src/main/java/com/pip/studio/module/execution/service/JobPayloads.java"));

        assertThat(taskCenterSource)
                .doesNotContain("import com.alibaba.fastjson2")
                .doesNotContain("JSONObject")
                .doesNotContain("JSONArray")
                .doesNotContain("JSON.")
                .doesNotContain("import com.pip.studio.module.content.mapper.")
                .doesNotContain("import com.pip.studio.module.content.entity.")
                .doesNotContain("put(\"ok\", false)")
                .doesNotContain("payload.put(\"message\", message)");
        assertThat(payloadsSource)
                .doesNotContain("import com.alibaba.fastjson2")
                .doesNotContain("JSONObject")
                .doesNotContain("JSONArray")
                .doesNotContain("JSON.");
    }
}
