package com.pip.studio.module.material.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.module.content.model.form.ArticleInlineImageGenerateForm;
import com.pip.studio.module.content.model.vo.ArticleImageVO;
import com.pip.studio.module.material.model.dto.ArticleContentPlanSnapshot;
import com.pip.studio.module.material.model.dto.InlineImageGenerationResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ArticleMediaServicePayloadTest {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Test
    void convertsInlineImageFormToInternalProtocol() {
        ArticleInlineImageGenerateForm imageForm = new ArticleInlineImageGenerateForm();
        imageForm.setPromptHint("科技感配图");

        ArticleMediaService.InlineImageGenerateRequest request = service().inlineImageGenerateRequest(imageForm);

        assertThat(request.promptHint()).isEqualTo("科技感配图");
    }

    @Test
    void convertsImageResultToTypedVo() {
        ObjectNode imagePayload = OBJECT_MAPPER.createObjectNode();
        imagePayload.put("ok", true);
        imagePayload.put("url", "/material/images/a.png");
        imagePayload.put("name", "a.png");

        ArticleMediaService service = service();
        ArticleImageVO image = service.toImage(service.operationResult(imagePayload));

        assertThat(image.getOk()).isTrue();
        assertThat(image.getUrl()).isEqualTo("/material/images/a.png");
        assertThat(image.getName()).isEqualTo("a.png");
    }

    @Test
    void actionMessageReadsMediaErrorMessage() {
        ArticleMediaService service = service();

        ArticleMediaService.OperationResult result = service.operationResult(Code.ARTICLE_NOT_FOUND, OBJECT_MAPPER.createObjectNode(), "文章不存在。");

        assertThat(service.actionMessage(result)).isEqualTo("文章不存在。");
        assertThat(service.toImage(result).getOk()).isFalse();
        assertThat(service.toImage(result).getMessage()).isBlank();
    }

    @Test
    void plannedInlineImagesOverviewReturnsTypedSnapshot() {
        ArticleContentPlanSnapshot contentPlan = new ArticleContentPlanSnapshot(
                List.of(),
                List.of(new ArticleContentPlanSnapshot.InlineImage(
                        "img-1",
                        "科技感正文配图",
                        1,
                        1,
                        "",
                        "",
                        "",
                        "",
                        ""
                ))
        );

        InlineImageGenerationResult result = service().plannedInlineImagesOverview(contentPlan);

        assertThat(result.status()).isEqualTo("queued");
        assertThat(result.planned()).isEqualTo(1);
        assertThat(result.items()).isEmpty();
    }

    @Test
    void parsesMediaTextArrayWithJacksonBoundary() {
        assertThat(MediaPayloads.parseTextArray("[\"AI\", \"增长\", \"\", 42]"))
                .containsExactly("AI", "增长", "42");
        assertThat(MediaPayloads.parseTextArray("{\"unexpected\":true}")).isEmpty();
        assertThat(MediaPayloads.parseTextArray("not-json")).isEmpty();
    }

    private ArticleMediaService service() {
        return new ArticleMediaService(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );
    }
}
