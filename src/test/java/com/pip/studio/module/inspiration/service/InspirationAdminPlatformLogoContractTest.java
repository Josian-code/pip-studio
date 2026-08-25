package com.pip.studio.module.inspiration.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class InspirationAdminPlatformLogoContractTest {

    @Test
    void platformMapperKeepsLogoStatusForDisplayWithoutListFilter() throws Exception {
        String mapper = Files.readString(Path.of("src/main/resources/mapper/TbInspirationPlatformMapper.xml"));

        assertThat(mapper)
                .contains("THEN 'missing_logo'")
                .contains("THEN 'placeholder_logo'")
                .contains("THEN 'unavailable_logo'")
                .contains("ELSE 'brand_logo'")
                .contains("END AS logo_status")
                .contains("WHERE health_status = #{healthStatus}")
                .doesNotContain("logoStatus ==");
    }
}
