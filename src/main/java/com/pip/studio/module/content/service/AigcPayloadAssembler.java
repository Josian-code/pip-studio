package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.content.model.form.AigcQualityCheckForm;
import com.pip.studio.module.content.model.form.AigcRewriteForm;
import com.pip.studio.module.content.model.vo.AigcArticleAccountVO;
import com.pip.studio.module.content.model.vo.AigcArticleInlineImagesVO;
import com.pip.studio.module.content.model.vo.AigcArticleSourcePayloadVO;
import com.pip.studio.module.content.model.vo.AigcArticleTaskOutputVO;
import com.pip.studio.module.content.model.vo.AigcArticleTaskVO;
import com.pip.studio.module.content.model.vo.AigcArticleVO;
import com.pip.studio.module.content.model.vo.AigcComponentPlanItemVO;
import com.pip.studio.module.content.model.vo.AigcComponentPlanVO;
import com.pip.studio.module.content.model.vo.AigcContentPlanSectionVO;
import com.pip.studio.module.content.model.vo.AigcContentPlanVO;
import com.pip.studio.module.content.model.vo.AigcDiagnosisPipelineVO;
import com.pip.studio.module.content.model.vo.AigcLlmDetectionVO;
import com.pip.studio.module.content.model.vo.AigcQualityBlockVO;
import com.pip.studio.module.content.model.vo.AigcQualityCheckVO;
import com.pip.studio.module.content.model.vo.AigcQualityDistributionVO;
import com.pip.studio.module.content.model.vo.AigcQualityHumanizerVO;
import com.pip.studio.module.content.model.vo.AigcQualitySignalsVO;
import com.pip.studio.module.content.model.vo.AigcQualityVO;
import com.pip.studio.module.content.model.vo.AigcRewriteDetailVO;
import com.pip.studio.module.content.model.vo.AigcRewriteReportVO;
import com.pip.studio.module.content.model.vo.AigcRewriteReviewVO;
import com.pip.studio.module.content.model.vo.AigcRewriteVO;
import com.pip.studio.module.content.model.vo.AigcTemplateMetaVO;
import com.pip.studio.module.content.model.vo.AigcTemplateSourceVO;
import com.pip.studio.module.content.model.vo.AigcVisualPlanImageVO;
import com.pip.studio.module.content.model.vo.AigcVisualPlanVO;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * AIGC 服务内部 payload 装配器，隔离迁移期 JSON 聚合结果与 typed Form / VO。
 */
final class AigcPayloadAssembler {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * 转换质量检测请求为当前 service 内部选项。
     *
     * @param form 质量检测请求
     * @return service 内部选项
     */
    ObjectNode toQualityOptions(AigcQualityCheckForm form) {
        AigcQualityCheckForm source = form == null ? new AigcQualityCheckForm() : form;
        ObjectNode result = objectNode();
        put(result, "ai_taste_mode", source.getAiTasteMode());
        put(result, "commandId", source.getCommandId());
        put(result, "detector", source.getDetector());
        put(result, "force_llm", source.getForceLlm());
        put(result, "quality_provider", source.getQualityProvider());
        put(result, "source", source.getSource());
        return result;
    }

    /**
     * 转换改写请求为当前 service 内部选项。
     *
     * @param form 改写请求
     * @return service 内部选项
     */
    ObjectNode toRewriteOptions(AigcRewriteForm form) {
        AigcRewriteForm source = form == null ? new AigcRewriteForm() : form;
        ObjectNode result = objectNode();
        put(result, "ai_taste_mode", source.getAiTasteMode());
        put(result, "commandId", source.getCommandId());
        put(result, "reduce_ai_tier", source.getReduceAiTier());
        put(result, "report", source.getReport());
        put(result, "source", source.getSource());
        put(result, "strength", source.getStrength());
        put(result, "target", source.getTarget());
        put(result, "third_party_report", source.getThirdPartyReport());
        return result;
    }

