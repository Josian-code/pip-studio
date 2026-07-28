package com.pip.studio.module.external.hotspot;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotTextSanitizerTest {

    @Test
    void cleanHtmlTextRemovesMarkupDecodesEntitiesAndCompactsWhitespace() {
        String text = HotspotTextSanitizer.cleanHtmlText("""
                <p>AI&nbsp;<strong>热点</strong><br>
                继续 &amp; 升温</p>
                """);

        assertThat(text).isEqualTo("AI 热点 继续 & 升温");
    }

    @Test
    void summaryCleansHtmlAndCapsLengthAfterWhitespaceCompaction() {
        String text = HotspotTextSanitizer.summary("""
                <div>123&nbsp;456&nbsp;789</div>
                """, 7);

        assertThat(text).isEqualTo("123 456");
    }

    @Test
    void summaryKeepsCleanTextWhenMaxLengthIsNotPositive() {
        assertThat(HotspotTextSanitizer.summary("<p>热点&nbsp;摘要</p>", 0))
                .isEqualTo("热点 摘要");
    }
}
