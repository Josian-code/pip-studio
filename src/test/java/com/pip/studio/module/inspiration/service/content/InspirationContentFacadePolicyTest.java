package com.pip.studio.module.inspiration.service.content;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InspirationContentFacadePolicyTest {

    @Test
    void rssSourceUsesFeedContentEvenWhenExecutedByAdapter() {
        assertThat(InspirationContentFacadePolicy.usesFeedContent("rss", "adapter")).isTrue();
    }

    @Test
    void nonRssCollectionModesRequireExtractedContent() {
        assertThat(InspirationContentFacadePolicy.usesFeedContent("json", "json")).isFalse();
        assertThat(InspirationContentFacadePolicy.usesFeedContent("html", "html")).isFalse();
        assertThat(InspirationContentFacadePolicy.usesFeedContent("adapter", "adapter")).isFalse();
    }

    @Test
    void feedContentIgnoresHistoricalPageExtractionFailure() {
        assertThat(InspirationContentFacadePolicy.feedUserStatus("failed", true)).isEqualTo("ready");
        assertThat(InspirationContentFacadePolicy.feedContentSource(false, true, false))
                .isEqualTo("feed-summary");
    }

    @Test
    void storedFeedBodyDoesNotDependOnPageExtractionEvidence() {
        assertThat(InspirationContentFacadePolicy.hasFeedBody(
                "",
                "pipfile/10/inspiration/body.html",
                "Feed title",
                "Feed summary",
                "{\"contentEvidence\":{\"status\":\"failed\"}}"
        )).isTrue();
    }
}