    /**
     * 转换质量检测响应。
     *
     * @param payload service 内部响应
     * @return 质量检测 VO
     */
    AigcQualityCheckVO toQualityCheck(JsonNode payload) {
        JsonNode source = objectOrEmpty(payload);
        AigcArticleVO article = toArticle(objectValue(source.get("article")));
        AigcQualityVO quality = toQuality(firstObject(source, "quality"));
        if (quality == null && article != null) {
            quality = article.getQuality();
        }
        return AigcQualityCheckVO.builder()
                .ok(boolValue(source.get("ok")))
                .message(text(source.get("message")))
                .article(article)
                .quality(quality)
                .commandId(longValue(firstValue(source, "commandId", "command_id")))
                .build();
    }

    /**
     * 转换改写响应。
     *
     * @param payload service 内部响应
     * @return 改写 VO
     */
    AigcRewriteVO toRewrite(JsonNode payload) {
        JsonNode source = objectOrEmpty(payload);
        AigcArticleVO article = toArticle(objectValue(source.get("article")));
        AigcQualityVO quality = toQuality(firstObject(source, "quality"));
        if (quality == null && article != null) {
            quality = article.getQuality();
        }
        return AigcRewriteVO.builder()
                .ok(boolValue(source.get("ok")))
                .message(text(source.get("message")))
                .article(article)
                .quality(quality)
                .draftReview(toReview(firstObject(source, "draftReview", "draft_review")))
                .review(toReview(firstObject(source, "review")))
                .needsFinalQualityCheck(boolValue(firstValue(source, "needsFinalQualityCheck", "needs_final_quality_check")))
                .qualityRefreshPending(boolValue(firstValue(source, "qualityRefreshPending", "quality_refresh_pending")))
                .commandId(longValue(firstValue(source, "commandId", "command_id")))
                .previewDoc(text(firstValue(source, "previewDoc", "preview_doc")))
                .account(toAccount(firstObject(source, "account")))
                .articleTasks(toTasks(firstArray(source, "articleTasks", "article_tasks")))
                .systemTemplates(toTemplates(firstArray(source, "systemTemplates", "system_templates")))
                .learnedTemplates(toTemplates(firstArray(source, "learnedTemplates", "learned_templates")))
                .build();
    }

    private AigcArticleVO toArticle(JsonNode article) {
        if (isEmptyObject(article)) {
            return null;
        }
        return AigcArticleVO.builder()
                .id(longValue(article.get("id")))
                .title(text(article.get("title")))
                .summary(text(article.get("summary")))
                .status(text(article.get("status")))
                .statusLabel(text(firstValue(article, "statusLabel", "status_label")))
                .updatedAt(text(firstValue(article, "updatedAt", "updated_at")))
                .markdownContent(text(firstValue(article, "markdownContent", "markdown_content")))
                .htmlContent(text(firstValue(article, "htmlContent", "html_content")))
                .coverImagePath(text(firstValue(article, "coverImagePath", "cover_image_path")))
                .contentPlan(toContentPlan(firstObject(article, "contentPlan", "content_plan")))
                .lastTaskId(longValue(firstValue(article, "lastTaskId", "last_task_id")))
                .sourceType(text(firstValue(article, "sourceType", "source_type")))
                .sourceTypeLabel(text(firstValue(article, "sourceTypeLabel", "source_type_label")))
                .themeName(text(firstValue(article, "themeName", "theme_name")))
                .sourcePayload(toSourcePayload(firstObject(article, "sourcePayload", "source_payload")))
                .quality(toQuality(firstObject(article, "quality")))
                .build();
    }

