package com.pip.studio.module.external.hotspot;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.rometools.modules.itunes.io.ITunesParser;
import com.rometools.modules.mediarss.io.MediaModuleParser;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotRomeModuleSanitizerTest {

    @Test
    void dropsOnlyMediaNodesWithoutUsableReferences() {
        HotspotRomeModuleSanitizer.SanitizedXml result = HotspotRomeModuleSanitizer.sanitize("""
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/">
                  <channel>
                    <item>
                      <title>Media RSS repair</title>
                      <link>https://example.com/posts/media-rss-repair</link>
                      <media:content type="video/mp4" />
                      <media:content url="https://cdn.example.com/video.mp4" type="video/mp4" />
                      <media:thumbnail />
                      <media:thumbnail url="https://cdn.example.com/cover.jpg" />
                    </item>
                  </channel>
                </rss>
                """);

        assertThat(result.changed()).isTrue();
        assertThat(result.removedNodeCount()).isEqualTo(2);
        assertThat(result.xml()).contains("https://cdn.example.com/video.mp4");
        assertThat(result.xml()).contains("https://cdn.example.com/cover.jpg");
        assertThat(result.xml()).containsOnlyOnce("<media:content");
        assertThat(result.xml()).containsOnlyOnce("<media:thumbnail");
    }

    @Test
    void preventsRomeMediaParserLogStormAndKeepsFeedItems() {
        Logger logger = (Logger) LoggerFactory.getLogger(MediaModuleParser.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            List<HotspotFetchedItem> items = HotspotFeedParser.parse("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/">
                      <channel>
                        <item>
                          <title>Malformed Media RSS remains collectible</title>
                          <link>https://example.com/posts/media-rss</link>
                          <media:content type="image/jpeg" />
                          <media:content
                            url="https://cdn.example.com/video.mp4"
                            type="video/mp4"
                            channels=""
                            bitrate="unknown"
                            duration=""
                            fileSize=""
                            framerate=""
                            height=""
                            samplingrate=""
                            width=""
                          />
                          <media:thumbnail url="https://cdn.example.com/media-rss.jpg" />
                        </item>
                      </channel>
                    </rss>
                    """, "Media RSS", 5);

            assertThat(items).singleElement()
                    .satisfies(item -> {
                        assertThat(item.title()).isEqualTo("Malformed Media RSS remains collectible");
                        assertThat(item.imageUrl()).isEqualTo("https://cdn.example.com/media-rss.jpg");
                    });
            assertThat(appender.list)
                    .extracting(ILoggingEvent::getFormattedMessage)
                    .noneMatch(message -> message.contains("Exception parsing content tag"));
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void removesInvalidItunesMetadataBeforeRomeCanAmplifyWarnings() {
        Logger logger = (Logger) LoggerFactory.getLogger(ITunesParser.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            List<HotspotFetchedItem> items = HotspotFeedParser.parse("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
                      <channel>
                        <item>
                          <title>Malformed iTunes metadata remains collectible</title>
                          <link>https://example.com/posts/itunes</link>
                          <itunes:image href="" />
                          <itunes:duration></itunes:duration>
                          <itunes:episode>037-038</itunes:episode>
                        </item>
                      </channel>
                    </rss>
                    """, "iTunes", 5);

            assertThat(items).singleElement()
                    .extracting(HotspotFetchedItem::title)
                    .isEqualTo("Malformed iTunes metadata remains collectible");
            assertThat(appender.list)
                    .extracting(ILoggingEvent::getFormattedMessage)
                    .noneMatch(message -> message.startsWith("Failed to parse")
                            || message.startsWith("Malformed URL"));
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void malformedXmlDoesNotWritePreSanitizerFatalErrorsToConsole() {
        PrintStream originalErr = System.err;
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        System.setErr(new PrintStream(stderr, true, StandardCharsets.UTF_8));
        try {
            HotspotRomeModuleSanitizer.SanitizedXml result = HotspotRomeModuleSanitizer.sanitize("""
                    <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/">
                      <channel>
                        <!-- invalid -- comment -->
                        <item><title>Malformed XML</title><media:content /></item>
                      </channel>
                    </rss>
                    """);

            assertThat(result.changed()).isFalse();
        } finally {
            System.setErr(originalErr);
        }

        assertThat(stderr.toString(StandardCharsets.UTF_8)).isBlank();
    }
}
