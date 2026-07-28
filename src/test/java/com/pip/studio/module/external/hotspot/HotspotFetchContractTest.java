package com.pip.studio.module.external.hotspot;

import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotFetchContractTest {

    @Test
    void externalResultDoesNotAttachChannelBusinessSemantics() {
        HotspotFetchChannelDTO channel = new HotspotFetchChannelDTO(
                "openai-news",
                "OpenAI News",
                "rss",
                "https://openai.com/news/",
                "{}",
                "UTC"
        );

        HotspotFetchResult result = HotspotFetchResult.success(channel, List.of(), "", false);

        assertThat(result.sourceKey()).isEqualTo("openai-news");
        assertThat(result.items()).isEmpty();
    }

    @Test
    void fetchedItemExposesMetricPromptAndMediaContractWithoutDuplicateStorageField() {
        HotspotFetchedItem item = HotspotFetchedItem.sourceItem(
                "Prompt case",
                "Example",
                "https://example.com/item",
                "https://example.com/cover.png",
                10D,
                "summary",
                "2026-07-12T00:00:00Z",
                "item-1",
                1,
                "10",
                "{\"likes\":10}",
                "author",
                "",
                "digest"
        ).withContent("text", "cinematic product prompt", "2026-07-12T00:00:00Z");

        assertThat(item.metricJson()).isEqualTo("{\"likes\":10}");
        assertThat(item.contentBody()).isEqualTo("cinematic product prompt");
        assertThat(item.imageUrl()).isEqualTo("https://example.com/cover.png");
    }
}
