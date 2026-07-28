package com.pip.studio.module.agent.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AgentPayloadsBoundaryTest {

    @Test
    void agentPayloadHelperDoesNotUseFastjson() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/agent/service/AgentPayloads.java"));

        assertThat(source)
                .doesNotContain("import com.alibaba.fastjson2")
                .doesNotContain("JSONObject")
                .doesNotContain("JSONArray")
                .doesNotContain("JSON.");
    }
}