    private AigcArticleSourcePayloadVO toSourcePayload(JsonNode source) {
        if (isEmptyObject(source)) {
            return null;
        }
        return AigcArticleSourcePayloadVO.builder()
                .contentFormat(text(firstValue(source, "contentFormat", "content_format")))
                .contentPlan(toContentPlan(firstObject(source, "contentPlan", "content_plan")))
                .followEnabled(boolValue(firstValue(source, "followEnabled", "follow_enabled")))
                .followText(text(firstValue(source, "followText", "follow_text")))
                .riskMode(text(firstValue(source, "riskMode", "risk_mode")))
                .riskText(text(firstValue(source, "riskText", "risk_text")))
                .runQualityCheck(boolValue(firstValue(source, "runQualityCheck", "run_quality_check")))
                .templateKey(text(firstValue(source, "templateKey", "template_key")))
                .templateKind(text(firstValue(source, "templateKind", "template_kind")))
                .templateLabel(text(firstValue(source, "templateLabel", "template_label")))
                .templateName(text(firstValue(source, "templateName", "template_name")))
                .templateScope(text(firstValue(source, "templateScope", "template_scope")))
                .themeName(text(firstValue(source, "themeName", "theme_name")))
                .wordCountRange(text(firstValue(source, "wordCountRange", "word_count_range")))
                .build();
    }

    private AigcContentPlanVO toContentPlan(JsonNode source) {
        if (isEmptyObject(source)) {
            return null;
        }
        AigcContentPlanVO result = AigcContentPlanVO.builder()
                .coreThesis(contentPlanText(firstValue(source, "coreThesis", "core_thesis")))
                .readerPayoff(contentPlanText(firstValue(source, "readerPayoff", "reader_payoff")))
                .avoidPattern(contentPlanText(firstValue(source, "avoidPattern", "avoid_pattern")))
                .contentTension(contentPlanText(firstValue(source, "contentTension", "content_tension")))
                .componentPrinciple(contentPlanText(firstValue(source, "componentPrinciple", "component_principle")))
                .leadAngle(contentPlanLeadText(source))
                .summaryPoints(contentPlanTextList(firstArray(source, "summaryPoints", "summary_points")))
                .sections(toContentPlanSections(firstArray(source, "sections")))
                .visualPlan(toVisualPlan(firstContentPlanObject(source, "visualPlan", "visual_plan")))
                .componentPlan(toComponentPlan(firstContentPlanObject(source, "componentPlan", "component_plan")))
                .build();
        boolean hasText = !result.getCoreThesis().isBlank()
                || !result.getReaderPayoff().isBlank()
                || !result.getAvoidPattern().isBlank()
                || !result.getContentTension().isBlank()
                || !result.getComponentPrinciple().isBlank()
                || !result.getLeadAngle().isBlank();
        boolean hasItems = !result.getSummaryPoints().isEmpty()
                || !result.getSections().isEmpty()
                || result.getVisualPlan() != null
                || result.getComponentPlan() != null;
        return hasText || hasItems ? result : null;
    }

    private List<AigcContentPlanSectionVO> toContentPlanSections(JsonNode items) {
        List<AigcContentPlanSectionVO> result = new ArrayList<>();
        if (items == null || !items.isArray()) {
            return result;
        }
        int index = 0;
        for (JsonNode item : items) {
            index++;
            if (!isObject(item)) {
                continue;
            }
            AigcContentPlanSectionVO section = AigcContentPlanSectionVO.builder()
                    .planSectionId(text(firstValue(item, "planSectionId", "plan_section_id", "sectionId", "section_id", "id")))
                    .planSectionIndex(integerValue(firstNonBlank(firstValue(item, "planSectionIndex", "plan_section_index"), index)))
                    .heading(contentPlanText(item.get("heading")))
                    .goal(contentPlanText(item.get("goal")))
                    .evidenceAnchor(contentPlanText(firstValue(item, "evidenceAnchor", "evidence_anchor")))
                    .suggestedElement(contentPlanText(firstValue(item, "suggestedElement", "suggested_element")))
                    .slotReason(contentPlanText(firstValue(item, "slotReason", "slot_reason")))
                    .build();
            if (!section.getHeading().isBlank() || !section.getGoal().isBlank()) {
                result.add(section);
            }
        }
        return result;
    }

