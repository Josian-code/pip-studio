package com.pip.studio.module.inspiration.service.content;

import com.pip.studio.module.inspiration.model.dto.InspirationMediaDTO;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OriginalContentReadabilityPolicyTest {

    @Test
    void rejectsLegacyJsoupBodyUntilItIsReExtracted() {
        String metaJson = """
                {"contentEvidence":{"source":"page-jsoup","extractor":"jsoup-article-fallback","extractorVersion":"2"}}
                """;

        assertThat(OriginalContentReadabilityPolicy.hasReadableContent(
                "<p>旧版整页壳中的大量文本</p>",
                "",
                "文章标题",
                "",
                "",
                metaJson
        )).isFalse();
    }

    @Test
    void acceptsCurrentJsoupBodyAndDoesNotUseMetadataSizeAsEvidence() {
        String metaJson = """
                {"contentEvidence":{"source":"page-jsoup","extractor":"jsoup-article-fallback","extractorVersion":"7"}}
                """;

        assertThat(OriginalContentReadabilityPolicy.hasReadableContent(
                "<p>新版抽取确认的真实正文内容</p>",
                "",
                "文章标题",
                "文章摘要",
                "作者",
                metaJson
        )).isTrue();
        assertThat(OriginalContentReadabilityPolicy.hasReadableContent(
                "",
                "",
                "文章标题",
                "文章摘要",
                "作者",
                "{}"
        )).isFalse();
    }

    @Test
    void rejectsCurrentJsoupSearchResultShellWithout正文() {
        String searchResultShell = """
                <div class="main-container">
                  <div class="side-bar"><p>© 2014-2026 行吟信息科技（上海）有限公司</p></div>
                  <div class="with-side-bar main-content">
                    <div class="feeds-page"><div class="search-layout">
                      <div class="channel">全部</div><div class="channel">图文</div>
                      <div class="channel">视频</div><div class="channel">用户</div>
                    </div></div>
                  </div>
                </div>
                """;
        String metaJson = """
                {"contentEvidence":{"source":"page-jsoup","extractor":"jsoup-article-fallback","extractorVersion":"7","status":"ready","quality":0.366}}
                """;

        assertThat(OriginalContentReadabilityPolicy.hasReadableContent(
                searchResultShell,
                "",
                "用万能旅行拍照姿势美美出片",
                "用万能旅行拍照姿势美美出片",
                "unknown",
                metaJson
        )).isFalse();
    }

    @Test
    void acceptsSummaryEquivalentBodyOnlyFromTrustedExtractorEvidence() {
        String body = "这是一条由官方详情结构提供的完整短快讯正文。";
        String trusted = """
                {"contentEvidence":{"source":"page-jsoup","extractor":"jsoup-structured-data","extractorVersion":"7","status":"ready","quality":0.8}}
                """;
        String generic = """
                {"contentEvidence":{"source":"page-jsoup","extractor":"jsoup-article-fallback","extractorVersion":"7","status":"ready","quality":0.8}}
                """;

        assertThat(OriginalContentReadabilityPolicy.hasReadableContent(
                body, "", "快讯标题", body, "", trusted
        )).isTrue();
        assertThat(OriginalContentReadabilityPolicy.hasReadableContent(
                body, "", "快讯标题", body, "", generic
        )).isFalse();
    }

    @Test
    void rejectsMetadataMediaAndStaleContentEvenWhenOldFieldsRemain() {
        assertThat(OriginalContentReadabilityPolicy.hasReadableContent(
                "文章摘要",
                "",
                "文章标题",
                "文章摘要",
                "作者账号",
                "{}"
        )).isFalse();
        assertThat(OriginalContentReadabilityPolicy.hasReadableContent(
                "作者账号",
                "",
                "文章标题",
                "文章摘要",
                "作者账号",
                "{}"
        )).isFalse();
        assertThat(OriginalContentReadabilityPolicy.hasReadableContent(
                "<img src='https://example.com/cover.jpg'>",
                "",
                "文章标题",
                "文章摘要",
                "作者账号",
                "{}"
        )).isFalse();
        assertThat(OriginalContentReadabilityPolicy.hasReadableContent(
                "<p>历史遗留的伪正文内容</p>",
                "stored/content.html",
                "文章标题",
                "文章摘要",
                "作者账号",
                "{\"contentEvidence\":{\"status\":\"failed\"}}"
        )).isFalse();
        assertThat(OriginalContentReadabilityPolicy.hasReadableContent(
                "",
                "stored/content.html",
                "文章标题",
                "文章摘要",
                "作者账号",
                "{}"
        )).isFalse();
        assertThat(OriginalContentReadabilityPolicy.hasReadableContent(
                "",
                "stored/content.html",
                "文章标题",
                "文章摘要",
                "作者账号",
                "{\"contentEvidence\":{\"status\":\"ready\",\"quality\":0.9}}"
        )).isTrue();
    }

    @Test
    void mapsInternalDiagnosticsToThreeUserStatuses() {
        assertThat(OriginalContentReadabilityPolicy.userStatus("ready", true)).isEqualTo("ready");
        assertThat(OriginalContentReadabilityPolicy.userStatus("fetching", false)).isEqualTo("fetching");
        assertThat(OriginalContentReadabilityPolicy.userStatus("empty", false)).isEqualTo("unavailable");
        assertThat(OriginalContentReadabilityPolicy.userStatus("failed", false)).isEqualTo("unavailable");
        assertThat(OriginalContentReadabilityPolicy.userStatus("failed", true)).isEqualTo("unavailable");
        assertThat(OriginalContentReadabilityPolicy.userStatus("blocked", false)).isEqualTo("unavailable");
        assertThat(OriginalContentReadabilityPolicy.userStatus("partial", false)).isEqualTo("unavailable");
    }

    @Test
    void treatsVideoAndAudioMediaAsReadableButNotCoverImages() {
        InspirationMediaDTO video = new InspirationMediaDTO(
                "video-1", "video", "https://player.example/video.mp4", "https://img.example/poster.jpg",
                "https://www.bilibili.com/video/BV1RANn6bEAW", "hotlist", "video/mp4", "",
                0L, 0L, 1920, 1080, "bilibili", "BV1RANn6bEAW"
        );
        InspirationMediaDTO cover = new InspirationMediaDTO(
                "cover-1", "image", "https://img.example/poster.jpg", "", "https://example.com/item",
                "platform_cover", "image/jpeg", "", 0L, 0L, 0, 0, "direct", ""
        );

        assertThat(OriginalContentReadabilityPolicy.hasReadableMedia(List.of(video))).isTrue();
        assertThat(OriginalContentReadabilityPolicy.hasReadableMedia(List.of(cover))).isFalse();
    }

    @Test
    void acceptsRealContentImagesButRejectsCoverAndPosterImages() {
        InspirationMediaDTO cover = new InspirationMediaDTO(
                "cover", "image", "https://img.example.com/item.jpg", "", "https://example.com/item",
                "platform_cover", "image/jpeg", "", 0L, 0L, 0, 0, "direct", ""
        );
        InspirationMediaDTO contentImage = new InspirationMediaDTO(
                "content", "image", "https://img.example.com/content.jpg", "", "https://example.com/item",
                "feed_content", "image/jpeg", "", 0L, 0L, 0, 0, "direct", ""
        );
        InspirationMediaDTO poster = new InspirationMediaDTO(
                "poster", "image", "https://img.example.com/poster.jpg", "", "https://example.com/item",
                "feed_html_video_poster", "image/jpeg", "", 0L, 0L, 0, 0, "direct", ""
        );

        assertThat(OriginalContentReadabilityPolicy.hasReadableMedia(
                List.of(cover),
                cover.sourceUrl(),
                "image"
        )).isFalse();
        assertThat(OriginalContentReadabilityPolicy.hasReadableMedia(
                List.of(contentImage),
                "https://img.example.com/cover.jpg",
                "article"
        )).isTrue();
        assertThat(OriginalContentReadabilityPolicy.hasReadableMedia(
                List.of(poster),
                "https://img.example.com/cover.jpg",
                "video"
        )).isFalse();
    }

    @Test
    void usesSourceMediaPolicyForPreviewWithoutTreatingCoverAs正文() {
        HotspotSourceMediaDTO cover = new HotspotSourceMediaDTO(
                "image", "https://img.example.com/cover.jpg", "", "image/jpeg", "", 0L, 0L, 0, 0
        );
        HotspotSourceMediaDTO attachment = new HotspotSourceMediaDTO(
                "image", "https://img.example.com/attachment.jpg", "json_feed_attachment", "image/jpeg", "", 0L, 0L, 0, 0
        );

        assertThat(OriginalContentReadabilityPolicy.hasReadableSourceMedia(
                List.of(cover),
                cover.sourceUrl(),
                "article"
        )).isFalse();
        assertThat(OriginalContentReadabilityPolicy.hasReadableSourceMedia(
                List.of(attachment),
                cover.sourceUrl(),
                "article"
        )).isTrue();
    }

    @Test
    void onlyAcceptsMeaningfulSocialTextAsInline正文() {
        assertThat(OriginalContentReadabilityPolicy.hasReadableSocialText(
                "social",
                "这个问题的完整背景和讨论范围，可以直接作为知乎热榜条目的正文。",
                "如何理解这个问题？",
                "知乎用户"
        )).isTrue();
        assertThat(OriginalContentReadabilityPolicy.hasReadableSocialText(
                "article",
                "这个问题的完整背景和讨论范围，可以直接作为知乎热榜条目的正文。",
                "如何理解这个问题？",
                "知乎用户"
        )).isFalse();
        assertThat(OriginalContentReadabilityPolicy.hasReadableSocialText(
                "social",
                "如何理解这个问题？",
                "如何理解这个问题？",
                "知乎用户"
        )).isFalse();
    }
}
