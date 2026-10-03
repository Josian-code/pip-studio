package com.pip.studio.module.system;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** W6 只读结构检查的静态契约；不连接数据库，也不执行 SQL。 */
class SchemaChecksContractTest {
    private static final Path SCHEMA_CHECKS = Path.of("sql/system/01_schema.sql");
    private static final Pattern MUTATING_STATEMENT = Pattern.compile(
            "(?im)^\\s*(alter|begin|commit|create|delete|drop|insert|set|truncate|update)\\b");

    @Test
    void checksRemainCatalogOnlyAndCoverW6ReleaseObjects() throws Exception {
        var sql = Files.readString(SCHEMA_CHECKS);

        assertThat(MUTATING_STATEMENT.matcher(sql).find()).isFalse();
        assertThat(sql).contains(
                "tb_content_image_edit_input",
                "tb_content_image_edit_candidate",
                "tb_platform_account",
                "tb_platform_rule_test_grant",
                "tb_publish_package_version",
                "f_connection_binding_json",
                "f_protocol_binding_snapshot_json",
                "f_credential_version",
                "f_external_identity_hash",
                "f_auth_expires_at",
                "f_execution_contract_hash",
                "uk_tb_content_image_edit_input_request",
                "uk_tb_content_image_edit_input_command",
                "idx_tb_content_image_edit_input_item",
                "uk_tb_content_image_edit_candidate_input",
                "uk_tb_content_image_edit_candidate_job",
                "uk_tb_content_image_edit_candidate_adopted",
                "uk_tb_publish_package_version_request");
    }
}
