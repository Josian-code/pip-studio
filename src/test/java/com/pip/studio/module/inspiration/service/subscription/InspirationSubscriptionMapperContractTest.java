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
