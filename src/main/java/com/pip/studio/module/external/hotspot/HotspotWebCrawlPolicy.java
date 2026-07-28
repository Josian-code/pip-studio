package com.pip.studio.module.external.hotspot;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.pip.studio.common.util.JsonPayloads;
import crawlercommons.robots.SimpleRobotRules;
import crawlercommons.robots.SimpleRobotRulesParser;
import crawlercommons.sitemaps.AbstractSiteMap;
import crawlercommons.sitemaps.SiteMap;
import crawlercommons.sitemaps.SiteMapIndex;
import crawlercommons.sitemaps.SiteMapParser;
import crawlercommons.sitemaps.SiteMapURL;

import java.net.URI;
import java.net.URL;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Function;

/**
 * HTML 来源 robots 与 Sitemap 策略，协议解析复用 crawler-commons。
 */
final class HotspotWebCrawlPolicy {

    private static final String USER_AGENT = "PipStudioBot";
    private static final int MAX_SITEMAPS_PER_SOURCE = 3;
    private static final int MAX_SITEMAP_ENTRIES = 200;

    private final Cache<String, RobotsSnapshot> robotsCache = Caffeine.newBuilder()
            .maximumSize(4096)
            .expireAfterWrite(Duration.ofMinutes(30))
            .build();
    private final Cache<String, SitemapSnapshot> sitemapCache = Caffeine.newBuilder()
            .maximumSize(4096)
            .expireAfterWrite(Duration.ofMinutes(30))
            .build();

    /**
     * 对 HTML 来源执行 robots 判定，并按需解析 Sitemap 元数据。
     */
    public Decision evaluate(
            String targetUrl,
            boolean respectRobots,
            boolean discoverSitemap,
            List<String> configuredSitemapUrls,
            Function<String, HotspotConfiguredRequest.Response> loader
    ) {
        String safeTargetUrl = JsonPayloads.valueOrEmpty(targetUrl).strip();
        if (safeTargetUrl.isBlank() || !respectRobots || loader == null) {
            return Decision.allowed(
                    respectRobots ? "unavailable_allow" : "disabled",
                    "",
                    0L,
                    List.of(),
                    0,
                    ""
            );
        }
        String origin = origin(safeTargetUrl);
        if (origin.isBlank()) {
            return Decision.allowed("invalid_target_allow", "", 0L, List.of(), 0, "");
        }
        String robotsUrl = origin + "/robots.txt";
        RobotsSnapshot robots = robotsCache.get(robotsUrl, ignored -> loadRobots(robotsUrl, loader));
        if (robots == null) {
            return Decision.allowed("unavailable_allow", robotsUrl, 0L, List.of(), 0, "");
        }
        boolean allowed = robots.rules() == null || robots.rules().isAllowed(safeTargetUrl);
        LinkedHashSet<String> sitemapUrls = new LinkedHashSet<>(robots.sitemapUrls());
        if (configuredSitemapUrls != null) {
            configuredSitemapUrls.stream()
                    .map(value -> JsonPayloads.valueOrEmpty(value).strip())
                    .filter(value -> !value.isBlank())
                    .forEach(sitemapUrls::add);
        }
        if (!allowed || !discoverSitemap || sitemapUrls.isEmpty()) {
            return new Decision(
                    allowed,
                    allowed ? robots.status() : "disallowed",
                    robotsUrl,
                    Math.max(0L, robots.crawlDelayMillis()),
                    List.copyOf(sitemapUrls),
                    0,
                    ""
            );
        }
        int entryCount = 0;
        Instant latestModified = null;
        List<String> inspected = sitemapUrls.stream()
                .limit(MAX_SITEMAPS_PER_SOURCE)
                .toList();
        for (String sitemapUrl : inspected) {
            SitemapSnapshot snapshot = sitemapCache.get(
                    sitemapUrl,
                    ignored -> loadSitemap(sitemapUrl, loader)
            );
            if (snapshot == null) {
                continue;
            }
            entryCount = Math.min(MAX_SITEMAP_ENTRIES, entryCount + snapshot.entryCount());
            if (snapshot.latestModified() != null
                    && (latestModified == null || snapshot.latestModified().isAfter(latestModified))) {
                latestModified = snapshot.latestModified();
            }
        }
        return new Decision(
                true,
                robots.status(),
                robotsUrl,
                Math.max(0L, robots.crawlDelayMillis()),
                inspected,
                entryCount,
                latestModified == null ? "" : latestModified.toString()
        );
    }

