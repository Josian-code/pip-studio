package com.pip.studio.module.external.hotspot;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotUrlNormalizerTest {

    @Test
    void normalizeReturnsBlankAndAbsoluteUrlWithoutChangingThem() {
        assertThat(HotspotUrlNormalizer.normalize("  ", "https://example.com/base/", "")).isBlank();
        assertThat(HotspotUrlNormalizer.normalize("https://cdn.example.com/a.jpg", "https://example.com/base/", ""))
                .isEqualTo("https://cdn.example.com/a.jpg");
        assertThat(HotspotUrlNormalizer.normalize("http://cdn.example.com/a.jpg", "https://example.com/base/", ""))
                .isEqualTo("http://cdn.example.com/a.jpg");
    }

    @Test
    void normalizeResolvesRelativeUrlAgainstRefererBeforeEndpoint() {
        assertThat(HotspotUrlNormalizer.normalize("/news/one", "https://site.example.com/section/", "https://api.example.com/v1/list"))
                .isEqualTo("https://site.example.com/news/one");
        assertThat(HotspotUrlNormalizer.normalize("assets/a.jpg", "", "https://api.example.com/v1/list"))
                .isEqualTo("https://api.example.com/v1/assets/a.jpg");
    }

    @Test
    void normalizeUsesBaseSchemeForProtocolRelativeUrl() {
        assertThat(HotspotUrlNormalizer.normalize("//cdn.example.com/a.jpg", "http://site.example.com/news", ""))
                .isEqualTo("http://cdn.example.com/a.jpg");
        assertThat(HotspotUrlNormalizer.normalize("//cdn.example.com/a.jpg", "", ""))
                .isEqualTo("https://cdn.example.com/a.jpg");
    }

    @Test
    void normalizeKeepsOriginalValueWhenBaseIsInvalid() {
        assertThat(HotspotUrlNormalizer.normalize("/news/one", "not a uri", ""))
                .isEqualTo("/news/one");
    }
}
