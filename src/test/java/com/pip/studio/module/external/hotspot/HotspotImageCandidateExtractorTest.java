package com.pip.studio.module.external.hotspot;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotImageCandidateExtractorTest {

    @Test
    void firstImageCandidateUsesLazyImageAttributesBeforeRegexFallback() {
        String candidate = HotspotImageCandidateExtractor.firstImageCandidate("""
                <p>热点摘要</p>
                <img alt="cover" data-original="/covers/topic.png" />
                """);

        assertThat(candidate).isEqualTo("/covers/topic.png");
    }

    @Test
    void firstImageCandidateFallsBackToSimpleImgRegexForMalformedFragments() {
        String candidate = HotspotImageCandidateExtractor.firstImageCandidate("""
                <img src="/covers/fallback.jpg"
                """);

        assertThat(candidate).isEqualTo("/covers/fallback.jpg");
    }

    @Test
    void imageUrlFromElementChecksSourceAndLazyAttributesThenSrcset() {
        org.jsoup.nodes.Element lazyImage = Jsoup.parse("""
                <article>
                  <img data-lazy-src="/lazy-cover.webp" />
                </article>
                """, "https://example.com/news/").selectFirst("img");
        org.jsoup.nodes.Element srcsetImage = Jsoup.parse("""
                <article>
                  <source srcset="/small.jpg 480w, /large.jpg 1080w" />
                </article>
                """, "https://example.com/news/").selectFirst("source");

        assertThat(HotspotImageCandidateExtractor.imageUrlFromElement(lazyImage))
                .isEqualTo("https://example.com/lazy-cover.webp");
        assertThat(HotspotImageCandidateExtractor.imageUrlFromElement(srcsetImage))
                .isEqualTo("/large.jpg");
    }

    @Test
    void imageUrlFromElementReadsCssBackgroundImage() {
        org.jsoup.nodes.Element cover = Jsoup.parse("""
                <div class="thumb" style="background-image:url(https://img.example.com/cover.jpg);"></div>
                """).selectFirst(".thumb");

        assertThat(HotspotImageCandidateExtractor.imageUrlFromElement(cover))
                .isEqualTo("https://img.example.com/cover.jpg");
    }

    @Test
    void selectedImageAttributeValueHandlesSrcsetAndAbsoluteUrlAttributes() {
        org.jsoup.nodes.Element image = Jsoup.parse("""
                <img srcset="/cover-480.jpg 480w, /cover-1080.jpg 1080w" data-src="/cover.png" />
                """, "https://example.com/a/").selectFirst("img");

        assertThat(HotspotImageCandidateExtractor.selectedImageAttributeValue(image, "srcset"))
                .isEqualTo("/cover-1080.jpg");
        assertThat(HotspotImageCandidateExtractor.selectedImageAttributeValue(image, "data-src"))
                .isEqualTo("https://example.com/cover.png");
        assertThat(HotspotImageCandidateExtractor.selectedImageAttributeValue(image, "href"))
                .isBlank();
    }

    @Test
    void srcsetKeepsCommasInsideImageProcessingQueryParameters() {
        String imageUrl = "https://i.typlog.com/photo.jpg?x-oss-process="
                + "image/auto-orient,1/interlace,1/resize,m_lfit,w_640/format,webp";
        org.jsoup.nodes.Element source = Jsoup.parse("""
                <picture>
                  <source srcset="%s" type="image/webp" />
                </picture>
                """.formatted(imageUrl)).selectFirst("source");

        assertThat(HotspotImageCandidateExtractor.imageUrlFromElement(source))
                .isEqualTo(imageUrl);
    }

    @Test
    void usesVideoPosterWithoutTreatingVideoSourceAsAnImage() {
        String poster = HotspotImageCandidateExtractor.firstImageCandidate("""
                <video poster="/covers/poster.jpg">
                  <source src="/videos/post.mp4" type="video/mp4" />
                </video>
                """);
        String videoOnly = HotspotImageCandidateExtractor.firstImageCandidate("""
                <video>
                  <source src="/videos/post.mp4" type="video/mp4" />
                </video>
                """);

        assertThat(poster).isEqualTo("/covers/poster.jpg");
        assertThat(videoOnly).isBlank();
    }

    @Test
    void coverEvidenceUsesFixedQualityPolicy() {
        assertThat(HotspotImageCandidateExtractor.coverEvidence("https://cdn.example.com/a.png", "platform_cover").coverConfidence())
                .isEqualTo(0.95D);
        assertThat(HotspotImageCandidateExtractor.coverEvidence("https://cdn.example.com/a.png", "feed_media").coverConfidence())
                .isEqualTo(0.85D);
        assertThat(HotspotImageCandidateExtractor.coverEvidence("https://cdn.example.com/a.png", "og_image_enriched").coverConfidence())
                .isEqualTo(0.75D);
        assertThat(HotspotImageCandidateExtractor.coverEvidence("https://cdn.example.com/a.png", "source_logo").coverConfidence())
                .isEqualTo(0.45D);
        assertThat(HotspotImageCandidateExtractor.coverEvidence("https://cdn.example.com/a.png", "favicon").coverConfidence())
                .isEqualTo(0.35D);
        assertThat(HotspotImageCandidateExtractor.coverEvidence("https://cdn.example.com/a.png", "placeholder").coverConfidence())
                .isEqualTo(0.1D);

        HotspotImageCandidateExtractor.CoverEvidence missing = HotspotImageCandidateExtractor.coverEvidence("", "platform_cover");
        assertThat(missing.coverSource()).isEqualTo("missing");
        assertThat(missing.coverConfidence()).isZero();
        assertThat(missing.coverFallbackReason()).isEqualTo("missing_cover");
    }

    @Test
    void sharedDecorativeCoverUrlsOnlyReturnsImagesRepeatedAcrossTheBatch() {
        Set<String> shared = HotspotImageCandidateExtractor.sharedDecorativeCoverUrls(List.of(
                "https://cdn.example.com/hot.png",
                "https://cdn.example.com/hot.png",
                "https://cdn.example.com/hot.png",
                "https://cdn.example.com/item-a.jpg",
                "https://cdn.example.com/item-b.jpg"
        ));

        assertThat(shared).containsExactly("https://cdn.example.com/hot.png");
    }
}