    private AigcVisualPlanVO toVisualPlan(JsonNode source) {
        if (isEmptyObject(source)) {
            return null;
        }
        List<AigcVisualPlanImageVO> images = toVisualPlanImages(firstArray(source, "images"));
        boolean enabled = boolValue(source.get("enabled")) || !images.isEmpty();
        String skipReason = text(firstValue(source, "skipReason", "skip_reason"));
        if (!enabled && skipReason.isBlank()) {
            return null;
        }
        return AigcVisualPlanVO.builder()
                .enabled(enabled)
                .count(integerValue(firstNonBlank(source.get("count"), images.size())))
                .decisionReason(text(firstValue(source, "decisionReason", "decision_reason", "reason")))
                .skipReason(skipReason)
                .images(images)
                .build();
    }

    private List<AigcVisualPlanImageVO> toVisualPlanImages(JsonNode items) {
        List<AigcVisualPlanImageVO> result = new ArrayList<>();
        if (items == null || !items.isArray()) {
            return result;
        }
        for (JsonNode item : items) {
            if (!isObject(item)) {
                continue;
            }
            AigcVisualPlanImageVO image = AigcVisualPlanImageVO.builder()
                    .imageId(text(firstValue(item, "imageId", "image_id", "id")))
                    .prompt(text(firstValue(item, "prompt", "imagePrompt", "image_prompt", "generationPrompt", "generation_prompt")))
                    .widthPercent(integerValue(firstNonBlank(firstValue(
                            item,
                            "widthPercent",
                            "width_percent",
                            "displayWidthPercent",
                            "display_width_percent",
                            "imageWidthPercent",
                            "image_width_percent",
                            "width"
                    ), 100)))
                    .planSectionId(text(firstValue(item, "planSectionId", "plan_section_id", "sectionId", "section_id", "anchorId", "anchor_id")))
                    .sectionHeading(text(firstValue(item, "sectionHeading", "section_heading")))
                    .sectionAnchor(text(firstValue(item, "sectionAnchor", "section_anchor")))
                    .sectionIndex(integerValue(firstValue(item, "insertAfterSectionIndex", "insert_after_section_index", "sectionIndex", "section_index", "afterSectionIndex", "after_section_index")))
                    .paragraphIndex(integerValue(firstValue(item, "insertAfterParagraphIndex", "insert_after_paragraph_index", "afterParagraphIndex", "after_paragraph_index", "paragraphIndex", "paragraph_index")))
                    .build();
            if (!image.getPrompt().isBlank()) {
                result.add(image);
            }
        }
        return result;
    }

    private AigcComponentPlanVO toComponentPlan(JsonNode source) {
        if (isEmptyObject(source)) {
            return null;
        }
        List<AigcComponentPlanItemVO> items = toComponentPlanItems(firstContentPlanArray(source, "items", "components", "component_slots"));
        boolean enabled = boolValue(source.get("enabled")) || !items.isEmpty();
        String skipReason = text(firstValue(source, "skipReason", "skip_reason"));
        if (!enabled && skipReason.isBlank()) {
            return null;
        }
        return AigcComponentPlanVO.builder()
                .enabled(enabled)
                .count(integerValue(firstNonBlank(source.get("count"), items.size())))
                .decisionReason(text(firstValue(source, "decisionReason", "decision_reason", "reason")))
                .skipReason(skipReason)
                .items(items)
                .build();
    }

