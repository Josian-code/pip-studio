package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArticleRewriteCasebookServiceTest {

    @Test
    void readsCasebookResourceIntoEntriesAndPromptReference() {
        ArticleRewriteCasebookService service = new ArticleRewriteCasebookService(resource("""
                [
                  {
                    "case_id": "meaningless_means",
                    "label": "这意味着/意味着什么",
                    "patterns": ["这意味着"],
                    "problem": "把判断交给模板词。",
                    "repair": "直接写具体对象。",
                    "bad_example": "这意味着行业进入新阶段。",
                    "better_example": "压力会先落到交付。"
                  }
                ]
                """));

        assertThat(service.entries()).hasSize(1);
        assertThat(service.entries().get(0).caseId()).isEqualTo("meaningless_means");
        assertThat(service.promptReference()).contains("首稿写作避错案例库", "这意味着/意味着什么", "直接写具体对象");
    }

    @Test
    void rejectsInvalidJsonResourceAsBusinessFailure() {
        assertThatThrownBy(() -> new ArticleRewriteCasebookService(resource("{not-json")))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.AIGC_DETECTION_FAILED.getCode());
    }

    private ByteArrayResource resource(String text) {
        return new ByteArrayResource(text.getBytes(StandardCharsets.UTF_8));
    }
}
