package com.pip.studio.module.content.service;

import com.pip.studio.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 纯解析契约；不运行模型或业务链。 */
class CreativeReplicaAnalysisResultParserTest {
    private final CreativeReplicaAnalysisResultParser parser = new CreativeReplicaAnalysisResultParser();
    private final String input = "{\"extractedText\":\"原文片段说需要先确认目标读者，再提出具体问题。\"}";

    @Test
    void separatesSourceClaimsFromInferredMethodAndAddsReviewWarning() {
        var output = parser.parse("""
                {"sourceFacts":[{"claim":"原文提到了目标读者","evidenceExcerpt":"确认目标读者"}],
                 "sourceOpinions":[],"method":{"angle":"从读者痛点切入","structure":"先问题后步骤",
                 "rhythm":"","expression":""},"originalBrief":"用自己的经历写给新手",
                 "uncertainties":[]}
                """, input);

        assertThat(output.sourceFacts()).hasSize(1);
        assertThat(output.method().structure()).isEqualTo("先问题后步骤");
        assertThat(output.uncertainties()).hasSize(1);
    }

    @Test
    void rejectsInventedEvidenceExcerpt() {
        assertThatThrownBy(() -> parser.parse("""
                {"sourceFacts":[{"claim":"已有十万粉丝","evidenceExcerpt":"十万粉丝"}],
                 "sourceOpinions":[],"method":{"angle":"切入","structure":"步骤","rhythm":"","expression":""},
                 "originalBrief":"写给新手","uncertainties":[]}
                """, input)).isInstanceOf(BusinessException.class);
    }
}