    private List<AigcComponentPlanItemVO> toComponentPlanItems(JsonNode items) {
        List<AigcComponentPlanItemVO> result = new ArrayList<>();
        if (items == null || !items.isArray()) {
            return result;
        }
        for (JsonNode item : items) {
            if (!isObject(item)) {
                continue;
            }
            AigcComponentPlanItemVO component = AigcComponentPlanItemVO.builder()
                    .componentId(text(firstValue(item, "componentId", "component_id", "id", "slotId", "slot_id")))
                    .componentType(text(firstValue(item, "componentType", "component_type", "semanticType", "semantic_type", "elementType", "element_type", "type")))
                    .title(text(firstNonBlank(item.get("title"), item.get("heading"), item.get("name"))))
                    .contentGoal(text(firstValue(item, "contentGoal", "content_goal", "goal", "reason")))
                    .planSectionId(text(firstValue(item, "planSectionId", "plan_section_id", "sectionId", "section_id", "anchorId", "anchor_id")))
                    .sectionHeading(text(firstValue(item, "sectionHeading", "section_heading")))
                    .sectionAnchor(text(firstValue(item, "sectionAnchor", "section_anchor")))
                    .sectionIndex(integerValue(firstValue(item, "insertAfterSectionIndex", "insert_after_section_index", "sectionIndex", "section_index", "afterSectionIndex", "after_section_index")))
                    .paragraphIndex(integerValue(firstValue(item, "insertAfterParagraphIndex", "insert_after_paragraph_index", "afterParagraphIndex", "after_paragraph_index", "paragraphIndex", "paragraph_index")))
                    .templateComponentType(text(firstValue(item, "templateComponentType", "template_component_type")))
                    .templateComponentName(text(firstValue(item, "templateComponentName", "template_component_name")))
                    .componentMatchReason(text(firstValue(item, "componentMatchReason", "component_match_reason", "templateComponentReason", "template_component_reason")))
                    .build();
            if (!component.getComponentId().isBlank() && !component.getComponentType().isBlank()) {
                result.add(component);
            }
        }
        return result;
    }

    private AigcQualityVO toQuality(JsonNode quality) {
        if (isEmptyObject(quality)) {
            return null;
        }
        return AigcQualityVO.builder()
                .compositeScore(doubleValue(firstValue(quality, "compositeScore", "composite_score")))
                .detectionSource(text(firstValue(quality, "detectionSource", "detection_source")))
                .label(text(quality.get("label")))
                .scoreSource(text(firstValue(quality, "scoreSource", "score_source")))
                .distribution(toDistribution(firstObject(quality, "distribution")))
                .humanizer(toHumanizer(firstObject(quality, "humanizer")))
                .llmDetection(toLlmDetection(firstObject(quality, "llmDetection", "llm_detection")))
                .rewriteReport(toRewriteReport(firstObject(quality, "rewriteReport", "rewrite_report")))
                .paragraphs(toQualityBlocks(firstArray(quality, "paragraphs")))
                .sections(toQualityBlocks(firstArray(quality, "sections")))
                .build();
    }

    private AigcQualityDistributionVO toDistribution(JsonNode source) {
        if (isEmptyObject(source)) {
            return null;
        }
        return AigcQualityDistributionVO.builder()
                .human(doubleValue(source.get("human")))
                .suspect(doubleValue(source.get("suspect")))
                .ai(doubleValue(source.get("ai")))
                .build();
    }

    private AigcQualityHumanizerVO toHumanizer(JsonNode source) {
        if (isEmptyObject(source)) {
            return null;
        }
        return AigcQualityHumanizerVO.builder()
                .score(doubleValue(source.get("score")))
                .labels(strings(arrayValue(source.get("labels"))))
                .examples(strings(arrayValue(source.get("examples"))))
                .summary(text(source.get("summary")))
                .signals(toSignals(firstObject(source, "signals")))
                .build();
    }

    private AigcQualitySignalsVO toSignals(JsonNode source) {
        if (isEmptyObject(source)) {
            return null;
        }
        return AigcQualitySignalsVO.builder()
                .source(text(source.get("source")))
                .build();
    }

    private AigcLlmDetectionVO toLlmDetection(JsonNode source) {
        if (isEmptyObject(source)) {
            return null;
        }
        return AigcLlmDetectionVO.builder()
                .diagnosisSource(text(firstValue(source, "diagnosisSource", "diagnosis_source")))
                .mode(text(source.get("mode")))
                .build();
    }

    private AigcRewriteReportVO toRewriteReport(JsonNode source) {
        if (isEmptyObject(source)) {
            return null;
        }
        return AigcRewriteReportVO.builder()
                .detectionMode(text(firstValue(source, "detectionMode", "detection_mode")))
                .diagnosisPipeline(toDiagnosisPipeline(firstObject(source, "diagnosisPipeline", "diagnosis_pipeline")))
                .build();
    }