    private RobotsSnapshot loadRobots(
            String robotsUrl,
            Function<String, HotspotConfiguredRequest.Response> loader
    ) {
        try {
            HotspotConfiguredRequest.Response response = loader.apply(robotsUrl);
            if (response == null || response.payloadBytes() == 0L) {
                return RobotsSnapshot.allowAll("empty_allow", robotsUrl);
            }
            SimpleRobotRulesParser parser = new SimpleRobotRulesParser();
            SimpleRobotRules rules = parser.parseContent(
                    robotsUrl,
                    response.bodyBytes(),
                    JsonPayloads.blankDefault(response.firstHeaderValue("Content-Type"), "text/plain"),
                    USER_AGENT
            );
            if (rules == null) {
                return RobotsSnapshot.allowAll("parse_failed_allow", robotsUrl);
            }
            return new RobotsSnapshot(
                    rules,
                    "loaded",
                    robotsUrl,
                    Math.max(0L, rules.getCrawlDelay()),
                    rules.getSitemaps() == null ? List.of() : List.copyOf(rules.getSitemaps())
            );
        } catch (HotspotUpstreamRateLimitException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            return RobotsSnapshot.allowAll("unavailable_allow", robotsUrl);
        }
    }

    private SitemapSnapshot loadSitemap(
            String sitemapUrl,
            Function<String, HotspotConfiguredRequest.Response> loader
    ) {
        try {
            HotspotConfiguredRequest.Response response = loader.apply(sitemapUrl);
            if (response == null || response.payloadBytes() == 0L) {
                return SitemapSnapshot.empty();
            }
            URL url = URI.create(sitemapUrl).toURL();
            AbstractSiteMap sitemap = new SiteMapParser(false).parseSiteMap(
                    JsonPayloads.blankDefault(response.firstHeaderValue("Content-Type"), "application/xml"),
                    response.bodyBytes(),
                    url
            );
            if (sitemap instanceof SiteMap map) {
                Collection<SiteMapURL> urls = map.getSiteMapUrls();
                Instant latest = latestModified(
                        urls == null ? List.of() : urls.stream().map(SiteMapURL::getLastModified).toList()
                );
                return new SitemapSnapshot(
                        Math.min(MAX_SITEMAP_ENTRIES, urls == null ? 0 : urls.size()),
                        latest
                );
            }
            if (sitemap instanceof SiteMapIndex index) {
                Collection<AbstractSiteMap> children = index.getSitemaps();
                Instant latest = latestModified(
                        children == null ? List.of() : children.stream().map(AbstractSiteMap::getLastModified).toList()
                );
                return new SitemapSnapshot(
                        Math.min(MAX_SITEMAP_ENTRIES, children == null ? 0 : children.size()),
                        latest
                );
            }
        } catch (RuntimeException ignored) {
            return SitemapSnapshot.empty();
        } catch (Exception ignored) {
            return SitemapSnapshot.empty();
        }
        return SitemapSnapshot.empty();
    }

    private Instant latestModified(List<Date> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        return values.stream()
                .filter(value -> value != null)
                .map(Date::toInstant)
                .max(Comparator.naturalOrder())
                .orElse(null);
    }

    private String origin(String value) {
        try {
            URI uri = URI.create(value);
            if (uri.getScheme() == null || uri.getRawAuthority() == null) {
                return "";
            }
            return uri.getScheme().toLowerCase() + "://" + uri.getRawAuthority();
        } catch (Exception ignored) {
            return "";
        }
    }

    record Decision(
            boolean allowed,
            String status,
            String robotsUrl,
            long crawlDelayMillis,
            List<String> sitemapUrls,
            int sitemapEntryCount,
            String latestSitemapModified
    ) {

        Decision {
            status = JsonPayloads.valueOrEmpty(status).strip();
            robotsUrl = JsonPayloads.valueOrEmpty(robotsUrl).strip();
            crawlDelayMillis = Math.max(0L, crawlDelayMillis);
            sitemapUrls = sitemapUrls == null ? List.of() : List.copyOf(sitemapUrls);
            sitemapEntryCount = Math.max(0, sitemapEntryCount);
            latestSitemapModified = JsonPayloads.valueOrEmpty(latestSitemapModified).strip();
        }

        static Decision allowed(
                String status,
                String robotsUrl,
                long crawlDelayMillis,
                List<String> sitemapUrls,
                int sitemapEntryCount,
                String latestSitemapModified
        ) {
            return new Decision(
                    true,
                    status,
                    robotsUrl,
                    crawlDelayMillis,
                    sitemapUrls,
                    sitemapEntryCount,
                    latestSitemapModified
            );
        }
    }

    private record RobotsSnapshot(
            SimpleRobotRules rules,
            String status,
            String robotsUrl,
            long crawlDelayMillis,
            List<String> sitemapUrls
    ) {

        static RobotsSnapshot allowAll(String status, String robotsUrl) {
            return new RobotsSnapshot(
                    new SimpleRobotRules(SimpleRobotRules.RobotRulesMode.ALLOW_ALL),
                    status,
                    robotsUrl,
                    0L,
                    List.of()
            );
        }
    }

    private record SitemapSnapshot(int entryCount, Instant latestModified) {

        static SitemapSnapshot empty() {
            return new SitemapSnapshot(0, null);
        }
    }
}
