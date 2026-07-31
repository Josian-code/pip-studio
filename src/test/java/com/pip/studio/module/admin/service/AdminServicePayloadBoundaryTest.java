package com.pip.studio.module.admin.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AdminServicePayloadBoundaryTest {

    @Test
    void adminServiceDoesNotUseFastjsonPayloadTypes() throws Exception {
        String serviceSource = Files.readString(Path.of("src/main/java/com/pip/studio/module/admin/service/AdminService.java"));

        assertThat(serviceSource)
                .doesNotContain("import com.alibaba.fastjson2")
                .doesNotContain("JSONObject")
                .doesNotContain("JSONArray")
                .doesNotContain("JSON.")
                .doesNotContain("module.inspiration")
                .doesNotContain("module.external.hotspot")
                .doesNotContain("AdminHotspot")
                .doesNotContain("AdminInspiration")
                .doesNotContain("/inspiration/news");
    }
}
