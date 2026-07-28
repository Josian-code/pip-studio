package com.pip.studio.module.operation.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class OperationPayloadsBoundaryTest {

    @Test
    void operationPayloadsDoesNotUseFastjsonPayloadTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/operation/service/OperationPayloads.java"));

        assertThat(source)
                .doesNotContain("com.alibaba.fastjson2")
                .doesNotContain("JSONObject")
                .doesNotContain("JSONArray");
    }
}
