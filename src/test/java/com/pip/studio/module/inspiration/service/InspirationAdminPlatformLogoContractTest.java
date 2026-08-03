package com.pip.studio.module.inspiration.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class InspirationAdminPlatformLogoContractTest {

    @Test
    void platformMapperKeepsFourLogoStatesAndMatchingFiltersAligned() throws Exception {
        String mapper = Files.readString(Path.of("src/main/resources/mapper/TbInspirationPlatformMapper.xml"));

        assertThat(mapper)
                .contains("THEN 'missing_logo'")
                .contains("THEN 'placeholder_logo'")
                .contains("THEN 'unavailable_logo'")
                .contains("ELSE 'brand_logo'")
                .contains("logoStatus == 'brand_logo'")
                .contains("logoStatus == 'placeholder_logo'")
                .contains("logoStatus == 'missing_logo'")
                .contains("logoStatus == 'unavailable_logo'");
    }
}
