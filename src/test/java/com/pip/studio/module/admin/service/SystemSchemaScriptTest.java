package com.pip.studio.module.admin.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SystemSchemaScriptTest {

    @Test
    void systemSchemaContainsConfigAndDictionaryTables() throws Exception {
        String schema = Files.readString(Path.of("sql/system/01_schema.sql"));
        String initData = Files.readString(Path.of("sql/system/02_init_data.sql"));
        String checks = Files.readString(Path.of("sql/system/01_schema.sql"));

        assertThat(schema)
                .contains("CREATE TABLE IF NOT EXISTS tb_system_setting")
                .contains("CREATE TABLE IF NOT EXISTS tb_dict_type")
                .contains("CREATE TABLE IF NOT EXISTS tb_dict_data")
                .contains("CREATE TABLE IF NOT EXISTS tb_admin_permission_grant")
                .contains("ux_tb_dict_type_en_name")
                .contains("ux_tb_dict_data_type_value")
                .doesNotContainIgnoringCase("FOREIGN KEY")
                .doesNotContainIgnoringCase("CHECK (");
        assertThat(initData).contains("'web.config', '{}'");
        assertThat(checks)
                .contains("('tb_dict_type')")
                .contains("('tb_dict_data')");
    }
}
