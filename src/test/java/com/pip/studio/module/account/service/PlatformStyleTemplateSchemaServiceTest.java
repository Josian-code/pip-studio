package com.pip.studio.module.account.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlatformStyleTemplateSchemaServiceTest {
    private final PlatformStyleTemplateSchemaService service =
            new PlatformStyleTemplateSchemaService(new ObjectMapper());

    @Test
    void normalizesSupportedArticleTemplate() {
        var normalized = service.normalize(
                "{\"externalScripts\":false,\"allowedBlocks\":[\"heading\",\"paragraph\"]}", "article");

        assertThat(normalized).contains("\"allowedBlocks\":[\"heading\",\"paragraph\"]");
        assertThat(service.allowedBlocks(normalized, "article"))
                .containsExactlyInAnyOrder("heading", "paragraph");
    }

    @Test
    void rejectsScriptsUnknownKeysAndWrongContentBlocks() {
        assertThatThrownBy(() -> service.normalize(
                "{\"allowedBlocks\":[\"paragraph\"],\"externalScripts\":true}", "article"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.normalize(
                "{\"allowedBlocks\":[\"paragraph\"],\"unsafeHtml\":\"<script>\"}", "article"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.normalize(
                "{\"allowedBlocks\":[\"heading\"]}", "image"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void acceptsOnlyBoundedStyleTokens() {
        var normalized = service.normalize("""
                {"allowedBlocks":["paragraph"],"blockStyles":{
                  "paragraph":{"align":"center","color":"#123456","fontSizePx":18,"lineHeight":1.6}
                }}
                """, "article");

        assertThat(service.blockStyles(normalized, "article")).containsKey("paragraph");
        assertThatThrownBy(() -> service.normalize(
                "{\"allowedBlocks\":[\"paragraph\"],\"blockStyles\":{\"paragraph\":{\"css\":\"color:red\"}}}",
                "article")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.normalize(
                "{\"allowedBlocks\":[\"paragraph\"],\"blockStyles\":{\"paragraph\":{\"fontSizePx\":99}}}",
                "article")).isInstanceOf(BusinessException.class);
    }

    @Test
    void rejectsImageStylesThatTheCurrentWechatProjectionCannotApply() {
        var schema = "{\"allowedBlocks\":[\"title\",\"caption\",\"image\"],\"blockStyles\":"
                + "{\"image\":{\"align\":\"center\"}}}";
        assertThat(service.supportedByCurrentProjection(schema, "image")).isFalse();
        assertThat(service.supportedByCurrentProjection(
                "{\"allowedBlocks\":[\"title\",\"caption\",\"image\"]}", "image")).isTrue();
    }
}
