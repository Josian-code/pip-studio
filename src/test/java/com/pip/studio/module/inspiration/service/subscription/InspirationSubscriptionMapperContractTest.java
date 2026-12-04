package com.pip.studio.module.inspiration.service.subscription;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 订阅时间流 Mapper 查询契约测试。
 */
class InspirationSubscriptionMapperContractTest {

    private static final Path MAPPER_XML = Path.of(
            "src/main/resources/mapper/TbInspirationChannelItemMapper.xml"
    );
    private static final String READABLE_LIFECYCLE_FILTER =
            "c.f_lifecycle_status IN ('active', 'paused', 'restricted')";

    @Test
    void operationFilterUsesPrimaryDisplayStateBeforeCountingAndPagination() throws Exception {
        String xml = Files.readString(Path.of("src/main/resources/mapper/TbInspirationChannelMapper.xml"));
        String state = xml.substring(xml.indexOf("<sql id=\"channelOperationStatus\""),
                xml.indexOf("</sql>", xml.indexOf("<sql id=\"channelOperationStatus\"")));
        assertThat(state).contains("THEN 'disabled'", "THEN 'candidate'", "THEN 'paused'", "THEN 'abnormal'", "ELSE 'normal'",
                "'observing'", "f_credential_profile_key");
        assertThat(state).doesNotContain("'never_succeeded'", "'template'", "'unknown'", "NOT EXISTS", "f_finished_time");
        assertThat(state.indexOf("THEN 'disabled'")).isLessThan(state.indexOf("THEN 'abnormal'"));
        assertThat(state.indexOf("THEN 'paused'")).isLessThan(state.indexOf("THEN 'abnormal'"));
        String filter = xml.substring(xml.indexOf("<sql id=\"governanceChannelFromWhere\""),
                xml.indexOf("</sql>", xml.indexOf("<sql id=\"governanceChannelFromWhere\"")));
        assertThat(filter).contains("issueStatus.startsWith('display_')",
                "refid=\"channelOperationStatus\"", "#{displayStatus}");
        var configuration = new org.apache.ibatis.session.Configuration();
        try (var input = Files.newInputStream(Path.of("src/main/resources/mapper/TbInspirationChannelMapper.xml"))) {
            new org.apache.ibatis.builder.xml.XMLMapperBuilder(input, configuration,
                    "TbInspirationChannelMapper.xml", configuration.getSqlFragments()).parse();
        }
        for (String statement : java.util.List.of("listGovernanceChannels", "countGovernanceChannels")) {
            var parameters = new java.util.HashMap<String, Object>();
            parameters.put("issueStatus", "display_normal");
            parameters.put("limit", 10);
            parameters.put("offset", 0);
            var bound = configuration.getMappedStatement(
                    "com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper." + statement)
                    .getBoundSql(parameters);
            assertThat(bound.getAdditionalParameter("displayStatus")).isEqualTo("normal");
            assertThat(bound.getSql()).contains("THEN 'abnormal'", "ELSE 'normal'");
            assertThat(bound.getParameterMappings()).anyMatch(mapping -> "displayStatus".equals(mapping.getProperty()));
        }
    }

    @Test
    void discoveryVisibilityAndPausedSortingMatchTheSharedChannelPolicy() throws Exception {
        String xml = Files.readString(Path.of("src/main/resources/mapper/TbInspirationChannelMapper.xml"));
        String fragment = xml.substring(xml.indexOf("<sql id=\"discoverableSubscriptionChannel\""),
                xml.indexOf("</sql>", xml.indexOf("<sql id=\"discoverableSubscriptionChannel\"")));
        assertThat(fragment).contains("c.f_subscription_catalog_visible = true", "c.f_compliance_status = 'allowed'",
                "c.f_lifecycle_status IN ('active', 'paused')", "c.f_config_status = 'ready'", "c.f_manual_required = false");
        String list = xml.substring(xml.indexOf("<select id=\"listDiscoveryChannels\""), xml.indexOf("<select id=\"countDiscoveryChannels\""));
        assertThat(list).contains("c.f_lifecycle_status IN ('active', 'paused')", "refid=\"popularDiscoveryPool\"",
                "FROM popular_channels", "ORDER BY format_position, subscriber_count DESC");
        String count = xml.substring(xml.indexOf("<select id=\"countDiscoveryChannels\""));
        assertThat(count).contains("refid=\"popularDiscoveryPool\"", "SELECT COUNT(*) FROM popular_channels");
        String pool = xml.substring(xml.indexOf("<sql id=\"popularDiscoveryPool\""), xml.indexOf("<select id=\"listDiscoveryChannels\""));
        assertThat(pool).contains("GROUP BY instance.f_template_channel_id", "COUNT(DISTINCT f.f_workspace_id)",
                "f.f_follow_status = 'active'", "JOIN tb_inspiration_channel c ON c.f_id = usage.template_id",
                "CONCAT('template:', c.f_id)", "usage.subscriber_count");
        assertThat(pool).contains("COUNT(DISTINCT f.f_workspace_id)", "PARTITION BY f_recommended_inspiration_type, platform_id")
                .containsSubsequence("DISTINCT ON (source)", "FROM distinct_feeds", "PARTITION BY f_recommended_inspiration_type",
                        "AS format_position", "WHERE format_position &lt;= 100");
        assertThat(pool.substring(pool.indexOf("WHERE <include"))).doesNotContain("popularDiscoveryPriority");
    }