    private AigcDiagnosisPipelineVO toDiagnosisPipeline(JsonNode source) {
        if (isEmptyObject(source)) {
            return null;
        }
        return AigcDiagnosisPipelineVO.builder()
                .mode(text(source.get("mode")))
                .build();
    }

    private List<AigcQualityBlockVO> toQualityBlocks(JsonNode items) {
        List<AigcQualityBlockVO> result = new ArrayList<>();
        if (items == null || !items.isArray()) {
            return result;
        }
        for (JsonNode item : items) {
            if (!isObject(item)) {
                continue;
            }
            result.add(AigcQualityBlockVO.builder()
                    .index(integerValue(item.get("index")))
                    .heading(text(item.get("heading")))
                    .level(text(item.get("level")))
                    .label(text(item.get("label")))
                    .reason(text(item.get("reason")))
                    .score(doubleValue(item.get("score")))
                    .source(text(item.get("source")))
                    .excerpt(text(item.get("excerpt")))
                    .build());
        }
        return result;
    }

    private AigcRewriteReviewVO toReview(JsonNode review) {
        if (isEmptyObject(review)) {
            return null;
        }
        return AigcRewriteReviewVO.builder()
                .changeRatio(doubleValue(firstValue(review, "changeRatio", "change_ratio")))
                .fastRewrite(toRewriteDetail(firstValue(review, "fastRewrite", "fast_rewrite")))
                .message(text(review.get("message")))
                .noRewriteNeeded(boolValue(firstValue(review, "noRewriteNeeded", "no_rewrite_needed")))
                .partialRewrite(boolValue(firstValue(review, "partialRewrite", "partial_rewrite")))
                .partialRewriteDetail(toRewriteDetail(firstValue(review, "partialRewriteDetail", "partial_rewrite_detail")))
                .reduceAiTierLabel(text(firstValue(review, "reduceAiTierLabel", "reduce_ai_tier_label")))
                .standardRewrite(toRewriteDetail(firstValue(review, "standardRewrite", "standard_rewrite")))
                .weakRewrite(boolValue(firstValue(review, "weakRewrite", "weak_rewrite")))
                .summary(text(review.get("summary")))
                .build();
    }

    private AigcRewriteDetailVO toRewriteDetail(Object value) {
        JsonNode source = objectValue(value);
        if (isEmptyObject(source)) {
            return null;
        }
        return AigcRewriteDetailVO.builder()
                .rewrittenCount(integerValue(firstValue(source, "rewrittenCount", "rewritten_count")))
                .totalCount(integerValue(firstValue(source, "totalCount", "total_count")))
                .build();
    }

    private AigcArticleAccountVO toAccount(JsonNode source) {
        if (isEmptyObject(source)) {
            return null;
        }
        return AigcArticleAccountVO.builder()
                .id(longValue(source.get("id")))
                .name(text(source.get("name")))
                .defaultTheme(text(firstValue(source, "defaultTheme", "default_theme")))
                .defaultThemeLabel(text(firstValue(source, "defaultThemeLabel", "default_theme_label")))
                .build();
    }

    private List<AigcArticleTaskVO> toTasks(JsonNode items) {
        List<AigcArticleTaskVO> result = new ArrayList<>();
        if (items == null || !items.isArray()) {
            return result;
        }
        for (JsonNode item : items) {
            if (!isObject(item)) {
                continue;
            }
            result.add(AigcArticleTaskVO.builder()
                    .id(longValue(item.get("id")))
                    .type(text(item.get("type")))
                    .displayType(text(firstValue(item, "displayType", "display_type")))
                    .status(text(item.get("status")))
                    .statusLabel(text(firstValue(item, "statusLabel", "status_label")))
                    .output(toTaskOutput(firstObject(item, "output")))
                    .build());
        }
        return result;
    }

