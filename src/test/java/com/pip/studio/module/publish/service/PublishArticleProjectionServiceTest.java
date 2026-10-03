package com.pip.studio.module.publish.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.model.dto.PlatformStyleTemplateDTO;
import com.pip.studio.module.account.service.PlatformStyleTemplateSchemaService;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.service.ContentRichTextService;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PublishArticleProjectionServiceTest {
    private final PlatformStyleTemplateSchemaService schemas =
            new PlatformStyleTemplateSchemaService(new ObjectMapper());
    private final PublishArticleProjectionService service =
            new PublishArticleProjectionService(new ContentRichTextService(), schemas);

    @Test
    void appliesTemplateAsAClosedBlockPolicy() {
        var projection = service.project(article("# 标题\n\n正文"),
                JsonPayloads.objectNode(), template("{\"allowedBlocks\":[\"heading\",\"paragraph\"]}"));

        assertThat(projection.fields().path("content").asText())
                .contains("<h1>标题</h1>", "<p>正文</p>");
    }

    @Test
    void appliesOnlyControlledTemplateStylesToProjectedHtml() {
        var projection = service.project(article("# 标题\n\n正文"),
                JsonPayloads.objectNode(), template("""
                {"allowedBlocks":["heading","paragraph"],"blockStyles":{
                  "heading":{"align":"center","color":"#123456"},
                  "paragraph":{"fontSizePx":18,"lineHeight":1.6}
                }}
                """));

        assertThat(projection.fields().path("content").asText())
                .contains("text-align:center", "color:#123456", "font-size:18px", "line-height:1.6");
    }

    @Test
    void rejectsContentBlocksNotAllowedByActiveTemplate() {
        assertThatThrownBy(() -> service.project(article("# 标题\n\n正文"),
                JsonPayloads.objectNode(), template("{\"allowedBlocks\":[\"paragraph\"]}")))
                .isInstanceOf(BusinessException.class);
    }

    private ContentDocumentDTO article(String markdown) {
        return new ContentDocumentDTO(1, CreationContentTypeEnum.ARTICLE, null,
                "文章标题", "", markdown, java.util.List.of());
    }

    private PlatformStyleTemplateDTO template(String schema) {
        return new PlatformStyleTemplateDTO(1L, "wechat_mp", "wechat_mp.article.draft", "article",
                "professional-clean", 1, schema, "{}", "wechat_mp_draft_adapter", 1, 1, "active", 0L);
    }
}
