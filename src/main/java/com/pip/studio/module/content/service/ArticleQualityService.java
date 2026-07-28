package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 文章质量评估服务，负责生成草稿后的 AI 味、段落节奏和结构信号评估。
 */
@Service
@RequiredArgsConstructor
public class ArticleQualityService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final JsonNodeFactory NODE_FACTORY = JsonNodeFactory.instance;

    /**
     * 本地质量评分配置标识。
     */
    private static final String SCORING_PROFILE = "wewrite_baseline_with_public_account_breakdown_v1";
    /**
     * AI 味诊断报告结构标识。
     */
    private static final String AI_TASTE_REPORT_PROFILE = "structured_ai_taste_diagnosis_for_rewrite_v2";
    /**
     * AI 味风险案例库全文参照。
     */
    private final ArticleRewriteCasebookService articleRewriteCasebookService;
    /**
     * HTML 中脚本和样式块匹配规则。
     */
    private static final Pattern SCRIPT_STYLE_PATTERN = Pattern.compile("(?is)<(script|style)[^>]*>.*?</\\1>");
    /**
     * HTML 标签清理匹配规则。
     */
    private static final Pattern TAG_PATTERN = Pattern.compile("(?is)<[^>]+>");
    /**
     * Markdown 小节标题匹配规则。
     */
    private static final Pattern HEADING_PATTERN = Pattern.compile("(?m)^#{2,6}\\s+(.+)$");
    /**
     * 公式化连接词识别集合。
     */
    private static final List<String> FORMULAIC_CONNECTORS = List.of(
            "首先", "其次", "此外", "与此同时", "进一步来看", "由此可见", "综上所述",
            "总的来说", "值得注意的是", "不可否认的是", "我们可以看到", "本质上",
            "近年来", "随着", "在当下", "引发关注", "未来可期", "让我们拭目以待"
    );
    /**
     * 过度拔高表达识别集合。
     */
    private static final List<String> OVERSTATEMENT_PHRASES = List.of(
            "标志着", "具有重要意义", "带来深远影响", "至关重要", "关键转折点",
            "行业拐点", "时代信号", "彰显了", "凸显了", "象征着", "奠定了基础"
    );
    /**
     * 宣传腔表达识别集合。
     */
    private static final List<String> PROMOTIONAL_PHRASES = List.of(
            "充满活力", "令人叹为观止", "迷人", "自然之美", "著名的", "开创性的",
            "深刻的", "丰富的文化遗产", "必游之地"
    );
    /**
     * 模糊归因表达识别集合。
     */
    private static final List<String> VAGUE_ATTRIBUTION_PHRASES = List.of(
            "专家认为", "业内人士认为", "业内人士指出", "观察人士指出", "有分析指出",
            "一些批评者认为", "多个来源显示", "行业报告显示"
    );

    /**
     * 判断本次生成是否需要执行质量检查。
     *
     * @param payload 文章生成负载
     * @return 需要检查时返回 true
     */
    boolean shouldRunQualityCheck(ObjectNode payload) {
        Object raw = payload == null ? null : payload.get("run_quality_check");
        String value = textValue(raw).toLowerCase();
        if (value.isBlank()) {
            return true;
        }
        return !Set.of("0", "false", "off", "no", "否", "关闭").contains(value);
    }

    /**
     * 评估生成正文的质量信号。
     *
     * @param content       正文内容
     * @param contentFormat 正文格式
     * @return 质量评估结果
     */
    ObjectNode evaluateQuality(String content, String contentFormat) {
        String sourceFormat = normalizeContentFormat(contentFormat);
        String referenceText = qualityReferenceText(content, sourceFormat);
        List<QualityParagraph> paragraphs = splitQualityParagraphs(referenceText);
        ObjectNode signals = scanQualitySignals(referenceText, paragraphs);
        double wewriteScore = doubleValue(signals.get("score"), 0.0);
        ObjectNode structureMetrics = structureMetrics(paragraphs, signals);
        ObjectNode paramScores = paramScores(referenceText, paragraphs, signals, structureMetrics);
        ObjectNode humanizer = humanizerPayload(signals, paramScores);
        double groundedExpression = doubleValue(paramScores.get("grounded_expression"), 1.0);
        double groundedPenalty = groundedExpressionPenalty(groundedExpression, objectField(humanizer, "signals"));
        humanizer.put("penalty", groundedPenalty);
        double structurePenalty = doubleValue(structureMetrics.get("structure_penalty"), 0.0);
        double enhancedPenalty = round(structurePenalty + groundedPenalty);
        double productScore = clampScore(wewriteScore + enhancedPenalty);
        ArrayNode paragraphScores = evaluateParagraphScores(paragraphs, wewriteScore);
        ArrayNode sectionScores = evaluateSectionScores(referenceText, wewriteScore);
        ArrayNode casebookCases = scanAigcCasebookCases(referenceText, 12);
        ArrayNode casebookLabels = casebookLabels(casebookCases);
        ArrayNode casebookActions = casebookActions(casebookCases, 8);
        mergeHumanizerCasebook(humanizer, casebookCases, casebookLabels);

        ObjectNode result = objectNode();
        result.put("scoring_profile", SCORING_PROFILE);
        result.put("wewrite_score", wewriteScore);
        result.put("product_score", productScore);
        result.put("raw_composite_score", wewriteScore);
        result.put("composite_score", wewriteScore);
        result.put("tier1", tier1Payload(paramScores, structureMetrics));
        result.put("tier2", tier2Payload(signals, humanizer, paramScores));
        result.put("tier3", objectNode("score", null, "source", "not_available"));
        result.put("weights", objectNode("tier1", 0.625, "tier2", 0.375));
        result.put("param_scores", paramScores);
        result.put("over_optimization_penalty", overOptimizationPenalty(paramScores));
        result.put("char_count", compactLength(referenceText));
        result.put("label", qualityLabel(wewriteScore));
        result.put("source_format", sourceFormat);
        result.put("source_text_char_count", compactLength(referenceText));
        result.put("structure_metrics", structureMetrics);
        ObjectNode adjustments = objectNode();
        adjustments.put("profile", SCORING_PROFILE);
        adjustments.put("wewrite_baseline", wewriteScore);
        adjustments.put("enhanced_penalty", enhancedPenalty);
        adjustments.put("structure_penalty", structurePenalty);
        adjustments.put("grounded_expression_penalty", groundedPenalty);
        result.put("adjustments", adjustments);
        ObjectNode scoreBreakdown = objectNode();
        scoreBreakdown.put("baseline_label", "WeWrite 基础分");
        scoreBreakdown.put("baseline_score", wewriteScore);
        scoreBreakdown.put("product_label", "公众号增强分");
        scoreBreakdown.put("product_score", productScore);
        scoreBreakdown.put("enhanced_penalty", enhancedPenalty);
        scoreBreakdown.put("structure_penalty", structurePenalty);
        scoreBreakdown.put("grounded_expression_penalty", groundedPenalty);
        result.put("score_breakdown", scoreBreakdown);
        result.put("humanizer", humanizer);
        result.put("paragraphs", paragraphScores);
        result.put("sections", sectionScores);
        result.put("casebook_cases", casebookCases);
        result.put("casebook_labels", casebookLabels);
        result.put("casebook_actions", casebookActions);
        result.put("rewrite_report", rewriteReport(referenceText, result, paragraphScores, casebookCases, casebookActions));
        result.put("distribution", aiDistribution(paragraphScores));
        return result;
    }

    /**
     * 把质量结果写入任务输出字段。
     *
     * @param output  任务输出对象
     * @param quality 质量评估结果
     * @param skipped 是否跳过质量检查
     */
    void applyQualityFields(ObjectNode output, ObjectNode quality, boolean skipped) {
        applyQualityFields(output, quality, skipped, 1);
    }

    /**
     * 把质量结果写入任务输出字段，并保留质量循环上限。
     *
     * @param output      任务输出对象
     * @param quality     质量评估结果
     * @param skipped     是否跳过质量检查
     * @param maxAttempts 最大诊断轮次数
     */
    void applyQualityFields(ObjectNode output, ObjectNode quality, boolean skipped, int maxAttempts) {
        applyQualityFields(output, quality, skipped, maxAttempts, null);
    }

    /**
     * 把质量结果写入任务输出字段，并根据草稿审阅结果补充质量诊断原因。
     *
     * @param output      任务输出对象
     * @param quality     质量评估结果
     * @param skipped     是否跳过质量检查
     * @param maxAttempts 最大诊断轮次数
     * @param draftReview 草稿审阅结果
     */
    void applyQualityFields(ObjectNode output, ObjectNode quality, boolean skipped, int maxAttempts, ObjectNode draftReview) {
        applyQualityFields(output, quality, skipped, maxAttempts, draftReview, 0);
    }

    /**
     * 把质量结果写入任务输出字段，并根据草稿审阅结果补充质量诊断原因。
     *
     * @param output      任务输出对象
     * @param quality     质量评估结果
     * @param skipped     是否跳过质量检查
     * @param maxAttempts 最大诊断轮次数
     * @param draftReview 草稿审阅结果
     * @param attempts    已执行诊断轮次数
     */
    void applyQualityFields(ObjectNode output, ObjectNode quality, boolean skipped, int maxAttempts, ObjectNode draftReview, int attempts) {
        ObjectNode safeQuality = quality == null ? objectNode() : quality;
        String retryReason = skipped ? "" : qualityRetryReason(safeQuality, draftReview);
        output.put("quality_skipped", skipped);
        output.put("quality_label", skipped ? "" : textValue(safeQuality.get("label")));
        output.put("composite_score", skipped ? null : safeQuality.get("composite_score"));
        output.put("quality_sections", skipped ? arrayNode() : safeArray(arrayField(safeQuality, "sections")));
        output.put("quality_paragraphs", skipped ? arrayNode() : safeArray(arrayField(safeQuality, "paragraphs")));
        output.put("quality_distribution", skipped ? objectNode() : safeObject(objectField(safeQuality, "distribution")));
        output.put("quality_humanizer", skipped ? objectNode() : safeObject(objectField(safeQuality, "humanizer")));
        output.put("quality_loop", qualityLoop(!skipped, maxAttempts, retryReason, attempts));
    }

    /**
     * 构造质量检查循环状态。
     *
     * @param enabled 是否启用质量检查
     * @return 质量检查循环状态
     */
    ObjectNode qualityLoop(boolean enabled) {
        return qualityLoop(enabled, 1);
    }

    /**
     * 构造质量检查循环状态。
     *
     * @param enabled     是否启用质量检查
     * @param maxAttempts 最大诊断轮次数
     * @return 质量检查循环状态
     */
    ObjectNode qualityLoop(boolean enabled, int maxAttempts) {
        return qualityLoop(enabled, maxAttempts, "", 0);
    }

    /**
     * 构造质量检查循环状态。
     *
     * @param enabled     是否启用质量检查
     * @param maxAttempts 最大诊断轮次数
     * @param retryReason 质量诊断原因
     * @param attempts    已执行诊断轮次数
     * @return 质量检查循环状态
     */
    ObjectNode qualityLoop(boolean enabled, int maxAttempts, String retryReason, int attempts) {
        int normalizedAttempts = Math.max(0, attempts);
        int normalizedMaxAttempts = Math.max(1, Math.min(maxAttempts, 3));
        String reason = textValue(retryReason);
        ObjectNode loop = objectNode();
        loop.put("attempts", normalizedAttempts);
        loop.put("max_attempts", normalizedMaxAttempts);
        loop.put("retry_reason", reason);
        loop.put("exhausted", !reason.isBlank() && normalizedAttempts >= normalizedMaxAttempts);
        loop.put("enabled", enabled);
        return loop;
    }

    /**
     * 根据质量结果和草稿审阅结果生成保存前诊断原因。
     *
     * @param quality     质量评估结果
     * @param draftReview 草稿审阅结果
     * @return 需要记录的诊断原因；没有明显问题时返回空字符串
     */
    String qualityRetryReason(ObjectNode quality, ObjectNode draftReview) {
        ObjectNode safeDraftReview = safeObject(draftReview);
        String acceptanceReason = generationAcceptanceRetryReason(safeDraftReview);
        if (!acceptanceReason.isBlank()) {
            return acceptanceReason;
        }

        ObjectNode safeQuality = safeObject(quality);
        if (safeQuality.isEmpty()) {
            return "";
        }
        if (hasField(safeDraftReview, "auto_humanize_enabled") && !truthy(safeDraftReview.get("auto_humanize_enabled"))) {
            return "";
        }

        double score = doubleValue(safeQuality.get("composite_score"), 0.0);
        ObjectNode humanizer = safeObject(objectField(safeQuality, "humanizer"));
        ObjectNode signals = safeObject(objectField(humanizer, "signals"));
        List<String> reasons = new ArrayList<>();
        appendHitLabelsReason(reasons, arrayField(humanizer, "labels"));

        int vagueCount = signalCount(signals, "vague_attribution");
        int overstatementCount = signalCount(signals, "overstatement");
        int promotionalCount = signalCount(signals, "promotional");
        int notButCount = signalCount(signals, "not_but");
        int formulaicConnectorCount = signalCount(signals, "formulaic_connectors");
        int repeatedConditionalsCount = signalCount(signals, "repeated_conditionals");
        if (vagueCount >= 2) {
            reasons.add("模糊归因还偏多");
        }
        if (overstatementCount >= 3) {
            reasons.add("升格腔还没压下去");
        }
        if (promotionalCount >= 2) {
            reasons.add("宣传腔还偏重");
        }
        if (notButCount >= 1) {
            reasons.add("否定式排比还没拆掉");
        }
        if (formulaicConnectorCount >= 2) {
            reasons.add("模型连接词还偏多");
        }
        if (repeatedConditionalsCount >= 3) {
            reasons.add("但/如果开句太密");
        }

        List<String> hotSections = highAiSections(arrayField(safeQuality, "sections"));
        if (!hotSections.isEmpty()) {
            reasons.add("高 AI 味小节：" + String.join("、", hotSections));
        }

        boolean severeSignal = score > 45
                || vagueCount >= 2
                || overstatementCount >= 3
                || promotionalCount >= 2
                || notButCount >= 1
                || formulaicConnectorCount >= 2
                || repeatedConditionalsCount >= 3
                || !hotSections.isEmpty();
        if (!severeSignal) {
            return "";
        }
        if (!appliedReductionMode(safeDraftReview.get("applied_mode")) && score <= 55) {
            return "";
        }

        Object previousScore = safeDraftReview.get("quality_score");
        if (previousScore != null) {
            double improvement = doubleValue(previousScore, score) - score;
            if (improvement >= 0 && improvement < 3 && score <= 48 && hotSections.isEmpty()) {
                return "";
            }
        }

        reasons.add(0, "AI 味评分仍然偏高（" + round(score) + "）");
        return String.join("；", reasons.subList(0, Math.min(3, reasons.size())));
    }

    /**
     * 根据草稿生成验收结果生成质量循环诊断原因。
     *
     * @param draftReview 草稿审阅结果
     * @return 生成验收失败原因；验收通过或没有验收结果时返回空字符串
     */
    private String generationAcceptanceRetryReason(ObjectNode draftReview) {
        ObjectNode acceptance = safeObject(objectField(draftReview, "generation_acceptance"));
        ObjectNode sectionAcceptance = acceptanceChild(acceptance, draftReview, "section_acceptance");
        ObjectNode markerAcceptance = acceptanceChild(acceptance, draftReview, "internal_marker_acceptance");
        ObjectNode lengthAcceptance = acceptanceChild(acceptance, draftReview, "length_acceptance");
        boolean hasAcceptance = !acceptance.isEmpty()
                || !sectionAcceptance.isEmpty()
                || !markerAcceptance.isEmpty()
                || !lengthAcceptance.isEmpty();
        if (!hasAcceptance || acceptancePassed(acceptance)) {
            return "";
        }

        List<String> reasons = new ArrayList<>();
        appendSectionAcceptanceReason(reasons, sectionAcceptance);
        appendMarkerAcceptanceReason(reasons, markerAcceptance);
        appendLengthAcceptanceReason(reasons, lengthAcceptance);
        if (reasons.isEmpty()) {
            reasons.add(blankDefault(acceptance.get("summary"), "生成正文未通过本地验收"));
        }
        return "生成验收未通过：" + String.join("；", reasons.subList(0, Math.min(3, reasons.size())));
    }

    /**
     * 读取生成验收子结果。
     *
     * @param acceptance  草稿生成验收结果
     * @param draftReview 草稿审阅结果
     * @param key         子结果字段名
     * @return 子结果对象
     */
    private ObjectNode acceptanceChild(ObjectNode acceptance, ObjectNode draftReview, String key) {
        ObjectNode child = safeObject(objectField(acceptance, key));
        return child.isEmpty() ? safeObject(objectField(draftReview, key)) : child;
    }

    /**
     * 判断生成验收是否已经通过。
     *
     * @param acceptance 草稿生成验收结果
     * @return 明确通过时返回 true
     */
    private boolean acceptancePassed(ObjectNode acceptance) {
        return acceptance != null && hasField(acceptance, "ok") && booleanValue(field(acceptance, "ok"));
    }

    /**
     * 追加小节验收失败原因。
     *
     * @param reasons           失败原因列表
     * @param sectionAcceptance 小节验收结果
     */
    private void appendSectionAcceptanceReason(List<String> reasons, ObjectNode sectionAcceptance) {
        if (sectionAcceptance == null || sectionAcceptance.isEmpty() || acceptancePassed(sectionAcceptance)) {
            return;
        }
        int originalSize = reasons.size();
        ArrayNode missingSections = safeArray(arrayField(sectionAcceptance, "missing_sections"));
        ArrayNode shortSections = safeArray(arrayField(sectionAcceptance, "short_sections"));
        if (!missingSections.isEmpty()) {
            reasons.add("缺失" + missingSections.size() + "个规划小节");
        }
        if (!shortSections.isEmpty()) {
            reasons.add("有" + shortSections.size() + "个小节长度不足");
        }
        if (reasons.size() == originalSize) {
            reasons.add("规划小节验收未完全通过");
        }
    }

    /**
     * 追加结构控制字段验收失败原因。
     *
     * @param reasons          失败原因列表
     * @param markerAcceptance 结构控制字段验收结果
     */
    private void appendMarkerAcceptanceReason(List<String> reasons, ObjectNode markerAcceptance) {
        if (markerAcceptance == null || markerAcceptance.isEmpty() || acceptancePassed(markerAcceptance)) {
            return;
        }
        ArrayNode leaks = safeArray(arrayField(markerAcceptance, "leaks"));
        if (leaks.isEmpty()) {
            reasons.add("正文可见文本包含结构控制字段");
            return;
        }
        reasons.add("可见结构控制字段泄露" + leaks.size() + "处");
    }

    /**
     * 追加长度验收失败原因。
     *
     * @param reasons          失败原因列表
     * @param lengthAcceptance 长度验收结果
     */
    private void appendLengthAcceptanceReason(List<String> reasons, ObjectNode lengthAcceptance) {
        if (lengthAcceptance == null || lengthAcceptance.isEmpty() || acceptancePassed(lengthAcceptance)) {
            return;
        }
        reasons.add(blankDefault(lengthAcceptance.get("reason"), "最终正文长度未通过验收"));
    }

    /**
     * 归一化正文格式。
     *
     * @param contentFormat 正文格式
     * @return 正文格式
     */
    private String normalizeContentFormat(String contentFormat) {
        String value = textValue(contentFormat).toLowerCase();
        return "html".equals(value) ? "html" : "markdown";
    }

    /**
     * 生成用于质量评估的纯文本参考内容。
     *
     * @param content       正文内容
     * @param contentFormat 正文格式
     * @return 评估参考文本
     */
    private String qualityReferenceText(String content, String contentFormat) {
        String value = textValue(content);
        if (!"html".equals(contentFormat)) {
            return normalizeQualityText(value);
        }
        String withoutScript = SCRIPT_STYLE_PATTERN.matcher(value).replaceAll(" ");
        String withHeadings = withoutScript
                .replaceAll("(?is)<h[1-6][^>]*>", "\n\n## ")
                .replaceAll("(?is)</h[1-6]\\s*>", "\n\n")
                .replaceAll("(?is)<br\\s*/?>", "\n")
                .replaceAll("(?is)</(p|section|article|div|blockquote|li|tr|table)>", "\n\n");
        String stripped = TAG_PATTERN.matcher(withHeadings).replaceAll(" ");
        return normalizeQualityText(decodeHtmlEntities(stripped));
    }

    /**
     * 规整质量评估文本的空白和标题级别。
     *
     * @param value 原始文本
     * @return 规整后的文本
     */
    private String normalizeQualityText(String value) {
        String text = textValue(value)
                .replace("\r\n", "\n")
                .replace("\r", "\n")
                .replaceAll("(?m)^#{3,6}\\s+", "## ")
                .replaceAll("[ \\t\\x0B\\f]+", " ")
                .replaceAll(" *\\n *", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .strip();
        return decodeHtmlEntities(text);
    }

    /**
     * 解码常见 HTML 实体。
     *
     * @param value 原始文本
     * @return 解码后的文本
     */
    private String decodeHtmlEntities(String value) {
        return textValue(value)
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'");
    }

    /**
     * 拆分正文段落，并保留段落所属标题。
     *
     * @param referenceText 评估参考文本
     * @return 段落列表
     */
    private List<QualityParagraph> splitQualityParagraphs(String referenceText) {
        List<QualityParagraph> result = new ArrayList<>();
        String heading = "开头";
        int lineNumber = 1;
        int index = 1;
        for (String block : textValue(referenceText).split("\\n\\s*\\n+")) {
            String text = block.strip();
            if (text.isBlank()) {
                lineNumber += lineCount(block);
                continue;
            }
            Matcher headingMatcher = HEADING_PATTERN.matcher(text);
            if (headingMatcher.find() && headingMatcher.start() == 0) {
                heading = textValue(headingMatcher.group(1));
                text = headingMatcher.replaceFirst("").strip();
                if (text.isBlank()) {
                    lineNumber += lineCount(block);
                    continue;
                }
            }
            String normalized = text.replaceAll("(?m)^[-*+]\\s+", "").replaceAll("\\s+", " ").strip();
            if (!normalized.isBlank()) {
                result.add(new QualityParagraph(index, heading, normalized, lineNumber, compactLength(normalized)));
                index++;
            }
            lineNumber += lineCount(block) + 1;
        }
        return result;
    }

    /**
     * 统计文本行数。
     *
     * @param value 原始文本
     * @return 行数
     */
    private int lineCount(String value) {
        if (textValue(value).isBlank()) {
            return 1;
        }
        return textValue(value).split("\\R", -1).length;
    }

    /**
     * 扫描正文质量信号并计算基础分。
     *
     * @param referenceText 评估参考文本
     * @param paragraphs    段落列表
     * @return 质量信号
     */
    private ObjectNode scanQualitySignals(String referenceText, List<QualityParagraph> paragraphs) {
        ObjectNode signals = objectNode();
        int formulaicCount = phraseCount(referenceText, FORMULAIC_CONNECTORS);
        int overstatementCount = phraseCount(referenceText, OVERSTATEMENT_PHRASES);
        int promotionalCount = phraseCount(referenceText, PROMOTIONAL_PHRASES);
        int vagueAttributionCount = phraseCount(referenceText, VAGUE_ATTRIBUTION_PHRASES);
        int notOnlyCount = regexCount(referenceText, "不(?:只|仅|是)[^。！？\\n]{0,42}(?:更|而是|还|也)");
        int notButCount = regexCount(referenceText, "(?:不是|不在于)[^。！？\\n]{0,42}(?:而是|而在于|只是)");
        int repeatedConditionalsCount = regexCount(referenceText, "(?:如果|当|在)[^。！？\\n]{1,28}(?:就|会)");
        int triplesCount = regexCount(referenceText, "(?:[^、，。！？\\n]{2,16}、){2}[^、，。！？\\n]{2,16}");
        int commaChainCount = commaChainCount(referenceText);
        boolean stiffList = hasStiffListStructure(referenceText);
        double shortRatio = shortParagraphRatio(paragraphs);
        double rhythmPenalty = rhythmPenalty(paragraphs);
        double sentenceVariancePenalty = sentenceVariancePenalty(referenceText);

        double score = 14.0;
        score += Math.min(18.0, formulaicCount * 2.4);
        score += Math.min(12.0, overstatementCount * 2.0);
        score += Math.min(8.0, promotionalCount * 2.0);
        score += Math.min(10.0, vagueAttributionCount * 2.5);
        score += Math.min(8.0, notOnlyCount * 2.2);
        score += Math.min(10.0, notButCount * 3.2);
        score += repeatedConditionalsCount >= 3 ? Math.min(8.0, repeatedConditionalsCount * 1.4) : 0.0;
        score += triplesCount >= 2 ? Math.min(6.0, triplesCount * 1.4) : 0.0;
        score += Math.min(10.0, commaChainCount * 2.0);
        score += stiffList ? 7.0 : 0.0;
        score += shortRatio > 0.35 ? Math.min(12.0, shortRatio * 20.0) : 0.0;
        score += rhythmPenalty;
        score += sentenceVariancePenalty;
        score = clampScore(score);

        ArrayNode labels = arrayNode();
        addLabel(labels, overstatementCount > 0, "宏大升格");
        addLabel(labels, promotionalCount > 0, "宣传腔");
        addLabel(labels, vagueAttributionCount >= 1, "模糊归因");
        addLabel(labels, notOnlyCount >= 1, "工整对仗");
        addLabel(labels, notButCount >= 1, "否定式排比");
        addLabel(labels, triplesCount >= 2, "提纲推进");
        addLabel(labels, formulaicCount >= 1, "模型连接词");
        addLabel(labels, repeatedConditionalsCount >= 3, "条件转场重复");
        addLabel(labels, commaChainCount >= 2, "长句逗号堆叠");
        addLabel(labels, stiffList, "列表感偏重");
        addLabel(labels, shortRatio > 0.35, "短段过密");
        addLabel(labels, rhythmPenalty > 0, "段落节奏过齐");
        addLabel(labels, sentenceVariancePenalty > 0, "句长变化不足");

        ArrayNode examples = arrayNode();
        addMatchedExamples(examples, referenceText, FORMULAIC_CONNECTORS);
        addMatchedExamples(examples, referenceText, OVERSTATEMENT_PHRASES);
        addMatchedExamples(examples, referenceText, VAGUE_ATTRIBUTION_PHRASES);

        ObjectNode detail = objectNode();
        detail.put("formulaic_connectors", countSignal(formulaicCount));
        detail.put("overstatement", countSignal(overstatementCount));
        detail.put("promotional", countSignal(promotionalCount));
        detail.put("vague_attribution", countSignal(vagueAttributionCount));
        detail.put("not_only", countSignal(notOnlyCount));
        detail.put("not_but", countSignal(notButCount));
        detail.put("formulaic_connectors", countSignal(formulaicCount));
        detail.put("repeated_conditionals", countSignal(repeatedConditionalsCount));
        detail.put("triples", countSignal(triplesCount));
        detail.put("comma_chain", countSignal(commaChainCount));
        detail.put("stiff_list", countSignal(stiffList ? 1 : 0));
        detail.put("short_paragraph_ratio", round(shortRatio * 100.0));
        detail.put("rhythm_penalty", round(rhythmPenalty));
        detail.put("sentence_variance_penalty", round(sentenceVariancePenalty));
        detail.put("labels", labels);
        detail.put("examples", examples);

        signals.put("score", score);
        signals.put("labels", labels);
        signals.put("examples", examples);
        signals.put("signals", detail);
        signals.put("summary", humanizerSummary(labels, examples));
        return signals;
    }

    /**
     * 构造结构指标。
     *
     * @param paragraphs 段落列表
     * @param signals    质量信号
     * @return 结构指标
     */
    private ObjectNode structureMetrics(List<QualityParagraph> paragraphs, ObjectNode signals) {
        int total = paragraphs.size();
        int shortCount = 0;
        int veryShortCount = 0;
        int longCount = 0;
        int charTotal = 0;
        for (QualityParagraph paragraph : paragraphs) {
            if (paragraph.charCount() < 65) {
                shortCount++;
            }
            if (paragraph.charCount() < 32) {
                veryShortCount++;
            }
            if (paragraph.charCount() > 680) {
                longCount++;
            }
            charTotal += paragraph.charCount();
        }
        int expectedParagraphs = Math.max(4, (int) Math.round(charTotal / 160.0));
        int excessParagraphs = Math.max(0, total - expectedParagraphs - 2);
        double shortRatio = total == 0 ? 0.0 : shortCount * 1.0 / total;
        double penalty = Math.min(14.0,
                veryShortCount * 3.2
                        + shortCount * 1.2
                        + longCount * 0.7
                        + excessParagraphs * 0.9
                        + Math.max(0.0, shortRatio - 0.35) * 14.0);
        ObjectNode metrics = objectNode();
        metrics.put("paragraph_count", total);
        metrics.put("expected_paragraphs", expectedParagraphs);
        metrics.put("expected_paragraph_chars", 160);
        metrics.put("short_paragraph_count", shortCount);
        metrics.put("very_short_paragraph_count", veryShortCount);
        metrics.put("long_paragraph_count", longCount);
        metrics.put("short_ratio", round(shortRatio));
        metrics.put("short_paragraph_ratio", total == 0 ? 0.0 : round(shortCount * 100.0 / total));
        metrics.put("average_paragraph_chars", total == 0 ? 0.0 : round(charTotal * 1.0 / total));
        metrics.put("structure_penalty", round(penalty));
        return metrics;
    }

    /**
     * 构造参数得分，字段保持与正文质量评分结构一致。
     *
     * @param referenceText     评估参考文本
     * @param paragraphs        段落列表
     * @param signals           质量信号
     * @param structureMetrics  结构指标
     * @return 参数得分
     */
    private ObjectNode paramScores(String referenceText, List<QualityParagraph> paragraphs, ObjectNode signals, ObjectNode structureMetrics) {
        ObjectNode signalDetail = safeObject(objectField(signals, "signals"));
        ObjectNode result = objectNode();
        result.put("sentence_variance", sentenceVarianceScore(referenceText));
        result.put("paragraph_rhythm", paragraphRhythmScore(paragraphs));
        result.put("word_temperature_bias", wordTemperatureScore(referenceText));
        result.put("emotional_arc", emotionalArcScore(referenceText));
        result.put("adverb_max_per_100", adverbControlScore(referenceText));
        result.put("broken_sentence_rate", brokenSentenceScore(referenceText));
        result.put("real_data_density", realDataDensityScore(referenceText));
        result.put("self_correction_rate", selfCorrectionScore(referenceText));
        result.put("grounded_expression", groundedExpressionScore(signalDetail));
        result.put("structure_density", clampUnit(1.0 - doubleValue(structureMetrics.get("structure_penalty"), 0.0) / 14.0));
        return result;
    }

    /**
     * 构造 Humanizer 结果字段。
     *
     * @param signals     质量信号
     * @param paramScores 参数得分
     * @return Humanizer 结果
     */
    private ObjectNode humanizerPayload(ObjectNode signals, ObjectNode paramScores) {
        double groundedExpression = doubleValue(paramScores.get("grounded_expression"), 1.0);
        ObjectNode humanizer = objectNode();
        humanizer.put("score", groundedExpression);
        humanizer.put("labels", safeArray(arrayField(signals, "labels")));
        humanizer.put("examples", safeArray(arrayField(signals, "examples")));
        humanizer.put("summary", textValue(signals.get("summary")));
        humanizer.put("signals", safeObject(objectField(signals, "signals")));
        humanizer.put("grounded_expression", groundedExpression);
        humanizer.put("penalty", 0.0);
        return humanizer;
    }

    /**
     * 构造统计层评分明细。
     *
     * @param paramScores      参数得分
     * @param structureMetrics 结构指标
     * @return 统计层评分
     */
    private ObjectNode tier1Payload(ObjectNode paramScores, ObjectNode structureMetrics) {
        List<ObjectNode> checks = List.of(
                tierCheck("sentence_length_stddev", doubleValue(paramScores.get("sentence_variance"), 0.5), "句长标准差", "sentence_variance"),
                tierCheck("sentence_length_range", doubleValue(paramScores.get("sentence_variance"), 0.5), "句长跨度", "sentence_variance"),
                tierCheck("paragraph_length_variance", doubleValue(paramScores.get("paragraph_rhythm"), 0.5), "段落长度变化", "paragraph_rhythm"),
                tierCheck("vocabulary_richness", doubleValue(paramScores.get("word_temperature_bias"), 0.5), "词汇温度覆盖", "word_temperature_bias"),
                tierCheck("negative_emotion_ratio", doubleValue(paramScores.get("emotional_arc"), 0.5), "情绪弧线", "emotional_arc"),
                tierCheck("adverb_density", doubleValue(paramScores.get("adverb_max_per_100"), 0.5), "副词密度控制", "adverb_max_per_100")
        );
        ObjectNode result = tierChecksPayload(checks);
        result.put("structure_metrics", structureMetrics);
        return result;
    }

    /**
     * 构造模式层评分明细。
     *
     * @param signals     质量信号
     * @param humanizer   Humanizer 信号
     * @param paramScores 参数得分
     * @return 模式层评分
     */
    private ObjectNode tier2Payload(ObjectNode signals, ObjectNode humanizer, ObjectNode paramScores) {
        List<ObjectNode> checks = List.of(
                tierCheck("banned_words", 1.0, "未命中硬禁词", null),
                tierCheck("broken_sentences", doubleValue(paramScores.get("broken_sentence_rate"), 0.5), "断裂句和插入语", "broken_sentence_rate"),
                tierCheck("real_sources", doubleValue(paramScores.get("real_data_density"), 0.5), "真实来源和数据锚点", "real_data_density"),
                tierCheck("word_temperature_mix", doubleValue(paramScores.get("word_temperature_bias"), 0.5), "冷暖词混合", "word_temperature_bias"),
                tierCheck("self_correction", doubleValue(paramScores.get("self_correction_rate"), 0.5), "自我修正表达", "self_correction_rate"),
                tierCheck("humanizer_cleanup", doubleValue(paramScores.get("grounded_expression"), 1.0), textValue(signals.get("summary")), "grounded_expression", safeObject(objectField(humanizer, "signals")))
        );
        return tierChecksPayload(checks);
    }

    /**
     * 构造单个评分检查项。
     *
     * @param name   检查项名称
     * @param score  检查项得分
     * @param detail 说明
     * @param param  关联参数
     * @return 检查项对象
     */
    private ObjectNode tierCheck(String name, double score, String detail, String param) {
        return tierCheck(name, score, detail, param, null);
    }

    /**
     * 构造单个评分检查项。
     *
     * @param name    检查项名称
     * @param score   检查项得分
     * @param detail  说明
     * @param param   关联参数
     * @param signals 命中信号
     * @return 检查项对象
     */
    private ObjectNode tierCheck(String name, double score, String detail, String param, ObjectNode signals) {
        ObjectNode item = objectNode();
        item.put("name", name);
        item.put("score", clampUnit(score));
        item.put("detail", textValue(detail));
        item.put("param", param);
        if (signals != null && !signals.isEmpty()) {
            item.put("signals", signals);
        }
        return item;
    }

    /**
     * 把评分检查项列表转为分层结构。
     *
     * @param checks 检查项列表
     * @return 分层结构
     */
    private ObjectNode tierChecksPayload(List<ObjectNode> checks) {
        ObjectNode result = objectNode();
        ArrayNode scores = arrayNode();
        double total = 0.0;
        for (ObjectNode check : checks) {
            String name = textValue(check.get("name"));
            double score = doubleValue(check.get("score"), 0.0);
            ObjectNode item = objectNode();
            item.setAll(check);
            item.remove("name");
            result.put(name, item);
            scores.add(round(score));
            total += score;
        }
        result.put("_summary", objectNode(
                "count", checks.size(),
                "mean_score", checks.isEmpty() ? 0.0 : round(total / checks.size()),
                "scores", scores
        ));
        return result;
    }

    /**
     * 计算扎实表达惩罚。
     *
     * @param groundedExpression 扎实表达参数得分
     * @param humanizerSignals   Humanizer 命中信号
     * @return 惩罚分
     */
    private double groundedExpressionPenalty(double groundedExpression, ObjectNode humanizerSignals) {
        double penalty = Math.max(0.0, (0.70 - groundedExpression) * 16.0);
        if (signalCount(humanizerSignals, "vague_attribution") >= 2) {
            penalty += 2.5;
        }
        if (signalCount(humanizerSignals, "overstatement") >= 3) {
            penalty += 2.0;
        }
        if (signalCount(humanizerSignals, "promotional") >= 2) {
            penalty += 2.0;
        }
        if (signalCount(humanizerSignals, "not_only") >= 1 && signalCount(humanizerSignals, "triples") >= 2) {
            penalty += 1.5;
        }
        if (signalCount(humanizerSignals, "not_but") >= 1) {
            penalty += 2.5;
        }
        if (signalCount(humanizerSignals, "formulaic_connectors") >= 2) {
            penalty += 2.0;
        }
        if (signalCount(humanizerSignals, "repeated_conditionals") >= 3) {
            penalty += 2.0;
        }
        return round(Math.min(12.0, penalty));
    }

    /**
     * 计算过度优化惩罚系数。
     *
     * @param paramScores 参数得分
     * @return 惩罚系数
     */
    private double overOptimizationPenalty(ObjectNode paramScores) {
        int total = 0;
        int high = 0;
        for (JsonNode value : safeObject(paramScores)) {
            total++;
            if (doubleValue(value, 0.0) > 0.8) {
                high++;
            }
        }
        if (total == 0) {
            return 1.0;
        }
        return high * 1.0 / total >= 0.6 ? 0.85 : 1.0;
    }

    /**
     * 计算句长变化得分。
     *
     * @param text 待评估文本
     * @return 参数得分
     */
    private double sentenceVarianceScore(String text) {
        List<Integer> lengths = sentenceLengths(text);
        if (lengths.size() < 5) {
            return 0.5;
        }
        int min = lengths.stream().mapToInt(Integer::intValue).min().orElse(0);
        int max = lengths.stream().mapToInt(Integer::intValue).max().orElse(0);
        double average = lengths.stream().mapToInt(Integer::intValue).average().orElse(0.0);
        double variance = 0.0;
        for (Integer length : lengths) {
            variance += Math.pow(length - average, 2);
        }
        double stddevScore = Math.min(1.0, Math.sqrt(variance / lengths.size()) / 25.0);
        double rangeScore = Math.min(1.0, Math.max(0, max - min) / 40.0);
        return round(clampUnit(stddevScore * 0.5 + rangeScore * 0.5));
    }

    /**
     * 计算段落节奏得分。
     *
     * @param paragraphs 段落列表
     * @return 参数得分
     */
    private double paragraphRhythmScore(List<QualityParagraph> paragraphs) {
        if (paragraphs.size() < 3) {
            return 0.5;
        }
        int totalPairs = paragraphs.size() - 1;
        int similar = 0;
        for (int i = 0; i < totalPairs; i++) {
            if (Math.abs(paragraphs.get(i).charCount() - paragraphs.get(i + 1).charCount()) <= 20) {
                similar++;
            }
        }
        return round(clampUnit(1.0 - similar * 1.0 / totalPairs));
    }

    /**
     * 计算词汇温度覆盖得分。
     *
     * @param text 待评估文本
     * @return 参数得分
     */
    private double wordTemperatureScore(String text) {
        String source = textValue(text);
        int cjk = regexCount(source, "[\\u4e00-\\u9fff]");
        if (cjk < 20) {
            return 0.5;
        }
        Set<String> bigrams = new java.util.HashSet<>();
        List<String> chars = new ArrayList<>();
        Matcher matcher = Pattern.compile("[\\u4e00-\\u9fff]").matcher(source);
        while (matcher.find()) {
            chars.add(matcher.group());
        }
        for (int i = 0; i + 1 < chars.size(); i++) {
            bigrams.add(chars.get(i) + chars.get(i + 1));
        }
        double ttr = chars.size() <= 1 ? 0.0 : bigrams.size() * 1.0 / (chars.size() - 1);
        int tempBands = 0;
        tempBands += containsAny(source, List.of("数据", "指标", "财报", "同比", "环比", "样本")) ? 1 : 0;
        tempBands += containsAny(source, List.of("担心", "压力", "尴尬", "真实", "具体", "细节")) ? 1 : 0;
        tempBands += containsAny(source, List.of("离谱", "惊讶", "争议", "焦虑", "热闹", "爆发")) ? 1 : 0;
        tempBands += containsAny(source, List.of("说白了", "换句话说", "其实", "不妨", "我更关心")) ? 1 : 0;
        return round(clampUnit(Math.min(1.0, ttr / 0.7) * 0.7 + tempBands / 4.0 * 0.3));
    }

    /**
     * 计算情绪弧线得分。
     *
     * @param text 待评估文本
     * @return 参数得分
     */
    private double emotionalArcScore(String text) {
        List<Integer> lengths = sentenceLengths(text);
        if (lengths.isEmpty()) {
            return 0.5;
        }
        int negative = 0;
        for (String sentence : textValue(text).split("[。！？!?\\n]+")) {
            if (containsAny(sentence, List.of("担心", "风险", "压力", "问题", "失败", "焦虑", "下滑", "不确定", "代价"))) {
                negative++;
            }
        }
        return round(clampUnit(negative * 1.0 / Math.max(1, lengths.size()) / 0.25));
    }

    /**
     * 计算副词密度控制得分。
     *
     * @param text 待评估文本
     * @return 参数得分
     */
    private double adverbControlScore(String text) {
        String source = textValue(text);
        int charCount = compactLength(source);
        if (charCount < 50) {
            return 0.5;
        }
        int total = phraseCount(source, List.of("非常", "特别", "极其", "相当", "显著", "明显", "持续", "深度", "全面", "高度"));
        double density = total * 100.0 / charCount;
        double score = 1.0;
        if (density > 3.0) {
            score -= Math.min(0.5, (density - 3.0) * 0.1);
        }
        return round(clampUnit(score));
    }

    /**
     * 计算断裂句和插入语得分。
     *
     * @param text 待评估文本
     * @return 参数得分
     */
    private double brokenSentenceScore(String text) {
        int count = regexCount(text, "(?:——|……|嗯|怎么说|说白了|换句话说|准确说|不对|其实)");
        double expected = Math.max(3.0, compactLength(text) / 500.0 * 3.0);
        return round(clampUnit(count / expected));
    }

    /**
     * 计算真实数据和来源密度得分。
     *
     * @param text 待评估文本
     * @return 参数得分
     */
    private double realDataDensityScore(String text) {
        int count = regexCount(text, "\\d+(?:\\.\\d+)?\\s*(?:%|亿美元|亿元|亿|万|元|倍|张|家|人|次|年|月|日)")
                + regexCount(text, "(?:财报|报告|数据显示|公开信息|公告|采访|调研|样本|来源|统计)");
        return round(clampUnit(count / 5.0));
    }

    /**
     * 计算自我修正表达得分。
     *
     * @param text 待评估文本
     * @return 参数得分
     */
    private double selfCorrectionScore(String text) {
        int count = regexCount(text, "(?:不对|准确说|更准确地说|换句话说|或者说|说白了|严格来说|我的理解是)");
        return round(clampUnit(count / 3.0));
    }

    /**
     * 计算扎实表达得分。
     *
     * @param signals Humanizer 命中信号
     * @return 参数得分
     */
    private double groundedExpressionScore(ObjectNode signals) {
        double penalty = 0.0;
        penalty += signalCount(signals, "overstatement") * 0.10;
        penalty += signalCount(signals, "promotional") * 0.12;
        penalty += signalCount(signals, "vague_attribution") * 0.15;
        penalty += signalCount(signals, "not_only") * 0.18;
        penalty += signalCount(signals, "not_but") * 0.22;
        penalty += signalCount(signals, "formulaic_connectors") * 0.10;
        if (signalCount(signals, "repeated_conditionals") >= 3) {
            penalty += Math.min(0.25, signalCount(signals, "repeated_conditionals") * 0.06);
        }
        if (signalCount(signals, "triples") >= 3) {
            penalty += 0.20;
        } else if (signalCount(signals, "triples") == 2) {
            penalty += 0.10;
        }
        return round(clampUnit(1.0 - Math.min(1.0, penalty)));
    }

    /**
     * 压缩静态文本空白。
     *
     * @param value 原始文本
     * @return 压缩后的文本
     */
    private static String compactStaticText(String value) {
        return ContentPayloads.text(value).replaceAll("\\s+", "");
    }

    /**
     * 扫描正文命中的 AI 味案例库条目。
     *
     * @param text  待扫描文本
     * @param limit 最大数量
     * @return 命中案例
     */
    private ArrayNode scanAigcCasebookCases(String text, int limit) {
        ArrayNode result = arrayNode();
        String sourceText = textValue(text);
        String compact = compactText(sourceText);
        if (compact.isBlank()) {
            return result;
        }
        for (ArticleRewriteCasebook.Entry entry : articleRewriteCasebookService.entries()) {
            String matched = matchedCasebookPattern(sourceText, compact, entry);
            if (matched.isBlank()) {
                continue;
            }
            ObjectNode item = objectNode();
            item.put("case_id", entry.caseId());
            item.put("label", entry.label());
            item.put("matched", matched);
            item.put("problem", entry.problem());
            item.put("repair", entry.repair());
            item.put("bad_example", entry.badExample());
            item.put("better_example", entry.betterExample());
            result.add(item);
            if (result.size() >= Math.max(1, limit)) {
                break;
            }
        }
        return result;
    }

    /**
     * 按案例库模式匹配单个条目。
     *
     * @param sourceText  原文
     * @param compactText 压缩文本
     * @param entry       案例条目
     * @return 命中文本
     */
    private String matchedCasebookPattern(String sourceText, String compactText, ArticleRewriteCasebook.Entry entry) {
        if (entry == null || entry.patterns() == null) {
            return "";
        }
        for (String pattern : entry.patterns()) {
            String value = ContentPayloads.text(pattern);
            if (value.isBlank()) {
                continue;
            }
            try {
                Matcher matcher = Pattern.compile(value, Pattern.CASE_INSENSITIVE | Pattern.MULTILINE | Pattern.DOTALL).matcher(sourceText);
                if (matcher.find()) {
                    return matcher.group();
                }
            } catch (PatternSyntaxException ignored) {
                String compactPattern = compactStaticText(value);
                if (!compactPattern.isBlank() && compactText.contains(compactPattern)) {
                    return value;
                }
            }
        }
        return "";
    }

    /**
     * 根据案例命中生成标签列表。
     *
     * @param cases 命中案例
     * @return 标签列表
     */
    private ArrayNode casebookLabels(ArrayNode cases) {
        ArrayNode labels = arrayNode();
        for (int i = 0; cases != null && i < cases.size(); i++) {
            ObjectNode item = objectAt(cases, i);
            String label = textValue(item == null ? "" : item.get("label"));
            if (!label.isBlank() && !arrayContains(labels, label)) {
                labels.add(label);
            }
        }
        return labels;
    }

    /**
     * 根据案例命中生成修订动作。
     *
     * @param cases 命中案例
     * @param limit 最大数量
     * @return 修订动作
     */
    private ArrayNode casebookActions(ArrayNode cases, int limit) {
        ArrayNode actions = arrayNode();
        for (int i = 0; cases != null && i < cases.size() && actions.size() < Math.max(1, limit); i++) {
            ObjectNode item = objectAt(cases, i);
            if (item == null) {
                continue;
            }
            ObjectNode action = objectNode();
            action.put("check_id", "casebook_action_%02d".formatted(actions.size() + 1));
            action.put("issue", textValue(item.get("label")));
            action.put("source", "aigc_casebook");
            action.put("action", textValue(item.get("repair")));
            action.put("acceptance", "改写后不再保留该案例对应的 AI 味风险，且不新增事实。");
            actions.add(action);
        }
        return actions;
    }

    /**
     * 把案例库命中合并进 Humanizer 字段。
     *
     * @param humanizer Humanizer 对象
     * @param cases     命中案例
     * @param labels    案例标签
     */
    private void mergeHumanizerCasebook(ObjectNode humanizer, ArrayNode cases, ArrayNode labels) {
        if (humanizer == null) {
            return;
        }
        humanizer.put("casebook_cases", safeArray(cases));
        humanizer.put("casebook_labels", safeArray(labels));
        ArrayNode humanizerLabels = safeArray(arrayField(humanizer, "labels"));
        for (JsonNode label : safeArray(labels)) {
            if (!arrayContains(humanizerLabels, label)) {
                humanizerLabels.add(label);
            }
        }
        humanizer.put("labels", humanizerLabels);
    }

    /**
     * 构造 AI 味修订报告。
     *
     * @param referenceText   评估参考文本
     * @param quality         质量结果
     * @param paragraphScores 段落评分
     * @param casebookCases   案例库命中
     * @param casebookActions 案例库动作
     * @return 修订报告
     */
    private ObjectNode rewriteReport(String referenceText, ObjectNode quality, ArrayNode paragraphScores, ArrayNode casebookCases, ArrayNode casebookActions) {
        ObjectNode riskReport = riskReport(referenceText, quality, casebookCases);
        ArrayNode globalActions = fixActions(quality, riskReport, "article", 10);
        ArrayNode checks = acceptanceChecksFromActions(globalActions.isEmpty() ? casebookActions : globalActions);
        ArrayNode blocks = rewriteBlocks(referenceText, paragraphScores, casebookActions);
        ArrayNode highRiskBlockIds = arrayNode();
        for (int i = 0; i < blocks.size(); i++) {
            ObjectNode block = objectAt(blocks, i);
            if (block != null && (Set.of("medium", "heavy", "rebuild").contains(textValue(block.get("intensity")))
                    || doubleValue(block.get("risk_weight"), 0.0) >= 10.0)) {
                highRiskBlockIds.add(textValue(block.get("block_id")));
            }
        }
        ObjectNode report = objectNode();
        report.put("profile", AI_TASTE_REPORT_PROFILE);
        report.put("rewrite_plan_version", "director_editor_revision_plan_v1");
        report.put("stage_contract", objectNode(
                "diagnosis_stage", "正式 AI 味识别以 LLM 分块规划和 LLM 诊断为准；该报告只作为无模型兜底。",
                "rewrite_stage", "降低阶段优先执行 LLM 整改单；无 LLM 报告时才使用该兜底报告。",
                "local_rules", "本地兜底只做结构保护、硬痕迹校验和事实校验，不承担主观 AI 味判断。"
        ));
        report.put("risk_report", riskReport);
        report.put("risk_labels", safeArray(arrayField(riskReport, "risk_labels")));
        report.put("casebook_cases", safeArray(casebookCases));
        report.put("casebook_actions", safeArray(casebookActions));
        report.put("fix_actions", globalActions);
        report.put("acceptance_checks", checks);
        report.put("problems", qualityProblemLabels(quality, riskReport));
        report.put("blocks", blocks);
        report.put("high_risk_block_ids", highRiskBlockIds);
        report.put("global_rewrite_guide", String.join("\n", List.of(
                "统一口味：沿用原文的行业判断、克制度和表达密度，不改成营销稿、口水稿或讲课稿。",
                "统一执行：所有块都按同一组诊断问题改句首、转场、解释链、段尾和句长节奏。",
                "统一边界：不新增事实，不改变标题层级、表格、引用、列表和风险提示位置。",
                "统一禁区：不输出 AI 解释型破折号，不使用“本质上/这意味着/值得注意的是/综上/总的来说”等模板承接。",
                "统一验收：每块必须对照识别阶段的 fix_actions 和 acceptance_checks 自检，未解决的问题不能留给后处理。"
        )));
        report.put("block_strategy", "正式链路先由大模型做全文分块规划；本地块只作为无模型兜底，不代表主观 AI 味分块结论。");
        report.put("casebook_reference_excerpt", clipText(articleRewriteCasebookService.promptReference(), 1200));
        return report;
    }

    /**
     * 构造 AI 味风险报告。
     *
     * @param text          正文文本
     * @param quality       质量结果
     * @param casebookCases 案例命中
     * @return 风险报告
     */
    private ObjectNode riskReport(String text, ObjectNode quality, ArrayNode casebookCases) {
        ObjectNode humanizer = safeObject(objectField(quality, "humanizer"));
        ObjectNode signals = safeObject(objectField(humanizer, "signals"));
        ArrayNode labels = arrayNode();
        appendUnique(labels, safeArray(arrayField(humanizer, "labels")), 14);
        appendUnique(labels, casebookLabels(casebookCases), 14);
        ArrayNode templateHits = safeArray(arrayField(signals, "examples"));
        ArrayNode structuralHits = arrayNode();
        if (hasStiffListStructure(text)) {
            structuralHits.add("列表感偏重");
        }
        if (signalCount(signals, "comma_chain") >= 2) {
            structuralHits.add("长句逗号堆叠");
        }
        if (signalCount(signals, "triples") >= 2) {
            structuralHits.add("提纲推进");
        }
        ObjectNode report = objectNode();
        report.put("risk_labels", labels);
        report.put("template_hits", templateHits);
        report.put("structural_hits", structuralHits);
        report.put("pseudo_lead_hits", arrayNode());
        report.put("generic_end_hits", genericEndHits(text));
        report.put("vague_attribution", signalExamples(signals, "vague_attribution"));
        report.put("repeated_starts", repeatedStarts(text));
        report.put("banned_terms", arrayNode());
        report.put("vague_objects", arrayNode());
        report.put("textbook_openings", textbookOpenings(text));
        report.put("hypothetical_examples", hypotheticalExamples(text));
        report.put("lecture_voice", lectureVoiceHits(text));
        report.put("mentor_posture", arrayNode());
        report.put("casebook_cases", safeArray(casebookCases));
        report.put("compact_length", compactLength(text));
        report.put("avg_sentence_len", averageSentenceLength(text));
        report.put("sentence_cv", sentenceCv(text));
        return report;
    }

    /**
     * 构造修订报告的块列表。
     *
     * @param text            正文文本
     * @param paragraphScores 段落评分
     * @param defaultActions  默认动作
     * @return 块列表
     */
    private ArrayNode rewriteBlocks(String text, ArrayNode paragraphScores, ArrayNode defaultActions) {
        ArrayNode blocks = arrayNode();
        List<QualityParagraph> paragraphs = splitQualityParagraphs(text);
        int total = paragraphs.size();
        for (QualityParagraph paragraph : paragraphs) {
            if (paragraph.charCount() < 8) {
                continue;
            }
            ObjectNode paragraphScore = paragraphScoreByIndex(paragraphScores, paragraph.index());
            double score = doubleValue(paragraphScore.get("score"), 0.0);
            String blockId = "block_%03d".formatted(blocks.size() + 1);
            String role = blockRole(paragraph.content(), paragraph.index(), total);
            ObjectNode blockQuality = evaluateQualityBlock(paragraph.content());
            ObjectNode blockRisk = riskReport(paragraph.content(), blockQuality, arrayField(blockQuality, "casebook_cases"));
            ArrayNode blockActions = fixActions(blockQuality, blockRisk, role, 8);
            if (blockActions.isEmpty()) {
                blockActions = safeArray(defaultActions);
            }
            ArrayNode blockChecks = acceptanceChecksFromActions(blockActions);
            String intensity = blockIntensity(score, role);
            int riskWeight = blockRiskWeight(blockRisk, role, intensity);
            String rewriteMode = rewriteMode(role, intensity, riskWeight);
            ObjectNode block = objectNode();
            block.put("index", blocks.size() + 1);
            block.put("block_id", blockId);
            block.put("role", role);
            block.put("heading", paragraph.heading());
            block.put("char_count", paragraph.charCount());
            block.put("source_text", paragraph.content());
            block.put("original_text", paragraph.content());
            block.put("excerpt", clipText(paragraph.content(), 220));
            block.put("risk_report", blockRisk);
            block.put("quality", blockQuality);
            block.put("problems", qualityProblemLabels(blockQuality, blockRisk));
            block.put("casebook_cases", safeArray(arrayField(blockQuality, "casebook_cases")));
            block.put("casebook_actions", safeArray(arrayField(blockQuality, "casebook_actions")));
            block.put("fix_actions", blockActions);
            block.put("acceptance_checks", blockChecks);
            block.put("intensity", intensity);
            block.put("risk_weight", riskWeight);
            block.put("candidate", Set.of("conservative", "rebuild").contains(rewriteMode));
            block.put("rewrite_mode", rewriteMode);
            block.put("preserve_rules", preserveRules(role));
            block.put("revision_directive", revisionDirective(role, intensity, blockRisk, blockActions, blockChecks));
            blocks.add(block);
        }
        return blocks;
    }

    /**
     * 构造块级质量结果。
     *
     * @param text 块文本
     * @return 块级质量
     */
    private ObjectNode evaluateQualityBlock(String text) {
        List<QualityParagraph> paragraphs = splitQualityParagraphs(text);
        ObjectNode signals = scanQualitySignals(text, paragraphs);
        ObjectNode structureMetrics = structureMetrics(paragraphs, signals);
        ObjectNode paramScores = paramScores(text, paragraphs, signals, structureMetrics);
        ObjectNode humanizer = humanizerPayload(signals, paramScores);
        double groundedPenalty = groundedExpressionPenalty(doubleValue(paramScores.get("grounded_expression"), 1.0), objectField(humanizer, "signals"));
        humanizer.put("penalty", groundedPenalty);
        ArrayNode cases = scanAigcCasebookCases(text, 6);
        ArrayNode labels = casebookLabels(cases);
        ArrayNode actions = casebookActions(cases, 6);
        mergeHumanizerCasebook(humanizer, cases, labels);
        ObjectNode result = objectNode();
        result.put("composite_score", doubleValue(signals.get("score"), 0.0));
        result.put("param_scores", paramScores);
        result.put("humanizer", humanizer);
        result.put("casebook_cases", cases);
        result.put("casebook_labels", labels);
        result.put("casebook_actions", actions);
        return result;
    }

    /**
     * 生成质量问题标签。
     *
     * @param quality    质量结果
     * @param riskReport 风险报告
     * @return 问题标签
     */
    private ArrayNode qualityProblemLabels(ObjectNode quality, ObjectNode riskReport) {
        ArrayNode labels = arrayNode();
        ArrayNode actions = safeArray(arrayField(quality, "casebook_actions"));
        for (int i = 0; i < actions.size() && labels.size() < 10; i++) {
            ObjectNode action = objectAt(actions, i);
            String issue = textValue(action == null ? "" : action.get("issue"));
            if (!issue.isBlank() && !arrayContains(labels, issue)) {
                labels.add(issue);
            }
        }
        appendUnique(labels, safeArray(arrayField(quality, "casebook_labels")), 10);
        appendUnique(labels, safeArray(arrayField(riskReport, "risk_labels")), 10);
        return labels;
    }

    /**
     * 生成修订动作。
     *
     * @param quality    质量结果
     * @param riskReport 风险报告
     * @param role       块角色
     * @param limit      最大数量
     * @return 修订动作
     */
    private ArrayNode fixActions(ObjectNode quality, ObjectNode riskReport, String role, int limit) {
        ArrayNode actions = arrayNode();
        appendActionObjects(actions, safeArray(arrayField(quality, "casebook_actions")), limit);
        ArrayNode labels = safeArray(arrayField(riskReport, "risk_labels"));
        for (int i = 0; i < labels.size() && actions.size() < limit; i++) {
            String label = textValue(labels.get(i));
            if (label.isBlank() || actionIssueExists(actions, label)) {
                continue;
            }
            ObjectNode action = objectNode();
            action.put("check_id", slugCheckId(label, actions.size() + 1));
            action.put("issue", label);
            action.put("source", "风险标签");
            action.put("action", strategyForRisk(label, role));
            action.put("acceptance", "改写后不再命中同类模板痕迹，且不新增事实、不改变原文口味。");
            actions.add(action);
        }
        if (actions.isEmpty()) {
            ObjectNode action = objectNode();
            action.put("check_id", "action_01");
            action.put("issue", role + " 块通用读感");
            action.put("source", "块角色");
            action.put("action", strategyForRole(role));
            action.put("acceptance", "保留内容角色，但读起来不像模板化展开。");
            actions.add(action);
        }
        return actions;
    }

    /**
     * 根据动作生成验收项。
     *
     * @param actions 修订动作
     * @return 验收项
     */
    private ArrayNode acceptanceChecksFromActions(ArrayNode actions) {
        ArrayNode checks = arrayNode();
        for (int i = 0; actions != null && i < actions.size() && checks.size() < 8; i++) {
            ObjectNode action = objectAt(actions, i);
            String issue = textValue(action == null ? "" : action.get("issue"));
            if (issue.isBlank()) {
                continue;
            }
            ObjectNode check = objectNode();
            check.put("check_id", blankDefault(action.get("check_id"), "action_" + (i + 1)));
            check.put("issue", issue);
            check.put("acceptance", textValue(action.get("acceptance")));
            check.put("method", "post_rewrite_rescan_and_prompt_acceptance");
            checks.add(check);
        }
        return checks;
    }

    /**
     * 根据段落序号读取段落评分。
     *
     * @param scores 段落评分
     * @param index  段落序号
     * @return 段落评分对象
     */
    private ObjectNode paragraphScoreByIndex(ArrayNode scores, int index) {
        for (int i = 0; scores != null && i < scores.size(); i++) {
            ObjectNode item = objectAt(scores, i);
            if (item != null && intValue(item.get("index"), 0) == index) {
                return item;
            }
        }
        return objectNode();
    }

    /**
     * 判断块角色。
     *
     * @param text       块文本
     * @param index      块序号
     * @param totalCount 总块数
     * @return 块角色
     */
    private String blockRole(String text, int index, int totalCount) {
        String compact = compactText(text);
        if (index == 1 && !HEADING_PATTERN.matcher(textValue(text)).find()) {
            return "lead";
        }
        if ((totalCount > 1 && index == totalCount) || Pattern.compile("(?:风险提示|最后|结尾|真正的考验|回头看)").matcher(compact).find()) {
            return "closing";
        }
        if (hasStiffListStructure(text)) {
            return "list";
        }
        if (regexCount(text, "(?:\\d+(?:\\.\\d+)?\\s*(?:%|亿美元|亿元|亿|万|元|倍|张)|同比|环比|营收|利润|毛利|CAPEX|资本开支|财报|Token|H100|GB200|GB300)") > 0) {
            return "data";
        }
        if (text.contains("“") && text.contains("”")) {
            return "quote";
        }
        return "section";
    }

    /**
     * 判断块修订强度。
     *
     * @param score AI 味分数
     * @param role  块角色
     * @return 修订强度
     */
    private String blockIntensity(double score, String role) {
        if (score >= 68 || ("lead".equals(role) && score >= 56) || ("closing".equals(role) && score >= 56)) {
            return "rebuild";
        }
        if (score >= 56) {
            return "heavy";
        }
        if (score >= 42) {
            return "medium";
        }
        if (score >= 28) {
            return "light";
        }
        return "protect";
    }

    /**
     * 计算块风险权重。
     *
     * @param report    风险报告
     * @param role      块角色
     * @param intensity 强度
     * @return 风险权重
     */
    private int blockRiskWeight(ObjectNode report, String role, String intensity) {
        int weight = safeArray(arrayField(report, "risk_labels")).size()
                + safeArray(arrayField(report, "casebook_cases")).size()
                + safeArray(arrayField(report, "template_hits")).size()
                + safeArray(arrayField(report, "structural_hits")).size();
        weight += switch (intensity) {
            case "medium" -> 4;
            case "heavy" -> 8;
            case "rebuild" -> 12;
            case "protect" -> -2;
            default -> 0;
        };
        if (Set.of("lead", "closing").contains(role)) {
            weight += 8;
        }
        return Math.max(0, weight);
    }

    /**
     * 判断修订模式。
     *
     * @param role       块角色
     * @param intensity  强度
     * @param riskWeight 风险权重
     * @return 修订模式
     */
    private String rewriteMode(String role, String intensity, int riskWeight) {
        if ("rebuild".equals(intensity)) {
            return "rebuild";
        }
        if (Set.of("lead", "closing").contains(role) && Set.of("heavy", "rebuild").contains(intensity)) {
            return "rebuild";
        }
        if (Set.of("heavy", "medium").contains(intensity) || riskWeight >= 12) {
            return "conservative";
        }
        return "single";
    }

    /**
     * 构造保留规则。
     *
     * @param role 块角色
     * @return 保留规则
     */
    private ArrayNode preserveRules(String role) {
        ArrayNode rules = arrayNode();
        rules.add("不新增事实、数据、来源、案例和新结论");
        rules.add("保留原文标题层级、段落顺序、引用、列表和表格位置");
        rules.add("保留公司名、产品名、时间、数字、术语、风险提示和核心判断");
        rules.add("保持原文味道和样式，只改正文表达推进方式");
        if ("data".equals(role)) {
            rules.add("数据块优先稳定数字和因果边界，只改承接、解释链和段尾");
        } else if ("quote".equals(role)) {
            rules.add("引用块保留引号内核心含义，只改引用外承接");
        } else if ("lead".equals(role)) {
            rules.add("开头块优先改入口和前两句，去掉摆拍感");
        } else if ("closing".equals(role)) {
            rules.add("结尾块压掉升格总结，落到具体边界或下一步观察");
        }
        return rules;
    }

    /**
     * 构造块修订指令。
     *
     * @param role             块角色
     * @param intensity        修订强度
     * @param riskReport       风险报告
     * @param actions          修订动作
     * @param acceptanceChecks 验收项
     * @return 修订指令
     */
    private String revisionDirective(String role, String intensity, ObjectNode riskReport, ArrayNode actions, ArrayNode acceptanceChecks) {
        List<String> lines = new ArrayList<>();
        lines.add("块角色：" + role);
        lines.add("修订火力：" + intensity);
        lines.add("火力说明：" + intensityInstruction(intensity, role));
        lines.add("角色策略：" + strategyForRole(role));
        ArrayNode riskLabels = safeArray(arrayField(riskReport, "risk_labels"));
        if (!riskLabels.isEmpty()) {
            List<String> labels = new ArrayList<>();
            for (int i = 0; i < riskLabels.size() && labels.size() < 8; i++) {
                labels.add(textValue(riskLabels.get(i)));
            }
            lines.add("识别问题：" + String.join("、", labels));
        }
        if (!safeArray(actions).isEmpty()) {
            lines.add("具体怎么改：");
            for (int i = 0; i < actions.size() && i < 8; i++) {
                ObjectNode action = objectAt(actions, i);
                lines.add("- " + textValue(action.get("issue")) + "：" + blankDefault(action.get("action"), "按识别问题定向改写"));
                String acceptance = textValue(action.get("acceptance"));
                if (!acceptance.isBlank()) {
                    lines.add("  验收：" + acceptance);
                }
            }
        }
        if (!safeArray(acceptanceChecks).isEmpty()) {
            lines.add("验收项：");
            for (int i = 0; i < acceptanceChecks.size() && i < 6; i++) {
                ObjectNode item = objectAt(acceptanceChecks, i);
                lines.add("- " + item.get("issue") + ": " + item.get("acceptance"));
            }
        }
        return String.join("\n", lines);
    }

    /**
     * 评估每个段落的 AI 味分数。
     *
     * @param paragraphs   段落列表
     * @param articleScore 全文分数
     * @return 段落分数列表
     */
    private ArrayNode evaluateParagraphScores(List<QualityParagraph> paragraphs, double articleScore) {
        ArrayNode result = arrayNode();
        for (QualityParagraph paragraph : paragraphs) {
            if (paragraph.charCount() < 8) {
                continue;
            }
            ObjectNode localSignals = scanQualitySignals(paragraph.content(), List.of(paragraph));
            double localScore = doubleValue(localSignals.get("score"), 0.0);
            double score = clampScore(articleScore * 0.35 + localScore * 0.65 + paragraphLengthPenalty(paragraph.charCount()));
            String level = aiLevel(score);
            ObjectNode item = objectNode();
            item.put("index", paragraph.index());
            item.put("heading", paragraph.heading());
            item.put("score", score);
            item.put("absolute_level", aiLevel(score));
            item.put("level", level);
            item.put("label", aiLevelName(level));
            item.put("reason", paragraphReason(localSignals, paragraph.charCount()));
            item.put("start_line", paragraph.startLine());
            item.put("char_count", paragraph.charCount());
            item.put("excerpt", clipText(paragraph.content(), 220));
            result.add(item);
        }
        return result;
    }

    /**
     * 评估正文小节分数。
     *
     * @param referenceText 评估参考文本
     * @param articleScore  全文分数
     * @return 小节分数列表
     */
    private ArrayNode evaluateSectionScores(String referenceText, double articleScore) {
        ArrayNode result = arrayNode();
        for (QualitySection section : splitQualitySections(referenceText)) {
            if (compactLength(section.content()) < 80) {
                continue;
            }
            List<QualityParagraph> paragraphs = splitQualityParagraphs(section.content());
            ObjectNode localSignals = scanQualitySignals(section.content(), paragraphs);
            double localScore = doubleValue(localSignals.get("score"), articleScore);
            double score = clampScore(articleScore * 0.4 + localScore * 0.6);
            ObjectNode item = objectNode();
            item.put("heading", section.heading());
            item.put("score", score);
            item.put("label", sectionLabel(score));
            item.put("level", sectionLevel(score));
            item.put("reason", sectionReason(localSignals));
            item.put("start_line", section.startLine());
            result.add(item);
        }
        return result;
    }

    /**
     * 拆分正文小节。
     *
     * @param referenceText 评估参考文本
     * @return 小节列表
     */
    private List<QualitySection> splitQualitySections(String referenceText) {
        List<QualitySection> sections = new ArrayList<>();
        String currentHeading = "开头";
        int currentStartLine = 1;
        List<String> currentLines = new ArrayList<>();
        String[] lines = textValue(referenceText).split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            Matcher matcher = HEADING_PATTERN.matcher(line);
            if (matcher.matches()) {
                addSection(sections, currentHeading, currentLines, currentStartLine);
                currentHeading = textValue(matcher.group(1));
                currentStartLine = i + 1;
                currentLines = new ArrayList<>();
                continue;
            }
            currentLines.add(lines[i]);
        }
        addSection(sections, currentHeading, currentLines, currentStartLine);
        if (sections.isEmpty() && !textValue(referenceText).isBlank()) {
            sections.add(new QualitySection("整体", referenceText, 1));
        }
        return sections;
    }

    /**
     * 添加非空小节。
     *
     * @param sections  小节列表
     * @param heading   小节标题
     * @param lines     小节行
     * @param startLine 起始行号
     */
    private void addSection(List<QualitySection> sections, String heading, List<String> lines, int startLine) {
        String content = String.join("\n", lines).strip();
        if (!content.isBlank()) {
            sections.add(new QualitySection(blankDefault(heading, "整体"), content, startLine));
        }
    }

    /**
     * 计算段落 AI 味分布。
     *
     * @param paragraphs 段落评分列表
     * @return 分布对象
     */
    private ObjectNode aiDistribution(ArrayNode paragraphs) {
        int human = 0;
        int suspect = 0;
        int ai = 0;
        for (int i = 0; i < paragraphs.size(); i++) {
            ObjectNode item = objectAt(paragraphs, i);
            String level = item == null ? "" : textValue(item.get("level"));
            if ("human".equals(level) || "likely_human".equals(level)) {
                human++;
            } else if ("ai".equals(level)) {
                ai++;
            } else {
                suspect++;
            }
        }
        int total = human + suspect + ai;
        ObjectNode result = objectNode();
        result.put("human", total == 0 ? 0.0 : round(human * 100.0 / total));
        result.put("suspect", total == 0 ? 0.0 : round(suspect * 100.0 / total));
        result.put("ai", total == 0 ? 0.0 : round(ai * 100.0 / total));
        return result;
    }

    /**
     * 根据分数返回文章质量标签。
     *
     * @param score AI 味分数
     * @return 质量标签
     */
    private String qualityLabel(double score) {
        if (score <= 24) {
            return "优秀";
        }
        if (score <= 32) {
            return "可发布";
        }
        return "待润色";
    }

    /**
     * 根据分数返回小节标签。
     *
     * @param score AI 味分数
     * @return 小节标签
     */
    private String sectionLabel(double score) {
        if (score <= 24) {
            return "AI 味低";
        }
        if (score <= 32) {
            return "AI 味较低";
        }
        if (score <= 45) {
            return "AI 味偏高";
        }
        return "AI 味高";
    }

    /**
     * 根据分数返回小节等级。
     *
     * @param score AI 味分数
     * @return 小节等级
     */
    private String sectionLevel(double score) {
        if (score <= 24) {
            return "low";
        }
        if (score <= 32) {
            return "ok";
        }
        if (score <= 45) {
            return "warning";
        }
        return "high";
    }

    /**
     * 根据分数返回段落等级。
     *
     * @param score AI 味分数
     * @return 段落等级
     */
    private String aiLevel(double score) {
        if (score <= 24) {
            return "human";
        }
        if (score <= 32) {
            return "likely_human";
        }
        if (score <= 45) {
            return "suspect";
        }
        return "ai";
    }

    /**
     * 根据段落等级返回展示名称。
     *
     * @param level 段落等级
     * @return 展示名称
     */
    private String aiLevelName(String level) {
        if ("human".equals(level) || "likely_human".equals(level)) {
            return "人工特征";
        }
        if ("ai".equals(level)) {
            return "AI 特征";
        }
        return "疑似 AI";
    }

    /**
     * 构造段落问题摘要。
     *
     * @param signals   段落质量信号
     * @param charCount 段落字数
     * @return 问题摘要
     */
    private String paragraphReason(ObjectNode signals, int charCount) {
        ArrayNode labels = safeArray(arrayField(signals, "labels"));
        List<String> reasons = new ArrayList<>();
        if (charCount < 40) {
            reasons.add("短段偏多");
        }
        for (int i = 0; i < labels.size() && reasons.size() < 3; i++) {
            reasons.add(textValue(labels.get(i)));
        }
        return reasons.isEmpty() ? "整体节奏尚可" : String.join("、", reasons);
    }

    /**
     * 构造小节问题摘要。
     *
     * @param signals 小节质量信号
     * @return 问题摘要
     */
    private String sectionReason(ObjectNode signals) {
        ArrayNode labels = safeArray(arrayField(signals, "labels"));
        if (labels.isEmpty()) {
            return "整体节奏尚可";
        }
        List<String> reasons = new ArrayList<>();
        for (int i = 0; i < labels.size() && reasons.size() < 3; i++) {
            reasons.add(textValue(labels.get(i)));
        }
        return String.join("、", reasons);
    }

    /**
     * 构造 Humanizer 摘要。
     *
     * @param labels   命中标签
     * @param examples 命中样例
     * @return 摘要文本
     */
    private String humanizerSummary(ArrayNode labels, ArrayNode examples) {
        if (labels == null || labels.isEmpty()) {
            return "";
        }
        List<String> labelTexts = new ArrayList<>();
        for (int i = 0; i < labels.size() && labelTexts.size() < 3; i++) {
            labelTexts.add(textValue(labels.get(i)));
        }
        List<String> exampleTexts = new ArrayList<>();
        for (int i = 0; examples != null && i < examples.size() && exampleTexts.size() < 3; i++) {
            exampleTexts.add(textValue(examples.get(i)));
        }
        String summary = "主要命中：" + String.join("、", labelTexts);
        if (!exampleTexts.isEmpty()) {
            summary += "。典型词或句式：" + String.join(" / ", exampleTexts);
        }
        return summary;
    }

    /**
     * 追加不重复的数组项。
     *
     * @param target 目标数组
     * @param source 来源数组
     * @param limit  最大数量
     */
    private void appendUnique(ArrayNode target, ArrayNode source, int limit) {
        for (Object value : safeArray(source)) {
            String text = textValue(value);
            if (!text.isBlank() && !arrayContains(target, text) && target.size() < limit) {
                target.add(text);
            }
        }
    }

    /**
     * 从信号中读取样例列表。
     *
     * @param signals 信号对象
     * @param key     信号名称
     * @return 样例列表
     */
    private ArrayNode signalExamples(ObjectNode signals, String key) {
        ObjectNode signal = safeObject(objectField(signals, key));
        return safeArray(arrayField(signal, "examples"));
    }

    /**
     * 扫描泛化结尾命中。
     *
     * @param text 待扫描文本
     * @return 命中列表
     */
    private ArrayNode genericEndHits(String text) {
        return regexExamples(text, "(?:总的来说|整体来看|综合来看|由此可见|不难发现|可以说|未来可期|值得期待|拭目以待|具有重要意义|产生深远影响|引发广泛关注)", 6);
    }

    /**
     * 扫描重复段首。
     *
     * @param text 待扫描文本
     * @return 重复段首列表
     */
    private ArrayNode repeatedStarts(String text) {
        ArrayNode result = arrayNode();
        Set<String> seen = new java.util.HashSet<>();
        Set<String> emitted = new java.util.HashSet<>();
        for (String block : textValue(text).split("\\n\\s*\\n+")) {
            String compact = compactText(block);
            if (compact.length() < 8) {
                continue;
            }
            String start = compact.substring(0, Math.min(8, compact.length()));
            if (seen.contains(start) && emitted.add(start)) {
                result.add(start);
            }
            seen.add(start);
        }
        return result;
    }

    /**
     * 扫描教科书式开头。
     *
     * @param text 待扫描文本
     * @return 命中列表
     */
    private ArrayNode textbookOpenings(String text) {
        return regexExamples(text, "(?:近年来|当前|目前|随着[^。！？\\n]{2,20}(?:发展|进步|深入))", 6);
    }

    /**
     * 扫描假设性例子。
     *
     * @param text 待扫描文本
     * @return 命中列表
     */
    private ArrayNode hypotheticalExamples(String text) {
        return regexExamples(text, "(?:假设|如果我们把|举个例子|想象一下)[^。！？\\n]{0,60}", 6);
    }

    /**
     * 扫描讲课腔表达。
     *
     * @param text 待扫描文本
     * @return 命中列表
     */
    private ArrayNode lectureVoiceHits(String text) {
        return regexExamples(text, "(?:我们可以看到|这意味着|本质上|需要指出的是|值得注意的是|换句话说)[^。！？\\n]{0,40}", 6);
    }

    /**
     * 按正则收集文本样例。
     *
     * @param text    待扫描文本
     * @param pattern 正则表达式
     * @param limit   最大数量
     * @return 样例列表
     */
    private ArrayNode regexExamples(String text, String pattern, int limit) {
        ArrayNode result = arrayNode();
        Matcher matcher = Pattern.compile(pattern, Pattern.CASE_INSENSITIVE | Pattern.MULTILINE).matcher(textValue(text));
        while (matcher.find() && result.size() < limit) {
            String value = matcher.group();
            if (!value.isBlank() && !arrayContains(result, value)) {
                result.add(value);
            }
        }
        return result;
    }

    /**
     * 追加动作对象。
     *
     * @param target 目标动作数组
     * @param source 来源动作数组
     * @param limit  最大数量
     */
    private void appendActionObjects(ArrayNode target, ArrayNode source, int limit) {
        for (int i = 0; source != null && i < source.size() && target.size() < limit; i++) {
            ObjectNode item = objectAt(source, i);
            String issue = textValue(item == null ? "" : item.get("issue"));
            if (issue.isBlank() || actionIssueExists(target, issue)) {
                continue;
            }
            target.add(item);
        }
    }

    /**
     * 判断动作问题是否已经存在。
     *
     * @param actions 动作数组
     * @param issue   问题名称
     * @return 已存在时返回 true
     */
    private boolean actionIssueExists(ArrayNode actions, String issue) {
        String expected = textValue(issue);
        for (int i = 0; actions != null && i < actions.size(); i++) {
            ObjectNode item = objectAt(actions, i);
            if (expected.equals(textValue(item == null ? "" : item.get("issue")))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 构造验收项标识。
     *
     * @param label 问题标签
     * @param index 序号
     * @return 验收项标识
     */
    private String slugCheckId(String label, int index) {
        String slug = textValue(label)
                .toLowerCase()
                .replaceAll("[^a-z0-9_]+", "_")
                .replaceAll("^_+|_+$", "");
        return slug.isBlank() ? "action_%02d".formatted(index) : slug;
    }

    /**
     * 根据风险标签生成修订策略。
     *
     * @param label 风险标签
     * @param role  块角色
     * @return 修订策略
     */
    private String strategyForRisk(String label, String role) {
        String text = textValue(label);
        if (text.contains("模糊归因")) {
            return "把泛泛归因改成具体主体、动作和边界，不补不存在的来源。";
        }
        if (text.contains("升格") || text.contains("泛化结尾")) {
            return "压掉宏大总结，落回当前事实、限制条件或下一步观察。";
        }
        if (text.contains("连接词") || text.contains("结构") || text.contains("提纲")) {
            return "拆开模板转场，用上下文里的具体信息承接下一句。";
        }
        if (text.contains("宣传腔")) {
            return "把形容词改成可验证的场景、动作或数据，不做广告式夸张。";
        }
        return strategyForRole(role);
    }

    /**
     * 根据块角色生成修订策略。
     *
     * @param role 块角色
     * @return 修订策略
     */
    private String strategyForRole(String role) {
        return switch (textValue(role)) {
            case "lead" -> "优先重写入口和前两句，直接进入具体冲突、事实或现场感。";
            case "closing" -> "保留结论边界，减少升格收束，落到具体后果或观察点。";
            case "data" -> "保留所有数字和因果边界，只调整承接、解释链和段尾。";
            case "quote" -> "保留引用含义，调整引用外的解释和转场。";
            case "list" -> "把列表式推进改成有主次的自然段，保留原有信息顺序。";
            default -> "按识别问题改句首、转场、解释链和段尾，保留事实与原文口味。";
        };
    }

    /**
     * 根据修订强度生成说明。
     *
     * @param intensity 修订强度
     * @param role      块角色
     * @return 强度说明
     */
    private String intensityInstruction(String intensity, String role) {
        return switch (textValue(intensity)) {
            case "rebuild" -> "允许重组该块表达顺序，但必须保留事实、结论和标题层级。";
            case "heavy" -> "集中改写明显模板化的句首、转场和结尾，必要时合并短段。";
            case "medium" -> "做定向句式调整，保留原段落主干。";
            case "light" -> "只做轻量去模板和节奏调整。";
            default -> "保护原文，只处理硬性模板痕迹。";
        };
    }

    /**
     * 计算平均句长。
     *
     * @param text 待评估文本
     * @return 平均句长
     */
    private double averageSentenceLength(String text) {
        List<Integer> lengths = sentenceLengths(text);
        return lengths.isEmpty() ? 0.0 : round(lengths.stream().mapToInt(Integer::intValue).average().orElse(0.0));
    }

    /**
     * 计算句长变异系数。
     *
     * @param text 待评估文本
     * @return 变异系数
     */
    private double sentenceCv(String text) {
        List<Integer> lengths = sentenceLengths(text);
        if (lengths.size() < 3) {
            return 0.0;
        }
        double average = lengths.stream().mapToInt(Integer::intValue).average().orElse(0.0);
        if (average <= 0) {
            return 0.0;
        }
        double variance = 0.0;
        for (Integer length : lengths) {
            variance += Math.pow(length - average, 2);
        }
        return round(Math.sqrt(variance / lengths.size()) / average);
    }

    /**
     * 统计正则命中数量。
     *
     * @param text    待扫描文本
     * @param pattern 正则表达式
     * @return 命中数量
     */
    private int regexCount(String text, String pattern) {
        Matcher matcher = Pattern.compile(pattern, Pattern.CASE_INSENSITIVE | Pattern.MULTILINE).matcher(textValue(text));
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    /**
     * 判断文本是否包含任意短语。
     *
     * @param text    待检查文本
     * @param phrases 短语列表
     * @return 包含任意短语时返回 true
     */
    private boolean containsAny(String text, List<String> phrases) {
        String source = textValue(text);
        for (String phrase : phrases) {
            if (!textValue(phrase).isBlank() && source.contains(phrase)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 拆分句长列表。
     *
     * @param text 待拆分文本
     * @return 句长列表
     */
    private List<Integer> sentenceLengths(String text) {
        List<Integer> lengths = new ArrayList<>();
        for (String sentence : textValue(text).split("[。！？!?\\n]+")) {
            int length = compactLength(sentence);
            if (length > 5) {
                lengths.add(length);
            }
        }
        return lengths;
    }

    /**
     * 把文本压缩为无空白字符串。
     *
     * @param text 原始文本
     * @return 压缩文本
     */
    private String compactText(String text) {
        return textValue(text).replaceAll("\\s+", "");
    }

    /**
     * 限制参数得分在 0 到 1。
     *
     * @param value 原始数值
     * @return 参数得分
     */
    private double clampUnit(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    /**
     * 统计指定短语出现次数。
     *
     * @param text    待扫描文本
     * @param phrases 短语列表
     * @return 出现次数
     */
    private int phraseCount(String text, List<String> phrases) {
        int count = 0;
        String haystack = textValue(text).toLowerCase();
        for (String phrase : phrases) {
            String needle = textValue(phrase).toLowerCase();
            int cursor = 0;
            while (!needle.isBlank()) {
                int index = haystack.indexOf(needle, cursor);
                if (index < 0) {
                    break;
                }
                count++;
                cursor = index + needle.length();
            }
        }
        return count;
    }

    /**
     * 添加命中的短语样例。
     *
     * @param examples 样例列表
     * @param text     待扫描文本
     * @param phrases  短语列表
     */
    private void addMatchedExamples(ArrayNode examples, String text, List<String> phrases) {
        String haystack = textValue(text);
        for (String phrase : phrases) {
            if (examples.size() >= 6) {
                return;
            }
            if (!textValue(phrase).isBlank() && haystack.contains(phrase) && !arrayContains(examples, phrase)) {
                examples.add(phrase);
            }
        }
    }

    /**
     * 统计连续逗号长句数量。
     *
     * @param text 待扫描文本
     * @return 长句数量
     */
    private int commaChainCount(String text) {
        int count = 0;
        for (String sentence : textValue(text).split("[。！？!?\\n]+")) {
            long commaCount = sentence.chars().filter(ch -> ch == '，' || ch == ',').count();
            if (commaCount >= 4 && compactLength(sentence) >= 80) {
                count++;
            }
        }
        return count;
    }

    /**
     * 判断正文是否有僵硬列表结构。
     *
     * @param text 待扫描文本
     * @return 存在僵硬列表结构时返回 true
     */
    private boolean hasStiffListStructure(String text) {
        Matcher listMatcher = Pattern.compile("(?m)^\\s*(?:[-*+]|\\d+[.)、])\\s+\\S+").matcher(textValue(text));
        int listCount = 0;
        while (listMatcher.find()) {
            listCount++;
            if (listCount >= 3) {
                return true;
            }
        }
        int orderedCount = 0;
        Matcher orderedMatcher = Pattern.compile("(?:第一|第二|第三|第四|第五)[，,、]").matcher(textValue(text));
        while (orderedMatcher.find()) {
            orderedCount++;
            if (orderedCount >= 3) {
                return true;
            }
        }
        return false;
    }

    /**
     * 计算短段比例。
     *
     * @param paragraphs 段落列表
     * @return 短段比例
     */
    private double shortParagraphRatio(List<QualityParagraph> paragraphs) {
        if (paragraphs.isEmpty()) {
            return 0.0;
        }
        int shortCount = 0;
        for (QualityParagraph paragraph : paragraphs) {
            if (paragraph.charCount() < 80) {
                shortCount++;
            }
        }
        return shortCount * 1.0 / paragraphs.size();
    }

    /**
     * 计算段落节奏惩罚。
     *
     * @param paragraphs 段落列表
     * @return 惩罚分
     */
    private double rhythmPenalty(List<QualityParagraph> paragraphs) {
        if (paragraphs.size() < 4) {
            return 0.0;
        }
        double average = paragraphs.stream().mapToInt(QualityParagraph::charCount).average().orElse(0.0);
        if (average <= 0) {
            return 0.0;
        }
        double variance = 0.0;
        for (QualityParagraph paragraph : paragraphs) {
            variance += Math.pow(paragraph.charCount() - average, 2);
        }
        double cv = Math.sqrt(variance / paragraphs.size()) / average;
        return cv < 0.22 ? round((0.22 - cv) * 30.0) : 0.0;
    }

    /**
     * 计算句长变化不足惩罚。
     *
     * @param text 待扫描文本
     * @return 惩罚分
     */
    private double sentenceVariancePenalty(String text) {
        List<Integer> lengths = new ArrayList<>();
        for (String sentence : textValue(text).split("[。！？!?\\n]+")) {
            int length = compactLength(sentence);
            if (length > 5) {
                lengths.add(length);
            }
        }
        if (lengths.size() < 4) {
            return 0.0;
        }
        double average = lengths.stream().mapToInt(Integer::intValue).average().orElse(0.0);
        if (average <= 0) {
            return 0.0;
        }
        double variance = 0.0;
        for (Integer length : lengths) {
            variance += Math.pow(length - average, 2);
        }
        double cv = Math.sqrt(variance / lengths.size()) / average;
        return cv < 0.24 ? round((0.24 - cv) * 26.0) : 0.0;
    }

    /**
     * 根据段落长度计算惩罚。
     *
     * @param charCount 段落字数
     * @return 惩罚分
     */
    private double paragraphLengthPenalty(int charCount) {
        if (charCount < 40) {
            return 14.0;
        }
        if (charCount < 80) {
            return 8.0;
        }
        return 0.0;
    }

    /**
     * 添加命中标签。
     *
     * @param labels    标签列表
     * @param condition 命中条件
     * @param label     标签文本
     */
    private void addLabel(ArrayNode labels, boolean condition, String label) {
        if (condition && !arrayContains(labels, label)) {
            labels.add(label);
        }
    }

    /**
     * 构造计数信号。
     *
     * @param count 命中次数
     * @return 计数对象
     */
    private ObjectNode countSignal(int count) {
        ObjectNode result = objectNode();
        result.put("count", count);
        return result;
    }

    /**
     * 追加命中标签诊断说明。
     *
     * @param reasons 诊断原因列表
     * @param labels  命中标签列表
     */
    private void appendHitLabelsReason(List<String> reasons, ArrayNode labels) {
        ArrayNode safeLabels = safeArray(labels);
        List<String> texts = new ArrayList<>();
        for (int i = 0; i < safeLabels.size() && texts.size() < 2; i++) {
            String text = textValue(safeLabels.get(i));
            if (!text.isBlank()) {
                texts.add(text);
            }
        }
        if (!texts.isEmpty()) {
            reasons.add("仍命中 " + String.join("、", texts));
        }
    }

    /**
     * 读取质量信号里的命中次数。
     *
     * @param signals 质量信号对象
     * @param key     信号名称
     * @return 命中次数
     */
    private int signalCount(ObjectNode signals, String key) {
        Object value = safeObject(signals).get(key);
        if (value instanceof ObjectNode signal) {
            return (int) Math.round(doubleValue(signal.get("count"), 0.0));
        }
        return (int) Math.round(doubleValue(value, 0.0));
    }

    /**
     * 读取高 AI 味小节标题。
     *
     * @param sections 小节质量结果
     * @return 最多两个高风险小节标题
     */
    private List<String> highAiSections(ArrayNode sections) {
        ArrayNode safeSections = safeArray(sections);
        List<String> result = new ArrayList<>();
        for (int i = 0; i < safeSections.size() && result.size() < 2; i++) {
            ObjectNode section = objectAt(safeSections, i);
            if (section == null || doubleValue(section.get("score"), 0.0) <= 55) {
                continue;
            }
            result.add(blankDefault(section.get("heading"), "某个小节"));
        }
        return result;
    }

    /**
     * 判断草稿是否已经执行过正文修订或清理。
     *
     * @param value 修订模式
     * @return 已执行正文修订或清理时返回 true
     */
    private boolean appliedReductionMode(Object value) {
        String mode = textValue(value);
        return "humanized".equals(mode)
                || "cleanup_only".equals(mode)
                || mode.endsWith("_humanized")
                || mode.endsWith("_cleanup_only");
    }

    /**
     * 按表单布尔语义判断值是否开启。
     *
     * @param value 原始值
     * @return 开启时返回 true
     */
    private boolean truthy(Object value) {
        if (value instanceof Boolean bool) {
            return bool;
        }
        String text = textValue(value).toLowerCase();
        if (text.isBlank()) {
            return false;
        }
        return !Set.of("0", "false", "off", "no", "否", "关闭").contains(text);
    }

    /**
     * 统计非空白字符数量。
     *
     * @param text 原始文本
     * @return 字符数量
     */
    private int compactLength(String text) {
        return textValue(text).replaceAll("\\s+", "").length();
    }

    /**
     * 截断文本。
     *
     * @param value 原始文本
     * @param limit 最大长度
     * @return 截断后的文本
     */
    private String clipText(String value, int limit) {
        String text = textValue(value).strip();
        return text.length() <= limit ? text : text.substring(0, limit);
    }

    /**
     * 将对象转为 double。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return double 值
     */
    private double doubleValue(Object value, double defaultValue) {
        try {
            String text = textValue(value);
            return text.isBlank() ? defaultValue : Double.parseDouble(text);
        } catch (Exception ignored) {
            return defaultValue;
        }
    }

    /**
     * 将对象转为 int。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return int 值
     */
    private int intValue(Object value, int defaultValue) {
        try {
            String text = textValue(value);
            return text.isBlank() ? defaultValue : (int) Math.round(Double.parseDouble(text));
        } catch (Exception ignored) {
            return defaultValue;
        }
    }

    /**
     * 限制分数范围。
     *
     * @param score 原始分数
     * @return 规整后的分数
     */
    private double clampScore(double score) {
        return round(Math.max(0.0, Math.min(100.0, score)));
    }

    /**
     * 保留两位小数。
     *
     * @param value 原始数值
     * @return 两位小数
     */
    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    /**
     * 创建 Jackson JSON 对象。
     *
     * @return JSON 对象
     */
    private static ObjectNode objectNode() {
        return NODE_FACTORY.objectNode();
    }

    /**
     * 用键值对创建 Jackson JSON 对象。
     *
     * @param fields 键值对
     * @return JSON 对象
     */
    private static ObjectNode objectNode(Object... fields) {
        ObjectNode object = objectNode();
        if (fields == null) {
            return object;
        }
        for (int i = 0; i + 1 < fields.length; i += 2) {
            String key = textValue(fields[i]);
            if (!key.isBlank()) {
                object.set(key, jsonNode(fields[i + 1]));
            }
        }
        return object;
    }

    /**
     * 创建 Jackson JSON 数组。
     *
     * @param values 数组元素
     * @return JSON 数组
     */
    private static ArrayNode arrayNode(Object... values) {
        ArrayNode array = NODE_FACTORY.arrayNode();
        if (values == null) {
            return array;
        }
        for (Object value : values) {
            array.add(jsonNode(value));
        }
        return array;
    }

    /**
     * 转为 Jackson JSON 节点。
     *
     * @param value 原始值
     * @return JSON 节点
     */
    private static JsonNode jsonNode(Object value) {
        if (value == null) {
            return NullNode.getInstance();
        }
        if (value instanceof JsonNode node) {
            return node;
        }
        if (value instanceof Boolean bool) {
            return BooleanNode.valueOf(bool);
        }
        if (value instanceof Integer integer) {
            return IntNode.valueOf(integer);
        }
        if (value instanceof Long longValue) {
            return LongNode.valueOf(longValue);
        }
        if (value instanceof Float || value instanceof Double) {
            return DoubleNode.valueOf(((Number) value).doubleValue());
        }
        if (value instanceof Number number) {
            return OBJECT_MAPPER.valueToTree(number);
        }
        if (value instanceof CharSequence chars) {
            return TextNode.valueOf(chars.toString());
        }
        return OBJECT_MAPPER.valueToTree(value);
    }

    /**
     * 读取 JSON 对象字段。
     *
     * @param node JSON 节点
     * @param key  字段名
     * @return 字段节点
     */
    private static JsonNode field(JsonNode node, String key) {
        if (node != null && node.isObject() && key != null && node.has(key)) {
            return node.get(key);
        }
        return NullNode.getInstance();
    }

    /**
     * 判断 JSON 对象是否包含字段。
     *
     * @param node JSON 节点
     * @param key  字段名
     * @return 包含时返回 true
     */
    private static boolean hasField(JsonNode node, String key) {
        return node != null && node.isObject() && key != null && node.has(key);
    }

    /**
     * 读取 JSON 对象字段。
     *
     * @param node JSON 节点
     * @param key  字段名
     * @return 对象字段；不存在时返回空对象
     */
    private static ObjectNode objectField(JsonNode node, String key) {
        JsonNode value = field(node, key);
        return value instanceof ObjectNode object ? object : objectNode();
    }

    /**
     * 读取 JSON 数组字段。
     *
     * @param node JSON 节点
     * @param key  字段名
     * @return 数组字段；不存在时返回空数组
     */
    private static ArrayNode arrayField(JsonNode node, String key) {
        JsonNode value = field(node, key);
        return value instanceof ArrayNode array ? array : arrayNode();
    }

    /**
     * 读取数组里的 JSON 对象。
     *
     * @param array JSON 数组
     * @param index 下标
     * @return 对象元素；不存在时返回空对象
     */
    private static ObjectNode objectAt(ArrayNode array, int index) {
        if (array != null && index >= 0 && index < array.size()) {
            JsonNode value = array.get(index);
            if (value instanceof ObjectNode object) {
                return object;
            }
        }
        return objectNode();
    }

    /**
     * 判断数组是否包含文本值。
     *
     * @param array JSON 数组
     * @param value 目标值
     * @return 包含时返回 true
     */
    private static boolean arrayContains(ArrayNode array, Object value) {
        String expected = textValue(value);
        if (array == null || expected.isBlank()) {
            return false;
        }
        for (JsonNode item : array) {
            if (expected.equals(textValue(item))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 按表单布尔语义读取 JSON 布尔。
     *
     * @param value 原始值
     * @return 开启时返回 true
     */
    private static boolean booleanValue(Object value) {
        if (value instanceof JsonNode node && node.isBoolean()) {
            return node.asBoolean(false);
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        String text = textValue(value).toLowerCase();
        return "true".equals(text) || "1".equals(text) || "yes".equals(text) || "on".equals(text) || "是".equals(text);
    }

    /**
     * Jackson-aware 文本读取，避免 TextNode 转字符串时带引号。
     *
     * @param value 原始值
     * @return 文本
     */
    private static String textValue(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof JsonNode node) {
            if (node.isNull() || node.isMissingNode()) {
                return "";
            }
            if (node.isValueNode()) {
                return node.asText("");
            }
            return node.toString();
        }
        return String.valueOf(value).trim();
    }

    /**
     * 空白文本兜底。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return 非空文本或默认值
     */
    private static String blankDefault(Object value, String defaultValue) {
        String text = textValue(value);
        return text.isBlank() ? defaultValue : text;
    }

    /**
     * 返回安全 JSON 数组。
     *
     * @param value 原始数组
     * @return JSON 数组
     */
    private ArrayNode safeArray(ArrayNode value) {
        return value == null ? arrayNode() : value;
    }

    /**
     * 返回安全 JSON 对象。
     *
     * @param value 原始对象
     * @return JSON 对象
     */
    private ObjectNode safeObject(ObjectNode value) {
        return value == null ? objectNode() : value;
    }

    /**
     * 质量评估段落。
     *
     * @param index     段落序号
     * @param heading   所属标题
     * @param content   段落内容
     * @param startLine 起始行号
     * @param charCount 字符数量
     */
    private record QualityParagraph(int index, String heading, String content, int startLine, int charCount) {
    }

    /**
     * 质量评估小节。
     *
     * @param heading   小节标题
     * @param content   小节内容
     * @param startLine 起始行号
     */
    private record QualitySection(String heading, String content, int startLine) {
    }

}