    private AigcArticleTaskOutputVO toTaskOutput(JsonNode source) {
        if (isEmptyObject(source)) {
            return null;
        }
        JsonNode inlineImages = firstObject(source, "inlineImages", "inline_images");
        return AigcArticleTaskOutputVO.builder()
                .inlineImages(isEmptyObject(inlineImages) ? null : AigcArticleInlineImagesVO.builder()
                        .taskId(longValue(firstValue(inlineImages, "taskId", "task_id")))
                        .build())
                .build();
    }

    private List<AigcTemplateSourceVO> toTemplates(JsonNode items) {
        List<AigcTemplateSourceVO> result = new ArrayList<>();
        if (items == null || !items.isArray()) {
            return result;
        }
        for (JsonNode item : items) {
            if (!isObject(item)) {
                continue;
            }
            result.add(AigcTemplateSourceVO.builder()
                    .category(text(item.get("category")))
                    .label(text(item.get("label")))
                    .name(text(item.get("name")))
                    .previewKey(text(firstValue(item, "previewKey", "preview_key")))
                    .previewKind(text(firstValue(item, "previewKind", "preview_kind")))
                    .meta(toTemplateMeta(firstObject(item, "meta")))
                    .build());
        }
        return result;
    }

    private AigcTemplateMetaVO toTemplateMeta(JsonNode source) {
        if (isEmptyObject(source)) {
            return null;
        }
        JsonNode themeColors = firstValue(source, "themeColors", "theme_colors");
        return AigcTemplateMetaVO.builder()
                .themeColors(themeColors == null ? "" : jsonText(themeColors))
                .build();
    }

    private JsonNode firstContentPlanObject(JsonNode source, String camelKey, String snakeKey) {
        JsonNode direct = firstObject(source, camelKey, snakeKey);
        if (!isEmptyObject(direct)) {
            return direct;
        }
        JsonNode editorBrief = firstObject(source, "editorBrief", "editor_brief");
        direct = firstObject(editorBrief, camelKey, snakeKey);
        if (!isEmptyObject(direct)) {
            return direct;
        }
        JsonNode visualContract = firstObject(editorBrief, "visualContract", "visual_contract");
        return firstObject(visualContract, camelKey, snakeKey);
    }

    private JsonNode firstContentPlanArray(JsonNode source, String... keys) {
        for (String key : keys) {
            JsonNode value = arrayValue(source == null ? null : source.get(key));
            if (!value.isEmpty()) {
                return value;
            }
        }
        return arrayNode();
    }

    private List<String> contentPlanTextList(JsonNode items) {
        List<String> result = new ArrayList<>();
        if (items == null || !items.isArray()) {
            return result;
        }
        for (JsonNode item : items) {
            String text = contentPlanText(item);
            if (!text.isBlank()) {
                result.add(text);
            }
        }
        return result;
    }

    private String contentPlanLeadText(JsonNode source) {
        JsonNode openingSection = firstObject(source, "openingSection", "opening_section");
        JsonNode editorBrief = firstObject(source, "editorBrief", "editor_brief");
        return contentPlanText(firstNonBlank(
                firstValue(source, "leadAngle", "lead_angle"),
                firstValue(source, "openingMove", "opening_move"),
                openingSection.get("goal"),
                firstValue(openingSection, "evidenceAnchor", "evidence_anchor"),
                firstValue(openingSection, "slotReason", "slot_reason"),
                firstValue(editorBrief, "openingMove", "opening_move")
        ));
    }

    private String contentPlanText(Object value) {
        JsonNode object = objectValue(value);
        if (object != null) {
            return contentPlanText(firstNonBlank(
                    object.get("goal"),
                    object.get("text"),
                    object.get("value"),
                    object.get("desc"),
                    object.get("title")
            ));
        }
        return text(value).replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
    }

    private JsonNode firstObject(JsonNode source, String... keys) {
        JsonNode object = objectValue(firstValue(source, keys));
        return object == null ? objectNode() : object;
    }

    private JsonNode firstArray(JsonNode source, String... keys) {
        return arrayValue(firstValue(source, keys));
    }

