package com.pip.studio.common.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotJobTypeEnumTest {

    @Test
    void exposesHotspotJobTypesForExecutionRouting() {
        assertThat(HotspotJobTypeEnum.userVisibleValues())
                .containsExactly(
                        "hotspot_global_refresh",
                        "hotspot_expansion_generate",
                        "inspiration.subscription.expansion",
                        "inspiration_opml_import"
                );
        assertThat(HotspotJobTypeEnum.queueValues())
                .containsExactly(
                        "hotspot_global_refresh",
                        "hotspot_expansion_generate",
                        "inspiration.subscription.expansion",
                        "inspiration_admin_batch_governance",
                        "inspiration_original_content_fetch",
                        "inspiration_admin_opml_import",
                        "inspiration_opml_import"
                );

        assertThat(HotspotJobTypeEnum.isHotspotJobType("hotspot_global_refresh")).isTrue();
        assertThat(HotspotJobTypeEnum.isHotspotJobType("inspiration_original_content_fetch")).isTrue();
        assertThat(HotspotJobTypeEnum.isHotspotJobType("hotspot_worker_collect")).isFalse();
        assertThat(HotspotJobTypeEnum.isHotspotJobType("hotspot_enrichment_generate")).isFalse();
        assertThat(HotspotJobTypeEnum.isHotspotJobType("article_generate")).isFalse();
        assertThat(HotspotJobTypeEnum.isRefreshTask("hotspot_global_refresh")).isTrue();
        assertThat(HotspotJobTypeEnum.isRefreshTask("hotspot_expansion_generate")).isFalse();
        assertThat(HotspotJobTypeEnum.isRefreshTask("inspiration_opml_import")).isFalse();
        assertThat(HotspotJobTypeEnum.fromValue("hotspot_expansion_generate"))
                .contains(HotspotJobTypeEnum.EXPANSION_GENERATE);
        assertThat(HotspotJobTypeEnum.fromValue("inspiration_original_content_fetch"))
                .contains(HotspotJobTypeEnum.ORIGINAL_CONTENT_FETCH);
        assertThat(HotspotJobTypeEnum.fromValue("inspiration_opml_import"))
                .contains(HotspotJobTypeEnum.OPML_IMPORT);
    }

    @Test
    void carriesJobPresentationAndFactMetadata() {
        assertThat(HotspotJobTypeEnum.GLOBAL_REFRESH.getDesc()).isEqualTo("全球热点刷新");
        assertThat(HotspotJobTypeEnum.GLOBAL_REFRESH.getQueueLabel()).isEqualTo("刷新全球热点渠道");
        assertThat(HotspotJobTypeEnum.GLOBAL_REFRESH.getFactSourceType()).isEqualTo("inspiration.hotspotChannelRefresh");
        assertThat(HotspotJobTypeEnum.GLOBAL_REFRESH.getFactArtifactTitle()).isEqualTo("全球热点刷新结果");

        assertThat(HotspotJobTypeEnum.EXPANSION_GENERATE.getFactSourceType()).isEqualTo("inspiration.hotspotExpansion");
        assertThat(HotspotJobTypeEnum.ORIGINAL_CONTENT_FETCH.getFactSourceType())
                .isEqualTo("inspiration.originalContent");
        assertThat(HotspotJobTypeEnum.OPML_IMPORT.getFactSourceType()).isEqualTo("inspiration.opmlImport");
    }
}
