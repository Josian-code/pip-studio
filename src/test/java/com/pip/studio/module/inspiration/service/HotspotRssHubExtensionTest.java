package com.pip.studio.module.inspiration.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pip Studio 自维护 RSSHub 路由契约。
 */
class HotspotRssHubExtensionTest {

    @Test
    void twitterUserRouteFallsBackToThePublicEmbeddedTimelineWithoutCredentials() throws Exception {
        String dockerfile = Files.readString(Path.of("docker/rsshub/Dockerfile"));
        String compose = Files.readString(Path.of("docker/rsshub/docker-compose.yml"));
        String route = Files.readString(Path.of("docker/rsshub/routes/twitter/user.ts"));

        assertThat(dockerfile)
                .contains("routes/twitter/user.ts")
                .contains("twitter-user-*.mjs")
                .contains("ca-certificates");
        assertThat(compose)
                .contains("PROXY_URI: http://host.docker.internal:7890")
                .contains("PROXY_STRATEGY: all")
                .contains("host.docker.internal:host-gateway")
                .doesNotContain(".env.example");
        assertThat(route)
                .contains("falling back to the public embedded timeline")
                .contains("https://syndication.twitter.com/srv/timeline-profile/screen-name/")
                .contains("execFileAsync('curl'")
                .contains("'--http1.1'")
                .contains("encodeURIComponent(id)")
                .doesNotContain("exec(")
                .doesNotContain("shell:");
    }

    @Test
    void weiboNewsRouteReusesUpstreamCookieRuntimeAndKeepsRankingEvidence() throws Exception {
        String dockerfile = Files.readString(Path.of("docker/rsshub/Dockerfile"));
        String compose = Files.readString(Path.of("docker/rsshub/docker-compose.yml"));
        String route = Files.readString(Path.of("docker/rsshub/routes/weibo/search/news.ts"));
        String referenceAudit = Files.readString(Path.of(
                "tools/hotspot-reference-audit.mjs"
        ));
        String workbookGenerator = Files.readString(Path.of(
                "tools/hotspot-channel-catalog-workbook.py"
        ));

        assertThat(dockerfile)
                .contains("diygod/rsshub@sha256:")
                .contains("git checkout HEAD -- lib scripts assets/build")
                .contains("--prod=false --ignore-scripts")
                .contains("npm run build")
                .contains("weibo-news-*.mjs");
        assertThat(compose)
                .contains("image: pip/studio-rsshub:1.0.0")
                .contains("RSSHUB_BASE_IMAGE");
        assertThat(route)
                .contains("path: '/search/news'")
                .contains("filter_type%3Dsocial")
                .contains("from '../utils'")
                .contains("weiboUtils.tryWithCookies")
                .contains("const seenTopics = new Set<string>()")
                .contains("guid: `weibo-news:${topicKey}`")
                .contains("https://s.weibo.com/weibo?q=")
                .doesNotContain("guid: String(item.itemid")
                .contains("statistics:")
                .contains("views: heat")
                .doesNotContain("hot-api.vhan.eu.org");
        assertThat(referenceAudit)
                .contains("[\"HotList-Web:wbNews\", \"current:weibo-news\"]")
                .doesNotContain(
                        "\"HotList-Web:wbNews\",\n"
                                + "  \"Next-Daily-Hot:dongchedi\""
                );
        assertThat(workbookGenerator)
                .contains("(\"weibo\", \"news\"): \"要闻\"")
                .contains("implemented_targets = {")
                .contains("\"weibo-news\"")
                .contains("已通过自建 RSSHub /weibo/search/news 接入微博要闻")
                .doesNotContain("只有 HotList-Web 的“微博要闻”展示配置");
    }
}