    private JsonNode firstValue(JsonNode source, String... keys) {
        if (!isObject(source)) {
            return null;
        }
        for (String key : keys) {
            JsonNode value = source.get(key);
            if (value != null && !value.isNull()) {
                return value;
            }
        }
        return null;
    }

    private Object firstNonBlank(Object... values) {
        for (Object value : values) {
            if (!text(value).isBlank()) {
                return value;
            }
        }
        return null;
    }

    private JsonNode objectOrEmpty(JsonNode value) {
        return isObject(value) ? value : objectNode();
    }

    private JsonNode objectValue(Object value) {
        if (value instanceof JsonNode node && node.isObject()) {
            return node;
        }
        return null;
    }

    private JsonNode arrayValue(Object value) {
        if (value instanceof JsonNode node && node.isArray()) {
            return node;
        }
        ArrayNode result = arrayNode();
        if (value instanceof Collection<?> collection) {
            for (Object item : collection) {
                result.add(OBJECT_MAPPER.valueToTree(item));
            }
        }
        return result;
    }

    private List<String> strings(JsonNode items) {
        List<String> result = new ArrayList<>();
        if (items == null || !items.isArray()) {
            return result;
        }
        for (JsonNode item : items) {
            String text = text(item);
            if (!text.isBlank()) {
                result.add(text);
            }
        }
        return result;
    }

    private String text(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof JsonNode node) {
            if (node.isMissingNode() || node.isNull()) {
                return "";
            }
            if (node.isTextual() || node.isNumber() || node.isBoolean()) {
                return node.asText("").trim();
            }
            return jsonText(node).trim();
        }
        return String.valueOf(value).trim();
    }

    private Boolean boolValue(Object value) {
        if (value instanceof JsonNode node) {
            if (node.isBoolean()) {
                return node.asBoolean();
            }
            if (node.isNumber()) {
                return node.asInt() != 0;
            }
            value = node.isNull() ? null : node.asText("");
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value instanceof Number number) {
            return number.intValue() != 0;
        }
        String text = text(value);
        if (text.isBlank()) {
            return false;
        }
        return "1".equals(text) || Boolean.parseBoolean(text);
    }

    private Integer integerValue(Object value) {
        if (value instanceof JsonNode node) {
            if (node.isNumber()) {
                return node.intValue();
            }
            value = node.isNull() ? null : node.asText("");
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        String text = text(value);
        if (text.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private Long longValue(Object value) {
        if (value instanceof JsonNode node) {
            if (node.isNumber()) {
                return node.longValue();
            }
            value = node.isNull() ? null : node.asText("");
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        String text = text(value);
        if (text.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private Double doubleValue(Object value) {
        if (value instanceof JsonNode node) {
            if (node.isNumber()) {
                return node.doubleValue();
            }
            value = node.isNull() ? null : node.asText("");
        }
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        String text = text(value);
        if (text.isBlank()) {
            return null;
        }
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private void put(ObjectNode target, String key, Object value) {
        if (value == null) {
            return;
        }
        JsonNode node = value instanceof JsonNode jsonNode ? jsonNode : OBJECT_MAPPER.valueToTree(value);
        if (node == null || node.isNull()) {
            return;
        }
        if (node.isTextual() && node.asText("").isBlank()) {
            return;
        }
        target.set(key, node);
    }

    private boolean isObject(JsonNode node) {
        return node != null && node.isObject();
    }

    private boolean isEmptyObject(JsonNode node) {
        return !isObject(node) || node.isEmpty();
    }

    private ObjectNode objectNode() {
        return OBJECT_MAPPER.createObjectNode();
    }

    private ArrayNode arrayNode() {
        return OBJECT_MAPPER.createArrayNode();
    }

    private String jsonText(JsonNode node) {
        if (node == null || node.isNull()) {
            return "";
        }
        if (node.isTextual()) {
            return node.asText("");
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(node);
        } catch (Exception ignored) {
            return "";
        }
    }
}
