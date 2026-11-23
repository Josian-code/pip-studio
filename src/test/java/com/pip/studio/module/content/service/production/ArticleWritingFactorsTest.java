package com.pip.studio.module.content.service.production;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ArticleWritingFactorsTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test void projectsOneWritingInstructionAndSeparatesBackgroundBodyAndEnding() throws Exception {
        ObjectNode task = (ObjectNode) mapper.readTree("""
                {"effectiveRequirements":{"writingStyle":"案例讲解","positioning":"帮助装修新手",
                "domain":"家居","topics":["报价","材料"],"audience":"首次装修家庭","targetWords":1200,
                "paragraphCount":0,"articleImageCount":3,"visualStyle":"自然摄影",
                "notes":"创作设置：字数：800；段落：6\\n保留报价单的实际数字\\n文末关注提示：关闭\\n自动追加关注提示: 开\\n关注提示文案：关注装修指南\\n文末风险提示：自动"},
                "accountMediaPreferences":{"text":{"structure":"案例讲解","lengthPreference":"深入分析","referenceStyle":"文末列出来源"}}}
                """);
        ArticleWritingFactors.project(task);
        var effective = task.path("effectiveRequirements");
        assertThat(effective.path("writingStyle").asText()).isEqualTo("案例讲解");
        assertThat(effective.has("paragraphCount")).isFalse();
        assertThat(effective.has("organizationNotes")).isFalse();
        assertThat(effective.path("notes").asText()).isEqualTo("保留报价单的实际数字");
        assertThat(effective.path("audience").asText()).isEqualTo("首次装修家庭");
        assertThat(effective.has("positioning")).isFalse();
        assertThat(effective.path("sourcePresentation").asText()).isEqualTo("文末列出来源");
        assertThat(task.path("accountBackground").path("topics").size()).isEqualTo(2);
        assertThat(task.path("imagePlanning").path("visualStyle").asText()).isEqualTo("自然摄影");
        assertThat(task.path("imagePlanning").path("articleImageCount").asInt()).isEqualTo(3);
        assertThat(effective.has("articleImageCount")).isFalse();
        assertThat(task.path("tailInstructions").path("followMode").asText()).isEqualTo("on");
        assertThat(task.path("tailInstructions").path("riskMode").asText()).isEqualTo("auto");
        assertThat(task.has("accountMediaPreferences")).isFalse();
    }

    @Test void preservesComplementaryAndUnrecognizedLegacyRequirements() throws Exception {
        ObjectNode task = (ObjectNode) mapper.readTree("""
                {"effectiveRequirements":{"writingStyle":"案例讲解","paragraphCount":6,
                "notes":"创作设置：字数：背景简写；特殊规则：保留术语\\n文末关注提示：仅活动期间\\n不使用虚构经历"},
                "accountMediaPreferences":{"text":{"structure":"结论先行","lengthPreference":"重点详写、背景简写"}}}
                """);
        ArticleWritingFactors.project(task);
        var effective = task.path("effectiveRequirements");
        assertThat(effective.path("writingStyle").asText()).isEqualTo("案例讲解；结论先行");
        assertThat(effective.path("paragraphCount").asInt()).isEqualTo(6);
        assertThat(effective.path("organizationNotes").asText()).isEqualTo("重点详写、背景简写");
        assertThat(effective.path("notes").asText()).contains("背景简写", "保留术语", "仅活动期间", "不使用虚构经历");
    }
}
