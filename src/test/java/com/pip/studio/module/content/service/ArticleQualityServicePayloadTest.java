package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ArticleQualityServicePayloadTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Test
    void shouldRunQualityCheckReadsJacksonGenerationPayload() {
        ArticleQualityService service = new ArticleQualityService(casebookService());
        ObjectNode payload = objectNode();

        assertThat(service.shouldRunQualityCheck(payload)).isTrue();

        payload.put("run_quality_check", "false");
        assertThat(service.shouldRunQualityCheck(payload)).isFalse();

        payload.put("run_quality_check", "否");
        assertThat(service.shouldRunQualityCheck(payload)).isFalse();

        payload.put("run_quality_check", "1");
        assertThat(service.shouldRunQualityCheck(payload)).isTrue();
    }

    @Test
    void evaluateQualityReturnsJacksonPayloadWithStableQualityFields() {
        ArticleQualityService service = new ArticleQualityService(casebookService());

        ObjectNode quality = service.evaluateQuality("""
                ## 先看行业信号
                近年来，业内人士认为这个变化具有重要意义。首先，平台增长带来深远影响，其次，用户反馈也引发关注。

                ## 再看真实反馈
                数据显示，42% 的样本在 2026 年 5 月后出现变化。如果团队只看单点指标，就会忽略真实细节。
                """, "markdown");

        assertThat(quality.path("scoring_profile").asText()).isNotBlank();
        assertThat(quality.path("label").asText()).isNotBlank();
        assertThat(quality.path("humanizer").isObject()).isTrue();
        assertThat(quality.path("humanizer").path("labels").isArray()).isTrue();
        assertThat(quality.path("paragraphs").isArray()).isTrue();
        assertThat(quality.path("sections").isArray()).isTrue();
        assertThat(quality.path("distribution").isObject()).isTrue();
        assertThat(quality.path("rewrite_report").isObject()).isTrue();
    }

    @Test
    void applyQualityFieldsWritesExistingTaskOutputProtocolWithJacksonNodes() {
        ArticleQualityService service = new ArticleQualityService(casebookService());
        ObjectNode quality = objectNode();
        quality.put("label", "AI 味偏重");
        quality.put("composite_score", 62.5);
        quality.set("sections", array(object("section", "开头", "label", "high")));
        quality.set("paragraphs", array(object("index", 1, "label", "suspect")));
        quality.set("distribution", object("human", 0.2, "suspect", 0.5, "ai", 0.3));
        ObjectNode humanizer = objectNode();
        humanizer.set("labels", arrayText("模型连接词"));
        ObjectNode signals = objectNode();
        signals.set("formulaic_connectors", object("count", 2));
        humanizer.set("signals", signals);
        quality.set("humanizer", humanizer);

        ObjectNode draftReview = objectNode();
        draftReview.put("auto_humanize_enabled", true);
        draftReview.put("applied_mode", "reduce_ai");

        ObjectNode output = objectNode();
        service.applyQualityFields(output, quality, false, 2, draftReview, 1);

        assertThat(output.path("quality_skipped").asBoolean()).isFalse();
        assertThat(output.path("quality_label").asText()).isEqualTo("AI 味偏重");
        assertThat(output.path("composite_score").asDouble()).isEqualTo(62.5);
        assertThat(output.path("quality_sections").isArray()).isTrue();
        assertThat(output.path("quality_paragraphs").isArray()).isTrue();
        assertThat(output.path("quality_distribution").path("ai").asDouble()).isEqualTo(0.3);
        assertThat(output.path("quality_humanizer").path("labels").get(0).asText()).isEqualTo("模型连接词");
        assertThat(output.path("quality_loop").path("enabled").asBoolean()).isTrue();
        assertThat(output.path("quality_loop").path("attempts").asInt()).isEqualTo(1);
        assertThat(output.path("quality_loop").path("max_attempts").asInt()).isEqualTo(2);
        assertThat(output.path("quality_loop").path("retry_reason").asText()).contains("AI 味评分仍然偏高");
    }

    @Test
    void qualityRetryReasonPrefersGenerationAcceptanceFailureWithJacksonNodes() {
        ArticleQualityService service = new ArticleQualityService(casebookService());
        ObjectNode draftReview = objectNode();
        ObjectNode acceptance = objectNode();
        acceptance.put("ok", false);
        ObjectNode sectionAcceptance = objectNode();
        sectionAcceptance.put("ok", false);
        sectionAcceptance.set("missing_sections", arrayText("案例拆解"));
        acceptance.set("section_acceptance", sectionAcceptance);
        draftReview.set("generation_acceptance", acceptance);

        String reason = service.qualityRetryReason(objectNode(), draftReview);

        assertThat(reason).startsWith("生成验收未通过：缺失1个规划小节");
    }

    private ObjectNode objectNode() {
        return OBJECT_MAPPER.createObjectNode();
    }

    private ObjectNode object(String key, Object value) {
        ObjectNode object = objectNode();
        object.set(key, json(value));
        return object;
    }

    private ObjectNode object(String firstKey, Object firstValue, String secondKey, Object secondValue) {
        ObjectNode object = object(firstKey, firstValue);
        object.set(secondKey, json(secondValue));
        return object;
    }

    private ObjectNode object(String firstKey, Object firstValue, String secondKey, Object secondValue, String thirdKey, Object thirdValue) {
        ObjectNode object = object(firstKey, firstValue, secondKey, secondValue);
        object.set(thirdKey, json(thirdValue));
        return object;
    }

    private ArrayNode array(JsonNode... items) {
        ArrayNode array = OBJECT_MAPPER.createArrayNode();
        for (JsonNode item : items) {
            array.add(item);
        }
        return array;
    }

    private ArrayNode arrayText(String... values) {
        ArrayNode array = OBJECT_MAPPER.createArrayNode();
        for (String value : values) {
            array.add(value);
        }
        return array;
    }

    private JsonNode json(Object value) {
        return OBJECT_MAPPER.valueToTree(value);
    }

    private ArticleRewriteCasebookService casebookService() {
        return new ArticleRewriteCasebookService();
    }
}