    @Test
    void subscriptionTimelineKeepsCachedItemsReadableDuringChannelMaintenance() throws Exception {
        String query = selectQuery("listSubscriptionTimeline");

        assertThat(query)
                .contains(READABLE_LIFECYCLE_FILTER)
                .doesNotContain("c.f_lifecycle_status = 'active'");
    }

    @Test
    void subscriptionDetailKeepsCachedItemReadableDuringChannelMaintenance() throws Exception {
        String query = selectQuery("selectReadableSubscriptionDetail");

        assertThat(query)
                .contains(READABLE_LIFECYCLE_FILTER)
                .doesNotContain("c.f_lifecycle_status = 'active'");
    }

    @Test
    void hotspotSourceDetailRequiresAnActiveHotspotAssociation() throws Exception {
        String query = selectQuery("selectHotspotSourceDetail");

        assertThat(query)
                .contains("c.f_hotlist_enabled = true")
                .contains("h.f_id = #{hotspotItemId}")
                .contains("h.f_source_channel_item_ids_json @&gt; jsonb_build_array(i.f_id)");
    }

    @Test
    void readingCountsAndCursorsUseTheSameChannelGovernanceFilters() throws Exception {
        for (String statement : java.util.List.of(
                "listSubscriptionTimeline", "selectReadableSubscriptionDetail",
                "listLatestSubscriptionCursors", "selectHotspotSourceDetail")) {
            assertThat(selectQuery(statement)).as(statement)
                    .contains("c.f_entry_type = 'executable_channel'")
                    .contains(READABLE_LIFECYCLE_FILTER)
                    .contains("c.f_compliance_status != 'blocked'");
        }
        String unread = Files.readString(Path.of("src/main/resources/mapper/TbInspirationUserFollowMapper.xml"));
        assertThat(unread.substring(unread.indexOf("<select id=\"listUnreadCounts\"")))
                .contains("c.f_entry_type = 'executable_channel'")
                .contains(READABLE_LIFECYCLE_FILTER)
                .contains("c.f_compliance_status != 'blocked'");
        assertThat(selectQuery("listDiscoveryChannelPreview"))
                .contains("c.f_compliance_status = 'allowed'")
                .contains("c.f_workspace_id IS NULL");
    }

    @Test
    void subscriptionTimelineUsesFeedContentWithoutPageExtractionEvidence() throws Exception {
        String query = sqlFragment("contentAvailableExpression");

        assertThat(query)
                .contains("i.f_content_storage_key")
                .contains("i.f_content_body")
                .contains("i.f_summary")
                .doesNotContain("contentEvidence,status")
                .doesNotContain("contentEvidence,quality");
    }

    @Test
    void historicalContentJobRecognizesEveryFeedCollectionShape() throws Exception {
        String query = selectQuery("usesFeedContentByItemId");

        assertThat(query)
                .contains("c.f_source_kind = 'rss'")
                .contains("c.f_collect_mode = 'rss'")
                .contains("'htmlToRss'");
    }

    @Test
    void subscriptionQueriesUseCapabilityWithoutRemovingWorkspaceIsolation() throws Exception {
        for (String statement : java.util.List.of("listSubscriptionTimeline", "selectReadableSubscriptionDetail", "listLatestSubscriptionCursors")) {
            assertThat(selectQuery(statement))
                    .doesNotContain("c.f_source_kind =", "htmlToRss")
                    .contains("c.f_subscription_enabled = true")
                    .contains("c.f_workspace_id = #{workspaceId}")
                    .contains("i.f_workspace_id = #{workspaceId}");
        }
        String directory = Files.readString(Path.of("src/main/resources/mapper/TbInspirationChannelMapper.xml"));
        assertThat(directory).doesNotContain("f_source_kind = 'rss'", "htmlToRss")
                .contains("channel.f_subscription_enabled = true");
    }

    private String selectQuery(String statementId) throws Exception {
        String mapperXml = Files.readString(MAPPER_XML);
        int start = mapperXml.indexOf("<select id=\"" + statementId + "\"");
        int end = mapperXml.indexOf("</select>", start);
        assertThat(start).isGreaterThanOrEqualTo(0);
        assertThat(end).isGreaterThan(start);
        return mapperXml.substring(start, end);
    }

    private String sqlFragment(String fragmentId) throws Exception {
        String mapperXml = Files.readString(MAPPER_XML);
        int start = mapperXml.indexOf("<sql id=\"" + fragmentId + "\"");
        int end = mapperXml.indexOf("</sql>", start);
        assertThat(start).isGreaterThanOrEqualTo(0);
        assertThat(end).isGreaterThan(start);
        return mapperXml.substring(start, end);
    }
}
