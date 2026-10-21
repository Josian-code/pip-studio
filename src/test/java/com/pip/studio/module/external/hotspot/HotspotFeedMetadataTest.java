package com.pip.studio.module.external.hotspot;

import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import static org.assertj.core.api.Assertions.assertThat;

class HotspotFeedMetadataTest {
    @Test
    void reusedRssDocumentPreservesExistingDescendantMetadataAndRelativeUrls() {
        var parsed = parse("""
                <rss version="2.0"><channel><title>Channel</title><link>/home</link>
                <description>Channel description</description><image><url>/icon.png</url></image>
                <item><title>Entry</title><link>/entry</link><guid>entry-1</guid>
                <description>Entry description</description></item></channel></rss>
                """);
        assertThat(parsed.items()).hasSize(1);
        assertThat(parsed.metadata().path("title").asText()).isEqualTo("Channel Entry");
        assertThat(parsed.metadata().path("description").asText()).isEqualTo("Channel description Entry description");
        assertThat(parsed.metadata().path("homeUrl").asText()).isEqualTo("https://example.com/home");
        assertThat(parsed.metadata().path("iconUrl").asText()).isEqualTo("https://example.com/icon.png");
    }

    @Test
    void reusedAtomDocumentPreservesDeletionSignalsMetadataAndLiveEntries() {
        var parsed = parse("""
                <feed xmlns="http://www.w3.org/2005/Atom" xmlns:at="http://purl.org/atompub/tombstones/1.0">
                <title>Atom feed</title><id>https://example.com/feed</id><updated>2026-10-12T00:00:00Z</updated>
                <link rel="self" href="/feed"/><link rel="alternate" href="/home"/><icon>/icon.png</icon>
                <at:deleted-entry ref="urn:deleted:1" when="2026-10-11T00:00:00Z"/>
                <entry><id>urn:entry:1</id><title>Live entry</title><link href="/entry"/>
                <updated>2026-10-12T00:00:00Z</updated><summary>Summary</summary></entry></feed>
                """);
        assertThat(parsed.items()).hasSize(2);
        assertThat(parsed.items().getFirst().sourceLifecycle()).isEqualTo(HotspotFetchedItem.SOURCE_LIFECYCLE_DELETED);
        assertThat(parsed.items().getLast().title()).isEqualTo("Live entry");
        assertThat(parsed.metadata().path("title").asText()).isEqualTo("Atom feed Live entry");
        assertThat(parsed.metadata().path("homeUrl").asText()).isEqualTo("https://example.com/home");
        assertThat(parsed.metadata().path("iconUrl").asText()).isEqualTo("https://example.com/icon.png");
    }

    private RomeHotspotFeedParser.ParsedFeed parse(String xml) {
        return RomeHotspotFeedParser.parsePrimaryDetails(xml.getBytes(StandardCharsets.UTF_8),
                "application/xml; charset=UTF-8", "test", "https://example.com/", "https://example.com/feed", 0);
    }
}
