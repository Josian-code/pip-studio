package com.pip.studio.module.inspiration.service.subscription;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 订阅发现 Mapper 查询契约测试。
 */
class InspirationDiscoveryMapperContractTest {

    @Test
    void subscriptionDiscoveryRequiresBusinessCapabilityNotSourceFormat() throws Exception {
        String mapperXml = Files.readString(Path.of(
                "src/main/resources/mapper/TbInspirationChannelMapper.xml"
        ));
        int start = mapperXml.indexOf("<sql id=\"discoverableSubscriptionChannel\">");
        int end = mapperXml.indexOf("</sql>", start);
        assertThat(start).isGreaterThanOrEqualTo(0);
        assertThat(end).isGreaterThan(start);
        String fragment = mapperXml.substring(start, end);

        assertThat(fragment)
                .doesNotContain("f_source_kind", "htmlToRss")
                .contains("c.f_workspace_id IS NULL")
                .contains("c.f_subscription_enabled = true")
                .contains("c.f_subscription_catalog_visible = true")
                .doesNotContain("c.f_followable = true")
                .doesNotContain("c.f_lifecycle_status = 'active'");
    }

    @Test
    void subscriptionDiscoveryReturnsTemplateRouteAndPlatformHomeFallback() throws Exception {
        String mapperXml = Files.readString(Path.of(
                "src/main/resources/mapper/TbInspirationChannelMapper.xml"
        ));
        int start = mapperXml.indexOf("<select id=\"listDiscoveryChannels\"");
        int end = mapperXml.indexOf("</select>", start);
        assertThat(start).isGreaterThanOrEqualTo(0);
        assertThat(end).isGreaterThan(start);
        String query = mapperXml.substring(start, end);

        assertThat(query)
                .contains("AS template_route")
                .contains("AS template_provider_type")
                .contains("c.f_lifecycle_status AS lifecycle_status")
                .contains("c.f_config_status AS config_status")
                .contains("c.f_manual_required AS manual_required")
                .contains("c.f_recommended_inspiration_type AS recommended_type")
                .contains("c.f_recommended_inspiration_type = #{inspirationType}")
                .doesNotContain("p.f_platform_type IN")
                .contains("COALESCE(NULLIF(c.f_home_url, ''), p.f_home_url, '') AS home_url");
    }

    @Test
    void discoveryChannelsPrioritizeParameterlessSubscriptionsBeforeTemplatesAndMaintenance() throws Exception {
        String mapperXml = Files.readString(Path.of(
                "src/main/resources/mapper/TbInspirationChannelMapper.xml"
        ));
        int start = mapperXml.indexOf("<select id=\"listDiscoveryChannels\"");
        int end = mapperXml.indexOf("</select>", start);
        assertThat(start).isGreaterThanOrEqualTo(0);
        assertThat(end).isGreaterThan(start);
        String query = mapperXml.substring(start, end);

        assertThat(query)
                .contains("c.f_entry_type = 'executable_channel'")
                .contains("c.f_followable = true")
                .contains("c.f_entry_type IN ('route_template', 'account_template', 'bridge_template')")
                .contains("COALESCE(c.f_template_schema_json -> 'properties', '{}'::jsonb) = '{}'::jsonb")
                .contains("THEN 0")
                .contains("THEN 1")
                .contains("ELSE 2")
                .doesNotContain("<if test=\"platformId != null\">\n            CASE");
    }
}
