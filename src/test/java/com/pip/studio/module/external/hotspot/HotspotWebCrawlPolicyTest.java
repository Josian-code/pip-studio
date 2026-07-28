package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotWebCrawlPolicyTest {

    @Test
    void parsesRobotsAndOptionalSitemapWithCrawlerCommons() {
        HotspotWebCrawlPolicy policy = new HotspotWebCrawlPolicy();
        String robots = """
                User-agent: PipStudioBot
                Disallow: /private
                Crawl-delay: 3
                Sitemap: https://example.com/sitemap.xml
                """;
        String sitemap = """
                <?xml version="1.0" encoding="UTF-8"?>
                <urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
                  <url>
                    <loc>https://example.com/news/1</loc>
                    <lastmod>2026-07-14T08:00:00Z</lastmod>
                  </url>
                </urlset>
                """;

        HotspotWebCrawlPolicy.Decision allowed = policy.evaluate(
                "https://example.com/public",
                true,
                true,
                List.of(),
                url -> response(url.endsWith("robots.txt") ? robots : sitemap)
        );
        HotspotWebCrawlPolicy.Decision blocked = policy.evaluate(
                "https://example.com/private/article",
                true,
                false,
                List.of(),
                url -> response(robots)
        );

        assertThat(allowed.allowed()).isTrue();
        assertThat(allowed.status()).isEqualTo("loaded");
        assertThat(allowed.crawlDelayMillis()).isEqualTo(3000L);
        assertThat(allowed.sitemapUrls()).containsExactly("https://example.com/sitemap.xml");
        assertThat(allowed.sitemapEntryCount()).isEqualTo(1);
        assertThat(allowed.latestSitemapModified()).startsWith("2026-07-14T08:00:00Z");
        assertThat(blocked.allowed()).isFalse();
        assertThat(blocked.status()).isEqualTo("disallowed");
    }

    @Test
    void usesExplicitFailOpenPolicyWhenRobotsCannotBeLoaded() {
        HotspotWebCrawlPolicy.Decision decision = new HotspotWebCrawlPolicy().evaluate(
                "https://example.com/news",
                true,
                false,
                List.of(),
                url -> {
                    throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED);
                }
        );

        assertThat(decision.allowed()).isTrue();
        assertThat(decision.status()).isEqualTo("unavailable_allow");
    }

    private HotspotConfiguredRequest.Response response(String body) {
        return new HotspotConfiguredRequest.Response(
                body.getBytes(StandardCharsets.UTF_8),
                200,
                Map.of("Content-Type", List.of("application/xml; charset=utf-8")),
                "",
                1L
        );
    }
}
