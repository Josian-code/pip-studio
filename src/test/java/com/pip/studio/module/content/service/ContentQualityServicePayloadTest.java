package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.module.content.model.form.AigcQualityCheckForm;
import com.pip.studio.module.content.model.form.AigcRewriteForm;
import com.pip.studio.module.content.model.vo.AigcQualityCheckVO;
import com.pip.studio.module.content.model.vo.AigcRewriteVO;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ContentQualityServicePayloadTest {

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    @Test
    void qualityOptionsConvertsLowerCamelFormToInternalProtocol() {
        AigcQualityCheckForm form = new AigcQualityCheckForm();
        form.setAiTasteMode("deep");
        form.setCommandId(9001L);
        form.setDetector("llm");
        form.setForceLlm(true);
        form.setQualityProvider("strategy");
        form.setSource("manual");

        ObjectNode options = service().qualityOptions(form);

        assertThat(options.path("ai_taste_mode").asText()).isEqualTo("deep");
        assertThat(options.path("commandId").asLong()).isEqualTo(9001L);
        assertThat(options.path("detector").asText()).isEqualTo("llm");
        assertThat(options.path("force_llm").asBoolean()).isTrue();
        assertThat(options.path("quality_provider").asText()).isEqualTo("strategy");
        assertThat(options.path("source").asText()).isEqualTo("manual");
    }

    @Test
    void rewriteOptionsConvertsLowerCamelFormToInternalProtocol() {
        AigcRewriteForm form = new AigcRewriteForm();
        form.setAiTasteMode("deep");
        form.setCommandId(9002L);
        form.setReduceAiTier("standard");
        form.setReport("检测报告");
        form.setSource("manual");
        form.setStrength("medium");
        form.setTarget("wechat");
        form.setThirdPartyReport("第三方报告");

        ObjectNode options = service().rewriteOptions(form);

        assertThat(options.path("ai_taste_mode").asText()).isEqualTo("deep");
        assertThat(options.path("commandId").asLong()).isEqualTo(9002L);
        assertThat(options.path("reduce_ai_tier").asText()).isEqualTo("standard");
        assertThat(options.path("report").asText()).isEqualTo("检测报告");
        assertThat(options.path("source").asText()).isEqualTo("manual");
        assertThat(options.path("strength").asText()).isEqualTo("medium");
        assertThat(options.path("target").asText()).isEqualTo("wechat");
        assertThat(options.path("third_party_report").asText()).isEqualTo("第三方报告");
    }

    @Test
    void toQualityCheckConvertsInternalPayloadToLowerCamelVo() {
        ObjectNode payload = objectNode();
        ObjectNode article = objectNode();
        article.put("id", 7001L);
        article.put("title", "AI 增长复盘");
        article.put("status_label", "草稿");
        article.put("markdown_content", "# 标题");
        ObjectNode contentPlan = objectNode();
        contentPlan.put("core_thesis", "增长要看真实反馈");
        ArrayNode sections = arrayNode();
        ObjectNode section = objectNode();
        section.put("plan_section_id", "sec-1");
        section.put("heading", "先看数据");
        section.put("evidence_anchor", "42%");
        sections.add(section);
        contentPlan.set("sections", sections);
        ObjectNode sourcePayload = objectNode();
        sourcePayload.put("content_format", "html");
        sourcePayload.set("content_plan", contentPlan);
        article.set("source_payload", sourcePayload);
        payload.set("article", article);

        ObjectNode quality = objectNode();
        quality.put("composite_score", 0.82);
        quality.put("detection_source", "llm");
        quality.put("label", "human");
        ObjectNode distribution = objectNode();
        distribution.put("human", 0.8);
        distribution.put("suspect", 0.15);
        distribution.put("ai", 0.05);
        quality.set("distribution", distribution);
        ObjectNode llmDetection = objectNode();
        llmDetection.put("diagnosis_source", "strategy");
        llmDetection.put("mode", "deep");
        quality.set("llm_detection", llmDetection);
        ArrayNode paragraphs = arrayNode();
        ObjectNode paragraph = objectNode();
        paragraph.put("index", 1);
        paragraph.put("label", "human");
        paragraph.put("score", 0.9);
        paragraph.put("excerpt", "真实反馈");
        paragraphs.add(paragraph);
        quality.set("paragraphs", paragraphs);
        payload.set("quality", quality);
        payload.put("ok", true);
        payload.put("message", "AI 味检测已完成。");
        payload.put("command_id", 9001L);

        ContentQualityService service = service();
        AigcQualityCheckVO response = service.toQualityCheck(service.operationResult(Code.SUCCESS, payload));

        assertThat(response.getOk()).isTrue();
        assertThat(response.getMessage()).isEqualTo("AI 味检测已完成。");
        assertThat(response.getCommandId()).isEqualTo(9001L);
        assertThat(response.getArticle().getId()).isEqualTo(7001L);
        assertThat(response.getArticle().getStatusLabel()).isEqualTo("草稿");
        assertThat(response.getArticle().getMarkdownContent()).isEqualTo("# 标题");
        assertThat(response.getArticle().getSourcePayload().getContentFormat()).isEqualTo("html");
        assertThat(response.getArticle().getSourcePayload().getContentPlan().getCoreThesis()).isEqualTo("增长要看真实反馈");
        assertThat(response.getArticle().getSourcePayload().getContentPlan().getSections().get(0).getPlanSectionId()).isEqualTo("sec-1");
        assertThat(response.getQuality().getCompositeScore()).isEqualTo(0.82);
        assertThat(response.getQuality().getDistribution().getHuman()).isEqualTo(0.8);
        assertThat(response.getQuality().getLlmDetection().getDiagnosisSource()).isEqualTo("strategy");
        assertThat(response.getQuality().getParagraphs().get(0).getExcerpt()).isEqualTo("真实反馈");
    }

    @Test
    void toRewriteConvertsInternalPayloadToLowerCamelVo() {
        ObjectNode payload = objectNode();
        ObjectNode draftReview = objectNode();
        draftReview.put("change_ratio", 0.42);
        draftReview.put("reduce_ai_tier_label", "标准");
        draftReview.put("no_rewrite_needed", false);
        ObjectNode standardRewrite = objectNode();
        standardRewrite.put("rewritten_count", 3);
        standardRewrite.put("total_count", 5);
        draftReview.set("standard_rewrite", standardRewrite);
        payload.set("draft_review", draftReview);

        ObjectNode account = objectNode();
        account.put("id", 20L);
        account.put("name", "增长研究所");
        account.put("default_theme_label", "专业清爽");
        payload.set("account", account);

        ArrayNode tasks = arrayNode();
        ObjectNode task = objectNode();
        task.put("id", 101L);
        task.put("display_type", "正文配图");
        ObjectNode output = objectNode();
        ObjectNode inlineImages = objectNode();
        inlineImages.put("task_id", 101L);
        output.set("inline_images", inlineImages);
        task.set("output", output);
        tasks.add(task);
        payload.set("article_tasks", tasks);

        ArrayNode templates = arrayNode();
        ObjectNode template = objectNode();
        template.put("category", "system");
        template.put("label", "专业清爽");
        template.put("preview_key", "clean");
        ObjectNode meta = objectNode();
        meta.put("theme_colors", "#111,#fff");
        template.set("meta", meta);
        templates.add(template);
        payload.set("system_templates", templates);

        payload.put("ok", true);
        payload.put("message", "降低 AI 味道已完成。");
        payload.put("needs_final_quality_check", true);
        payload.put("quality_refresh_pending", true);
        payload.put("command_id", 9002L);
        payload.put("preview_doc", "<p>正文</p>");

        ContentQualityService service = service();
        AigcRewriteVO response = service.toRewrite(service.operationResult(Code.SUCCESS, payload));

        assertThat(response.getOk()).isTrue();
        assertThat(response.getMessage()).isEqualTo("降低 AI 味道已完成。");
        assertThat(response.getNeedsFinalQualityCheck()).isTrue();
        assertThat(response.getQualityRefreshPending()).isTrue();
        assertThat(response.getCommandId()).isEqualTo(9002L);
        assertThat(response.getPreviewDoc()).isEqualTo("<p>正文</p>");
        assertThat(response.getDraftReview().getChangeRatio()).isEqualTo(0.42);
        assertThat(response.getDraftReview().getReduceAiTierLabel()).isEqualTo("标准");
        assertThat(response.getDraftReview().getStandardRewrite().getRewrittenCount()).isEqualTo(3);
        assertThat(response.getAccount().getName()).isEqualTo("增长研究所");
        assertThat(response.getAccount().getDefaultThemeLabel()).isEqualTo("专业清爽");
        assertThat(response.getArticleTasks().get(0).getDisplayType()).isEqualTo("正文配图");
        assertThat(response.getArticleTasks().get(0).getOutput().getInlineImages().getTaskId()).isEqualTo(101L);
        assertThat(response.getSystemTemplates().get(0).getPreviewKey()).isEqualTo("clean");
        assertThat(response.getSystemTemplates().get(0).getMeta().getThemeColors()).contains("#111");
    }

    private ContentQualityService service() {
        return new ContentQualityService(
                null,
                null,
                null,
                null,
                null,
                null,
                new ArticleRewriteCasebookService(),
                null,
                null,
                null,
                null
        );
    }

    private ObjectNode objectNode() {
        return JSON.objectNode();
    }

    private ArrayNode arrayNode() {
        return JSON.arrayNode();
    }
}
