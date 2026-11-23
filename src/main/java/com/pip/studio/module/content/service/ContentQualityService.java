package com.pip.studio.module.content.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.module.content.service.CreationPromptLibrary.Template;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.ai.service.TextModelRuntimeService;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.content.entity.TbArticle;
import com.pip.studio.module.content.entity.TbArticleVersion;
import com.pip.studio.module.content.model.form.AigcQualityCheckForm;
import com.pip.studio.module.content.model.form.AigcRewriteForm;
import com.pip.studio.module.content.model.vo.AigcQualityCheckVO;
import com.pip.studio.module.content.model.vo.AigcRewriteVO;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserReferenceService;
import com.pip.studio.module.content.mapper.TbArticleMapper;
import com.pip.studio.module.content.mapper.TbArticleVersionMapper;
import com.pip.studio.module.content.service.ArticleEditorService;
import com.pip.studio.module.content.service.ArticleQualityService;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * AIGC 质量服务，负责文章 AI 味检测和质量结果回写。
 */
@Service
@RequiredArgsConstructor
public class ContentQualityService {
    private java.util.function.Function<Template, String> promptText = Template::original;
    @org.springframework.beans.factory.annotation.Autowired
    void configurePrompts(CreationPromptLibrary library) { promptText = library::resolve; }


    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static final String COMMAND_QUALITY_CHECK = "content.quality_check";
    private static final String COMMAND_REDUCE_AI = "content.reduce_ai";
    private static final String COMMAND_HUMANIZE_ARTICLE = "content.humanize_article";

    /**
     * AIGC 结果更新时间展示格式。
     */
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /**
     * HTML 中脚本和样式块匹配规则。
     */
    private static final Pattern SCRIPT_STYLE_PATTERN = Pattern.compile("(?is)<(script|style)[^>]*>.*?</\\1>");
    /**
     * HTML 标签清理匹配规则。
     */
    private static final Pattern TAG_PATTERN = Pattern.compile("(?is)<[^>]+>");
    /**
     * Markdown/HTML 代码块起始标记清理规则。
     */
    private static final Pattern MARKDOWN_FENCE_START_PATTERN = Pattern.compile("^```(?:html|markdown)?\\s*");
    /**
     * Markdown/HTML 代码块结束标记清理规则。
     */
    private static final Pattern MARKDOWN_FENCE_END_PATTERN = Pattern.compile("\\s*```$");
    /**
     * 模型响应 JSON 对象提取规则。
     */
    private static final Pattern JSON_OBJECT_PATTERN = Pattern.compile("\\{.*}", Pattern.DOTALL);
    /**
     * HTML 标题提取规则。
     */
    private static final Pattern HTML_TITLE_PATTERN = Pattern.compile("(?is)^\\s*<h[1-6][^>]*>(.*?)</h[1-6]>\\s*");
    /**
     * Markdown 一级标题提取规则。
     */
    private static final Pattern MARKDOWN_TITLE_PATTERN = Pattern.compile("(?m)^\\s*#\\s+(.+?)\\s*$");
    /**
     * HTML 修复时不允许保留的内联标签匹配规则。
     */
    private static final Pattern HTML_REPAIR_UNSAFE_INNER_TAG_PATTERN = Pattern.compile("(?is)<\\s*/?\\s*(?!(?:br|strong|b|em|i|span|u|s|mark|small|sub|sup)\\b)[a-z][^>]*>");
    /**
     * 日期事实锚点匹配规则。
     */
    private static final Pattern DATE_FACT_PATTERN = Pattern.compile("(?:20[12]\\d\\s*年(?:\\s*\\d{1,2}\\s*月(?:\\s*\\d{1,2}\\s*[日号])?)?|\\d{1,2}\\s*月\\s*\\d{1,2}\\s*[日号]|\\d{1,2}\\s*月|[一二三四]季度|上半年|下半年)");
    /**
     * 数字事实锚点匹配规则。
     */
    private static final Pattern NUMBER_FACT_PATTERN = Pattern.compile("\\d+(?:\\.\\d+)?\\s*(?:%|亿美元|美元|亿元|亿|万元|万|元|倍|张|卡|个|次|家|年|季度|天)");
    /**
     * 产品和机构事实锚点匹配规则。
     */
    private static final Pattern PRODUCT_FACT_PATTERN = Pattern.compile("\\b(?:H100|H200|GB200|GB300|Blackwell|Rubin|Vera Rubin|NVLink(?:\\s+Fabric)?|GPU|Token|AI)\\b|[\\u4e00-\\u9fffA-Za-z0-9·]{2,20}(?:证券|技术|公司|平台|系统|团队|模型|业务|报告|财报)", Pattern.CASE_INSENSITIVE);
    /**
     * 引用事实锚点匹配规则。
     */
    private static final Pattern QUOTE_FACT_PATTERN = Pattern.compile("“[^”]{2,80}”");
    /**
     * 综合事实锚点匹配规则。
     */
    private static final Pattern DATA_ANCHOR_PATTERN = Pattern.compile("(?:20[12]\\d\\s*年|\\d{1,2}\\s*月\\s*\\d{0,2}\\s*[日号]?|\\d+(?:\\.\\d+)?\\s*(?:%|亿|万|元|美元|人民币|倍|张|卡|家|次)|\\b[A-Za-z][A-Za-z0-9_.-]{1,32}\\b|[\\u4e00-\\u9fffA-Za-z0-9·]{2,20}(?:公司|平台|系统|模型|报告|财报|团队|业务|技术|产品))", Pattern.CASE_INSENSITIVE);
    /**
     * 正文标题数量匹配规则。
     */
    private static final Pattern HEADING_COUNT_PATTERN = Pattern.compile("(?im)^\\s*#{1,4}\\s+\\S+|<h[23]\\b");
    /**
     * 列表行匹配规则。
     */
    private static final Pattern LIST_LINE_PATTERN = Pattern.compile("(?m)^\\s*(?:[-*+]|\\d+[.)、])\\s+\\S+");
    /**
     * 风格化引用匹配规则。
     */
    private static final Pattern STYLE_QUOTE_PATTERN = Pattern.compile("“[^”]{2,80}”|\"[^\"]{2,80}\"");
    /**
     * 口语化表达匹配规则。
     */
    private static final Pattern ORAL_STYLE_PATTERN = Pattern.compile("(?:哈哈|说真的|老实说|你看|咱们|太离谱了)");
    /**
     * 报告腔表达匹配规则。
     */
    private static final Pattern REPORT_STYLE_PATTERN = Pattern.compile("(?:本文|综上所述|由此可见|我们可以看到|具有重要意义)");
    /**
     * 长文 AI 味检测配置标识。
     */
    private static final String LLM_LONG_FORM_DIAGNOSIS_PROFILE = "llm_ai_taste_long_form_director_v2";
    /**
     * 快速 AI 味检测配置标识。
     */
    private static final String LLM_FAST_DIAGNOSIS_PROFILE = "llm_ai_taste_fast_director_v1";
    /**
     * AI 味检测分块规则。
     */
    private static final String AI_TASTE_BLOCKING_RULES = """
            分块规划规则（给大模型执行，代码不做主观分块判断）：
            1. 先通读全文，理解标题结构、论证路径、段落功能和读者注意力负载，再决定检测/改写块。
            2. 字数只是参考，不是硬规则。每块应让后续模型能专注识别和改写：通常 600-1600 中文字更稳；短事实链可以低于 600，复杂长论证可以略高，但不要让一个块承载太多论点。
            3. 同一标题下如果有 6-7 个短 P，不要默认 6-7 次调用。若它们属于同一事实链、同一判断链或同一案例解释，应合并成 1-3 个逻辑块；最终正文仍可保留原来的自然段。
            4. 同一标题下多个 P 如果承担不同功能（事实、解释、转折、风险、结论），要按功能边界切开，不要为了省调用强行合并。
            5. 某个标题下只有 1 个 P 但很长时，要判断是否注意力稀疏。若内部包含多个论点、多个事实组、明显转折或超过模型稳定改写范围，应拆成连续片段；拆分时必须给出该片段的原文 selected_text，便于后续按片段检测和改写。
            6. 列表、引用、数据密集段、风险提示和结尾段如果功能独立，优先单独成块；如果只是同一论证链的一部分，可以并入相邻块，但要说明原因。
            7. 分块必须保持原文顺序，不遗漏正文单元，不重复正文单元；只有“单个长 P 拆片段”允许同一个 source_index 出现在多个块里。
            8. 每个块都要能产出明确的 AI 味诊断和修改指导书。如果一个块只能得到泛泛建议，说明分块过粗或边界不对。
            9. 合并是为了让模型看到完整语义链，拆分是为了避免注意力稀疏；两者都不能改变事实边界、标题层级和原文核心立场。
            """.strip();
    /**
     * 长文深度检测最小字符阈值。
     */
    private static final int LONG_FORM_DEEP_DETECTION_CHAR_THRESHOLD = 1200;
    /**
     * 长文深度检测最大分块数量。
     */
    private static final int LONG_FORM_DEEP_DETECTION_MAX_BLOCKS = 8;
    /**
     * 长文检测允许的分块角色集合。
     */
    private static final Set<String> LONG_FORM_VALID_BLOCK_ROLES = Set.of("lead", "section", "data", "list", "quote", "closing");
    /**
     * 长文数据分块识别规则。
     */
    private static final Pattern LONG_FORM_DATA_ROLE_PATTERN = Pattern.compile("(?:\\d+(?:\\.\\d+)?\\s*(?:%|亿美元|亿元|亿|万|元|倍|张|卡)|同比|环比|营收|利润|毛利|CAPEX|资本开支|财报|Token|H100|GB200|GB300)", Pattern.CASE_INSENSITIVE);
    /**
     * 写作建议类输出识别标记集合。
     */
    private static final List<String> ADVICE_MARKERS = List.of(
            "开篇建议",
            "结尾建议",
            "排版与风格建议",
            "可补充的真人感细节",
            "写作建议",
            "编写建议",
            "内容建议",
            "以下是",
            "可以从以下",
            "建议你"
    );
    /**
     * 公式化连接词识别标记集合。
     */
    private static final List<String> FORMULAIC_MARKERS = List.of(
            "首先",
            "其次",
            "此外",
            "综上所述",
            "总的来说",
            "值得注意的是",
            "不容忽视",
            "具有重要意义",
            "随着技术发展",
            "未来可期"
    );

    private final TbArticleMapper articleMapper;
    private final TbArticleVersionMapper articleVersionMapper;
    private final UserReferenceService userReferenceService;
    private final PlatformAccountService platformAccountService;
    private final ArticleEditorService articleEditorService;
    private final ArticleQualityService articleQualityService;
    private final ArticleRewriteCasebookService articleRewriteCasebookService;
    private final AigcQualityRefreshService aigcQualityRefreshService;
    private final TextModelRuntimeService textModelRuntimeService;
    private final WorkspaceService workspaceApplicationService;
    private final CommandService commandApplicationService;
    private final AigcPayloadAssembler payloadAssembler = new AigcPayloadAssembler();

    /** 工作区适配只替换模型执行边界，复用原快/深检测流程、案例库、报告与修订规则。 */
    @FunctionalInterface
    public interface WorkspaceModelCaller {
        String invoke(String role, String systemPrompt, String userPrompt, double temperature, int maxTokens, int timeoutSeconds);
        default String prompt(Template template) { return template.original(); }
    }

    Map<Template, String> freezeReviewPrompts() {
        var frozen = new java.util.EnumMap<Template, String>(Template.class);
        for (var template : List.of(Template.DIAGNOSIS, Template.REWRITE, Template.ACCEPT, Template.ACCEPT_BLOCK,
                Template.HTML_BLOCK, Template.HTML_BATCH, Template.MD_BLOCK, Template.MD_BATCH))
            frozen.put(template, promptText.apply(template));
        return frozen;
    }

    private String reviewPrompt(WorkspaceModelCaller caller, Template template) {
        return caller == null ? promptText.apply(template) : caller.prompt(template);
    }

    private String invokeDetection(WorkspaceModelCaller caller, UserRefDTO user, String role, String systemPrompt,
            String userPrompt, double temperature, int maxTokens, int timeoutSeconds) {
        return caller == null ? textModelRuntimeService.invokeText(user, role, systemPrompt, userPrompt,
                temperature, maxTokens, timeoutSeconds)
                : caller.invoke(role, systemPrompt, userPrompt, temperature, maxTokens, timeoutSeconds);
    }

    /** 不读取旧文章或全局账号，不写旧草稿；评分与逐块处方来自真实模型。 */
    public JsonNode workspaceQuality(String title, String html, String mode, WorkspaceModelCaller caller) {
        if (caller == null || !Set.of("fast", "deep").contains(mode) || html == null || html.isBlank())
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        var article = new TbArticle();
        article.setTitle(title);
        var content = new ContentBundle("html", html);
        var seed = enrichQualityWithCasebook(new PayloadObject(), html, "html");
        var report = "fast".equals(mode) ? buildFastLlmDetectionReport(null, article, content, seed, caller)
                : buildLongFormLlmDetectionReport(null, article, content, seed, caller);
        return toJsonNode(applyLlmDetectionReport(seed, report, "html", mode));
    }

    private void requireWorkspaceRiskScore(PayloadObject report) {
        var score = report == null ? null : report.get("overall_ai_risk");
        if (score == null || !score.isNumber() || !Double.isFinite(score.asDouble())
                || score.asDouble() < 0 || score.asDouble() > 100)
            throw new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID);
    }

    private void requireWorkspaceBlockDiagnosis(PayloadObject report) {
        var block = report != null && report.path("block").isObject() ? report.object("block") : report;
        if (block == null || !Set.of("high", "medium", "low", "protect").contains(ContentPayloads.text(block.get("risk_level")))
                || ContentPayloads.text(block.get("why_ai_like")).isBlank())
            throw new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID);
    }

    private void requireWorkspaceRepairItems(PayloadObject report, List<String> expectedIds) {
        var items = report == null ? null : report.array("items");
        if (items == null || items.size() != expectedIds.size()) throw new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID);
        var seen = new HashSet<String>();
        for (int index = 0; index < items.size(); index++) {
            var item = items.object(index);
            String id = ContentPayloads.text(item == null ? null : item.get("id"));
            var text = item == null ? null : item.get("text");
            if (!expectedIds.contains(id) || !seen.add(id) || text == null || !text.isTextual() || text.asText().isBlank())
                throw new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID);
        }
    }

    /** 与原工作台相同的 camelCase 报告，用于评分、逐块覆盖和修改指导展示。 */
    public JsonNode workspaceQualityView(JsonNode quality) { return camelize(quality); }

    /** 使用原全文降 AI Prompt、原档位和已完成的大模型处方；模型不能修改编辑器结构。 */
    public String workspaceRewrite(String title, String html, String tier, JsonNode quality, WorkspaceModelCaller caller) {
        if (caller == null || !Set.of("light", "standard", "deep").contains(tier))
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        var article = new TbArticle();
        article.setTitle(title);
        var options = reduceAiRewriteOptions(PayloadObject.of("reduce_ai_tier", tier,
                "strength", "light".equals(tier) ? "light" : "deep".equals(tier) ? "strong" : "standard"), false);
        var beforeQuality = toJsonObject(quality);
        if (!hasLlmDetectionGuide(beforeQuality)) throw new BusinessException(Code.AIGC_DETECTION_FAILED);
        var review = draftReview(html, "html", options, beforeQuality);
        attachPreflightDetectionToReview(review, beforeQuality);
        var sourcePayload = PayloadObject.of("workspace_exact_body", true);
        WorkspaceModelCaller rewriteCaller = new WorkspaceModelCaller() {
            public String prompt(Template template) { return caller.prompt(template); }
            public String invoke(String role, String system, String user, double temperature, int tokens, int timeout) {
                return caller.invoke(role, system + "\n必须保留所有 HTML 标签、属性和顺序，只修改 data-pip-text-node span 内的文字；每个标记必须原样保留一次。图片、组件和标记不能新增、删除或重排。",
                        user, temperature, tokens, timeout);
            }
        };
        if (shouldSkipRewriteByDetection(review, options)) return html;
        String rewritten = rewriteBodyByDetectionBlocks(null, null, article, sourcePayload, options, "html", html, review, false, rewriteCaller);
        if (rewritten == null) {
            var protection = protectHtmlBlocks(html);
            String raw = rewriteCaller.invoke(TextModelRuntimeService.ROLE_EXECUTOR, reductionSystemPrompt(caller, "html"),
                    reductionUserPrompt(null, article, sourcePayload, options, "html", protection.html(), review, beforeQuality, false),
                    0.35, rewriteMaxTokens(html), 240);
            rewritten = restoreHtmlBlocks(cleanModelBody(raw, "html"), toJsonObject(protection.protectedBlocks()));
        }
        validateRewriteBody(rewritten, "html");
        if (shouldRepairPrescriptionResiduals(options))
            rewritten = repairRewriteByPrescription(null, null, article, sourcePayload, options, "html", html, rewritten, review, rewriteCaller);
        applyReviewResult(review, html, rewritten, "html", beforeQuality, options, false);
        var failures = review.array("rewrite_failure_reasons");
        if (doubleValue(review.get("change_ratio"), 0.0) <= 0.0001 && failures != null && !failures.isEmpty())
            throw new BusinessException(Code.AIGC_REWRITE_FAILED);
        return rewritten;
    }

    /**
     * 压缩静态文本中的空白字符。
     *
     * @param value 原始文本
     * @return 压缩后的文本
     */
    private static String compactStaticText(String value) {
        return ContentPayloads.text(value).replaceAll("\\s+", "");
    }

    /**
     * 把案例库命中信号合并进质量种子。
     *
     * @param quality       原质量结果
     * @param body          正文内容
     * @param contentFormat 正文格式
     * @return 合并案例库信号后的质量结果
     */
    private PayloadObject enrichQualityWithCasebook(PayloadObject quality, String body, String contentFormat) {
        PayloadObject result = quality == null ? new PayloadObject() : new PayloadObject(quality);
        PayloadArray cases = scanAigcCasebookCases(reviewText(body, contentFormat), 12);
        if (cases.isEmpty()) {
            return result;
        }
        PayloadArray labels = new PayloadArray();
        for (int i = 0; i < cases.size(); i++) {
            PayloadObject item = cases.object(i);
            String label = ContentPayloads.valueOrEmpty(item == null ? "" : item.get("label"));
            if (!label.isBlank() && !labels.contains(label)) {
                labels.add(label);
            }
        }
        result.put("casebook_cases", cases);
        result.put("casebook_labels", labels);
        result.put("casebook_actions", casebookActions(cases, 8));
        PayloadObject humanizer = result.object("humanizer");
        if (humanizer == null) {
            humanizer = new PayloadObject();
        }
        humanizer.put("casebook_cases", cases);
        humanizer.put("casebook_labels", labels);
        PayloadArray humanizerLabels = humanizer.array("labels");
        if (humanizerLabels == null) {
            humanizerLabels = new PayloadArray();
        }
        for (Object label : labels) {
            if (!humanizerLabels.contains(label)) {
                humanizerLabels.add(label);
            }
        }
        humanizer.put("labels", humanizerLabels);
        result.put("humanizer", humanizer);
        return result;
    }

    /**
     * 扫描正文命中的 AIGC 案例库条目。
     *
     * @param text  待扫描文本
     * @param limit 最大返回数量
     * @return 命中案例列表
     */
    private PayloadArray scanAigcCasebookCases(String text, int limit) {
        PayloadArray result = new PayloadArray();
        String sourceText = text == null ? "" : text;
        String compact = compactText(text);
        if (compact.isBlank()) {
            return result;
        }
        for (ArticleRewriteCasebook.Entry entry : articleRewriteCasebookService.entries()) {
            String matched = matchedCasebookPattern(sourceText, compact, entry);
            if (matched.isBlank()) {
                continue;
            }
            PayloadObject item = new PayloadObject();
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
     * 按参考案例库的风险模式匹配单个案例条目。
     *
     * @param sourceText  原始正文
     * @param compactText 已压缩正文
     * @param entry       案例库条目
     * @return 命中的文本或模式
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
                String compactPattern = compactText(value);
                if (!compactPattern.isBlank() && compactText.contains(compactPattern)) {
                    return value;
                }
            }
        }
        return "";
    }

    /**
     * 根据案例库命中条目构造修订动作摘要。
     *
     * @param cases 命中案例
     * @param limit 最大返回数量
     * @return 修订动作列表
     */
    private PayloadArray casebookActions(PayloadArray cases, int limit) {
        PayloadArray actions = new PayloadArray();
        for (int i = 0; cases != null && i < cases.size() && actions.size() < Math.max(1, limit); i++) {
            PayloadObject item = cases.object(i);
            if (item == null) {
                continue;
            }
            PayloadObject action = new PayloadObject();
            action.put("check_id", "casebook_action_%02d".formatted(actions.size() + 1));
            action.put("issue", ContentPayloads.valueOrEmpty(item.get("label")));
            action.put("action", ContentPayloads.valueOrEmpty(item.get("repair")));
            action.put("acceptance", "改写后不再保留该案例对应的 AI 味风险，且不新增事实。");
            action.put("source", "aigc_casebook");
            actions.add(action);
        }
        return actions;
    }

    /**
     * 把案例库命中摘要挂到检测块上。
     *
     * @param block 检测块
     * @param text  块正文
     * @param limit 最大案例数量
     */
    private void attachCasebookToDetectionBlock(PayloadObject block, String text, int limit) {
        if (block == null) {
            return;
        }
        PayloadArray cases = scanAigcCasebookCases(text, limit);
        if (cases.isEmpty()) {
            return;
        }
        block.put("casebook_cases", cases);
        block.put("casebook_actions", casebookActions(cases, limit));
    }

    /**
     * 刷新文章质量检测结果并返回 typed 响应。
     *
     * @param userId    当前用户 ID
     * @param articleId 文章 ID
     * @param form      检测请求
     * @return typed 动作响应
     */
    @Transactional(rollbackFor = Exception.class)
    public AigcResult<AigcQualityCheckVO> refreshArticleQuality(Long userId, Long articleId, AigcQualityCheckForm form) {
        return refreshArticleQuality(requireUser(userId), articleId, form);
    }

    /**
     * 刷新文章质量检测结果并返回 typed 响应。
     *
     * @param user      当前用户
     * @param articleId 文章 ID
     * @param form      检测请求
     * @return typed 动作响应
     */
    @Transactional(rollbackFor = Exception.class)
    public AigcResult<AigcQualityCheckVO> refreshArticleQuality(UserRefDTO user, Long articleId, AigcQualityCheckForm form) {
        return toQualityResult(refreshArticleQuality(user, articleId, qualityOptionsJson(form)));
    }

    /**
     * 执行文章 AI 味降低改写并返回 typed 响应。
     *
     * @param userId    当前用户 ID
     * @param articleId 文章 ID
     * @param form      改写请求
     * @return typed 动作响应
     */
    @Transactional(rollbackFor = Exception.class)
    public AigcResult<AigcRewriteVO> reduceArticleAi(Long userId, Long articleId, AigcRewriteForm form) {
        return reduceArticleAi(requireUser(userId), articleId, form);
    }

    /**
     * 执行文章 AI 味降低改写并返回 typed 响应。
     *
     * @param user      当前用户
     * @param articleId 文章 ID
     * @param form      改写请求
     * @return typed 动作响应
     */
    @Transactional(rollbackFor = Exception.class)
    public AigcResult<AigcRewriteVO> reduceArticleAi(UserRefDTO user, Long articleId, AigcRewriteForm form) {
        return toRewriteResult(reduceArticleAi(user, articleId, rewriteOptionsJson(form)));
    }

    /**
     * 执行文章人味修订并返回 typed 响应。
     *
     * @param userId    当前用户 ID
     * @param articleId 文章 ID
     * @param form      改写请求
     * @return typed 动作响应
     */
    @Transactional(rollbackFor = Exception.class)
    public AigcResult<AigcRewriteVO> humanizeArticle(Long userId, Long articleId, AigcRewriteForm form) {
        return humanizeArticle(requireUser(userId), articleId, form);
    }

    /**
     * 执行文章人味修订并返回 typed 响应。
     *
     * @param user      当前用户
     * @param articleId 文章 ID
     * @param form      改写请求
     * @return typed 动作响应
     */
    @Transactional(rollbackFor = Exception.class)
    public AigcResult<AigcRewriteVO> humanizeArticle(UserRefDTO user, Long articleId, AigcRewriteForm form) {
        return toRewriteResult(humanizeArticle(user, articleId, rewriteOptionsJson(form)));
    }

    private UserRefDTO requireUser(Long userId) {
        UserRefDTO user = userReferenceService.userRef(userId);
        if (user != null) {
            return user;
        }
        throw new BusinessException(Code.USER_NOT_FOUND);
    }

    /**
     * 将质量检测表单转换为服务内部协议。
     *
     * @param form 检测表单
     * @return 内部协议 payload
     */
    ObjectNode qualityOptions(AigcQualityCheckForm form) {
        return payloadAssembler.toQualityOptions(form);
    }

    private PayloadObject qualityOptionsJson(AigcQualityCheckForm form) {
        return toJsonObject(qualityOptions(form));
    }

    /**
     * 将改写表单转换为服务内部协议。
     *
     * @param form 改写表单
     * @return 内部协议 payload
     */
    ObjectNode rewriteOptions(AigcRewriteForm form) {
        return payloadAssembler.toRewriteOptions(form);
    }

    private PayloadObject rewriteOptionsJson(AigcRewriteForm form) {
        return toJsonObject(rewriteOptions(form));
    }

    /**
     * 转换质量检测动作结果。
     *
     * @param result 内部动作结果
     * @return typed 质量检测响应
     */
    AigcQualityCheckVO toQualityCheck(OperationResult result) {
        return payloadAssembler.toQualityCheck(payload(result));
    }

    /**
     * 转换改写动作结果。
     *
     * @param result 内部动作结果
     * @return typed 改写响应
     */
    AigcRewriteVO toRewrite(OperationResult result) {
        return payloadAssembler.toRewrite(payload(result));
    }

    private AigcResult<AigcQualityCheckVO> toQualityResult(OperationResult result) {
        Code code = result == null ? Code.PARAM_VERIFY_FAILED : result.code();
        return new AigcResult<>(
                code,
                toQualityCheck(result),
                Code.SUCCESS.equals(code) ? actionMessage(result) : code.getMessage()
        );
    }

    private AigcResult<AigcRewriteVO> toRewriteResult(OperationResult result) {
        Code code = result == null ? Code.PARAM_VERIFY_FAILED : result.code();
        return new AigcResult<>(
                code,
                toRewrite(result),
                Code.SUCCESS.equals(code) ? actionMessage(result) : code.getMessage()
        );
    }

    private JsonNode payload(OperationResult result) {
        return result == null ? OBJECT_MAPPER.createObjectNode() : result.payload();
    }

    private PayloadObject jsonPayload(OperationResult result) {
        return toJsonObject(payload(result));
    }

    private String actionMessage(OperationResult result) {
        return nodeText(payload(result), "message");
    }

    OperationResult operationResult(Code code, PayloadObject payload) {
        return operationResult(code, toCamelNode(payload));
    }

    OperationResult operationResult(Code code, JsonNode payload) {
        return new OperationResult(code, payload);
    }

    private JsonNode toCamelNode(PayloadObject payload) {
        try {
            JsonNode source = OBJECT_MAPPER.readTree(ContentPayloads.toJsonString(payload == null ? new PayloadObject() : payload));
            JsonNode result = camelize(source);
            return result == null || result.isNull() ? OBJECT_MAPPER.createObjectNode() : result;
        } catch (Exception ignored) {
            return OBJECT_MAPPER.createObjectNode();
        }
    }

    private JsonNode toJsonNode(PayloadObject payload) {
        try {
            return OBJECT_MAPPER.readTree(ContentPayloads.toJsonString(payload == null ? new PayloadObject() : payload));
        } catch (Exception ignored) {
            return OBJECT_MAPPER.createObjectNode();
        }
    }

    private JsonNode toJsonNode(PayloadArray payload) {
        try {
            return OBJECT_MAPPER.readTree(ContentPayloads.toJsonString(payload == null ? new PayloadArray() : payload));
        } catch (Exception ignored) {
            return OBJECT_MAPPER.createArrayNode();
        }
    }

    private JsonNode camelize(JsonNode node) {
        if (node == null || node.isNull()) {
            return node;
        }
        if (node.isArray()) {
            ArrayNode result = OBJECT_MAPPER.createArrayNode();
            node.forEach(item -> result.add(camelize(item)));
            return result;
        }
        if (node.isObject()) {
            ObjectNode result = OBJECT_MAPPER.createObjectNode();
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                result.set(camelKey(entry.getKey()), camelize(entry.getValue()));
            }
            return result;
        }
        return node;
    }

    private String camelKey(String key) {
        if (key == null || !key.contains("_")) {
            return key;
        }
        StringBuilder result = new StringBuilder();
        boolean upperNext = false;
        for (int index = 0; index < key.length(); index++) {
            char current = key.charAt(index);
            if (current == '_') {
                upperNext = true;
                continue;
            }
            result.append(upperNext ? Character.toUpperCase(current) : current);
            upperNext = false;
        }
        return result.toString();
    }

    private PayloadObject toJsonObject(JsonNode node) {
        if (node == null || node.isNull()) {
            return new PayloadObject();
        }
        try {
            return PayloadObject.parse(OBJECT_MAPPER.writeValueAsString(node));
        } catch (Exception ignored) {
            return new PayloadObject();
        }
    }

    private PayloadObject parsePayloadObject(String value) {
        try {
            PayloadObject object = PayloadObject.parse(ContentPayloads.blankDefault(value, "{}"));
            return object == null ? new PayloadObject() : object;
        } catch (Exception ignored) {
            return new PayloadObject();
        }
    }

    private PayloadArray toJsonArray(JsonNode node) {
        if (node == null || node.isNull()) {
            return new PayloadArray();
        }
        try {
            return PayloadArray.parse(OBJECT_MAPPER.writeValueAsString(node));
        } catch (Exception ignored) {
            return new PayloadArray();
        }
    }

    private String nodeText(JsonNode payload, String key) {
        JsonNode value = payload == null ? null : payload.get(key);
        return value == null || value.isNull() ? "" : value.asText("");
    }

    /**
     * 刷新文章质量检测结果。
     *
     * @param user      当前用户
     * @param articleId 文章 ID
     * @param payload   内部请求负载
     * @return 动作响应结果
     */
    OperationResult refreshArticleQuality(UserRefDTO user, Long articleId, PayloadObject payload) {
        WorkspaceArticleResult resolved = resolveWorkspaceArticle(user.userId(), articleId);
        if (resolved.article() == null) {
            return failure(resolved.code());
        }
        PayloadObject options = objectPayload(payload);
        requireAigcCommand(user, options, COMMAND_QUALITY_CHECK);
        return refreshResolvedArticleQuality(user, resolved.article(), options);
    }

    /**
     * 按文章归属刷新文章质量检测结果，不校验当前工作区。
     *
     * @param user      当前用户
     * @param articleId 文章 ID
     * @param payload   内部请求负载
     * @return 动作响应结果
     */
    OperationResult refreshArticleQualityForOwner(UserRefDTO user, Long articleId, PayloadObject payload) {
        return refreshArticleQualityForOwner(user, articleId, objectPayload(payload));
    }

    /**
     * 按文章归属刷新文章质量检测结果，不校验当前工作区。
     *
     * @param user      当前用户
     * @param articleId 文章 ID
     * @param payload   内部请求负载
     * @return 动作响应结果
     */
    OperationResult refreshArticleQualityForOwner(UserRefDTO user, Long articleId, JsonNode payload) {
        TbArticle article = articleId == null ? null : articleMapper.selectById(articleId);
        if (article == null || user == null || !Objects.equals(article.getUserId(), user.userId())) {
            return failure(Code.ARTICLE_NOT_FOUND);
        }
        return refreshResolvedArticleQuality(user, article, objectPayload(payload));
    }

    /**
     * 刷新已校验文章的质量检测结果。
     *
     * @param user    当前用户
     * @param article 文章实体
     * @param payload 请求负载
     * @return 动作响应结果
     */
    private OperationResult refreshResolvedArticleQuality(UserRefDTO user, TbArticle article, PayloadObject payload) {
        ContentBundle content = articleSourceContent(article);
        if (content.body().isBlank()) {
            return failure(Code.CONTENT_BODY_INVALID);
        }
        PayloadObject options = objectPayload(payload);
        PayloadObject quality = enrichQualityWithCasebook(toJsonObject(articleQualityService.evaluateQuality(content.body(), content.contentFormat())), content.body(), content.contentFormat());
        String detectionMode = qualityDetectionMode(article, options);
        String modelRole = "fast".equals(detectionMode) ? TextModelRuntimeService.ROLE_EXECUTOR : TextModelRuntimeService.ROLE_STRATEGY;
        if (!textModelRuntimeService.ready(user, modelRole)) {
            return failure(Code.TEXT_MODEL_CONFIG_INVALID);
        }
        try {
            quality = attachLlmDetectionReport(user, article, content, quality, detectionMode);
        } catch (Exception ex) {
            return failure(Code.AIGC_DETECTION_FAILED);
        }
        article.setQualityJson(ContentPayloads.toJsonString(quality));
        article.setUpdateTime(LocalDateTime.now());
        articleMapper.updateById(article);

        PayloadObject response = new PayloadObject();
        response.put("ok", true);
        response.put("message", "AI 味检测已由大模型完成。");
        response.put("article", articleQualityPayload(article, quality));
        response.put("quality", quality);
        Long commandId = aigcCommandId(options);
        if (commandId != null) {
            response.put("commandId", commandId);
        }
        return operationResult(Code.SUCCESS, response);
    }

    /**
     * 调用大模型生成 AI 味检测报告并合并到质量结果。
     *
     * @param user          当前用户
     * @param article       文章实体
     * @param content       正文内容
     * @param seedQuality   本地种子质量结果
     * @param detectionMode 检测模式
     * @return 合并后的质量结果
     */
    private PayloadObject attachLlmDetectionReport(UserRefDTO user, TbArticle article, ContentBundle content, PayloadObject seedQuality, String detectionMode) {
        String modelRole = "fast".equals(detectionMode) ? TextModelRuntimeService.ROLE_EXECUTOR : TextModelRuntimeService.ROLE_STRATEGY;
        if ("fast".equals(detectionMode)) {
            PayloadObject report = buildFastLlmDetectionReport(user, article, content, seedQuality);
            return applyLlmDetectionReport(seedQuality, report, content.contentFormat(), detectionMode);
        }
        // 深度模式统一执行分块规划、全文总览、逐块诊断和最终校准，保持检测工作流稳定。
        PayloadObject report = buildLongFormLlmDetectionReport(user, article, content, seedQuality);
        return applyLlmDetectionReport(seedQuality, report, content.contentFormat(), detectionMode);
    }

    /**
     * 构造快速模式的大模型 AI 味检测报告。
     *
     * @param user        当前用户
     * @param article     文章实体
     * @param content     正文内容
     * @param seedQuality 本地种子质量结果
     * @return 快速模式检测报告
     */
    private PayloadObject buildFastLlmDetectionReport(UserRefDTO user, TbArticle article, ContentBundle content, PayloadObject seedQuality) {
        return buildFastLlmDetectionReport(user, article, content, seedQuality, null);
    }

    private PayloadObject buildFastLlmDetectionReport(UserRefDTO user, TbArticle article, ContentBundle content, PayloadObject seedQuality, WorkspaceModelCaller caller) {
        String text = reviewText(content.body(), content.contentFormat());
        PayloadArray sourceUnits = longFormPlanningSourceUnits(content, text);
        PayloadObject blockBudget = fastDetectionBlockBudget(text, sourceUnits);
        int maxTokens = fastDetectionMaxTokens(text, blockBudget);
        String raw = invokeDetection(caller,
                user,
                TextModelRuntimeService.ROLE_EXECUTOR,
                reviewPrompt(caller, Template.DIAGNOSIS),
                fastDetectionUserPrompt(article, content, seedQuality, text, sourceUnits, blockBudget),
                0.14,
                maxTokens,
                240
        );
        PayloadObject data = parseModelJson(raw);
        if (caller != null) {
            requireWorkspaceRiskScore(data);
            var blocks = data.array("blocks");
            if (blocks == null || blocks.isEmpty()) throw new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID);
            for (int index = 0; index < blocks.size(); index++) requireWorkspaceBlockDiagnosis(blocks.object(index));
        }
        return normalizeFastLlmDetectionReport(data, seedQuality, content.contentFormat(), text, sourceUnits, blockBudget);
    }

    /**
     * 构造快速模式检测提示词。
     *
     * @param article     文章实体
     * @param content     正文内容
     * @param seedQuality 本地种子质量结果
     * @param text        可见正文
     * @param sourceUnits 来源正文单元
     * @param blockBudget 动态分块预算
     * @return 用户提示词
     */
    private String fastDetectionUserPrompt(TbArticle article, ContentBundle content, PayloadObject seedQuality, String text, PayloadArray sourceUnits, PayloadObject blockBudget) {
        PayloadObject payload = new PayloadObject();
        payload.put("task", "ai_taste_fast_detection_and_rewrite_brief");
        payload.put("instruction", "快速模式：在一次模型调用里完成全文合理分块、总体 AI 味评分、每块风险识别、简版修改指导书和验收项。这是通用客观 AI 检测工具，只依据当前正文判断 AI 率。精度可以低于深度模式，但必须仍由你主观判断，不能按词表硬判。不要改写正文。不要按账号画像、受众偏好或写作人设放宽/加重判断。");
        payload.put("source_format", content.contentFormat());
        payload.put("source_origin", "draft");
        payload.put("article_title", ContentPayloads.valueOrEmpty(article == null ? "" : article.getTitle()));
        payload.put("blocking_rules", AI_TASTE_BLOCKING_RULES);
        payload.put("dynamic_block_budget", blockBudget);
        payload.put("fast_mode_rules", List.of(
                "优先把同标题下同一语义链的短 P 合成少量逻辑块，降低后续改写调用次数。",
                "source_units 使用紧凑字段：i 是 source_unit_indexes 要引用的原文单元序号，sample 只是定位片段；完整正文以上方 full_text_reference 为准。",
                "建议输出 " + blockBudget.intValue("suggested_min_blocks") + " 到 " + blockBudget.intValue("max_blocks") + " 个 blocks；不要为了省输出把长文硬压粗分。",
                "短 P 可以合并；单个长 P 若内部论点/事实组/转折过多，必须拆成连续片段。",
                "低风险块只给一句目标，不展开长处方；中高风险块必须给可执行动作。",
                "每个 high/medium 块最多 2 条 rewrite_actions；每条 action 必须短，但要能直接执行。",
                "只返回紧凑 JSON；不要 Markdown，不要代码块，不要解释，不要输出原文大段摘录。"
        ));
        payload.put("full_text_reference", ContentPayloads.valueOrEmpty(text).strip());
        payload.put("source_units", fastDetectionUnits(sourceUnits));
        PayloadObject casebook = new PayloadObject();
        casebook.put("instruction", "案例库只是识别和改法参照；你要结合上下文判断是否真的构成 AI 味。");
        casebook.put("casebook", fastCasebookBrief(seedQuality == null ? null : seedQuality.array("casebook_cases"), 6));
        payload.put("casebook_reference_only", casebook);
        payload.put("output_schema", fastDetectionOutputSchema());
        return ContentPayloads.toJsonString(payload);
    }

    /**
     * 构造快速模式输出结构说明。
     *
     * @return 输出结构说明
     */
    private PayloadObject fastDetectionOutputSchema() {
        PayloadObject schema = new PayloadObject();
        schema.put("overall_ai_risk", "0-100 integer");
        schema.put("risk_summary", "120字内全文 AI 味总结");
        schema.put("distribution", PayloadObject.of("human", "percent", "suspect", "percent", "ai", "percent"));
        schema.put("global_rewrite_guide", List.of("最多5条全文统一改写纲领"));
        schema.put("do_not", List.of("最多5条全局禁止事项"));
        PayloadObject action = new PayloadObject();
        action.put("issue", "问题");
        action.put("action", "具体怎么改");
        action.put("acceptance", "改后怎么验收");
        PayloadObject block = new PayloadObject();
        block.put("block_id", "planned_block_001");
        block.put("source_unit_indexes", List.of(1, 2));
        block.put("heading", "所属标题，可为空");
        block.put("role", "lead|section|data|list|quote|closing");
        block.put("rewrite_granularity", "merge_units|single_unit|split_long_unit");
        block.put("estimated_chars", "integer");
        block.put("planning_reason", "40字内为什么这样分块");
        block.put("diagnosis_focus", "40字内该块重点看什么 AI 味");
        block.put("selected_text", "仅拆分单个长 P 时填写短定位片段；否则空");
        block.put("risk_level", "high|medium|low|protect");
        block.put("risk_labels", List.of("最多3个中文问题标签；不要输出英文 case_id 或 snake_case"));
        block.put("detector_features", List.of("最多3个检测器会抓住的证据"));
        block.put("why_ai_like", "80字内为什么像 AI");
        block.put("rewrite_priority", "1-5 integer");
        block.put("rewrite_goal", "80字内改写目标；低风险块一句话即可");
        block.put("rewrite_actions", List.of(action));
        schema.put("blocks", List.of(block));
        return schema;
    }

    /**
     * 构造快速模式紧凑来源正文单元。
     *
     * @param sourceUnits 来源正文单元
     * @return 紧凑来源正文单元
     */
    private PayloadArray fastDetectionUnits(PayloadArray sourceUnits) {
        PayloadArray units = new PayloadArray();
        for (int i = 0; sourceUnits != null && i < sourceUnits.size(); i++) {
            PayloadObject source = sourceUnits.object(i);
            String text = ContentPayloads.valueOrEmpty(source == null ? "" : source.get("text")).strip();
            if (text.isBlank()) {
                continue;
            }
            PayloadObject item = new PayloadObject();
            item.put("i", intValue(source.get("source_index"), i + 1));
            item.put("tag", ContentPayloads.blankDefault(source.get("tag"), "p"));
            item.put("heading", clipText(source.get("heading"), 60));
            item.put("chars", intValue(source.get("char_count"), compactText(text).length()));
            item.put("sample", clipText(text.replaceAll("\\s+", " "), 60));
            units.add(item);
        }
        return units;
    }

    /**
     * 构造快速模式案例库摘要。
     *
     * @param cases 命中案例
     * @param limit 最大数量
     * @return 案例库摘要
     */
    private PayloadArray fastCasebookBrief(PayloadArray cases, int limit) {
        PayloadArray result = new PayloadArray();
        for (int i = 0; cases != null && i < cases.size() && result.size() < Math.max(1, limit); i++) {
            PayloadObject source = cases.object(i);
            if (source == null) {
                continue;
            }
            PayloadObject item = new PayloadObject();
            item.put("case_id", ContentPayloads.valueOrEmpty(source.get("case_id")));
            item.put("label", clipText(source.get("label"), 80));
            item.put("problem", clipText(source.get("problem"), 160));
            item.put("repair", clipText(firstNotBlank(source.get("repair"), source.get("action"), source.get("fix")), 180));
            result.add(item);
        }
        return result;
    }

    /**
     * 构造大模型检测使用的结构化案例库参照。
     *
     * @param matchedCases       当前正文命中的案例
     * @param matchedLimit       命中案例最大数量
     * @param includeFullCatalog 是否携带完整风险目录
     * @return 结构化案例库参照
     */
    private PayloadObject aigcCasebookReferencePayload(PayloadArray matchedCases, int matchedLimit, boolean includeFullCatalog) {
        PayloadObject payload = new PayloadObject();
        payload.put("instruction", "案例库是识别和修改指导书的参照，不是本地评分结果。先按完整风险目录理解全部 AI 味类型，再结合当前正文主观判断是否命中；本地命中案例只是重点提醒，不能限制你的判断范围。");
        payload.put("matched_cases", fastCasebookBrief(matchedCases, matchedLimit));
        if (includeFullCatalog) {
            payload.put("full_risk_catalog", aigcCasebookCatalog(null, true));
        }
        return payload;
    }

    /**
     * 构造完整风险目录。
     *
     * @param limit           最大数量；为空表示完整目录
     * @param includeExamples 是否携带示例句
     * @return 风险目录
     */
    private PayloadArray aigcCasebookCatalog(Integer limit, boolean includeExamples) {
        PayloadArray catalog = new PayloadArray();
        int max = limit == null ? articleRewriteCasebookService.entries().size() : Math.max(0, limit);
        for (ArticleRewriteCasebook.Entry entry : articleRewriteCasebookService.entries()) {
            if (catalog.size() >= max) {
                break;
            }
            PayloadObject item = new PayloadObject();
            item.put("case_id", entry.caseId());
            item.put("label", entry.label());
            item.put("problem", clipText(entry.problem(), 320));
            item.put("repair", clipText(entry.repair(), 360));
            if (includeExamples) {
                item.put("bad_example", clipText(entry.badExample(), 220));
                item.put("better_example", clipText(entry.betterExample(), 260));
            }
            catalog.add(item);
        }
        return catalog;
    }

    /**
     * 构造降 AI 修订使用的案例库处方文本；不提供示例句，避免模型套用。
     *
     * @param cases 命中案例
     * @param limit 最大数量
     * @return 案例库处方文本
     */
    private String rewriteCasebookPrompt(PayloadArray cases, int limit) {
        PayloadArray selected = limitedArray(safeArray(cases), Math.max(1, limit));
        if (selected.isEmpty()) {
            selected = new PayloadArray();
            for (int i = 0; i < Math.min(4, articleRewriteCasebookService.entries().size()); i++) {
                ArticleRewriteCasebook.Entry entry = articleRewriteCasebookService.entries().get(i);
                PayloadObject item = new PayloadObject();
                item.put("label", entry.label());
                item.put("problem", entry.problem());
                item.put("repair", entry.repair());
                selected.add(item);
            }
        }
        List<String> lines = new ArrayList<>();
        lines.add("AI 高频痕迹修订案例库（只按“问题 -> 怎么改”执行；这里不提供示例句，避免把负面句式带进正文）：");
        for (int i = 0; i < selected.size(); i++) {
            PayloadObject item = selected.object(i);
            if (item == null) {
                continue;
            }
            String label = ContentPayloads.blankDefault(item.get("label"), "未命名问题");
            String matches = casebookMatchesText(item);
            lines.add("- " + label + (matches.isBlank() ? "" : "；命中：" + matches));
            lines.add("  问题：" + ContentPayloads.valueOrEmpty(item.get("problem")));
            lines.add("  怎么改：" + ContentPayloads.valueOrEmpty(firstNotBlank(item.get("repair"), item.get("action"), item.get("fix"))));
        }
        lines.add("执行原则：只学习修订方向，必须贴当前原文事实和语气；不要套用案例库或诊断里的任何示例句式。");
        return String.join("\n", lines);
    }

    /**
     * 汇总质量报告和审阅报告中的案例库命中。
     *
     * @param quality 质量报告
     * @param review  审阅报告
     * @param limit   最大数量
     * @return 去重后的案例库命中
     */
    private PayloadArray rewriteCasebookCases(PayloadObject quality, PayloadObject review, int limit) {
        PayloadArray merged = new PayloadArray();
        appendCasebookCases(merged, quality == null ? null : quality.array("casebook_cases"), limit);
        appendCasebookCases(merged, review == null ? null : review.array("casebook_cases"), limit);
        PayloadObject rewriteReport = review == null ? null : review.object("rewrite_report");
        appendCasebookCases(merged, rewriteReport == null ? null : rewriteReport.array("casebook_cases"), limit);
        PayloadArray blocks = rewriteReport == null ? null : rewriteReport.array("blocks");
        for (int i = 0; blocks != null && i < blocks.size() && merged.size() < Math.max(1, limit); i++) {
            PayloadObject block = blocks.object(i);
            appendCasebookCases(merged, block == null ? null : block.array("casebook_cases"), limit);
        }
        return merged;
    }

    /**
     * 追加案例库命中并按 case_id/label 去重。
     *
     * @param target 目标数组
     * @param source 来源数组
     * @param limit  最大数量
     */
    private void appendCasebookCases(PayloadArray target, PayloadArray source, int limit) {
        if (target == null || source == null) {
            return;
        }
        int max = Math.max(1, limit);
        for (int i = 0; i < source.size() && target.size() < max; i++) {
            PayloadObject item = source.object(i);
            if (item == null || hasCasebookCase(target, item)) {
                continue;
            }
            target.add(item);
        }
    }

    /**
     * 判断目标数组是否已包含同一案例。
     *
     * @param target 目标数组
     * @param item   待判断案例
     * @return 是否已存在
     */
    private boolean hasCasebookCase(PayloadArray target, PayloadObject item) {
        String caseId = ContentPayloads.valueOrEmpty(item.get("case_id"));
        String label = ContentPayloads.valueOrEmpty(item.get("label"));
        for (int i = 0; target != null && i < target.size(); i++) {
            PayloadObject existing = target.object(i);
            if (existing == null) {
                continue;
            }
            String existingCaseId = ContentPayloads.valueOrEmpty(existing.get("case_id"));
            String existingLabel = ContentPayloads.valueOrEmpty(existing.get("label"));
            if (!caseId.isBlank() && caseId.equals(existingCaseId)) {
                return true;
            }
            if (caseId.isBlank() && !label.isBlank() && label.equals(existingLabel)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 构造案例命中展示文本。
     *
     * @param item 案例对象
     * @return 命中文本
     */
    private String casebookMatchesText(PayloadObject item) {
        Object matches = item == null ? null : item.get("matches");
        if (matches instanceof PayloadArray values) {
            List<String> parts = new ArrayList<>();
            for (Object value : values) {
                String text = ContentPayloads.valueOrEmpty(value);
                if (!text.isBlank()) {
                    parts.add(text);
                }
            }
            return String.join("、", parts);
        }
        return ContentPayloads.valueOrEmpty(firstNotBlank(matches, item == null ? null : item.get("matched")));
    }

    /**
     * 构造快速模式动态分块预算。
     *
     * @param text        可见正文
     * @param sourceUnits 来源正文单元
     * @return 动态分块预算
     */
    private PayloadObject fastDetectionBlockBudget(String text, PayloadArray sourceUnits) {
        int compactChars = compactText(text).length();
        int unitCount = 0;
        int longUnitCount = 0;
        for (int i = 0; sourceUnits != null && i < sourceUnits.size(); i++) {
            PayloadObject unit = sourceUnits.object(i);
            String unitText = ContentPayloads.valueOrEmpty(unit == null ? "" : unit.get("text")).strip();
            if (unitText.isBlank()) {
                continue;
            }
            unitCount++;
            int chars = intValue(unit.get("char_count"), compactText(unitText).length());
            if (chars >= 1200) {
                longUnitCount++;
            }
        }
        int maxBlocks;
        if (compactChars <= 1600) {
            maxBlocks = 8;
        } else if (compactChars <= 4000) {
            maxBlocks = 14;
        } else if (compactChars <= 8000) {
            maxBlocks = 20;
        } else if (compactChars <= 16000) {
            maxBlocks = 28;
        } else if (compactChars <= 32000) {
            maxBlocks = 40;
        } else {
            maxBlocks = 56;
        }
        maxBlocks = Math.max(4, Math.min(56, maxBlocks + Math.min(longUnitCount, 6)));
        int suggestedMin = Math.max(2, Math.min(maxBlocks, Math.max(3, compactChars / 1200 + 1)));
        if (unitCount > 0 && compactChars <= 4000) {
            suggestedMin = Math.min(maxBlocks, Math.max(suggestedMin, Math.min(unitCount, 4)));
        }
        PayloadObject result = new PayloadObject();
        result.put("compact_chars", compactChars);
        result.put("source_unit_count", unitCount);
        result.put("suggested_min_blocks", suggestedMin);
        result.put("max_blocks", maxBlocks);
        result.put("target_block_chars_min", 450);
        result.put("target_block_chars_max", 950);
        return result;
    }

    /**
     * 计算快速模式模型最大输出 token。
     *
     * @param text        可见正文
     * @param blockBudget 动态分块预算
     * @return 最大输出 token
     */
    private int fastDetectionMaxTokens(String text, PayloadObject blockBudget) {
        int compactChars = intValue(blockBudget == null ? null : blockBudget.get("compact_chars"), compactText(text).length());
        int maxBlocks = intValue(blockBudget == null ? null : blockBudget.get("max_blocks"), 10);
        return Math.min(20000, Math.max(5200, maxBlocks * 620 + Math.min(5200, compactChars / 2)));
    }

    /**
     * 归一化快速模式模型返回报告。
     *
     * @param data         模型原始返回
     * @param seedQuality  本地种子质量结果
     * @param sourceFormat 正文格式
     * @param text         可见正文
     * @param sourceUnits  来源正文单元
     * @param blockBudget  动态分块预算
     * @return 快速模式检测报告
     */
    private PayloadObject normalizeFastLlmDetectionReport(PayloadObject data, PayloadObject seedQuality, String sourceFormat, String text, PayloadArray sourceUnits, PayloadObject blockBudget) {
        PayloadArray plannedBlocks = normalizeLongFormModelPlannedBlocks(
                data == null ? null : data.array("blocks"),
                text,
                sourceUnits,
                sourceFormat,
                intValue(blockBudget == null ? null : blockBudget.get("max_blocks"), 10)
        );
        if (plannedBlocks.isEmpty()) {
            throw new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID);
        }
        PayloadArray rawBlocks = data == null || data.array("blocks") == null ? new PayloadArray() : data.array("blocks");
        PayloadArray blockDiagnoses = new PayloadArray();
        for (int i = 0; i < plannedBlocks.size(); i++) {
            PayloadObject planned = plannedBlocks.object(i);
            PayloadObject raw = fastRawBlockForPlanned(rawBlocks, planned, i + 1);
            blockDiagnoses.add(normalizeLongFormBlockDiagnosis(raw, planned, i + 1, plannedBlocks.size()));
        }
        PayloadObject diagnosis = new PayloadObject();
        diagnosis.put("overall_ai_risk", intValue(firstNonEmptyValue(data == null ? null : data.get("overall_ai_risk"), data == null ? null : data.get("score")), fastFallbackOverallAiRisk(blockDiagnoses)));
        diagnosis.put("risk_summary", clipText(firstNotBlank(data == null ? null : data.get("risk_summary"), data == null ? null : data.get("overview_summary")), 700));
        PayloadObject distribution = data == null ? null : data.object("distribution");
        diagnosis.put("distribution", distribution == null || distribution.isEmpty() ? fastFallbackDistribution(blockDiagnoses) : distribution);
        diagnosis.put("detector_simulation", data == null || data.object("detector_simulation") == null ? new PayloadObject() : data.object("detector_simulation"));
        diagnosis.put("casebook_risk_basis", limitedArray(jsonArrayValue(data == null ? null : data.get("casebook_risk_basis")), 10));
        diagnosis.put("global_rewrite_guide", normalizeTextArray(jsonArrayValue(data == null ? null : data.get("global_rewrite_guide")), 12));
        if (diagnosis.array("global_rewrite_guide").isEmpty()) {
            diagnosis.put("global_rewrite_guide", PayloadArray.of("快速模式只处理中高风险块：优先消除检测器会抓的句首、转场、解释链和段尾证据。"));
        }
        diagnosis.put("do_not", normalizeTextArray(jsonArrayValue(data == null ? null : data.get("do_not")), 10));
        diagnosis.put("acceptance_checks", data == null || data.array("acceptance_checks") == null ? new PayloadArray() : data.array("acceptance_checks"));

        PayloadObject report = new PayloadObject(seedQuality == null ? new PayloadObject() : seedQuality);
        report.put("profile", LLM_FAST_DIAGNOSIS_PROFILE);
        report.put("source_format", ContentPayloads.blankDefault(sourceFormat, "markdown"));
        report.put("diagnosis_source", "llm_primary");
        report.put("detection_mode", "fast");
        report.put("rewrite_plan_version", "llm_fast_detection_and_rewrite_brief_v1");
        report.put("llm_diagnosis", diagnosis);
        report.put("blocks", blockDiagnoses);
        report.put("high_risk_block_ids", fastHighRiskBlockIds(blockDiagnoses));
        report.put("fix_actions", globalLlmFixActions(diagnosis));
        report.put("acceptance_checks", diagnosis.array("acceptance_checks").isEmpty()
                ? acceptanceChecksFromActions(report.array("fix_actions"), "llm_fast_global")
                : diagnosis.array("acceptance_checks"));
        report.put("problems", normalizeTextArray(jsonArrayValue(firstNonEmptyValue(data == null ? null : data.get("risk_labels"), diagnosis.get("risk_summary"))), 8));
        report.put("global_rewrite_guide", globalRewriteGuide(diagnosis));
        report.put("diagnosis_pipeline", fastDiagnosisPipeline(plannedBlocks.size(), blockDiagnoses.size()));
        report.put("stage_contract", fastStageContract());
        return report;
    }

    /**
     * 匹配快速模式规划块对应的模型原始块。
     *
     * @param rawBlocks 原始块列表
     * @param planned   规划块
     * @param index     当前序号
     * @return 模型原始块
     */
    private PayloadObject fastRawBlockForPlanned(PayloadArray rawBlocks, PayloadObject planned, int index) {
        String blockId = ContentPayloads.valueOrEmpty(planned == null ? "" : planned.get("block_id"));
        for (int i = 0; rawBlocks != null && i < rawBlocks.size(); i++) {
            PayloadObject raw = rawBlocks.object(i);
            if (raw != null && !blockId.isBlank() && blockId.equals(ContentPayloads.valueOrEmpty(raw.get("block_id")))) {
                return raw;
            }
        }
        if (rawBlocks != null && index - 1 >= 0 && index - 1 < rawBlocks.size()) {
            PayloadObject raw = rawBlocks.object(index - 1);
            if (raw != null && !sourceIndexesFromTarget(raw).isEmpty()) {
                return raw;
            }
        }
        PayloadObject fallback = new PayloadObject();
        fallback.put("risk_level", "low");
        fallback.put("risk_labels", new PayloadArray());
        fallback.put("detector_features", new PayloadArray());
        fallback.put("why_ai_like", "");
        fallback.put("rewrite_goal", "低风险块保持原意和结构，不主动重写。");
        fallback.put("rewrite_actions", new PayloadArray());
        return fallback;
    }

    /**
     * 根据块级诊断推断全文 AI 味风险。
     *
     * @param blocks 块级诊断
     * @return 全文风险分
     */
    private int fastFallbackOverallAiRisk(PayloadArray blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (int i = 0; i < blocks.size(); i++) {
            total += switch (fastBlockRiskLevel(blocks.object(i))) {
                case "high" -> 86;
                case "medium" -> 58;
                case "protect" -> 10;
                default -> 28;
            };
        }
        return Math.round(total * 1.0f / blocks.size());
    }

    /**
     * 根据块级诊断推断风险分布。
     *
     * @param blocks 块级诊断
     * @return 风险分布
     */
    private PayloadObject fastFallbackDistribution(PayloadArray blocks) {
        int human = 0;
        int suspect = 0;
        int ai = 0;
        for (int i = 0; blocks != null && i < blocks.size(); i++) {
            String level = fastBlockRiskLevel(blocks.object(i));
            if ("high".equals(level)) {
                ai++;
            } else if ("medium".equals(level)) {
                suspect++;
            } else {
                human++;
            }
        }
        int total = Math.max(1, human + suspect + ai);
        PayloadObject result = new PayloadObject();
        result.put("human", roundDouble(human * 100.0 / total));
        result.put("suspect", roundDouble(suspect * 100.0 / total));
        result.put("ai", roundDouble(ai * 100.0 / total));
        return result;
    }

    /**
     * 读取快速模式块风险等级。
     *
     * @param block 块级诊断
     * @return 风险等级
     */
    private String fastBlockRiskLevel(PayloadObject block) {
        PayloadObject diagnosis = block == null ? null : block.object("llm_diagnosis");
        return normalizeLlmRiskLevel(firstNotBlank(
                diagnosis == null ? "" : diagnosis.get("risk_level"),
                block == null ? "" : block.get("risk_level")
        ));
    }

    /**
     * 收集快速模式中高风险块 ID。
     *
     * @param blocks 块级诊断
     * @return 中高风险块 ID
     */
    private PayloadArray fastHighRiskBlockIds(PayloadArray blocks) {
        PayloadArray ids = new PayloadArray();
        for (int i = 0; blocks != null && i < blocks.size(); i++) {
            PayloadObject block = blocks.object(i);
            String level = fastBlockRiskLevel(block);
            String blockId = ContentPayloads.valueOrEmpty(block == null ? "" : block.get("block_id"));
            if (Set.of("high", "medium").contains(level) && !blockId.isBlank() && !ids.contains(blockId)) {
                ids.add(blockId);
            }
        }
        return ids;
    }

    /**
     * 构造快速模式诊断流程元数据。
     *
     * @param plannedBlockCount   规划块数量
     * @param diagnosedBlockCount 诊断块数量
     * @return 诊断流程元数据
     */
    private PayloadObject fastDiagnosisPipeline(int plannedBlockCount, int diagnosedBlockCount) {
        PayloadObject pipeline = new PayloadObject();
        pipeline.put("profile", LLM_FAST_DIAGNOSIS_PROFILE);
        pipeline.put("mode", "fast");
        pipeline.put("model_call_count", 1);
        pipeline.put("fast_detection_calls", 1);
        pipeline.put("block_planning_calls", 0);
        pipeline.put("overview_calls", 0);
        pipeline.put("block_calls", 0);
        pipeline.put("calibration_calls", 0);
        pipeline.put("planned_block_count", plannedBlockCount);
        pipeline.put("diagnosed_block_count", diagnosedBlockCount);
        pipeline.put("strategy", "single_call_fast_blocking_scoring_and_rewrite_brief");
        return pipeline;
    }

    /**
     * 构造快速模式阶段约束。
     *
     * @return 阶段约束
     */
    private PayloadObject fastStageContract() {
        PayloadObject contract = new PayloadObject();
        contract.put("diagnosis_stage", "快速模式由一次大模型调用完成全文分块、评分、块级识别和简版修改指导书。");
        contract.put("rewrite_stage", "快速降低用一次批量调用执行检测输出物；整体风险偏高时可扩大到全检测块，减少复测和返工调用。");
        contract.put("local_rules", "本地不做 AI 味主观判断，只做原文结构抽取、事实格式、空输出和无变化护栏。");
        return contract;
    }

    /**
     * 构造大模型 AI 味检测系统提示词。
     *
     * @return 系统提示词
     */


    /**
     * 构造大模型 AI 味检测用户提示词。
     *
     * @param article       文章实体
     * @param content       正文内容
     * @param seedQuality   本地种子质量结果
     * @param detectionMode 检测模式
     * @return 用户提示词
     */
    private String llmDetectionUserPrompt(TbArticle article, ContentBundle content, PayloadObject seedQuality, String detectionMode) {
        String text = reviewText(content.body(), content.contentFormat());
        return """
                检测任务：对这篇公众号正文做客观 AI 味检测，只输出 JSON 诊断报告。

                文章信息：
                - 标题：%s
                - 正文格式：%s
                - 检测模式：%s

                本地种子信号只供参考，不能替代你的主观判断：
                %s

                AI 味案例库参照：
                %s

                请严格返回下面 JSON 结构：
                {
                  "profile": "structured_ai_taste_diagnosis_for_rewrite_v2",
                  "diagnosis_source": "llm_primary",
                  "detection_mode": "%s",
                    "llm_diagnosis": {
                      "overall_ai_risk": 0到100的数字,
                      "risk_summary": "120字内全文AI味总结",
                      "risk_labels": ["风险标签"],
                      "distribution": {"human": 0到100, "suspect": 0到100, "ai": 0到100},
                      "casebook_risk_basis": [{"case_id":"案例ID可为空","label":"风险点","why_relevant":"为什么本篇相关","rewrite_direction":"对应修改方向"}],
                      "global_rewrite_guide": ["全局修改指导"],
                      "do_not": ["不能做的事"]
                    },
                  "blocks": [
                    {
                      "block_id": "block_001",
                      "heading": "块标题或位置",
                      "excerpt": "原文短摘录",
                      "llm_diagnosis": {
                        "risk_level": "high/medium/low/protect",
                        "risk_labels": ["风险标签"],
                        "why_ai_like": "为什么像AI或为什么应保护"
                      },
                      "revision_directive": "可执行修改指导书"
                    }
                  ],
                  "high_risk_block_ids": ["block_001"]
                }

                待检测正文：
                %s
                """.formatted(
                ContentPayloads.valueOrEmpty(article.getTitle()),
                content.contentFormat(),
                detectionMode,
                PayloadObject.toJSONString(seedQuality == null ? new PayloadObject() : seedQuality),
                PayloadObject.toJSONString(aigcCasebookReferencePayload(seedQuality == null ? null : seedQuality.array("casebook_cases"), 12, true)),
                detectionMode,
                clipPreserveEdges(text, detectionPromptBodyLimit(detectionMode))
        ).strip();
    }

    /**
     * 判断是否使用长文深度诊断链路。
     *
     * @param content       正文内容
     * @param detectionMode 检测模式
     * @return 需要使用长文深度诊断时返回 true
     */
    private boolean shouldUseLongFormDeepDetection(ContentBundle content, String detectionMode) {
        if (!"deep".equals(ContentPayloads.text(detectionMode))) {
            return false;
        }
        String text = reviewText(content.body(), content.contentFormat());
        return compactText(text).length() >= LONG_FORM_DEEP_DETECTION_CHAR_THRESHOLD;
    }

    /**
     * 构造长文深度诊断报告。
     *
     * @param user        当前用户
     * @param article     文章实体
     * @param content     正文内容
     * @param seedQuality 本地种子质量结果
     * @return 长文诊断报告
     */
    private PayloadObject buildLongFormLlmDetectionReport(UserRefDTO user, TbArticle article, ContentBundle content, PayloadObject seedQuality) {
        return buildLongFormLlmDetectionReport(user, article, content, seedQuality, null);
    }

    private PayloadObject buildLongFormLlmDetectionReport(UserRefDTO user, TbArticle article, ContentBundle content, PayloadObject seedQuality, WorkspaceModelCaller caller) {
        String text = reviewText(content.body(), content.contentFormat());
        LongFormPlanningResult planningResult = buildLongFormPlanning(user, article, content, seedQuality, text, caller);
        PayloadObject planning = toJsonObject(planningResult.planning());
        PayloadArray plannedBlocks = toJsonArray(planningResult.blocks());
        if (plannedBlocks.isEmpty()) {
            throw new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID);
        }
        LongFormJsonStageResult overviewResult = invokeLongFormJsonStage(
                user,
                longFormOverviewUserPrompt(article, content, seedQuality, text, plannedBlocks),
                0.16,
                8000,
                "long_form_ai_taste_overview", caller
        );
        PayloadObject overview = toJsonObject(overviewResult.data());
        PayloadArray blockDiagnoses = new PayloadArray();
        int modelCallCount = (planningResult.modelCalled() ? 1 : 0) + overviewResult.callCount();
        int retryCalls = 0;
        int retrySuccessCount = 0;
        for (int i = 0; i < plannedBlocks.size(); i++) {
            PayloadObject plannedBlock = plannedBlocks.object(i);
            String diagnosisPrompt = longFormBlockDiagnosisUserPrompt(article, content, overview, plannedBlocks, plannedBlock, i + 1);
            String rawBlockDiagnosis = invokeLongFormBlockDiagnosis(user, diagnosisPrompt, false, caller);
            modelCallCount++;
            PayloadObject rawDiagnosis;
            try {
                rawDiagnosis = parseModelJson(rawBlockDiagnosis);
            } catch (RuntimeException ex) {
                retryCalls++;
                String rawRetryDiagnosis = invokeLongFormBlockDiagnosis(user, longFormBlockDiagnosisRetryPrompt(diagnosisPrompt), true, caller);
                modelCallCount++;
                try {
                    rawDiagnosis = parseModelJson(rawRetryDiagnosis);
                    retrySuccessCount++;
                } catch (RuntimeException retryEx) {
                    if (caller != null) throw retryEx;
                    rawDiagnosis = fallbackLongFormBlockDiagnosis(plannedBlock, i + 1, plannedBlocks.size(), retryEx);
                }
            }
            if (caller != null) requireWorkspaceBlockDiagnosis(rawDiagnosis);
            blockDiagnoses.add(normalizeLongFormBlockDiagnosis(rawDiagnosis, plannedBlock, i + 1, plannedBlocks.size()));
        }
        LongFormJsonStageResult calibrationResult = invokeLongFormJsonStage(
                user,
                longFormCalibrationUserPrompt(content, overview, blockDiagnoses),
                0.12,
                8000,
                "long_form_ai_taste_final_calibration", caller
        );
        PayloadObject calibration = toJsonObject(calibrationResult.data());
        if (caller != null) requireWorkspaceRiskScore(calibration);
        modelCallCount += calibrationResult.callCount();
        return mergeLongFormDetectionReport(
                content.contentFormat(),
                planning,
                overview,
                blockDiagnoses,
                calibration,
                modelCallCount,
                retryCalls,
                retrySuccessCount,
                overviewResult,
                calibrationResult
        );
    }

    /**
     * 调用长文 JSON 阶段模型，并在 JSON 解析失败时低温重试一次。
     *
     * @param user        当前用户
     * @param prompt      用户提示词
     * @param temperature 首次调用温度
     * @param maxTokens   最大输出 token
     * @param stageName   阶段名称
     * @return JSON 阶段结果
     */
    private LongFormJsonStageResult invokeLongFormJsonStage(UserRefDTO user, String prompt, double temperature, int maxTokens, String stageName, WorkspaceModelCaller caller) {
        String raw = invokeDetection(caller,
                user,
                TextModelRuntimeService.ROLE_STRATEGY,
                reviewPrompt(caller, Template.DIAGNOSIS),
                prompt,
                temperature,
                maxTokens,
                240
        );
        try {
            return new LongFormJsonStageResult(toJsonNode(parseModelJson(raw)), 1, 0, 0);
        } catch (RuntimeException firstEx) {
            String retryRaw = invokeDetection(caller,
                    user,
                    TextModelRuntimeService.ROLE_STRATEGY,
                    reviewPrompt(caller, Template.DIAGNOSIS),
                    longFormJsonStageRetryPrompt(prompt, stageName),
                    Math.min(0.10, Math.max(0.05, temperature)),
                    maxTokens,
                    240
            );
            try {
                return new LongFormJsonStageResult(toJsonNode(parseModelJson(retryRaw)), 2, 1, 1);
            } catch (RuntimeException retryEx) {
                throw new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID, retryEx);
            }
        }
    }

    /**
     * 构造长文 JSON 阶段重试提示词。
     *
     * @param originalPrompt 首次提示词
     * @param stageName      阶段名称
     * @return 重试提示词
     */
    private String longFormJsonStageRetryPrompt(String originalPrompt, String stageName) {
        return originalPrompt + "\n\n重试要求：上一次 " + stageName + " 输出不是有效 JSON。请严格按 schema 只返回一个 JSON object，不要 Markdown，不要代码块，不要解释。";
    }

    /**
     * 构造长文分块规划，模型规划不可用时按正文顺序兜底切块。
     *
     * @param user        当前用户
     * @param article     文章实体
     * @param content     正文内容
     * @param seedQuality 本地种子质量结果
     * @param text        可见正文
     * @return 分块规划结果
     */
    private LongFormPlanningResult buildLongFormPlanning(UserRefDTO user, TbArticle article, ContentBundle content, PayloadObject seedQuality, String text, WorkspaceModelCaller caller) {
        PayloadObject planning = new PayloadObject();
        PayloadArray plannedBlocks = new PayloadArray();
        String planningError = "";
        boolean modelCalled = false;
        PayloadArray sourceUnits = longFormPlanningSourceUnits(content, text);
        try {
            modelCalled = true;
            String rawPlanning = invokeDetection(caller,
                    user,
                    TextModelRuntimeService.ROLE_STRATEGY,
                    reviewPrompt(caller, Template.DIAGNOSIS),
                    longFormBlockPlanningUserPrompt(article, content, text, sourceUnits),
                    0.12,
                    12000,
                    240
            );
            planning = parseModelJson(rawPlanning);
            plannedBlocks = normalizeLongFormModelPlannedBlocks(planning.array("blocks"), text, sourceUnits, content.contentFormat());
        } catch (Exception ex) {
            if (caller != null) throw ex instanceof RuntimeException runtime ? runtime : new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID);
            planningError = ex.getClass().getSimpleName() + ": " + clipText(ex.getMessage(), 180);
            planning = new PayloadObject();
        }
        if (!plannedBlocks.isEmpty()) {
            planning.put("block_planning_source", "llm_primary");
            return new LongFormPlanningResult(toJsonNode(planning), toJsonNode(plannedBlocks), true, modelCalled);
        }
        plannedBlocks = fallbackLongFormPlannedBlocks(content.body(), text, content.contentFormat());
        planning.put("block_planning_source", longFormFallbackPlanningSource(plannedBlocks));
        planning.put("block_planning_error", planningError);
        planning.put("block_planning_summary", "按正文顺序切分为稳定诊断块。");
        planning.put("block_planning_coverage_note", "模型分块不可用时使用正文语义块或顺序切块，后续仍由模型执行总览、逐块诊断和校准。");
        planning.put("blocks", plannedBlocks);
        return new LongFormPlanningResult(toJsonNode(planning), toJsonNode(plannedBlocks), false, modelCalled);
    }

    /**
     * 调用长文单块诊断模型。
     *
     * @param user   当前用户
     * @param prompt 用户提示词
     * @param retry  是否重试调用
     * @return 模型原始响应
     */
    private String invokeLongFormBlockDiagnosis(UserRefDTO user, String prompt, boolean retry, WorkspaceModelCaller caller) {
        return invokeDetection(caller,
                user,
                TextModelRuntimeService.ROLE_STRATEGY,
                reviewPrompt(caller, Template.DIAGNOSIS),
                prompt,
                retry ? 0.12 : 0.18,
                5000,
                240
        );
    }

    /**
     * 构造长文单块诊断重试提示词。
     *
     * @param originalPrompt 首次提示词
     * @return 重试提示词
     */
    private String longFormBlockDiagnosisRetryPrompt(String originalPrompt) {
        return originalPrompt + "\n\n重试要求：上一次输出不是有效 JSON。请严格按 schema 只返回一个 JSON object，不要 Markdown，不要代码块，不要解释。";
    }

    /**
     * 构造长文单块诊断解析失败时的保守诊断。
     *
     * @param plannedBlock 规划块
     * @param index        块序号
     * @param total        块总数
     * @param ex           解析异常
     * @return 保守块级诊断
     */
    private PayloadObject fallbackLongFormBlockDiagnosis(PayloadObject plannedBlock, int index, int total, Exception ex) {
        PayloadObject raw = new PayloadObject();
        String blockId = ContentPayloads.blankDefault(plannedBlock == null ? "" : plannedBlock.get("block_id"), "block_%03d".formatted(index));
        String focus = firstNotBlank(plannedBlock == null ? "" : plannedBlock.get("diagnosis_focus"), plannedBlock == null ? "" : plannedBlock.get("planning_reason"));
        String reason = ContentPayloads.blankDefault(focus, "当前逻辑块需要保守复核，避免保留模板化推进、解释链和段尾收束。");
        raw.put("block_id", blockId);
        raw.put("risk_level", "medium");
        raw.put("risk_labels", PayloadArray.of("逻辑块推进过顺", "段尾收束偏完整"));
        raw.put("detector_features", PayloadArray.of(clipText(reason, 160)));
        raw.put("why_ai_like", reason);
        raw.put("evidence", PayloadArray.of(clipText(firstNotBlank(plannedBlock == null ? "" : plannedBlock.get("excerpt"), plannedBlock == null ? "" : plannedBlock.get("source_text")), 120)));
        raw.put("target_after_rewrite", "low");
        raw.put("rewrite_priority", Math.max(2, total - index + 1));
        raw.put("rewrite_goal", "按规划块边界重排当前块的句首、转场、解释链和段尾，保留事实边界。");
        PayloadArray actions = new PayloadArray();
        PayloadObject action = new PayloadObject();
        action.put("issue", "块级诊断需要保守处理");
        action.put("detector_feature", "推进过顺或收束过完整");
        action.put("action", "删除模板化连接词，改成具体判断和业务约束推进。");
        action.put("acceptance", "改后不再依赖顺序连接词或完整升华段尾，且不新增事实。");
        action.put("expected_rate_effect", "降低模板化推进证据。");
        actions.add(action);
        raw.put("rewrite_actions", actions);
        raw.put("do_not", PayloadArray.of("不要新增事实", "不要编造经历"));
        raw.put("preserve", PayloadArray.of("保留原文事实、数字、对象和边界"));
        PayloadObject recovery = new PayloadObject();
        recovery.put("recovered", true);
        recovery.put("reason", ex == null ? "block_parse_error" : ex.getClass().getSimpleName());
        recovery.put("message", clipText(ex == null ? "" : ex.getMessage(), 180));
        raw.put("diagnosis_recovery", recovery);
        return raw;
    }

    /**
     * 构造长文分块规划提示词。
     *
     * @param article     文章实体
     * @param content     正文内容
     * @param text        可见正文
     * @param sourceUnits 来源正文单元
     * @return 用户提示词
     */
    private String longFormBlockPlanningUserPrompt(TbArticle article, ContentBundle content, String text, PayloadArray sourceUnits) {
        PayloadObject payload = new PayloadObject();
        payload.put("task", "ai_taste_llm_first_block_planning");
        payload.put("instruction", "第一步只做合理分块。你必须先看全文，再按分块规则输出后续 AI 味检测和降低 AI 味要复用的逻辑块。分块只依据正文结构和语义。");
        payload.put("source_format", content.contentFormat());
        payload.put("source_type", longFormSourceType(article));
        payload.put("detector_scope", "通用客观 AI 味检测工具：不参考账号画像、受众偏好或写作人设，只依据正文结构和语义分块。");
        payload.put("blocking_rules", AI_TASTE_BLOCKING_RULES);
        payload.put("full_text_reference", clipText(text, 300000));
        payload.put("source_units", longFormBlockPlanningUnits(sourceUnits, 3000));
        payload.put("important_contract", List.of(
                "source_units 是代码从原文抽出来的原始正文单元，只提供位置、标题、标签、字数和正文；它不是分块结论。",
                "你要输出 blocks，后续 AI 检测会逐 block 调用模型，降低 AI 味也会复用这些 blocks。",
                "如果合并多个短 P，source_unit_indexes 填多个连续 source_index。",
                "如果拆分一个长 P，source_unit_indexes 可以只填同一个 source_index，但必须提供 selected_text，且 selected_text 必须是该 P 的连续原文片段。",
                "不要遗漏正文单元。不要把标题当作单独改写块，标题只作为 heading/context。"
        ));
        payload.put("output_schema", longFormBlockPlanningOutputSchema());
        return ContentPayloads.toJsonString(payload);
    }

    /**
     * 读取长文检测使用的来源类型。
     *
     * @param article 文章实体
     * @return 来源类型
     */
    private String longFormSourceType(TbArticle article) {
        return ContentPayloads.blankDefault(article == null ? "" : article.getSourceType(), "draft");
    }

    /**
     * 构造长文分块规划来源单元提示词数据。
     *
     * @param sourceUnits  来源正文单元
     * @param excerptLimit 单元正文最大长度
     * @return 来源单元数组
     */
    private PayloadArray longFormBlockPlanningUnits(PayloadArray sourceUnits, int excerptLimit) {
        PayloadArray units = new PayloadArray();
        for (int i = 0; sourceUnits != null && i < sourceUnits.size(); i++) {
            PayloadObject source = sourceUnits.object(i);
            if (source == null) {
                continue;
            }
            String text = ContentPayloads.valueOrEmpty(source.get("text")).strip();
            if (text.isBlank()) {
                continue;
            }
            PayloadObject item = new PayloadObject();
            item.put("source_index", intValue(source.get("source_index"), i + 1));
            item.put("tag", ContentPayloads.blankDefault(source.get("tag"), "paragraph"));
            item.put("heading", clipText(source.get("heading"), 120));
            item.put("char_count", intValue(source.get("char_count"), compactText(text).length()));
            item.put("text", clipText(text, excerptLimit));
            units.add(item);
        }
        return units;
    }

    /**
     * 构造长文分块规划输出结构说明。
     *
     * @return 输出结构说明
     */
    private PayloadObject longFormBlockPlanningOutputSchema() {
        PayloadObject block = new PayloadObject();
        block.put("block_id", "planned_block_001");
        block.put("source_unit_indexes", List.of(1, 2));
        block.put("heading", "所属标题，可为空");
        block.put("role", "lead|section|data|list|quote|closing");
        block.put("rewrite_granularity", "merge_units|single_unit|split_long_unit");
        block.put("estimated_chars", "integer");
        block.put("planning_reason", "为什么这些 P 应该一起检测/改写，或为什么长 P 要拆");
        block.put("diagnosis_focus", "后续 AI 味检测此块重点看什么");
        block.put("selected_text", "仅当拆分单个长 P 时填写该片段的连续原文；合并多个完整 P 时留空");
        PayloadObject schema = new PayloadObject();
        schema.put("plan_summary", "简短说明整篇文章为什么这样分块");
        schema.put("blocks", List.of(block));
        schema.put("coverage_note", "说明是否覆盖了所有正文单元");
        schema.put("do_not", List.of("后续检测和改写不要破坏的边界"));
        return schema;
    }

    /**
     * 构造长文规划使用的来源正文单元。
     *
     * @param content 正文内容
     * @param text    可见正文
     * @return 来源正文单元数组
     */
    private PayloadArray longFormPlanningSourceUnits(ContentBundle content, String text) {
        if (content != null && "html".equals(content.contentFormat())) {
            PayloadArray htmlUnits = longFormHtmlPlanningSourceUnits(content.body());
            if (!htmlUnits.isEmpty()) {
                return htmlUnits;
            }
        }
        return longFormTextPlanningSourceUnits(text);
    }

    /**
     * 从 HTML 正文中构造长文规划来源单元。
     *
     * @param html HTML 正文
     * @return 来源正文单元数组
     */
    private PayloadArray longFormHtmlPlanningSourceUnits(String html) {
        PayloadArray units = new PayloadArray();
        String currentHeading = "";
        List<HtmlRepairRange> ranges = htmlRepairRanges(html).stream()
                .filter(range -> compactText(range.visibleText()).length() >= 4)
                .toList();
        for (HtmlRepairRange range : ranges) {
            if (range == null) {
                continue;
            }
            String tag = ContentPayloads.blankDefault(range.tagName(), "p");
            String visible = ContentPayloads.valueOrEmpty(range.visibleText()).strip();
            if (visible.isBlank()) {
                continue;
            }
            if (tag.matches("h[1-6]")) {
                currentHeading = visible;
                continue;
            }
            units.add(longFormPlanningUnit(units.size() + 1, tag, currentHeading, visible));
        }
        return units;
    }

    /**
     * 从纯文本正文中构造长文规划来源单元。
     *
     * @param text 可见正文
     * @return 来源正文单元数组
     */
    private PayloadArray longFormTextPlanningSourceUnits(String text) {
        PayloadArray units = new PayloadArray();
        List<String> paragraphs = splitParagraphs(text);
        if (paragraphs.isEmpty() && !ContentPayloads.valueOrEmpty(text).isBlank()) {
            paragraphs = List.of(ContentPayloads.valueOrEmpty(text).strip());
        }
        for (String paragraph : paragraphs) {
            String value = ContentPayloads.valueOrEmpty(paragraph).strip();
            if (!value.isBlank()) {
                units.add(longFormPlanningUnit(units.size() + 1, "paragraph", "", value));
            }
        }
        return units;
    }

    /**
     * 构造单个长文规划来源单元。
     *
     * @param sourceIndex 来源序号
     * @param tag         来源标签
     * @param heading     所属标题
     * @param text        来源文本
     * @return 来源单元
     */
    private PayloadObject longFormPlanningUnit(int sourceIndex, String tag, String heading, String text) {
        PayloadObject unit = new PayloadObject();
        unit.put("source_index", sourceIndex);
        unit.put("tag", ContentPayloads.blankDefault(tag, "paragraph"));
        unit.put("heading", clipText(heading, 120));
        unit.put("char_count", compactText(text).length());
        unit.put("text", clipText(text, 3000));
        return unit;
    }

    /**
     * 构造长文全文总览提示词。
     *
     * @param article       文章实体
     * @param content       正文内容
     * @param seedQuality   本地种子质量结果
     * @param text          可见正文
     * @param plannedBlocks 规划块
     * @return 用户提示词
     */
    private String longFormOverviewUserPrompt(TbArticle article, ContentBundle content, PayloadObject seedQuality, String text, PayloadArray plannedBlocks) {
        PayloadObject payload = new PayloadObject();
        payload.put("task", "long_form_ai_taste_overview");
        payload.put("instruction", "先做全文总览，不逐段改写。目标是建立整篇文章的客观 AI 味判卷基准，供后续按已规划好的逻辑块逐块诊断使用。只依据正文判断 AI 率，不按账号画像、受众偏好或写作人设放宽/加重判断。");
        payload.put("source_format", content.contentFormat());
        payload.put("source_type", longFormSourceType(article));
        payload.put("detector_scope", "通用客观 AI 味检测工具：只依据正文、上下文和检测案例库参照判断。");
        payload.put("full_text_reference", clipText(text, 240000));
        payload.put("block_inventory", longFormBlockInventory(plannedBlocks, 360));
        payload.put("casebook_reference_only", aigcCasebookReferencePayload(seedQuality == null ? null : seedQuality.array("casebook_cases"), 12, true));
        payload.put("output_schema", longFormOverviewOutputSchema());
        return ContentPayloads.toJsonString(payload);
    }

    /**
     * 构造长文总览使用的块清单。
     *
     * @param blocks       规划块
     * @param excerptLimit 摘录最大长度
     * @return 块清单
     */
    private PayloadArray longFormBlockInventory(PayloadArray blocks, int excerptLimit) {
        PayloadArray inventory = new PayloadArray();
        for (int i = 0; blocks != null && i < blocks.size(); i++) {
            PayloadObject block = blocks.object(i);
            if (block == null) {
                continue;
            }
            String text = ContentPayloads.valueOrEmpty(firstNotBlank(block.get("source_text"), block.get("original_text"), block.get("excerpt")));
            PayloadObject item = new PayloadObject();
            item.put("index", intValue(block.get("index"), i + 1));
            item.put("block_id", ContentPayloads.blankDefault(block.get("block_id"), "block_%03d".formatted(i + 1)));
            item.put("role", ContentPayloads.blankDefault(block.get("role"), "section"));
            item.put("heading", clipText(block.get("heading"), 80));
            item.put("char_count", intValue(block.get("char_count"), compactText(text).length()));
            item.put("source_unit_count", intValue(block.get("source_unit_count"), 1));
            item.put("planning_reason", clipText(block.get("planning_reason"), 160));
            item.put("diagnosis_focus", clipText(block.get("diagnosis_focus"), 160));
            item.put("excerpt", clipText(text, excerptLimit));
            item.put("casebook_reference", fastCasebookBrief(block.array("casebook_cases"), 4));
            inventory.add(item);
        }
        return inventory;
    }

    /**
     * 构造长文总览输出结构说明。
     *
     * @return 输出结构说明
     */
    private PayloadObject longFormOverviewOutputSchema() {
        PayloadObject schema = new PayloadObject();
        schema.put("overview_summary", "short Chinese summary of whole article AI taste");
        schema.put("global_detector_features", List.of("全文层面检测器会抓的证据"));
        schema.put("casebook_risk_basis", List.of(longFormCasebookBasisSchema("为什么本篇相关", "对应修改方向")));
        schema.put("style_preserve", List.of("修订时必须保留的原文风格和事实边界"));
        schema.put("false_positive_risks", List.of("哪些看似 AI 但可能是正常表达，不要过度惩罚"));
        schema.put("global_rewrite_guide", List.of("后续按规划逻辑块修改必须统一遵守的降率方向"));
        schema.put("do_not", List.of("不要做的事情"));
        schema.put("score_calibration", "how to calibrate high/medium/low for this article");
        return schema;
    }

    /**
     * 构造长文逐块诊断提示词。
     *
     * @param article       文章实体
     * @param content       正文内容
     * @param overview      全文总览
     * @param plannedBlocks 规划块
     * @param block         当前规划块
     * @param index         块序号
     * @return 用户提示词
     */
    private String longFormBlockDiagnosisUserPrompt(TbArticle article, ContentBundle content, PayloadObject overview, PayloadArray plannedBlocks, PayloadObject block, int index) {
        PayloadObject payload = new PayloadObject();
        payload.put("task", "planned_block_ai_taste_diagnosis_and_low_ai_rewrite_brief");
        payload.put("instruction", "只诊断当前逻辑块。该块由第一步大模型分块规划产生，可能包含多个原始 P，也可能是某个长 P 的一段。必须输出可执行的低 AI 率修改指导书，不要改写正文。诊断只依据正文、上下文和全文判卷基准，不按账号画像、受众偏好或写作人设放宽/加重判断。");
        payload.put("source_format", content.contentFormat());
        payload.put("source_type", longFormSourceType(article));
        payload.put("detector_scope", "通用客观 AI 味检测工具：当前块诊断只服从正文证据和全文校准基准。");
        payload.put("article_overview", longFormArticleOverviewPayload(overview));
        payload.put("position", Map.of("index", index, "total_blocks", plannedBlocks == null ? 0 : plannedBlocks.size()));
        payload.put("neighbors", longFormNeighborBriefs(plannedBlocks, index));
        payload.put("current_block", longFormCurrentBlockPayload(block, index));
        payload.put("output_schema", longFormBlockDiagnosisOutputSchema(index));
        return ContentPayloads.toJsonString(payload);
    }

    /**
     * 构造长文逐块诊断的全文总览摘要。
     *
     * @param overview 全文总览
     * @return 总览摘要
     */
    private PayloadObject longFormArticleOverviewPayload(PayloadObject overview) {
        PayloadObject safe = overview == null ? new PayloadObject() : overview;
        PayloadObject payload = new PayloadObject();
        payload.put("overview_summary", clipText(firstNotBlank(safe.get("overview_summary"), safe.get("risk_summary")), 500));
        payload.put("global_detector_features", normalizeTextArray(jsonArrayValue(firstNonEmptyValue(safe.get("global_detector_features"), safe.get("detector_features"))), 10));
        payload.put("style_preserve", normalizeTextArray(safe.array("style_preserve"), 8));
        payload.put("false_positive_risks", normalizeTextArray(safe.array("false_positive_risks"), 8));
        payload.put("score_calibration", clipText(safe.get("score_calibration"), 500));
        payload.put("global_rewrite_guide", normalizeTextArray(safe.array("global_rewrite_guide"), 10));
        payload.put("do_not", normalizeTextArray(safe.array("do_not"), 8));
        return payload;
    }

    /**
     * 构造长文逐块诊断的当前块数据。
     *
     * @param block 当前规划块
     * @param index 块序号
     * @return 当前块数据
     */
    private PayloadObject longFormCurrentBlockPayload(PayloadObject block, int index) {
        PayloadObject safe = block == null ? new PayloadObject() : block;
        String blockText = ContentPayloads.valueOrEmpty(firstNotBlank(safe.get("source_text"), safe.get("original_text"), safe.get("excerpt")));
        PayloadObject current = new PayloadObject();
        current.put("index", intValue(safe.get("index"), index));
        current.put("block_id", ContentPayloads.blankDefault(safe.get("block_id"), "block_%03d".formatted(index)));
        current.put("role", ContentPayloads.blankDefault(safe.get("role"), "section"));
        current.put("heading", clipText(safe.get("heading"), 120));
        current.put("source_unit_count", intValue(safe.get("source_unit_count"), 1));
        current.put("planning_reason", clipText(safe.get("planning_reason"), 260));
        current.put("diagnosis_focus", clipText(safe.get("diagnosis_focus"), 260));
        current.put("rewrite_granularity", clipText(safe.get("rewrite_granularity"), 80));
        current.put("text", clipText(blockText, 80000));
        current.put("casebook_reference", fastCasebookBrief(safe.array("casebook_cases"), 8));
        current.put("casebook_full_risk_catalog", aigcCasebookCatalog(null, true));
        return current;
    }

    /**
     * 构造长文逐块诊断输出结构说明。
     *
     * @param index 块序号
     * @return 输出结构说明
     */
    private PayloadObject longFormBlockDiagnosisOutputSchema(int index) {
        PayloadObject action = new PayloadObject();
        action.put("issue", "problem");
        action.put("detector_feature", "which detection evidence this lowers");
        action.put("action", "specific edit action");
        action.put("acceptance", "how to verify after rewrite");
        action.put("expected_rate_effect", "why this helps lower suspected AI rate");
        PayloadObject schema = new PayloadObject();
        schema.put("index", index);
        schema.put("block_id", "must match current_block.block_id");
        schema.put("risk_level", "high|medium|low|protect");
        schema.put("risk_labels", List.of("中文主观风险标签；不要输出英文 case_id 或 snake_case"));
        schema.put("casebook_risk_basis", List.of(longFormCasebookBasisSchema("为什么当前块相关", "对应修改方向")));
        schema.put("detector_features", List.of("当前逻辑块会被检测器抓住的证据"));
        schema.put("why_ai_like", "why this block feels AI-like in context");
        schema.put("evidence", List.of("short exact source spans"));
        schema.put("target_after_rewrite", "low|very_low|protect");
        schema.put("rewrite_priority", "1-5 integer");
        schema.put("rewrite_goal", "what rewrite must achieve");
        schema.put("rewrite_actions", List.of(action));
        schema.put("do_not", List.of("block-level boundaries"));
        schema.put("preserve", List.of("facts/style to preserve"));
        return schema;
    }

    /**
     * 构造长文最终校准提示词。
     *
     * @param content        正文内容
     * @param overview       全文总览
     * @param blockDiagnoses 逐块诊断
     * @return 用户提示词
     */
    private String longFormCalibrationUserPrompt(ContentBundle content, PayloadObject overview, PayloadArray blockDiagnoses) {
        PayloadObject payload = new PayloadObject();
        payload.put("task", "long_form_ai_taste_final_calibration");
        payload.put("instruction", "根据全文总览和所有逻辑块的独立诊断，统一校准总分、分布和全局修改纲领。不要改写正文。只依据正文检测结果校准 AI 率。");
        payload.put("source_format", content.contentFormat());
        payload.put("overview", longFormCalibrationOverview(overview));
        payload.put("block_diagnoses", longFormBlockDiagnosisSummaries(blockDiagnoses));
        payload.put("casebook_full_risk_catalog", aigcCasebookCatalog(null, false));
        payload.put("output_schema", longFormCalibrationOutputSchema());
        return ContentPayloads.toJsonString(payload);
    }

    /**
     * 构造长文校准阶段的全文总览摘要。
     *
     * @param overview 全文总览
     * @return 校准总览摘要
     */
    private PayloadObject longFormCalibrationOverview(PayloadObject overview) {
        PayloadObject safe = overview == null ? new PayloadObject() : overview;
        PayloadObject result = new PayloadObject();
        result.put("overview_summary", ContentPayloads.valueOrEmpty(safe.get("overview_summary")));
        result.put("global_detector_features", safe.array("global_detector_features") == null ? new PayloadArray() : safe.array("global_detector_features"));
        result.put("style_preserve", safe.array("style_preserve") == null ? new PayloadArray() : safe.array("style_preserve"));
        result.put("false_positive_risks", safe.array("false_positive_risks") == null ? new PayloadArray() : safe.array("false_positive_risks"));
        result.put("score_calibration", ContentPayloads.valueOrEmpty(safe.get("score_calibration")));
        result.put("global_rewrite_guide", safe.array("global_rewrite_guide") == null ? new PayloadArray() : safe.array("global_rewrite_guide"));
        result.put("do_not", safe.array("do_not") == null ? new PayloadArray() : safe.array("do_not"));
        return result;
    }

    /**
     * 构造长文校准阶段的块级诊断摘要。
     *
     * @param blockDiagnoses 块级诊断
     * @return 诊断摘要数组
     */
    private PayloadArray longFormBlockDiagnosisSummaries(PayloadArray blockDiagnoses) {
        PayloadArray summaries = new PayloadArray();
        for (int i = 0; blockDiagnoses != null && i < blockDiagnoses.size(); i++) {
            PayloadObject block = blockDiagnoses.object(i);
            if (block == null) {
                continue;
            }
            PayloadObject diagnosis = block.object("llm_diagnosis");
            PayloadObject item = new PayloadObject();
            item.put("index", block.get("index"));
            item.put("block_id", block.get("block_id"));
            item.put("risk_level", diagnosis == null ? "" : diagnosis.get("risk_level"));
            item.put("risk_labels", diagnosis == null ? new PayloadArray() : normalizeTextArray(diagnosis.array("risk_labels"), 6));
            item.put("casebook_risk_basis", diagnosis == null ? new PayloadArray() : limitedArray(jsonArrayValue(diagnosis.get("casebook_risk_basis")), 6));
            item.put("detector_features", diagnosis == null ? new PayloadArray() : normalizeTextArray(diagnosis.array("detector_features"), 6));
            item.put("why_ai_like", diagnosis == null ? "" : clipText(diagnosis.get("why_ai_like"), 220));
            item.put("target_after_rewrite", diagnosis == null ? "" : diagnosis.get("target_after_rewrite"));
            item.put("rewrite_priority", diagnosis == null ? "" : diagnosis.get("rewrite_priority"));
            item.put("rewrite_actions", longFormRewriteActionSummaries(block.array("fix_actions")));
            summaries.add(item);
        }
        return summaries;
    }

    /**
     * 构造块级修改动作摘要。
     *
     * @param actions 修改动作
     * @return 修改动作摘要
     */
    private PayloadArray longFormRewriteActionSummaries(PayloadArray actions) {
        PayloadArray summaries = new PayloadArray();
        for (int i = 0; actions != null && i < actions.size() && summaries.size() < 4; i++) {
            PayloadObject action = actions.object(i);
            if (action == null) {
                continue;
            }
            PayloadObject item = new PayloadObject();
            item.put("issue", clipText(action.get("issue"), 120));
            item.put("detector_feature", clipText(action.get("detector_feature"), 120));
            item.put("expected_rate_effect", clipText(action.get("expected_rate_effect"), 140));
            summaries.add(item);
        }
        return summaries;
    }

    /**
     * 构造长文最终校准输出结构说明。
     *
     * @return 输出结构说明
     */
    private PayloadObject longFormCalibrationOutputSchema() {
        PayloadObject detector = new PayloadObject();
        detector.put("high_confidence_reasons", List.of("why a detector would mark this article"));
        detector.put("false_positive_risks", List.of("what should not be over-penalized"));
        detector.put("score_calibration", "why this score is correct");
        PayloadObject action = new PayloadObject();
        action.put("issue", "global problem");
        action.put("action", "global action");
        action.put("acceptance", "global acceptance");
        PayloadObject schema = new PayloadObject();
        schema.put("overall_ai_risk", "0-100 integer");
        schema.put("risk_summary", "short Chinese summary");
        schema.put("distribution", Map.of("human", "percent", "suspect", "percent", "ai", "percent"));
        schema.put("detector_simulation", detector);
        schema.put("casebook_risk_basis", List.of(longFormCasebookBasisSchema("为什么影响总分", "对应全文修改方向")));
        schema.put("global_rewrite_guide", List.of("global rewrite instructions"));
        schema.put("do_not", List.of("global forbidden items"));
        schema.put("acceptance_checks", List.of(action));
        return schema;
    }

    /**
     * 构造案例库依据结构说明。
     *
     * @param whyText       关联原因说明
     * @param directionText 修改方向说明
     * @return 案例库依据结构
     */
    private PayloadObject longFormCasebookBasisSchema(String whyText, String directionText) {
        PayloadObject schema = new PayloadObject();
        schema.put("case_id", "对应案例库 case_id，可为空");
        schema.put("label", "对应风险点");
        schema.put("why_relevant", whyText);
        schema.put("rewrite_direction", directionText);
        return schema;
    }

    /**
     * 归一化模型返回的长文规划块。
     *
     * @param rawBlocks     模型返回规划块
     * @param fullText      全文可见文本
     * @param sourceUnits   来源正文单元
     * @param contentFormat 正文格式
     * @return 规划块列表
     */
    private PayloadArray normalizeLongFormModelPlannedBlocks(PayloadArray rawBlocks, String fullText, PayloadArray sourceUnits, String contentFormat) {
        return normalizeLongFormModelPlannedBlocks(rawBlocks, fullText, sourceUnits, contentFormat, LONG_FORM_DEEP_DETECTION_MAX_BLOCKS);
    }

    /**
     * 归一化模型返回的规划块。
     *
     * @param rawBlocks     模型返回规划块
     * @param fullText      全文可见文本
     * @param sourceUnits   来源正文单元
     * @param contentFormat 正文格式
     * @param maxBlocks     最大块数量
     * @return 规划块列表
     */
    private PayloadArray normalizeLongFormModelPlannedBlocks(PayloadArray rawBlocks, String fullText, PayloadArray sourceUnits, String contentFormat, int maxBlocks) {
        PayloadArray result = new PayloadArray();
        List<String> fallbackBlocks = splitLongFormDetectionBlocks(fullText);
        PayloadArray source = rawBlocks == null ? new PayloadArray() : rawBlocks;
        int total = Math.min(source.size(), Math.max(1, maxBlocks));
        Set<Integer> usedCompleteSourceUnits = new java.util.HashSet<>();
        for (int i = 0; i < total; i++) {
            PayloadObject raw = source.object(i);
            if (raw == null) {
                continue;
            }
            String fallbackText = i < fallbackBlocks.size() ? fallbackBlocks.get(i) : "";
            boolean hasSourceIndexes = !sourceIndexesFromTarget(raw).isEmpty();
            PayloadArray sourceParts = longFormSourcePartsFromIndexes(raw, sourceUnits, usedCompleteSourceUnits);
            if (hasSourceIndexes && sourceParts.isEmpty()) {
                continue;
            }
            String sourceText = firstNotBlank(raw.get("source_text"), raw.get("original_text"), longFormTextFromSourceParts(sourceParts), raw.get("selected_text"), raw.get("segment_text"), raw.get("text_excerpt"), raw.get("text"), raw.get("excerpt"), fallbackText);
            if (compactText(sourceText).length() < 8) {
                continue;
            }
            PayloadObject block = new PayloadObject();
            block.put("index", result.size() + 1);
            block.put("block_id", ContentPayloads.blankDefault(raw.get("block_id"), "block_%03d".formatted(result.size() + 1)));
            block.put("role", normalizeLongFormBlockRole(raw.get("role"), sourceParts, sourceText, result.size() + 1, Math.max(total, 1)));
            block.put("heading", clipText(firstNotBlank(raw.get("heading"), firstSourcePartHeading(sourceParts, sourceUnits), "第" + (result.size() + 1) + "块"), 80));
            block.put("source_text", sourceText);
            block.put("original_text", sourceText);
            block.put("excerpt", clipText(sourceText, 220));
            block.put("char_count", compactText(sourceText).length());
            block.put("planning_reason", clipText(firstNotBlank(raw.get("planning_reason"), raw.get("reason")), 260));
            block.put("diagnosis_focus", clipText(firstNotBlank(raw.get("diagnosis_focus"), raw.get("focus")), 220));
            block.put("rewrite_granularity", clipText(ContentPayloads.blankDefault(raw.get("rewrite_granularity"), "conservative"), 80));
            block.put("split_from_long_paragraph", splitFromLongParagraph(raw, sourceParts));
            block.put("source_unit_count", sourceParts.isEmpty() ? intValue(raw.get("source_unit_count"), 1) : sourcePartUnitCount(sourceParts));
            copyOptionalLongFormSourceFields(raw, block);
            attachCasebookToDetectionBlock(block, sourceText, 6);
            if (!sourceParts.isEmpty()) {
                if (!block.containsKey("source_parts")) {
                    block.put("source_parts", limitedArray(sourceParts, 24));
                }
                if (!block.containsKey("source_unit_indexes")) {
                    block.put("source_unit_indexes", sourceIndexesArrayFromParts(sourceParts));
                }
            }
            result.add(block);
        }
        if (!result.isEmpty()) {
            appendLongFormCoverageBlocks(result, sourceUnits, contentFormat);
            applySourcePartSegmentCounts(result);
            return result;
        }
        return new PayloadArray();
    }

    /**
     * 追加模型规划遗漏的正文来源单元。
     *
     * @param plannedBlocks 已归一化规划块
     * @param sourceUnits   来源正文单元
     * @param contentFormat 正文格式
     */
    private void appendLongFormCoverageBlocks(PayloadArray plannedBlocks, PayloadArray sourceUnits, String contentFormat) {
        if (plannedBlocks == null || plannedBlocks.isEmpty() || sourceUnits == null || sourceUnits.isEmpty()) {
            return;
        }
        Set<Integer> covered = coveredLongFormSourceIndexes(plannedBlocks);
        int totalUnits = sourceUnits.size();
        for (int i = 0; i < sourceUnits.size(); i++) {
            PayloadObject unit = sourceUnits.object(i);
            int sourceIndex = intValue(unit == null ? null : unit.get("source_index"), i + 1);
            if (sourceIndex <= 0 || covered.contains(sourceIndex)) {
                continue;
            }
            String text = ContentPayloads.valueOrEmpty(unit == null ? "" : unit.get("text")).strip();
            if (compactText(text).length() < 8) {
                continue;
            }
            plannedBlocks.add(longFormCoverageBlockFromUnit(unit, plannedBlocks.size() + 1, sourceIndex, totalUnits, contentFormat));
            covered.add(sourceIndex);
        }
        for (int i = 0; i < plannedBlocks.size(); i++) {
            PayloadObject block = plannedBlocks.object(i);
            if (block != null) {
                block.put("index", i + 1);
            }
        }
    }

    /**
     * 为同一来源正文单元的多个片段补齐片段序号和总数。
     *
     * @param blocks 长文规划块
     */
    private void applySourcePartSegmentCounts(PayloadArray blocks) {
        Map<Integer, List<PayloadObject>> grouped = new LinkedHashMap<>();
        for (int i = 0; blocks != null && i < blocks.size(); i++) {
            PayloadObject block = blocks.object(i);
            PayloadArray parts = block == null ? null : block.array("source_parts");
            for (int j = 0; parts != null && j < parts.size(); j++) {
                PayloadObject part = parts.object(j);
                int sourceIndex = intValue(part == null ? null : part.get("source_index"), -1);
                if (sourceIndex > 0) {
                    grouped.computeIfAbsent(sourceIndex, ignored -> new ArrayList<>()).add(part);
                }
            }
        }
        for (List<PayloadObject> parts : grouped.values()) {
            if (parts.size() <= 1) {
                continue;
            }
            for (int i = 0; i < parts.size(); i++) {
                parts.get(i).put("segment_index", i + 1);
                parts.get(i).put("segment_count", parts.size());
            }
        }
        for (int i = 0; blocks != null && i < blocks.size(); i++) {
            PayloadObject block = blocks.object(i);
            if (block == null) {
                continue;
            }
            PayloadArray parts = block.array("source_parts");
            boolean split = Boolean.TRUE.equals(block.booleanObject("split_from_long_paragraph"));
            for (int j = 0; parts != null && j < parts.size(); j++) {
                PayloadObject part = parts.object(j);
                if (intValue(part == null ? null : part.get("segment_count"), 1) > 1) {
                    split = true;
                    break;
                }
            }
            block.put("split_from_long_paragraph", split);
        }
    }

    /**
     * 统计已覆盖的来源正文单元序号。
     *
     * @param plannedBlocks 已归一化规划块
     * @return 来源序号集合
     */
    private Set<Integer> coveredLongFormSourceIndexes(PayloadArray plannedBlocks) {
        Set<Integer> covered = new java.util.HashSet<>();
        for (int i = 0; plannedBlocks != null && i < plannedBlocks.size(); i++) {
            PayloadObject block = plannedBlocks.object(i);
            PayloadArray parts = block == null ? null : block.array("source_parts");
            for (int j = 0; parts != null && j < parts.size(); j++) {
                PayloadObject part = parts.object(j);
                int sourceIndex = intValue(part == null ? null : part.get("source_index"), -1);
                if (sourceIndex > 0) {
                    covered.add(sourceIndex);
                }
            }
        }
        return covered;
    }

    /**
     * 根据遗漏来源单元构造覆盖安全补齐块。
     *
     * @param unit        来源正文单元
     * @param blockIndex  规划块序号
     * @param sourceIndex   来源单元序号
     * @param totalUnits    来源单元总数
     * @param contentFormat 正文格式
     * @return 覆盖安全补齐块
     */
    private PayloadObject longFormCoverageBlockFromUnit(PayloadObject unit, int blockIndex, int sourceIndex, int totalUnits, String contentFormat) {
        String text = ContentPayloads.valueOrEmpty(unit == null ? "" : unit.get("text")).strip();
        String tag = ContentPayloads.blankDefault(unit == null ? "" : unit.get("tag"), "paragraph");
        String sourceFormat = "html".equals(contentFormat) ? "html" : "markdown";
        PayloadObject block = new PayloadObject();
        block.put("index", blockIndex);
        block.put("block_id", sourceFormat + "_coverage_block_%03d".formatted(blockIndex));
        block.put("role", longFormCoverageRole(tag, blockIndex, totalUnits));
        block.put("heading", clipText(unit == null ? "" : unit.get("heading"), 80));
        block.put("source_text", text);
        block.put("original_text", text);
        block.put("excerpt", clipText(text, 220));
        block.put("char_count", compactText(text).length());
        block.put("source_unit_count", 1);
        block.put("source_unit_indexes", PayloadArray.of(sourceIndex));
        block.put("source_parts", PayloadArray.of(longFormCoverageSourcePart(sourceIndex, tag, text)));
        block.put("planning_reason", "大模型分块遗漏该原始正文单元，代码只做覆盖安全补齐。");
        block.put("diagnosis_focus", "");
        block.put("rewrite_granularity", "single_unit");
        block.put("planning_repair", "coverage_safety_append");
        return block;
    }

    /**
     * 构造覆盖安全补齐块的来源片段。
     *
     * @param sourceIndex 来源单元序号
     * @param tag         来源标签
     * @param text        来源文本
     * @return 来源片段
     */
    private PayloadObject longFormCoverageSourcePart(int sourceIndex, String tag, String text) {
        PayloadObject part = new PayloadObject();
        part.put("source_index", sourceIndex);
        part.put("tag", ContentPayloads.blankDefault(tag, "paragraph"));
        part.put("text", ContentPayloads.valueOrEmpty(text).strip());
        part.put("segment_index", 1);
        part.put("segment_count", 1);
        return part;
    }

    /**
     * 归一化长文检测块角色。
     *
     * @param rawRole     模型返回角色
     * @param sourceParts 来源片段
     * @param sourceText  块正文
     * @param index       当前块序号
     * @param total       总块数
     * @return 标准块角色
     */
    private String normalizeLongFormBlockRole(Object rawRole, PayloadArray sourceParts, String sourceText, int index, int total) {
        String role = ContentPayloads.text(rawRole).toLowerCase(Locale.ROOT).strip();
        if (LONG_FORM_VALID_BLOCK_ROLES.contains(role)) {
            return role;
        }
        Set<String> tags = sourcePartTags(sourceParts);
        if (tags.contains("blockquote")) {
            return "quote";
        }
        if (!tags.isEmpty() && tags.size() == 1 && tags.contains("li")) {
            return "list";
        }
        return llmBlockRole(sourceText, index, total);
    }

    /**
     * 读取来源片段中的 HTML/Markdown 标签集合。
     *
     * @param sourceParts 来源片段
     * @return 标签集合
     */
    private Set<String> sourcePartTags(PayloadArray sourceParts) {
        Set<String> tags = new java.util.LinkedHashSet<>();
        for (int i = 0; sourceParts != null && i < sourceParts.size(); i++) {
            PayloadObject part = sourceParts.object(i);
            String tag = ContentPayloads.text(part == null ? "" : part.get("tag")).toLowerCase(Locale.ROOT);
            if (!tag.isBlank()) {
                tags.add(tag);
            }
        }
        return tags;
    }

    /**
     * 读取首个来源片段对应正文单元的标题。
     *
     * @param sourceParts 来源片段
     * @param sourceUnits 来源正文单元
     * @return 小节标题
     */
    private String firstSourcePartHeading(PayloadArray sourceParts, PayloadArray sourceUnits) {
        if (sourceParts == null || sourceParts.isEmpty()) {
            return "";
        }
        PayloadObject firstPart = sourceParts.object(0);
        int sourceIndex = intValue(firstPart == null ? null : firstPart.get("source_index"), -1);
        PayloadObject unit = sourceUnitByIndex(sourceUnits, sourceIndex);
        return ContentPayloads.valueOrEmpty(unit == null ? "" : unit.get("heading"));
    }

    /**
     * 判断规划块是否来自长段落拆分。
     *
     * @param rawBlock    模型规划块
     * @param sourceParts 来源片段
     * @return 来自长段落拆分时返回 true
     */
    private boolean splitFromLongParagraph(PayloadObject rawBlock, PayloadArray sourceParts) {
        String selectedText = ContentPayloads.valueOrEmpty(rawBlock == null ? "" : firstNotBlank(rawBlock.get("selected_text"), rawBlock.get("segment_text"), rawBlock.get("text_excerpt"))).strip();
        if (selectedText.isBlank() || sourcePartUnitCount(sourceParts) != 1) {
            return false;
        }
        String sourceText = longFormTextFromSourceParts(sourceParts);
        return !sourceText.isBlank() && compactText(sourceText).equals(compactText(selectedText));
    }

    /**
     * 推断覆盖安全补齐块角色。
     *
     * @param tag        来源标签
     * @param blockIndex 规划块序号
     * @param totalUnits 来源单元总数
     * @return 块角色
     */
    private String longFormCoverageRole(String tag, int blockIndex, int totalUnits) {
        String normalizedTag = ContentPayloads.valueOrEmpty(tag).toLowerCase(Locale.ROOT);
        if ("li".equals(normalizedTag)) {
            return "list";
        }
        if ("blockquote".equals(normalizedTag)) {
            return "quote";
        }
        return llmBlockRole(blockIndex, Math.max(totalUnits, blockIndex));
    }

    /**
     * 根据来源片段拼接来源文本。
     *
     * @param sourceParts 来源片段
     * @return 来源文本
     */
    private String longFormTextFromSourceParts(PayloadArray sourceParts) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; sourceParts != null && i < sourceParts.size(); i++) {
            PayloadObject part = sourceParts.object(i);
            String text = ContentPayloads.valueOrEmpty(part == null ? "" : part.get("text")).strip();
            if (!text.isBlank()) {
                parts.add(text);
            }
        }
        return String.join("\n\n", parts).strip();
    }

    /**
     * 根据规划块里的来源序号构造来源片段。
     *
     * @param rawBlock                模型规划块
     * @param sourceUnits             来源正文单元
     * @param usedCompleteSourceUnits 已消费完整单元序号
     * @return 来源片段数组
     */
    private PayloadArray longFormSourcePartsFromIndexes(PayloadObject rawBlock, PayloadArray sourceUnits, Set<Integer> usedCompleteSourceUnits) {
        PayloadArray sourceParts = new PayloadArray();
        List<Integer> indexes = sourceIndexesFromTarget(rawBlock);
        if (indexes.isEmpty() || sourceUnits == null || sourceUnits.isEmpty()) {
            return sourceParts;
        }
        String selectedText = ContentPayloads.valueOrEmpty(rawBlock == null ? "" : firstNotBlank(rawBlock.get("selected_text"), rawBlock.get("segment_text"), rawBlock.get("text_excerpt"))).strip();
        boolean splitSingleUnit = !selectedText.isBlank() && indexes.size() == 1;
        for (Integer index : indexes) {
            PayloadObject unit = sourceUnitByIndex(sourceUnits, index == null ? -1 : index);
            String unitText = ContentPayloads.valueOrEmpty(unit == null ? "" : unit.get("text")).strip();
            if (unitText.isBlank()) {
                continue;
            }
            String partText = unitText;
            if (splitSingleUnit) {
                if (unitText.contains(selectedText) || compactText(selectedText).length() < compactText(unitText).length()) {
                    partText = selectedText;
                } else {
                    splitSingleUnit = false;
                }
            }
            if (!splitSingleUnit && usedCompleteSourceUnits != null && usedCompleteSourceUnits.contains(index)) {
                continue;
            }
            PayloadObject part = new PayloadObject();
            part.put("source_index", index);
            part.put("tag", ContentPayloads.blankDefault(unit == null ? "" : unit.get("tag"), "paragraph"));
            part.put("text", partText);
            part.put("segment_index", 1);
            part.put("segment_count", 1);
            sourceParts.add(part);
            if (!splitSingleUnit && usedCompleteSourceUnits != null) {
                usedCompleteSourceUnits.add(index);
            }
        }
        return sourceParts;
    }

    /**
     * 统计来源片段覆盖的正文单元数量。
     *
     * @param sourceParts 来源片段
     * @return 正文单元数量
     */
    private int sourcePartUnitCount(PayloadArray sourceParts) {
        return sourceIndexesArrayFromParts(sourceParts).size();
    }

    /**
     * 从来源片段中提取来源序号数组。
     *
     * @param sourceParts 来源片段
     * @return 来源序号数组
     */
    private PayloadArray sourceIndexesArrayFromParts(PayloadArray sourceParts) {
        PayloadArray indexes = new PayloadArray();
        for (int i = 0; sourceParts != null && i < sourceParts.size(); i++) {
            PayloadObject part = sourceParts.object(i);
            int index = intValue(part == null ? null : part.get("source_index"), -1);
            if (index > 0 && !indexes.contains(index)) {
                indexes.add(index);
            }
        }
        return indexes;
    }

    /**
     * 按来源序号读取正文单元。
     *
     * @param sourceUnits 来源正文单元
     * @param sourceIndex 来源序号
     * @return 正文单元；不存在时返回 null
     */
    private PayloadObject sourceUnitByIndex(PayloadArray sourceUnits, int sourceIndex) {
        if (sourceIndex <= 0) {
            return null;
        }
        for (int i = 0; sourceUnits != null && i < sourceUnits.size(); i++) {
            PayloadObject unit = sourceUnits.object(i);
            if (unit != null && intValue(unit.get("source_index"), i + 1) == sourceIndex) {
                return unit;
            }
        }
        return null;
    }

    /**
     * 复制长文规划块中的可选来源定位字段。
     *
     * @param raw    模型原始规划块
     * @param target 归一化规划块
     */
    private void copyOptionalLongFormSourceFields(PayloadObject raw, PayloadObject target) {
        if (raw == null || target == null) {
            return;
        }
        String sourceHtml = ContentPayloads.valueOrEmpty(raw.get("source_html"));
        if (!sourceHtml.isBlank()) {
            target.put("source_html", sourceHtml);
        }
        String selectedText = ContentPayloads.valueOrEmpty(firstNotBlank(raw.get("selected_text"), raw.get("segment_text"), raw.get("text_excerpt")));
        if (!selectedText.isBlank()) {
            target.put("selected_text", selectedText);
        }
        String htmlAnchor = ContentPayloads.valueOrEmpty(raw.get("html_anchor"));
        if (!htmlAnchor.isBlank()) {
            target.put("html_anchor", htmlAnchor);
        }
        PayloadArray sourceIndexes = firstJsonArray(raw, "source_unit_indexes", "source_indexes", "unit_indexes", "source_indices", "unit_indices");
        if (!sourceIndexes.isEmpty()) {
            target.put("source_unit_indexes", sourceIndexes);
        }
        PayloadArray sourceParts = firstJsonArray(raw, "source_parts", "source_segments", "selected_parts");
        if (!sourceParts.isEmpty()) {
            target.put("source_parts", limitedArray(sourceParts, 24));
        }
        int sourceStart = intValue(raw.get("source_start"), -1);
        int sourceEnd = intValue(raw.get("source_end"), -1);
        if (sourceStart >= 0 && sourceEnd > sourceStart) {
            target.put("source_start", sourceStart);
            target.put("source_end", sourceEnd);
        }
        int sourceIndex = intValue(raw.get("source_index"), -1);
        if (sourceIndex > 0) {
            target.put("source_index", sourceIndex);
        }
    }

    /**
     * 读取第一个可用的 JSON 数组字段。
     *
     * @param source 来源对象
     * @param keys   候选字段名
     * @return JSON 数组；不存在时返回空数组
     */
    private PayloadArray firstJsonArray(PayloadObject source, String... keys) {
        PayloadArray result = new PayloadArray();
        if (source == null || keys == null) {
            return result;
        }
        for (String key : keys) {
            PayloadArray array = source.array(key);
            if (array != null && !array.isEmpty()) {
                result.addAll(array);
                return result;
            }
        }
        return result;
    }

    /**
     * 构造长文规划失败时的顺序兜底块。
     *
     * @param body          原始正文
     * @param text          全文可见文本
     * @param contentFormat 正文格式
     * @return 兜底规划块
     */
    private PayloadArray fallbackLongFormPlannedBlocks(String body, String text, String contentFormat) {
        PayloadArray result = new PayloadArray();
        List<LongFormSourceBlock> fallbackBlocks = splitLongFormSourceBlocks(body, text, contentFormat);
        for (int i = 0; i < fallbackBlocks.size() && result.size() < LONG_FORM_DEEP_DETECTION_MAX_BLOCKS; i++) {
            LongFormSourceBlock sourceBlock = fallbackBlocks.get(i);
            String sourceText = sourceBlock.text();
            PayloadObject block = new PayloadObject();
            block.put("index", i + 1);
            block.put("block_id", ContentPayloads.blankDefault(contentFormat, "text") + "_block_%03d".formatted(i + 1));
            block.put("role", llmBlockRole(i + 1, fallbackBlocks.size()));
            block.put("heading", ContentPayloads.blankDefault(sourceBlock.heading(), "第" + (i + 1) + "块"));
            block.put("source_text", sourceText);
            block.put("original_text", sourceText);
            block.put("excerpt", clipText(sourceText, 220));
            block.put("char_count", compactText(sourceText).length());
            block.put("planning_reason", longFormFallbackPlanningReason(sourceBlock.sourceKind()));
            block.put("diagnosis_focus", "识别当前逻辑块里的模板化推进、解释链和段尾收束。");
            block.put("rewrite_granularity", "conservative");
            PayloadArray blockSourceParts = toJsonArray(sourceBlock.sourceParts());
            PayloadArray sourceParts = blockSourceParts.isEmpty()
                    ? PayloadArray.of(longFormCoverageSourcePart(i + 1, "paragraph", sourceText))
                    : blockSourceParts;
            block.put("source_unit_count", sourcePartUnitCount(sourceParts));
            block.put("source_parts", sourceParts);
            block.put("source_unit_indexes", sourceIndexesArrayFromParts(sourceParts));
            block.put("block_planning_source", sourceBlock.sourceKind());
            if (!ContentPayloads.valueOrEmpty(sourceBlock.sourceHtml()).isBlank()) {
                block.put("source_html", sourceBlock.sourceHtml());
            }
            if (!ContentPayloads.valueOrEmpty(sourceBlock.htmlAnchor()).isBlank()) {
                block.put("html_anchor", sourceBlock.htmlAnchor());
            }
            if (sourceBlock.start() >= 0 && sourceBlock.end() > sourceBlock.start()) {
                block.put("source_start", sourceBlock.start());
                block.put("source_end", sourceBlock.end());
            }
            attachCasebookToDetectionBlock(block, sourceText, 6);
            result.add(block);
        }
        return result;
    }

    /**
     * 按正文格式拆分长文兜底来源块。
     *
     * @param body          原始正文
     * @param text          全文可见文本
     * @param contentFormat 正文格式
     * @return 兜底来源块
     */
    private List<LongFormSourceBlock> splitLongFormSourceBlocks(String body, String text, String contentFormat) {
        if ("html".equals(contentFormat)) {
            List<LongFormSourceBlock> htmlBlocks = splitLongFormHtmlDetectionBlocks(body);
            if (!htmlBlocks.isEmpty()) {
                return htmlBlocks;
            }
        }
        List<String> textBlocks = splitLongFormDetectionBlocks(text);
        List<LongFormSourceBlock> result = new ArrayList<>();
        for (int i = 0; i < textBlocks.size(); i++) {
            String textBlock = textBlocks.get(i);
            result.add(new LongFormSourceBlock(
                    textBlock,
                    "",
                    "",
                    "",
                    1,
                    "local_raw_unit_fallback",
                    toJsonNode(PayloadArray.of(longFormCoverageSourcePart(i + 1, "paragraph", textBlock))),
                    -1,
                    -1
            ));
        }
        return result;
    }

    /**
     * 按 HTML 安全文本范围聚合长文检测兜底块。
     *
     * @param html HTML 正文
     * @return HTML 兜底来源块
     */
    private List<LongFormSourceBlock> splitLongFormHtmlDetectionBlocks(String html) {
        List<HtmlRepairRange> ranges = htmlRepairRanges(html).stream()
                .filter(range -> compactText(range.visibleText()).length() >= 8)
                .toList();
        if (ranges.isEmpty()) {
            return List.of();
        }
        List<List<HtmlRepairRange>> groups = groupLongFormHtmlRanges(ranges);
        List<LongFormSourceBlock> result = new ArrayList<>();
        for (List<HtmlRepairRange> group : groups) {
            HtmlRepairGroup repairGroup = htmlRepairGroup(group);
            String text = repairGroup.visibleText().strip();
            if (compactText(text).length() < 8) {
                continue;
            }
            String sourceHtml = repairGroup.html();
            PayloadArray sourceParts = new PayloadArray();
            for (HtmlRepairRange range : group) {
                int sourceIndex = ranges.indexOf(range) + 1;
                sourceParts.add(longFormCoverageSourcePart(sourceIndex, ContentPayloads.blankDefault(range.tagName(), "paragraph"), range.visibleText()));
            }
            result.add(new LongFormSourceBlock(
                    text,
                    sourceHtml,
                    longFormHtmlGroupHeading(group, result.size() + 1),
                    firstNotBlank(extractHtmlAttribute(sourceHtml, "data-plan-section-id"), extractHtmlAttribute(sourceHtml, "data-plan-anchor-id")),
                    group.size(),
                    "local_html_semantic_fallback",
                    toJsonNode(sourceParts),
                    group.getFirst().start(),
                    group.getLast().end()
            ));
        }
        return result;
    }

    /**
     * 将 HTML 安全文本范围按标题和字符预算聚合。
     *
     * @param ranges HTML 安全文本范围
     * @return 聚合后的范围组
     */
    private List<List<HtmlRepairRange>> groupLongFormHtmlRanges(List<HtmlRepairRange> ranges) {
        List<List<HtmlRepairRange>> groups = new ArrayList<>();
        List<HtmlRepairRange> current = new ArrayList<>();
        int currentChars = 0;
        for (HtmlRepairRange range : ranges) {
            int nextChars = compactText(range.visibleText()).length();
            boolean startsNewHeading = isLongFormHtmlHeadingRange(range) && !current.isEmpty() && currentChars >= 120;
            boolean exceedsBudget = !current.isEmpty() && currentChars + nextChars > 900;
            if ((startsNewHeading || exceedsBudget) && groups.size() < LONG_FORM_DEEP_DETECTION_MAX_BLOCKS - 1) {
                groups.add(current);
                current = new ArrayList<>();
                currentChars = 0;
            }
            current.add(range);
            currentChars += nextChars;
        }
        if (!current.isEmpty()) {
            groups.add(current);
        }
        return groups;
    }

    /**
     * 判断 HTML 范围是否为长文小节标题。
     *
     * @param range HTML 文本范围
     * @return 是标题时返回 true
     */
    private boolean isLongFormHtmlHeadingRange(HtmlRepairRange range) {
        return range != null && ContentPayloads.valueOrEmpty(range.tagName()).matches("h[1-6]");
    }

    /**
     * 提取 HTML 兜底块标题。
     *
     * @param ranges 范围组
     * @param index  序号
     * @return 标题
     */
    private String longFormHtmlGroupHeading(List<HtmlRepairRange> ranges, int index) {
        for (HtmlRepairRange range : ranges == null ? List.<HtmlRepairRange>of() : ranges) {
            if (isLongFormHtmlHeadingRange(range)) {
                return clipText(range.visibleText(), 80);
            }
        }
        return "第" + index + "块";
    }

    /**
     * 提取 HTML 属性值。
     *
     * @param html     HTML 片段
     * @param attrName 属性名
     * @return 属性值
     */
    private String extractHtmlAttribute(String html, String attrName) {
        String name = Pattern.quote(ContentPayloads.valueOrEmpty(attrName));
        Matcher matcher = Pattern.compile("(?is)\\b" + name + "\\s*=\\s*(['\"])(.*?)\\1").matcher(ContentPayloads.valueOrEmpty(html));
        return matcher.find() ? matcher.group(2).strip() : "";
    }

    /**
     * 读取兜底规划来源。
     *
     * @param blocks 规划块
     * @return 规划来源
     */
    private String longFormFallbackPlanningSource(PayloadArray blocks) {
        if (blocks != null && !blocks.isEmpty()) {
            PayloadObject first = blocks.object(0);
            String source = ContentPayloads.valueOrEmpty(first == null ? "" : first.get("block_planning_source"));
            if (!source.isBlank()) {
                return source;
            }
        }
        return "local_raw_unit_fallback";
    }

    /**
     * 构造兜底规划原因。
     *
     * @param sourceKind 来源类型
     * @return 规划原因
     */
    private String longFormFallbackPlanningReason(String sourceKind) {
        return "local_html_semantic_fallback".equals(sourceKind)
                ? "模型分块不可用时按 HTML 小节、标题和安全文本节点聚合为稳定诊断块。"
                : "模型分块不可用时按正文顺序切分为稳定诊断块。";
    }

    /**
     * 拆分长文诊断候选块。
     *
     * @param text 全文文本
     * @return 候选块列表
     */
    private List<String> splitLongFormDetectionBlocks(String text) {
        List<String> paragraphs = splitParagraphs(text);
        if (paragraphs.isEmpty()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String paragraph : paragraphs) {
            String next = ContentPayloads.valueOrEmpty(paragraph).strip();
            if (next.isBlank()) {
                continue;
            }
            String candidate = current.isEmpty() ? next : current + "\n\n" + next;
            if (!current.isEmpty() && compactText(candidate).length() > 900 && result.size() < LONG_FORM_DEEP_DETECTION_MAX_BLOCKS - 1) {
                result.add(current.toString().strip());
                current = new StringBuilder(next);
            } else {
                current = new StringBuilder(candidate);
            }
        }
        if (!current.isEmpty()) {
            result.add(current.toString().strip());
        }
        return result;
    }

    /**
     * 构造长文逐块诊断的相邻块摘要。
     *
     * @param plannedBlocks 规划块
     * @param index         当前 1 基序号
     * @return 相邻块摘要
     */
    private PayloadObject longFormNeighborBriefs(PayloadArray plannedBlocks, int index) {
        PayloadObject result = new PayloadObject();
        result.put("previous", longFormBlockBrief(index - 2 >= 0 ? plannedBlocks.object(index - 2) : null));
        result.put("next", longFormBlockBrief(index < plannedBlocks.size() ? plannedBlocks.object(index) : null));
        return result;
    }

    /**
     * 构造单个长文规划块摘要。
     *
     * @param block 规划块
     * @return 规划块摘要
     */
    private PayloadObject longFormBlockBrief(PayloadObject block) {
        PayloadObject result = new PayloadObject();
        if (block == null || block.isEmpty()) {
            return result;
        }
        result.put("block_id", ContentPayloads.valueOrEmpty(block.get("block_id")));
        result.put("role", ContentPayloads.valueOrEmpty(block.get("role")));
        result.put("heading", clipText(block.get("heading"), 80));
        result.put("excerpt", clipText(firstNotBlank(block.get("source_text"), block.get("excerpt")), 320));
        return result;
    }

    /**
     * 归一化长文单块诊断。
     *
     * @param rawDiagnosis 模型返回诊断
     * @param plannedBlock 规划块
     * @param index        块序号
     * @param total        块总数
     * @return 检测块
     */
    private PayloadObject normalizeLongFormBlockDiagnosis(PayloadObject rawDiagnosis, PayloadObject plannedBlock, int index, int total) {
        PayloadObject raw = rawDiagnosis == null ? new PayloadObject() : rawDiagnosis;
        if (raw.path("block").isObject()) {
            raw = raw.object("block");
        }
        PayloadObject block = new PayloadObject(plannedBlock);
        String blockId = ContentPayloads.blankDefault(firstNotBlank(raw.get("block_id"), plannedBlock.get("block_id")), "block_%03d".formatted(index));
        String riskLevel = normalizeLlmRiskLevel(firstNotBlank(raw.get("risk_level"), raw.get("level")));
        PayloadArray labels = normalizeTextArray(jsonArrayValue(firstNonEmptyValue(raw.get("risk_labels"), raw.get("labels"))), 8);
        PayloadArray detectorFeatures = normalizeTextArray(jsonArrayValue(firstNonEmptyValue(raw.get("detector_features"), raw.get("detector_evidence"), raw.get("detector_reasons"))), 8);
        String why = clipText(firstNotBlank(raw.get("why_ai_like"), raw.get("reason"), raw.get("revision_directive"), raw.get("rewrite_goal")), 420);
        PayloadArray actions = normalizeLongFormRewriteActions(longFormRewriteActionsArray(raw), why);
        PayloadObject diagnosis = new PayloadObject();
        diagnosis.put("risk_level", riskLevel);
        diagnosis.put("risk_labels", labels);
        diagnosis.put("casebook_risk_basis", limitedArray(jsonArrayValue(firstNonEmptyValue(raw.get("casebook_risk_basis"), raw.get("casebook_basis"))), 8));
        diagnosis.put("detector_features", detectorFeatures);
        diagnosis.put("why_ai_like", why);
        diagnosis.put("evidence", normalizeTextArray(raw.array("evidence"), 6));
        diagnosis.put("target_after_rewrite", clipText(firstNotBlank(raw.get("target_after_rewrite"), raw.get("target_low_ai_state")), 80));
        diagnosis.put("rewrite_priority", intValue(raw.get("rewrite_priority"), "high".equals(riskLevel) ? 5 : "medium".equals(riskLevel) ? 3 : 1));
        diagnosis.put("rewrite_goal", clipText(raw.get("rewrite_goal"), 360));
        diagnosis.put("do_not", normalizeTextArray(raw.array("do_not"), 6));
        diagnosis.put("preserve", normalizeTextArray(raw.array("preserve"), 6));
        if (raw.object("diagnosis_recovery") != null) {
            diagnosis.put("recovery", raw.object("diagnosis_recovery"));
        }
        block.put("index", index);
        block.put("block_id", blockId);
        block.put("role", ContentPayloads.blankDefault(block.get("role"), llmBlockRole(index, total)));
        block.put("llm_diagnosis", diagnosis);
        block.put("risk_level", riskLevel);
        block.put("problems", labels);
        block.put("fix_actions", actions);
        block.put("acceptance_checks", acceptanceChecksFromActions(actions, blockId + "_accept"));
        block.put("revision_directive", longFormRevisionDirective(block, diagnosis, actions));
        block.put("intensity", llmDiagnosisIntensity(riskLevel, block.string("role")));
        block.put("risk_weight", llmDiagnosisRiskWeight(riskLevel));
        block.put("candidate", Set.of("high", "medium").contains(riskLevel));
        block.put("rewrite_mode", llmDiagnosisRewriteMode(riskLevel, block.string("role")));
        block.put("preserve_rules", defaultPreserveRules());
        block.put("risk_report", normalizedRiskReport(new PayloadObject(), labels, riskLevel));
        return block;
    }

    /**
     * 读取长文块诊断里的修订动作数组。
     *
     * @param raw 模型返回的块级诊断
     * @return 修订动作数组
     */
    private PayloadArray longFormRewriteActionsArray(PayloadObject raw) {
        PayloadArray actions = firstJsonArray(raw, "rewrite_actions", "actions", "fix_actions");
        if (!actions.isEmpty()) {
            return actions;
        }
        Object singleAction = firstNonEmptyValue(
                raw == null ? "" : raw.get("rewrite_action"),
                raw == null ? "" : raw.get("action"),
                raw == null ? "" : raw.get("fix_action")
        );
        if (!ContentPayloads.text(singleAction).isBlank()) {
            return PayloadArray.of(singleAction);
        }
        return new PayloadArray();
    }

    /**
     * 归一化长文诊断动作。
     *
     * @param rawActions 原动作
     * @param why        风险说明
     * @return 修订动作
     */
    private PayloadArray normalizeLongFormRewriteActions(PayloadArray rawActions, String why) {
        PayloadArray result = new PayloadArray();
        if (rawActions != null) {
            for (int i = 0; i < rawActions.size() && result.size() < 8; i++) {
                Object rawItem = rawActions.get(i);
                String issue;
                String action;
                String acceptance;
                String detectorFeature = "";
                String expectedRateEffect = "";
                if (rawItem instanceof PayloadObject raw) {
                    detectorFeature = clipText(firstNotBlank(raw.get("detector_feature"), raw.get("low_ai_target"), raw.get("target_feature")), 160);
                    expectedRateEffect = clipText(firstNotBlank(raw.get("expected_rate_effect"), raw.get("rate_effect"), raw.get("expected_effect")), 180);
                    issue = clipText(firstNotBlank(raw.get("issue"), raw.get("problem")), 140);
                    action = clipText(firstNotBlank(raw.get("action"), raw.get("rewrite_goal"), raw.get("fix")), 220);
                    acceptance = clipText(raw.get("acceptance"), 220);
                } else {
                    issue = "LLM 诊断项 " + (i + 1);
                    action = clipText(rawItem, 220);
                    acceptance = "改写后该问题不应继续形成 AI 味。";
                }
                if (!detectorFeature.isBlank() && !issue.contains(detectorFeature)) {
                    issue = ContentPayloads.blankDefault(issue, "LLM 诊断项 " + (i + 1)) + "（降低检测证据：" + detectorFeature + "）";
                }
                if (!expectedRateEffect.isBlank() && !acceptance.contains(expectedRateEffect)) {
                    acceptance = (acceptance.isBlank() ? "" : acceptance + "；") + "低 AI 率目标：" + expectedRateEffect;
                }
                if (!ContentPayloads.text(issue).isBlank() || !ContentPayloads.text(action).isBlank()) {
                    result.add(fixAction(
                            "llm_block_action_%02d".formatted(result.size() + 1),
                            ContentPayloads.blankDefault(issue, "块级 AI 味风险"),
                            ContentPayloads.blankDefault(action, "改写当前块句首、转场、解释链或段尾，使检测证据消失。"),
                            ContentPayloads.blankDefault(acceptance, "改后不应继续保留该检测证据，且不新增事实。")
                    ));
                }
            }
        }
        if (result.isEmpty()) {
            result.add(fixAction(
                    "llm_block_action_01",
                    ContentPayloads.blankDefault(why, "当前逻辑块存在 AI 味风险"),
                    "重排当前块句首、转场、解释链和段尾收束，保留事实边界。",
                    "改后不应继续沿用原来的模型化推进骨架。"
            ));
        }
        return result;
    }

    /**
     * 构造长文块级修订指导。
     *
     * @param block     规划块
     * @param diagnosis 块诊断
     * @param actions   修订动作
     * @return 修订指导
     */
    private String longFormRevisionDirective(PayloadObject block, PayloadObject diagnosis, PayloadArray actions) {
        List<String> lines = new ArrayList<>();
        lines.add("LLM 识别阶段修改指导书：");
        lines.add("- 风险等级：" + ContentPayloads.valueOrEmpty(diagnosis.get("risk_level")));
        PayloadArray labels = normalizeTextArray(diagnosis.array("risk_labels"), 8);
        if (!labels.isEmpty()) {
            lines.add("- 主观风险标签：" + joinLabels(labels, 6));
        }
        PayloadArray features = normalizeTextArray(diagnosis.array("detector_features"), 6);
        if (!features.isEmpty()) {
            lines.add("- 检测器会抓的证据：" + joinLabels(features, 6));
        }
        String casebookBasis = longFormCasebookBasisLine(diagnosis.array("casebook_risk_basis"));
        if (!casebookBasis.isBlank()) {
            lines.add("- 案例库依据：" + casebookBasis);
        }
        String why = ContentPayloads.valueOrEmpty(diagnosis.get("why_ai_like"));
        if (!why.isBlank()) {
            lines.add("- 为什么像 AI：" + why);
        }
        PayloadArray evidence = normalizeTextArray(diagnosis.array("evidence"), 6);
        if (!evidence.isEmpty()) {
            lines.add("- 证据片段：" + joinLabels(evidence, 4).replace("、", " / "));
        }
        String targetAfter = ContentPayloads.valueOrEmpty(diagnosis.get("target_after_rewrite"));
        if (!targetAfter.isBlank()) {
            lines.add("- 改后目标：" + targetAfter);
        }
        String rewritePriority = ContentPayloads.valueOrEmpty(diagnosis.get("rewrite_priority"));
        if (!rewritePriority.isBlank()) {
            lines.add("- 降率优先级：" + rewritePriority);
        }
        String goal = ContentPayloads.valueOrEmpty(diagnosis.get("rewrite_goal"));
        if (!goal.isBlank()) {
            lines.add("- 修改目标：" + goal);
        }
        if (actions != null && !actions.isEmpty()) {
            lines.add("- 必须执行：");
            for (int i = 0; i < actions.size() && i < 6; i++) {
                PayloadObject action = actions.object(i);
                if (action != null) {
                    lines.add("  - " + ContentPayloads.valueOrEmpty(action.get("issue")) + "：" + ContentPayloads.valueOrEmpty(action.get("action")) + "；验收：" + ContentPayloads.valueOrEmpty(action.get("acceptance")));
                }
            }
        }
        PayloadArray doNot = normalizeTextArray(diagnosis.array("do_not"), 6);
        if (!doNot.isEmpty()) {
            lines.add("- 不要做：" + joinLabels(doNot, 6));
        }
        PayloadArray preserve = normalizeTextArray(diagnosis.array("preserve"), 6);
        if (!preserve.isEmpty()) {
            lines.add("- 必须保留：" + joinLabels(preserve, 6));
        }
        lines.add("- 原文边界：" + clipText(firstNotBlank(block.get("source_text"), block.get("excerpt")), 160));
        return String.join("\n", lines);
    }

    /**
     * 构造长文案例库依据说明。
     *
     * @param basis 案例库依据数组
     * @return 案例库依据说明
     */
    private String longFormCasebookBasisLine(PayloadArray basis) {
        List<String> values = new ArrayList<>();
        for (int i = 0; basis != null && i < basis.size() && values.size() < 4; i++) {
            Object raw = basis.get(i);
            if (raw instanceof PayloadObject item) {
                String label = firstNotBlank(item.get("label"), item.get("case_id"));
                String detail = firstNotBlank(item.get("rewrite_direction"), item.get("why_relevant"));
                String text = ContentPayloads.text(label);
                if (!ContentPayloads.text(detail).isBlank()) {
                    text = text.isBlank() ? ContentPayloads.text(detail) : text + ": " + ContentPayloads.text(detail);
                }
                if (!text.isBlank()) {
                    values.add(clipText(text, 160));
                }
            } else {
                String text = clipText(raw, 160);
                if (!text.isBlank()) {
                    values.add(text);
                }
            }
        }
        return String.join("、", values);
    }

    /**
     * 合并长文检测报告。
     *
     * @param contentFormat   正文格式
     * @param planning        分块规划
     * @param overview        全文总览
     * @param blockDiagnoses  逐块诊断
     * @param calibration     最终校准
     * @param overviewResult    全文总览调用结果
     * @param calibrationResult 最终校准调用结果
     * @return 检测报告
     */
    private PayloadObject mergeLongFormDetectionReport(String contentFormat, PayloadObject planning, PayloadObject overview, PayloadArray blockDiagnoses, PayloadObject calibration, int modelCallCount, int retryCalls, int retrySuccessCount, LongFormJsonStageResult overviewResult, LongFormJsonStageResult calibrationResult) {
        PayloadObject diagnosis = new PayloadObject();
        diagnosis.put("overall_ai_risk", calibration.get("overall_ai_risk"));
        diagnosis.put("risk_summary", firstNotBlank(calibration.get("risk_summary"), overview.get("overview_summary")));
        diagnosis.put("risk_labels", normalizeTextArray(calibration.array("risk_labels"), 8));
        diagnosis.put("distribution", calibration.object("distribution") == null ? fallbackLongFormDistribution(blockDiagnoses) : calibration.object("distribution"));
        diagnosis.put("detector_simulation", calibration.object("detector_simulation") == null ? new PayloadObject() : calibration.object("detector_simulation"));
        diagnosis.put("casebook_risk_basis", limitedArray(jsonArrayValue(firstNonEmptyValue(calibration.get("casebook_risk_basis"), overview.get("casebook_risk_basis"))), 10));
        diagnosis.put("global_rewrite_guide", normalizeTextArray(jsonArrayValue(firstNonEmptyValue(calibration.get("global_rewrite_guide"), overview.get("global_rewrite_guide"))), 12));
        diagnosis.put("do_not", normalizeTextArray(jsonArrayValue(firstNonEmptyValue(calibration.get("do_not"), overview.get("do_not"))), 10));

        PayloadObject report = new PayloadObject();
        report.put("profile", LLM_LONG_FORM_DIAGNOSIS_PROFILE);
        report.put("source_format", contentFormat);
        report.put("diagnosis_source", "llm_primary");
        report.put("detection_mode", "deep");
        report.put("rewrite_plan_version", "llm_director_then_editor_v1");
        report.put("llm_diagnosis", diagnosis);
        report.put("blocks", blockDiagnoses);
        report.put("high_risk_block_ids", longFormHighRiskBlockIds(blockDiagnoses));
        report.put("fix_actions", globalLlmFixActions(diagnosis));
        report.put("acceptance_checks", normalizeLongFormGlobalAcceptance(calibration.array("acceptance_checks"), report.array("fix_actions")));
        report.put("problems", normalizeTextArray(diagnosis.array("risk_labels"), 8));
        report.put("global_rewrite_guide", globalRewriteGuide(diagnosis));
        PayloadObject pipeline = new PayloadObject();
        pipeline.put("profile", LLM_LONG_FORM_DIAGNOSIS_PROFILE);
        pipeline.put("mode", "deep");
        pipeline.put("model_call_count", modelCallCount);
        pipeline.put("block_planning_calls", 1);
        pipeline.put("block_planning_source", ContentPayloads.blankDefault(planning.get("block_planning_source"), "llm_primary"));
        pipeline.put("block_planning_error", ContentPayloads.valueOrEmpty(planning.get("block_planning_error")));
        pipeline.put("overview_calls", overviewResult == null ? 1 : overviewResult.callCount());
        pipeline.put("overview_retry_calls", overviewResult == null ? 0 : overviewResult.retryCalls());
        pipeline.put("overview_retry_success_count", overviewResult == null ? 0 : overviewResult.retrySuccessCount());
        pipeline.put("block_calls", blockDiagnoses.size());
        pipeline.put("block_retry_calls", retryCalls);
        pipeline.put("block_retry_success_count", retrySuccessCount);
        pipeline.put("block_fallback_diagnosis_count", longFormRecoveredBlockCount(blockDiagnoses));
        pipeline.put("calibration_calls", calibrationResult == null ? 1 : calibrationResult.callCount());
        pipeline.put("calibration_retry_calls", calibrationResult == null ? 0 : calibrationResult.retryCalls());
        pipeline.put("calibration_retry_success_count", calibrationResult == null ? 0 : calibrationResult.retrySuccessCount());
        pipeline.put("planned_block_count", blockDiagnoses.size());
        pipeline.put("diagnosed_block_count", blockDiagnoses.size());
        pipeline.put("recovered_block_count", longFormRecoveredBlockCount(blockDiagnoses));
        pipeline.put("strategy", "llm_block_planning_plus_overview_plus_planned_block_diagnosis_plus_final_calibration");
        pipeline.put("block_planning_summary", ContentPayloads.valueOrEmpty(firstNotBlank(planning.get("block_planning_summary"), planning.get("plan_summary"))));
        pipeline.put("block_planning_coverage_note", ContentPayloads.valueOrEmpty(firstNotBlank(planning.get("block_planning_coverage_note"), planning.get("coverage_note"))));
        report.put("diagnosis_pipeline", pipeline);
        PayloadObject contract = new PayloadObject();
        contract.put("block_planning_stage", "第一步由大模型按全文语义、标题结构、字数和注意力负载规划逻辑块。");
        contract.put("diagnosis_stage", "长文检测采用大模型分块规划、全文总览、规划逻辑块逐块诊断和最终校准。");
        contract.put("rewrite_stage", "改写阶段复用检测阶段逻辑块和 LLM 修改指导书，不重新自由诊断。");
        contract.put("local_rules", "本地逻辑只做原文结构、事实格式、空输出和无变化护栏。");
        report.put("stage_contract", contract);
        return report;
    }

    /**
     * 统计使用保守兜底恢复的诊断块数量。
     *
     * @param blocks 检测块
     * @return 恢复块数量
     */
    private int longFormRecoveredBlockCount(PayloadArray blocks) {
        int count = 0;
        for (int i = 0; blocks != null && i < blocks.size(); i++) {
            PayloadObject block = blocks.object(i);
            PayloadObject diagnosis = block == null ? null : block.object("llm_diagnosis");
            PayloadObject recovery = diagnosis == null ? null : diagnosis.object("recovery");
            if (recovery != null && recovery.booleanValue("recovered")) {
                count++;
            }
        }
        return count;
    }

    /**
     * 构造长文全局验收项。
     *
     * @param rawChecks 原验收项
     * @param actions   兜底动作
     * @return 验收项
     */
    private PayloadArray normalizeLongFormGlobalAcceptance(PayloadArray rawChecks, PayloadArray actions) {
        PayloadArray checks = new PayloadArray();
        if (rawChecks != null) {
            for (int i = 0; i < rawChecks.size() && checks.size() < 8; i++) {
                PayloadObject raw = rawChecks.object(i);
                if (raw == null) {
                    continue;
                }
                PayloadObject item = new PayloadObject();
                item.put("check_id", "llm_global_check_%02d".formatted(checks.size() + 1));
                item.put("issue", ContentPayloads.valueOrEmpty(raw.get("issue")));
                item.put("action", ContentPayloads.valueOrEmpty(raw.get("action")));
                item.put("acceptance", ContentPayloads.blankDefault(raw.get("acceptance"), "改后全文不再保留该类 AI 味，且不新增事实。"));
                item.put("method", "llm_diagnosis_acceptance");
                checks.add(item);
            }
        }
        return checks.isEmpty() ? acceptanceChecksFromActions(actions, "llm_global") : checks;
    }

    /**
     * 构造长文高风险块 ID 列表。
     *
     * @param blocks 检测块
     * @return 高风险块 ID
     */
    private PayloadArray longFormHighRiskBlockIds(PayloadArray blocks) {
        PayloadArray result = new PayloadArray();
        for (int i = 0; blocks != null && i < blocks.size(); i++) {
            PayloadObject block = blocks.object(i);
            PayloadObject diagnosis = block == null ? null : block.object("llm_diagnosis");
            String level = ContentPayloads.valueOrEmpty(diagnosis == null ? "" : diagnosis.get("risk_level"));
            String blockId = ContentPayloads.valueOrEmpty(block == null ? "" : block.get("block_id"));
            if (Set.of("high", "medium").contains(level) && !blockId.isBlank()) {
                result.add(blockId);
            }
        }
        return result;
    }

    /**
     * 根据块诊断生成兜底分布。
     *
     * @param blocks 检测块
     * @return 分布
     */
    private PayloadObject fallbackLongFormDistribution(PayloadArray blocks) {
        int human = 0;
        int suspect = 0;
        int ai = 0;
        for (int i = 0; blocks != null && i < blocks.size(); i++) {
            PayloadObject diagnosis = blocks.object(i) == null ? null : blocks.object(i).object("llm_diagnosis");
            String level = ContentPayloads.valueOrEmpty(diagnosis == null ? "" : diagnosis.get("risk_level"));
            if ("high".equals(level)) {
                ai++;
            } else if ("medium".equals(level)) {
                suspect++;
            } else {
                human++;
            }
        }
        int total = Math.max(1, human + suspect + ai);
        PayloadObject result = new PayloadObject();
        result.put("human", roundDouble(human * 100.0 / total));
        result.put("suspect", roundDouble(suspect * 100.0 / total));
        result.put("ai", roundDouble(ai * 100.0 / total));
        return result;
    }

    /**
     * 把对象转成文本数组。
     *
     * @param value 原对象
     * @return 文本数组
     */
    private PayloadArray jsonArrayValue(Object value) {
        if (value instanceof PayloadArray array) {
            return array;
        }
        PayloadArray result = new PayloadArray();
        String text = ContentPayloads.text(value);
        if (!text.isBlank()) {
            result.add(text);
        }
        return result;
    }

    /**
     * 返回第一个非空原始值。
     *
     * @param values 候选值
     * @return 非空值；没有时返回空字符串
     */
    private Object firstNonEmptyValue(Object... values) {
        for (Object value : values) {
            if (value instanceof PayloadArray array && !array.isEmpty()) {
                return array;
            }
            if (value instanceof PayloadObject object && !object.isEmpty()) {
                return object;
            }
            if (!ContentPayloads.text(value).isBlank()) {
                return value;
            }
        }
        return "";
    }

    /**
     * 把大模型检测报告合并进质量结果。
     *
     * @param seedQuality   本地种子质量结果
     * @param report        模型检测报告
     * @param contentFormat 正文格式
     * @param detectionMode 检测模式
     * @return 合并后的质量结果
     */
    private PayloadObject applyLlmDetectionReport(PayloadObject seedQuality, PayloadObject report, String contentFormat, String detectionMode) {
        if (report == null || report.isEmpty()) {
            throw new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID);
        }
        PayloadObject normalizedReport = normalizeLlmRewriteReport(report, contentFormat, detectionMode);
        PayloadObject quality = seedQuality == null ? new PayloadObject() : new PayloadObject(seedQuality);
        PayloadObject diagnosis = normalizedReport.object("llm_diagnosis");
        if (diagnosis == null) {
            diagnosis = new PayloadObject();
        }
        double score = llmDetectionScore(normalizedReport);
        PayloadObject localSnapshot = new PayloadObject();
        localSnapshot.put("composite_score", quality.get("composite_score"));
        localSnapshot.put("label", quality.get("label"));
        localSnapshot.put("distribution", quality.get("distribution"));
        localSnapshot.put("paragraphs", quality.get("paragraphs"));
        localSnapshot.put("sections", quality.get("sections"));
        localSnapshot.put("humanizer", quality.get("humanizer"));
        quality.put("pre_llm_quality_snapshot", localSnapshot);
        quality.put("rewrite_report", normalizedReport);
        quality.put("score_source", "llm_primary");
        quality.put("detection_source", "llm_primary");
        quality.put("llm_diagnosis", diagnosis);
        quality.put("composite_score", score);
        quality.put("label", qualityLabel(score));
        PayloadArray uiBlocks = llmDetectionBlocksForUi(normalizedReport);
        if (!uiBlocks.isEmpty()) {
            quality.put("paragraphs", uiBlocks);
            quality.put("sections", uiBlocks);
            quality.put("distribution", llmDetectionDistribution(uiBlocks, diagnosis));
        }
        quality.put("humanizer", llmHumanizerPayload(score, diagnosis, normalizedReport));
        PayloadObject scoreBreakdown = quality.object("score_breakdown");
        if (scoreBreakdown == null) {
            scoreBreakdown = new PayloadObject();
        }
        scoreBreakdown.put("llm_detection_score", score);
        scoreBreakdown.put("display_score_source", "llm_primary");
        quality.put("score_breakdown", scoreBreakdown);

        PayloadObject llmDetection = new PayloadObject();
        llmDetection.put("profile", ContentPayloads.blankDefault(normalizedReport.get("profile"), "structured_ai_taste_diagnosis_for_rewrite_v2"));
        llmDetection.put("source_format", contentFormat);
        llmDetection.put("diagnosis_source", ContentPayloads.blankDefault(normalizedReport.get("diagnosis_source"), "llm_primary"));
        llmDetection.put("mode", ContentPayloads.blankDefault(normalizedReport.get("detection_mode"), detectionMode));
        llmDetection.put("overall_ai_risk", diagnosis.get("overall_ai_risk"));
        llmDetection.put("display_score", score);
        llmDetection.put("block_count", normalizedReport.array("blocks") == null ? 0 : normalizedReport.array("blocks").size());
        llmDetection.put("high_risk_block_count", normalizedReport.array("high_risk_block_ids") == null ? 0 : normalizedReport.array("high_risk_block_ids").size());
        llmDetection.put("diagnosis_pipeline", normalizedReport.object("diagnosis_pipeline") == null ? new PayloadObject() : normalizedReport.object("diagnosis_pipeline"));
        quality.put("llm_detection", llmDetection);
        return quality;
    }

    /**
     * 归一化大模型检测报告，补齐执行阶段需要的块级指导字段。
     *
     * @param report        模型原始报告
     * @param contentFormat 正文格式
     * @param detectionMode 检测模式
     * @return 归一化后的报告
     */
    private PayloadObject normalizeLlmRewriteReport(PayloadObject report, String contentFormat, String detectionMode) {
        PayloadObject normalized = PayloadObject.parseObject(PayloadObject.toJSONString(report));
        if (normalized == null) {
            normalized = new PayloadObject();
        }
        normalized.put("profile", ContentPayloads.blankDefault(normalized.get("profile"), "structured_ai_taste_diagnosis_for_rewrite_v2"));
        normalized.put("source_format", ContentPayloads.blankDefault(normalized.get("source_format"), contentFormat));
        normalized.put("diagnosis_source", ContentPayloads.blankDefault(normalized.get("diagnosis_source"), "llm_primary"));
        normalized.put("detection_mode", ContentPayloads.blankDefault(normalized.get("detection_mode"), detectionMode));
        normalized.put("rewrite_plan_version", ContentPayloads.blankDefault(normalized.get("rewrite_plan_version"), "llm_director_then_editor_v1"));
        PayloadObject diagnosis = normalized.object("llm_diagnosis");
        if (diagnosis == null) {
            diagnosis = new PayloadObject();
            normalized.put("llm_diagnosis", diagnosis);
        }
        if (!diagnosis.containsKey("overall_ai_risk") && normalized.containsKey("overall_ai_risk")) {
            diagnosis.put("overall_ai_risk", normalized.get("overall_ai_risk"));
        }
        if (ContentPayloads.text(diagnosis.get("risk_summary")).isBlank() && normalized.containsKey("risk_summary")) {
            diagnosis.put("risk_summary", normalized.get("risk_summary"));
        }
        if (diagnosis.object("distribution") == null && normalized.object("distribution") != null) {
            diagnosis.put("distribution", normalized.object("distribution"));
        }
        if (diagnosis.array("casebook_risk_basis") == null && normalized.array("casebook_risk_basis") != null) {
            diagnosis.put("casebook_risk_basis", normalized.array("casebook_risk_basis"));
        }
        if (diagnosis.array("global_rewrite_guide") == null && normalized.array("global_rewrite_guide") != null) {
            diagnosis.put("global_rewrite_guide", normalized.array("global_rewrite_guide"));
        }
        if (diagnosis.array("do_not") == null && normalized.array("do_not") != null) {
            diagnosis.put("do_not", normalized.array("do_not"));
        }
        PayloadArray blocks = normalized.array("blocks");
        if (blocks == null) {
            blocks = new PayloadArray();
        }
        PayloadArray mergedBlocks = new PayloadArray();
        PayloadArray highRiskIds = normalizeTextArray(normalized.array("high_risk_block_ids"), 80);
        int total = blocks.size();
        for (int i = 0; i < blocks.size(); i++) {
            PayloadObject block = blocks.object(i);
            if (block == null) {
                continue;
            }
            PayloadObject normalizedBlock = normalizeLlmRewriteBlock(block, i + 1, total);
            String blockId = normalizedBlock.string("block_id");
            if (normalizedBlock.booleanValue("candidate") && !arrayContainsText(highRiskIds, blockId)) {
                highRiskIds.add(blockId);
            }
            mergedBlocks.add(normalizedBlock);
        }
        normalized.put("blocks", mergedBlocks);
        normalized.put("high_risk_block_ids", highRiskIds);
        if (normalized.object("diagnosis_pipeline") == null) {
            normalized.put("diagnosis_pipeline", llmDiagnosisPipeline(contentFormat, detectionMode));
        }
        if (normalized.object("stage_contract") == null) {
            normalized.put("stage_contract", llmStageContract());
        }
        if (normalized.array("fix_actions") == null || normalized.array("fix_actions").isEmpty()) {
            normalized.put("fix_actions", globalLlmFixActions(diagnosis));
        }
        if (normalized.array("acceptance_checks") == null || normalized.array("acceptance_checks").isEmpty()) {
            normalized.put("acceptance_checks", acceptanceChecksFromActions(normalized.array("fix_actions"), "llm_global"));
        }
        if (normalized.array("problems") == null || normalized.array("problems").isEmpty()) {
            PayloadArray problems = normalizeTextArray(diagnosis.array("risk_labels"), 10);
            String summary = clipText(diagnosis.get("risk_summary"), 160);
            if (problems.isEmpty() && !summary.isBlank()) {
                problems.add(summary);
            }
            normalized.put("problems", problems);
        }
        if (ContentPayloads.text(normalized.get("global_rewrite_guide")).isBlank()) {
            normalized.put("global_rewrite_guide", globalRewriteGuide(diagnosis));
        }
        return normalized;
    }

    /**
     * 归一化单个检测块。
     *
     * @param block 块级原始报告
     * @param index 块序号
     * @param total 块总数
     * @return 归一化后的检测块
     */
    private PayloadObject normalizeLlmRewriteBlock(PayloadObject block, int index, int total) {
        PayloadObject normalized = PayloadObject.parseObject(PayloadObject.toJSONString(block));
        if (normalized == null) {
            normalized = new PayloadObject();
        }
        String blockId = ContentPayloads.blankDefault(normalized.get("block_id"), "block_%03d".formatted(index));
        String role = ContentPayloads.blankDefault(normalized.get("role"), llmBlockRole(index, total));
        PayloadObject diagnosis = normalized.object("llm_diagnosis");
        if (diagnosis == null) {
            diagnosis = new PayloadObject();
            normalized.put("llm_diagnosis", diagnosis);
        }
        String riskLevel = normalizeLlmRiskLevel(firstNotBlank(diagnosis.get("risk_level"), normalized.get("risk_level")));
        PayloadArray labels = normalizeTextArray(diagnosis.array("risk_labels"), 10);
        String sourceText = firstNotBlank(normalized.get("source_text"), normalized.get("original_text"), normalized.get("text"), normalized.get("source_excerpt"), normalized.get("excerpt"));
        String excerpt = ContentPayloads.blankDefault(normalized.get("excerpt"), clipText(sourceText, 220));
        String why = clipText(firstNotBlank(diagnosis.get("why_ai_like"), normalized.get("why_ai_like"), normalized.get("revision_directive")), 240);
        String directive = ContentPayloads.blankDefault(firstNotBlank(normalized.get("revision_directive"), normalized.get("rewrite_goal")), defaultRevisionDirective(riskLevel, labels, why));
        PayloadArray actions = firstJsonArray(normalized, "fix_actions", "rewrite_actions", "actions");
        if (actions == null || actions.isEmpty()) {
            actions = blockFixActions(riskLevel, labels, why, directive);
        }
        PayloadArray checks = normalized.array("acceptance_checks");
        if (checks == null || checks.isEmpty()) {
            checks = acceptanceChecksFromActions(actions, blockId + "_accept");
        }
        diagnosis.put("risk_level", riskLevel);
        diagnosis.put("risk_labels", labels);
        diagnosis.put("casebook_risk_basis", limitedArray(jsonArrayValue(firstNonEmptyValue(
                diagnosis.get("casebook_risk_basis"),
                normalized.get("casebook_risk_basis"),
                normalized.get("casebook_basis")
        )), 8));
        diagnosis.put("why_ai_like", why);
        normalized.put("index", index);
        normalized.put("block_id", blockId);
        normalized.put("role", role);
        normalized.put("source_text", sourceText);
        normalized.put("original_text", ContentPayloads.blankDefault(normalized.get("original_text"), sourceText));
        normalized.put("excerpt", excerpt);
        normalized.put("char_count", intValue(normalized.get("char_count"), compactText(sourceText).length()));
        normalized.put("problems", blockProblems(normalized, labels, why));
        normalized.put("fix_actions", actions);
        normalized.put("acceptance_checks", checks);
        normalized.put("intensity", ContentPayloads.blankDefault(normalized.get("intensity"), llmDiagnosisIntensity(riskLevel, role)));
        normalized.put("risk_weight", intValue(normalized.get("risk_weight"), llmDiagnosisRiskWeight(riskLevel)));
        normalized.put("candidate", normalized.containsKey("candidate") ? normalized.booleanValue("candidate") : Set.of("high", "medium").contains(riskLevel));
        normalized.put("rewrite_mode", ContentPayloads.blankDefault(normalized.get("rewrite_mode"), llmDiagnosisRewriteMode(riskLevel, role)));
        normalized.put("preserve_rules", normalized.array("preserve_rules") == null ? defaultPreserveRules() : normalized.array("preserve_rules"));
        normalized.put("risk_report", normalizedRiskReport(normalized.object("risk_report"), labels, riskLevel));
        normalized.put("quality", normalized.object("quality") == null ? new PayloadObject() : normalized.object("quality"));
        if (normalized.array("casebook_cases") == null || normalized.array("casebook_cases").isEmpty()) {
            attachCasebookToDetectionBlock(normalized, sourceText, 6);
        }
        normalized.put("casebook_cases", normalized.array("casebook_cases") == null ? new PayloadArray() : normalized.array("casebook_cases"));
        normalized.put("casebook_actions", normalized.array("casebook_actions") == null ? casebookActions(normalized.array("casebook_cases"), 6) : normalized.array("casebook_actions"));
        normalized.put("revision_directive", directive);
        return normalized;
    }

    /**
     * 构造大模型诊断流程元数据。
     *
     * @param contentFormat 正文格式
     * @param detectionMode 检测模式
     * @return 诊断流程元数据
     */
    private PayloadObject llmDiagnosisPipeline(String contentFormat, String detectionMode) {
        PayloadObject pipeline = new PayloadObject();
        pipeline.put("source", "llm_primary");
        pipeline.put("mode", ContentPayloads.blankDefault(detectionMode, "deep"));
        pipeline.put("source_format", ContentPayloads.blankDefault(contentFormat, "markdown"));
        pipeline.put("planning_stage", "llm_block_planning");
        pipeline.put("diagnosis_stage", "llm_ai_taste_diagnosis");
        pipeline.put("rewrite_stage", "directive_driven_rewrite");
        return pipeline;
    }

    /**
     * 构造检测报告阶段约束。
     *
     * @return 阶段约束
     */
    private PayloadObject llmStageContract() {
        PayloadObject contract = new PayloadObject();
        contract.put("block_planning_stage", "先按全文语义、标题结构、字数和注意力负载规划检测块。");
        contract.put("diagnosis_stage", "由大模型负责评分、分布、分块风险和修改指导书。");
        contract.put("rewrite_stage", "改写阶段只执行本次修改指导书并复用分块方案，不重新自由诊断。");
        contract.put("local_rules", "本地逻辑只做事实、格式、空输出、无变化和验收护栏。");
        return contract;
    }

    /**
     * 从全文诊断生成全局修订动作。
     *
     * @param diagnosis 全文诊断
     * @return 修订动作列表
     */
    private PayloadArray globalLlmFixActions(PayloadObject diagnosis) {
        PayloadArray labels = normalizeTextArray(diagnosis == null ? null : diagnosis.array("risk_labels"), 8);
        PayloadArray guides = normalizeTextArray(diagnosis == null ? null : diagnosis.array("global_rewrite_guide"), 8);
        String issue = labels.isEmpty() ? "全文 AI 味风险" : joinLabels(labels, 3);
        String action = guides.isEmpty() ? "按分块指导书拆掉模板化承接、过顺解释链和统一段尾。" : ContentPayloads.text(guides.get(0));
        String acceptance = "改后正文应保留事实边界，同时不再依赖固定连接词、泛化总结和完整闭环段落推进。";
        PayloadArray actions = new PayloadArray();
        actions.add(fixAction("global_action_01", issue, action, acceptance));
        return actions;
    }

    /**
     * 构造全局改写指导文本。
     *
     * @param diagnosis 全文诊断
     * @return 指导文本
     */
    private String globalRewriteGuide(PayloadObject diagnosis) {
        PayloadArray guides = normalizeTextArray(diagnosis == null ? null : diagnosis.array("global_rewrite_guide"), 8);
        PayloadArray doNot = normalizeTextArray(diagnosis == null ? null : diagnosis.array("do_not"), 8);
        List<String> lines = new ArrayList<>();
        if (guides.isEmpty()) {
            lines.add("执行阶段只按本次块级修改指导书改写，不重新自由诊断。");
            lines.add("统一处理句首、转场、解释链、段尾和句长节奏，避免模板化推进。");
        } else {
            for (Object guide : guides) {
                String text = ContentPayloads.text(guide);
                if (!text.isBlank()) {
                    lines.add(text);
                }
            }
        }
        if (!doNot.isEmpty()) {
            lines.add("全局禁止：" + joinLabels(doNot, 6));
        }
        lines.add("不新增事实、数据、采访、案例或个人经历。");
        return String.join("\n", lines);
    }

    /**
     * 推断检测块在文章中的角色。
     *
     * @param index 当前序号
     * @param total 总数
     * @return 块角色
     */
    private String llmBlockRole(int index, int total) {
        return llmBlockRole("", index, total);
    }

    /**
     * 按正文内容和位置推断检测块角色。
     *
     * @param blockText 块正文
     * @param index     当前序号
     * @param total     总数
     * @return 块角色
     */
    private String llmBlockRole(String blockText, int index, int total) {
        String text = ContentPayloads.valueOrEmpty(blockText);
        String compact = text.replaceAll("\\s+", "");
        if (index <= 1) {
            if (!Pattern.compile("(?m)^\\s*#{1,3}\\s+").matcher(text).find()) {
                return "lead";
            }
        }
        if ((total > 1 && index == total) || Pattern.compile("(?:风险提示|最后|结尾|财报落地之后|真正的考验|回头看)").matcher(compact).find()) {
            return "closing";
        }
        if (LIST_LINE_PATTERN.matcher(text).find()) {
            return "list";
        }
        if (LONG_FORM_DATA_ROLE_PATTERN.matcher(text).find()) {
            return "data";
        }
        if (text.contains("“") && text.contains("”")) {
            return "quote";
        }
        return "section";
    }

    /**
     * 归一化大模型风险等级。
     *
     * @param value 原始等级
     * @return 标准等级
     */
    private String normalizeLlmRiskLevel(String value) {
        String text = ContentPayloads.text(value).toLowerCase(Locale.ROOT).replace("_", "-");
        if (Set.of("high", "ai", "heavy", "rebuild", "高").contains(text)) {
            return "high";
        }
        if (Set.of("medium", "mid", "suspect", "中").contains(text)) {
            return "medium";
        }
        if (Set.of("protect", "safe", "keep", "保护").contains(text)) {
            return "protect";
        }
        return "low";
    }

    /**
     * 构造默认块级修订指导。
     *
     * @param riskLevel 风险等级
     * @param labels    风险标签
     * @param why       风险说明
     * @return 修订指导
     */
    private String defaultRevisionDirective(String riskLevel, PayloadArray labels, String why) {
        List<String> lines = new ArrayList<>();
        lines.add("LLM 识别阶段修改指导书：");
        lines.add("- 风险等级：" + riskLevel);
        if (labels != null && !labels.isEmpty()) {
            lines.add("- 主观风险标签：" + joinLabels(labels, 6));
        }
        if (!ContentPayloads.text(why).isBlank()) {
            lines.add("- 为什么像 AI：" + why);
        }
        lines.add("- 必须执行：拆掉该块里最明显的模板化承接、过顺解释链和泛化段尾，保留事实边界。");
        lines.add("- 验收方式：原高风险摘录不能完整残留，修改后仍能看出原文核心判断。");
        return String.join("\n", lines);
    }

    /**
     * 构造块级修订动作。
     *
     * @param riskLevel 风险等级
     * @param labels    风险标签
     * @param why       风险说明
     * @param directive 修改指导
     * @return 动作列表
     */
    private PayloadArray blockFixActions(String riskLevel, PayloadArray labels, String why, String directive) {
        String issue = labels == null || labels.isEmpty() ? riskLevelLabel(riskLevel) : joinLabels(labels, 3);
        String action = ContentPayloads.blankDefault(directive, "按该块风险标签压低模板化表达，保留原有事实边界。");
        String acceptance = "改后不应完整保留原高风险摘录，也不能新增事实、数据、采访或个人经历。";
        if (!ContentPayloads.text(why).isBlank()) {
            acceptance = "已处理“" + clipText(why, 80) + "”，且不新增事实、数据、采访或个人经历。";
        }
        PayloadArray actions = new PayloadArray();
        actions.add(fixAction("block_action_01", issue, action, acceptance));
        return actions;
    }

    /**
     * 构造单个修订动作对象。
     *
     * @param id         动作 ID
     * @param issue      问题
     * @param action     动作
     * @param acceptance 验收标准
     * @return 修订动作
     */
    private PayloadObject fixAction(String id, String issue, String action, String acceptance) {
        PayloadObject item = new PayloadObject();
        item.put("action_id", id);
        item.put("issue", ContentPayloads.valueOrEmpty(issue));
        item.put("action", ContentPayloads.valueOrEmpty(action));
        item.put("acceptance", ContentPayloads.valueOrEmpty(acceptance));
        return item;
    }

    /**
     * 从修订动作派生验收项。
     *
     * @param actions 动作列表
     * @param prefix  验收 ID 前缀
     * @return 验收项列表
     */
    private PayloadArray acceptanceChecksFromActions(PayloadArray actions, String prefix) {
        PayloadArray checks = new PayloadArray();
        if (actions == null) {
            return checks;
        }
        for (int i = 0; i < actions.size(); i++) {
            PayloadObject action = actions.object(i);
            if (action == null) {
                continue;
            }
            PayloadObject item = new PayloadObject();
            item.put("check_id", "%s_%02d".formatted(ContentPayloads.blankDefault(prefix, "accept"), i + 1));
            item.put("issue", ContentPayloads.valueOrEmpty(action.get("issue")));
            item.put("acceptance", ContentPayloads.blankDefault(action.get("acceptance"), "改后文本必须解决对应问题，并保留原文事实边界。"));
            item.put("method", "llm_diagnosis_acceptance");
            checks.add(item);
        }
        return checks;
    }

    /**
     * 构造块级问题列表。
     *
     * @param block  检测块
     * @param labels 风险标签
     * @param why    风险说明
     * @return 问题列表
     */
    private PayloadArray blockProblems(PayloadObject block, PayloadArray labels, String why) {
        PayloadArray existing = block == null ? null : block.array("problems");
        if (existing != null && !existing.isEmpty()) {
            return existing;
        }
        PayloadArray problems = normalizeTextArray(labels, 10);
        if (problems.isEmpty() && !ContentPayloads.text(why).isBlank()) {
            problems.add(clipText(why, 120));
        }
        return problems;
    }

    /**
     * 返回大模型指导的修订强度。
     *
     * @param riskLevel 风险等级
     * @param role      块角色
     * @return 修订强度
     */
    private String llmDiagnosisIntensity(String riskLevel, String role) {
        if ("high".equals(riskLevel)) {
            return Set.of("lead", "closing").contains(ContentPayloads.text(role)) ? "rebuild" : "heavy";
        }
        if ("medium".equals(riskLevel)) {
            return "medium";
        }
        if ("protect".equals(riskLevel)) {
            return "protect";
        }
        return "light";
    }

    /**
     * 返回大模型指导的风险权重。
     *
     * @param riskLevel 风险等级
     * @return 风险权重
     */
    private int llmDiagnosisRiskWeight(String riskLevel) {
        return switch (ContentPayloads.text(riskLevel)) {
            case "high" -> 18;
            case "medium" -> 11;
            case "protect" -> 1;
            default -> 4;
        };
    }

    /**
     * 返回大模型指导的改写模式。
     *
     * @param riskLevel 风险等级
     * @param role      块角色
     * @return 改写模式
     */
    private String llmDiagnosisRewriteMode(String riskLevel, String role) {
        if ("high".equals(riskLevel) && Set.of("lead", "closing").contains(ContentPayloads.text(role))) {
            return "rebuild";
        }
        if (Set.of("high", "medium").contains(riskLevel)) {
            return "conservative";
        }
        return "single";
    }

    /**
     * 构造默认保留规则。
     *
     * @return 保留规则列表
     */
    private PayloadArray defaultPreserveRules() {
        PayloadArray rules = new PayloadArray();
        rules.add("不新增事实、数据、采访、案例或个人经历。");
        rules.add("保留标题层级、表格、引用、列表、图片占位和风险提示位置。");
        rules.add("保留原文核心判断、事实边界和信息顺序。");
        return rules;
    }

    /**
     * 归一化块级风险报告。
     *
     * @param riskReport 原风险报告
     * @param labels     风险标签
     * @param riskLevel  风险等级
     * @return 风险报告
     */
    private PayloadObject normalizedRiskReport(PayloadObject riskReport, PayloadArray labels, String riskLevel) {
        PayloadObject result = riskReport == null ? new PayloadObject() : riskReport;
        if (result.array("risk_labels") == null || result.array("risk_labels").isEmpty()) {
            result.put("risk_labels", labels == null ? new PayloadArray() : labels);
        }
        result.putIfAbsent("risk_level", riskLevel);
        result.putIfAbsent("source", "llm_primary");
        return result;
    }

    /**
     * 执行文章 AI 味降低改写。
     *
     * @param user      当前用户
     * @param articleId 文章 ID
     * @param payload   内部请求负载
     * @return 动作响应结果
     */
    OperationResult reduceArticleAi(UserRefDTO user, Long articleId, PayloadObject payload) {
        PayloadObject options = reduceAiRewriteOptions(objectPayload(payload), false);
        requireAigcCommand(user, options, COMMAND_REDUCE_AI);
        return rewriteArticleForHumanTone(user, articleId, options, false);
    }

    /**
     * 执行文章人味修订。
     *
     * @param user      当前用户
     * @param articleId 文章 ID
     * @param payload   内部请求负载
     * @return 动作响应结果
     */
    OperationResult humanizeArticle(UserRefDTO user, Long articleId, PayloadObject payload) {
        PayloadObject options = reduceAiRewriteOptions(objectPayload(payload), true);
        requireAigcCommand(user, options, COMMAND_HUMANIZE_ARTICLE);
        return rewriteArticleForHumanTone(user, articleId, options, true);
    }

    /**
     * 构造降 AI 改写内部选项。
     *
     * @param rawOptions 原始请求选项
     * @param humanize   是否来自人味修订入口
     * @return 归一化后的内部选项
     */
    private PayloadObject reduceAiRewriteOptions(PayloadObject rawOptions, boolean humanize) {
        PayloadObject options = new PayloadObject();
        if (rawOptions != null) {
            options.putAll(rawOptions);
        }
        String tier = normalizedReduceAiTier(options);
        options.put("reduce_ai_tier", tier);
        options.put("reduce_ai_strength", reduceAiStrength(tier));
        options.put("reduce_ai_target", normalizedReduceAiTarget(options));
        options.put("ai_taste_mode", "deep");
        options.put("reduce_ai_mode", "deep");
        options.put("force_humanize_rewrite", true);
        options.put("manual_humanize_rewrite", true);
        options.put("reduce_ai_rate", true);
        options.put("reduce_ai_prompt_only_pipeline", true);
        options.put("reduce_ai_allow_second_pass", false);
        options.put("reduce_ai_source", clipText(firstNotBlank(options.get("source"), options.get("reduce_ai_source"), humanize ? "humanize_rewrite" : "manual"), 80));
        if (Set.of("light", "standard").contains(tier)) {
            options.put("disable_reduce_ai_p_verification", true);
            options.put("reduce_ai_p_repair_rounds", 0);
        }
        return options;
    }

    /**
     * 按当前文章内容执行全文修订。
     *
     * @param user       当前用户
     * @param articleId  文章 ID
     * @param options    修订选项
     * @param humanize   是否来自人味修订入口
     * @return 动作响应结果
     */
    private OperationResult rewriteArticleForHumanTone(UserRefDTO user, Long articleId, PayloadObject options, boolean humanize) {
        PayloadObject rewriteOptions = reduceAiRewriteOptions(options, humanize);
        WorkspaceArticleResult resolved = resolveWorkspaceArticle(user.userId(), articleId);
        if (resolved.article() == null) {
            return failure(resolved.code());
        }
        TbArticle article = resolved.article();
        ContentBundle content = articleSourceContent(article);
        if (content.body().isBlank()) {
            return failure(Code.CONTENT_BODY_INVALID);
        }

        PlatformAccountShellDTO account = platformAccountService.shellByIdOrNull(user.userId(), article.getAccountId());
        PayloadObject sourcePayload = parsePayloadObject(article.getSourcePayloadJson());
        PayloadObject beforeQuality = parsePayloadObject(article.getQualityJson());
        PayloadObject review = draftReview(content.body(), content.contentFormat(), rewriteOptions, beforeQuality);
        PreflightDetectionResult detectionResult = ensureReduceAiPreflightDetection(user, article, content, beforeQuality);
        beforeQuality = toJsonObject(detectionResult.quality());
        attachPreflightDetectionToReview(review, beforeQuality);
        if (!detectionResult.errorMessage().isBlank()) {
            return failure(Code.AIGC_DETECTION_FAILED);
        }
        if (shouldSkipRewriteByDetection(review, rewriteOptions)) {
            applyNoRewriteNeededReview(review, content.body(), content.contentFormat());
            return noRewriteNeededResponse(user, articleId, review, beforeQuality);
        }
        if (!textModelRuntimeService.ready(user, TextModelRuntimeService.ROLE_EXECUTOR)) {
            return failure(Code.TEXT_MODEL_CONFIG_INVALID);
        }
        String rewritten = rewriteBodyByDetectionBlocks(user, account, article, sourcePayload, rewriteOptions, content.contentFormat(), content.body(), review, humanize, null);
        if (rewritten == null) {
            String sourceForModel = content.body();
            HtmlProtection protection = new HtmlProtection(sourceForModel, null);
            if ("html".equals(content.contentFormat())) {
                protection = protectHtmlBlocks(sourceForModel);
                sourceForModel = protection.html();
            }

            String raw = textModelRuntimeService.invokeText(
                    user,
                    TextModelRuntimeService.ROLE_EXECUTOR,
                    reductionSystemPrompt(null, content.contentFormat()),
                    reductionUserPrompt(account, article, sourcePayload, rewriteOptions, content.contentFormat(), sourceForModel, review, beforeQuality, humanize),
                    0.35,
                    rewriteMaxTokens(content.body()),
                    240
            );
            rewritten = cleanModelBody(raw, content.contentFormat());
            if ("html".equals(content.contentFormat())) {
                rewritten = restoreHtmlBlocks(rewritten, toJsonObject(protection.protectedBlocks()));
            }
        }
        rewritten = stripLeadingTitle(rewritten, ContentPayloads.valueOrEmpty(article.getTitle()), content.contentFormat());
        validateRewriteBody(rewritten, content.contentFormat());
        if (!humanize && shouldRepairPrescriptionResiduals(rewriteOptions)) {
            rewritten = repairRewriteByPrescription(user, account, article, sourcePayload, rewriteOptions, content.contentFormat(), content.body(), rewritten, review, null);
        }
        applyReviewResult(review, content.body(), rewritten, content.contentFormat(), beforeQuality, rewriteOptions, humanize);
        PayloadArray failureReasons = review.array("rewrite_failure_reasons");
        if (truthy(rewriteOptions.get("manual_humanize_rewrite"))
                && doubleValue(review.get("change_ratio"), 0.0) <= 0.0001
                && failureReasons != null
                && !failureReasons.isEmpty()) {
            String reasonText = joinArrayItems(failureReasons, 3);
            String tierLabel = reduceTierLabel(ContentPayloads.blankDefault(rewriteOptions.get("reduce_ai_tier"), "standard"));
            review.put("no_effective_rewrite", true);
            review.put("applied_mode", "no_effective_rewrite");
            review.put("required_change_ratio", 0.0001);
            review.put("actual_change_ratio", doubleValue(review.get("change_ratio"), 0.0));
            review.put("message", tierLabel + "没有拿到可用修订结果，内容未更新。"
                    + (reasonText.isBlank() ? "正文模型返回内容未通过改写验收，请重试。" : "主要原因：" + reasonText));
            attachRewriteFailureDetails(review);
            return failure(Code.AIGC_REWRITE_FAILED);
        }

        String postcheckMode = "deep";
        String postcheckSource = reduceAiPostcheckSource(rewriteOptions);
        saveRewrittenArticle(article, sourcePayload, content.contentFormat(), rewritten, pendingQuality(beforeQuality, rewriteOptions, postcheckMode));
        scheduleQualityRefreshAfterCommit(user.userId(), articleId, postcheckSource, postcheckMode);
        ObjectNode responseNode = articleEditorService.editorPayload(user, articleId);
        if (responseNode == null) {
            return failure(Code.AIGC_REWRITE_FAILED);
        }
        PayloadObject response = toJsonObject(responseNode);
        PayloadObject articlePayload = response.object("article");
        PayloadObject responseQuality = articlePayload == null ? new PayloadObject() : articlePayload.object("quality");
        response.put("message", ContentPayloads.blankDefault(review.get("message"), "降低 AI 味道已完成，表格和文末提示已保留。"));
        response.put("draft_review", review);
        response.put("quality", responseQuality == null ? new PayloadObject() : responseQuality);
        response.put("needs_final_quality_check", true);
        response.put("quality_refresh_pending", true);
        Long commandId = aigcCommandId(rewriteOptions);
        if (commandId != null) {
            response.put("commandId", commandId);
        }
        return operationResult(Code.SUCCESS, response);
    }

    /**
     * 确保降 AI 改写前存在可用的大模型检测报告。
     *
     * @param user          当前用户
     * @param article       文章实体
     * @param content       正文内容
     * @param currentQuality 当前质量结果
     * @return 前置检测结果
     */
    private PreflightDetectionResult ensureReduceAiPreflightDetection(UserRefDTO user, TbArticle article, ContentBundle content, PayloadObject currentQuality) {
        String detectionMode = "deep";
        PayloadObject quality = currentQuality == null ? new PayloadObject() : new PayloadObject(currentQuality);
        if (hasReusableLlmDetection(quality, detectionMode)) {
            return new PreflightDetectionResult(toJsonNode(quality), "");
        }
        if (!textModelRuntimeService.ready(user, TextModelRuntimeService.ROLE_STRATEGY)) {
            return new PreflightDetectionResult(toJsonNode(quality), "AI 检测需要先配置可用的策略模型。");
        }
        try {
            PayloadObject seedQuality = enrichQualityWithCasebook(toJsonObject(articleQualityService.evaluateQuality(content.body(), content.contentFormat())), content.body(), content.contentFormat());
            quality = attachLlmDetectionReport(user, article, content, seedQuality, detectionMode);
        } catch (Exception ex) {
            String detail = ContentPayloads.valueOrEmpty(ex.getMessage());
            String reason = ex.getClass().getSimpleName() + (detail.isBlank() ? "" : "：" + detail);
            return new PreflightDetectionResult(toJsonNode(quality), "大模型 AI 检测失败：" + clipText(reason, 360));
        }
        if (!hasLlmDetectionGuide(quality) && !hasNoRewriteCandidateSignal(quality)) {
            return new PreflightDetectionResult(toJsonNode(quality), "AI 味降低前置检测没有生成可用的修改指导书。");
        }
        if (!hasQualityScore(quality)) {
            return new PreflightDetectionResult(toJsonNode(quality), "AI 味降低前置检测没有生成可用的整体评分。");
        }
        article.setQualityJson(ContentPayloads.toJsonString(quality));
        article.setUpdateTime(LocalDateTime.now());
        articleMapper.updateById(article);
        return new PreflightDetectionResult(toJsonNode(quality), "");
    }

    /**
     * 把前置检测报告补充到修订审阅结果。
     *
     * @param review  审阅结果
     * @param quality 前置检测质量结果
     */
    private void attachPreflightDetectionToReview(PayloadObject review, PayloadObject quality) {
        PayloadObject safeQuality = quality == null ? new PayloadObject() : quality;
        review.put("ai_taste_mode", "deep");
        review.put("quality_score", safeQuality.get("composite_score"));
        review.put("llm_detection", safeQuality.object("llm_detection") == null ? new PayloadObject() : safeQuality.object("llm_detection"));
        review.put("rewrite_report", safeQuality.object("rewrite_report") == null ? new PayloadObject() : safeQuality.object("rewrite_report"));
        review.put("llm_diagnosis", safeQuality.object("llm_diagnosis") == null ? new PayloadObject() : safeQuality.object("llm_diagnosis"));
        review.put("humanizer_hits", safeQuality.object("humanizer") == null ? new PayloadObject() : safeQuality.object("humanizer"));
    }

    /**
     * 判断前置检测是否表明当前正文无需改写。
     *
     * @param review  审阅结果
     * @param options 修订选项
     * @return 无需进入正文模型时返回 true
     */
    private boolean shouldSkipRewriteByDetection(PayloadObject review, PayloadObject options) {
        if (review == null || review.isEmpty()) {
            return false;
        }
        if (!thirdPartyReport(options).isBlank()) {
            return false;
        }
        if (hasLocalRewriteIssue(review)) {
            return false;
        }
        PayloadObject report = review.object("rewrite_report");
        if (report == null || report.isEmpty()) {
            return false;
        }
        PayloadArray highRiskIds = report.array("high_risk_block_ids");
        if (highRiskIds != null && !highRiskIds.isEmpty()) {
            return false;
        }
        return rewriteCandidateCount(report) == 0;
    }

    /**
     * 判断本地结构检测是否已经发现需要修订的问题。
     *
     * @param review 审阅结果
     * @return 存在本地修订问题时返回 true
     */
    private boolean hasLocalRewriteIssue(PayloadObject review) {
        return review.booleanValue("has_formulaic_skeleton")
                || review.booleanValue("has_fragmented_paragraphs")
                || review.booleanValue("has_stiff_list_structure");
    }

    /**
     * 统计检测报告中需要改写的候选块数量。
     *
     * @param report 检测报告
     * @return 候选块数量
     */
    private int rewriteCandidateCount(PayloadObject report) {
        PayloadArray blocks = report == null ? null : report.array("blocks");
        if (blocks == null || blocks.isEmpty()) {
            return 0;
        }
        PayloadArray highRiskIds = report.array("high_risk_block_ids");
        int count = 0;
        for (int i = 0; i < blocks.size(); i++) {
            PayloadObject block = blocks.object(i);
            if (block == null) {
                continue;
            }
            String blockId = ContentPayloads.text(block.get("block_id"));
            PayloadObject diagnosis = block.object("llm_diagnosis");
            String level = ContentPayloads.text(diagnosis == null ? block.get("risk_level") : diagnosis.get("risk_level")).toLowerCase(Locale.ROOT);
            boolean candidate = block.booleanValue("candidate");
            boolean listedHighRisk = arrayContainsText(highRiskIds, blockId);
            boolean explicitNeed = block.booleanValue("needs_rewrite") || block.booleanValue("needs_repair");
            int weight = intValue(block.get("risk_weight"), 0);
            if (candidate || listedHighRisk || explicitNeed || Set.of("high", "medium").contains(level) || weight >= 10) {
                count++;
            }
        }
        return count;
    }

    /**
     * 判断质量结果是否是有效的无候选检测结果。
     *
     * @param quality 质量结果
     * @return 可以作为无需改写依据时返回 true
     */
    private boolean hasNoRewriteCandidateSignal(PayloadObject quality) {
        if (quality == null || quality.isEmpty()) {
            return false;
        }
        PayloadObject report = quality.object("rewrite_report");
        if (report == null || report.isEmpty()) {
            return false;
        }
        String source = firstNotBlank(quality.get("score_source"), quality.get("detection_source"));
        if (!"llm_primary".equals(source) || !"llm_primary".equals(ContentPayloads.text(report.get("diagnosis_source")))) {
            return false;
        }
        PayloadArray highRiskIds = report.array("high_risk_block_ids");
        return (highRiskIds == null || highRiskIds.isEmpty()) && rewriteCandidateCount(report) == 0;
    }

    /**
     * 写入无需改写审阅字段。
     *
     * @param review        审阅结果
     * @param body          当前正文
     * @param contentFormat 正文格式
     */
    private void applyNoRewriteNeededReview(PayloadObject review, String body, String contentFormat) {
        String visibleText = reviewText(body, contentFormat);
        PayloadObject detail = noRewriteNeededDetail(review);
        String message = detail.string("reason");
        review.put("no_rewrite_needed", true);
        review.put("no_effective_rewrite", false);
        review.put("no_rewrite_needed_detail", detail);
        review.put("should_humanize", false);
        review.put("changed", false);
        review.put("change_ratio", 0.0);
        review.put("original_char_count", visibleCharCount(visibleText));
        review.put("final_char_count", visibleCharCount(visibleText));
        review.put("needs_final_quality_check", false);
        review.put("quality_refresh_pending", false);
        review.put("applied_mode", "no_rewrite_needed");
        review.put("message", message);
    }

    /**
     * 构造无需改写的明细字段。
     *
     * @param review 审阅结果
     * @return 无需改写明细
     */
    private PayloadObject noRewriteNeededDetail(PayloadObject review) {
        PayloadObject report = review == null ? null : review.object("rewrite_report");
        String reviewFormat = ContentPayloads.valueOrEmpty(review == null ? "" : review.get("content_format"));
        String sourceFormat = ContentPayloads.blankDefault(report == null ? "" : report.get("source_format"), reviewFormat);
        int totalCount = report == null || report.array("blocks") == null ? 0 : report.array("blocks").size();
        int candidateCount = rewriteCandidateCount(report);
        String formatLabel = "html".equals(sourceFormat) ? "HTML" : "Markdown";
        PayloadObject detail = new PayloadObject();
        detail.put("source_format", ContentPayloads.blankDefault(sourceFormat, "markdown"));
        detail.put("total_count", totalCount);
        detail.put("candidate_count", candidateCount);
        detail.put("reason", "AI 检测结果没有给出需要改写的 " + formatLabel + " 候选块。");
        return detail;
    }

    /**
     * 构造无需改写时的编辑器响应。
     *
     * @param user      当前用户
     * @param articleId 文章 ID
     * @param review    审阅结果
     * @param quality   当前质量结果
     * @return 动作响应结果
     */
    private OperationResult noRewriteNeededResponse(UserRefDTO user, Long articleId, PayloadObject review, PayloadObject quality) {
        ObjectNode responseNode = articleEditorService.editorPayload(user, articleId);
        if (responseNode == null) {
            return failure(Code.AIGC_DETECTION_FAILED);
        }
        PayloadObject response = toJsonObject(responseNode);
        PayloadObject articlePayload = response.object("article");
        PayloadObject responseQuality = articlePayload == null ? null : articlePayload.object("quality");
        if (responseQuality == null || responseQuality.isEmpty()) {
            responseQuality = quality == null ? new PayloadObject() : quality;
        }
        response.putIfAbsent("ok", true);
        response.put("message", review.string("message"));
        response.put("draft_review", review);
        response.put("quality", responseQuality);
        response.put("needs_final_quality_check", false);
        response.put("quality_refresh_pending", false);
        return operationResult(Code.SUCCESS, response);
    }

    /**
     * 解析文章正文和格式。
     *
     * @param article 文章实体
     * @return 正文内容
     */
    private ContentBundle articleSourceContent(TbArticle article) {
        PayloadObject sourcePayload = parsePayloadObject(article.getSourcePayloadJson());
        String contentFormat = resolveContentFormat(sourcePayload.get("template_kind"), sourcePayload.get("content_format"));
        String html = ContentPayloads.valueOrEmpty(article.getHtmlContent()).strip();
        if ("html".equals(contentFormat) || !html.isBlank()) {
            return new ContentBundle("html", html);
        }
        return new ContentBundle("markdown", ContentPayloads.valueOrEmpty(article.getMarkdownContent()).strip());
    }

    /**
     * 保存修订后的文章正文和版本快照。
     *
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param contentFormat 正文格式
     * @param rewritten     修订后正文
     * @param quality       质量状态
     */
    private void saveRewrittenArticle(TbArticle article, PayloadObject sourcePayload, String contentFormat, String rewritten, PayloadObject quality) {
        PayloadObject nextSourcePayload = new PayloadObject(sourcePayload);
        nextSourcePayload.put("content_format", contentFormat);
        article.setSourcePayloadJson(ContentPayloads.toJsonString(nextSourcePayload));
        if ("html".equals(contentFormat)) {
            article.setHtmlContent(rewritten);
            article.setMarkdownContent(htmlText(rewritten));
        } else {
            article.setMarkdownContent(rewritten);
            article.setHtmlContent("");
        }
        article.setQualityJson(ContentPayloads.toJsonString(quality));
        article.setUpdateTime(LocalDateTime.now());
        articleMapper.updateById(article);
        insertArticleVersion(article.getId(), nextVersionNo(article.getId()), rewritten);
    }

    /**
     * 插入文章版本快照。
     *
     * @param articleId      文章 ID
     * @param versionNo      版本号
     * @param versionContent 版本内容
     */
    private void insertArticleVersion(Long articleId, Integer versionNo, String versionContent) {
        TbArticleVersion version = new TbArticleVersion();
        LocalDateTime now = LocalDateTime.now();
        version.setArticleId(articleId);
        version.setVersionNo(versionNo);
        version.setMarkdownContent(ContentPayloads.valueOrEmpty(versionContent));
        version.setRefreshTime(0L);
        version.setVersion(0L);
        version.setDeleted(0);
        version.setCreateTime(now);
        version.setUpdateTime(now);
        articleVersionMapper.insert(version);
    }

    /**
     * 查询下一文章版本号。
     *
     * @param articleId 文章 ID
     * @return 下一版本号
     */
    private Integer nextVersionNo(Long articleId) {
        List<TbArticleVersion> versions = articleVersionMapper.selectList(new LambdaQueryWrapper<TbArticleVersion>()
                .eq(TbArticleVersion::getArticleId, articleId)
                .orderByDesc(TbArticleVersion::getVersionNo)
                .last("limit 1"));
        if (versions.isEmpty() || versions.getFirst().getVersionNo() == null) {
            return 1;
        }
        return versions.getFirst().getVersionNo() + 1;
    }

    /**
     * 构造待复检质量状态。
     *
     * @param beforeQuality 修订前质量结果
     * @param options       修订选项
     * @param mode          检测模式
     * @return 待复检质量状态
     */
    private PayloadObject pendingQuality(PayloadObject beforeQuality, PayloadObject options, String mode) {
        PayloadObject before = beforeQuality == null ? new PayloadObject() : beforeQuality;
        PayloadObject beforeReport = before.object("rewrite_report");
        PayloadObject beforePipeline = beforeReport == null ? null : beforeReport.object("diagnosis_pipeline");
        PayloadObject beforeDetection = before.object("llm_detection");
        PayloadArray beforeBlocks = beforeReport == null ? null : beforeReport.array("blocks");
        PayloadObject result = new PayloadObject();
        result.put("label", "检测中");
        result.putNull("composite_score");
        result.put("score_source", "llm_pending");
        result.put("detection_source", "llm_pending");
        result.put("pending_post_reduce_quality", true);
        PayloadObject detection = new PayloadObject();
        detection.put("status", "pending");
        detection.put("mode", ContentPayloads.blankDefault(mode, "deep"));
        detection.put("source", "reduce_ai_postcheck_async");
        detection.put("previous_score", before.get("composite_score"));
        detection.put("previous_distribution", before.get("distribution"));
        detection.put("previous_label", before.get("label"));
        result.put("llm_detection", detection);
        PayloadObject snapshot = new PayloadObject();
        snapshot.put("label", before.get("label"));
        snapshot.put("composite_score", before.get("composite_score"));
        snapshot.put("score_source", firstNotBlank(before.get("score_source"), before.get("detection_source")));
        snapshot.put("detection_mode", firstNotBlank(
                beforeReport == null ? "" : beforeReport.get("detection_mode"),
                beforePipeline == null ? "" : beforePipeline.get("mode"),
                beforeDetection == null ? "" : beforeDetection.get("mode")
        ));
        snapshot.put("block_count", beforeBlocks == null ? 0 : beforeBlocks.size());
        snapshot.put("distribution", before.get("distribution"));
        snapshot.put("requested_tier", ContentPayloads.blankDefault(options.get("reduce_ai_tier"), "standard"));
        result.put("previous_quality_snapshot", snapshot);
        return result;
    }

    /**
     * 构造改写后后台复检来源标记。
     *
     * @param options 修订选项
     * @return 复检来源
     */
    private String reduceAiPostcheckSource(PayloadObject options) {
        String tier = ContentPayloads.text(options == null ? "" : options.get("reduce_ai_tier")).toLowerCase(Locale.ROOT);
        if (!Set.of("light", "standard", "deep").contains(tier)) {
            tier = "standard";
        }
        return "reduce_ai_" + tier + "_postcheck_async";
    }

    /**
     * 在事务提交后调度改写质量复检。
     *
     * @param userId    用户 ID
     * @param articleId 文章 ID
     * @param source    复检来源
     * @param mode      检测模式
     */
    private void scheduleQualityRefreshAfterCommit(Long userId, Long articleId, String source, String mode) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                /**
                 * 事务提交后触发后台复检。
                 */
                @Override
                public void afterCommit() {
                    aigcQualityRefreshService.refreshAfterReduction(userId, articleId, source, mode);
                }
            });
            return;
        }
        aigcQualityRefreshService.refreshAfterReduction(userId, articleId, source, mode);
    }

    /**
     * 构造修订前审阅结果。
     *
     * @param sourceContent 正文内容
     * @param contentFormat 正文格式
     * @param options       修订选项
     * @param beforeQuality 修订前质量结果
     * @return 审阅结果
     */
    private PayloadObject draftReview(String sourceContent, String contentFormat, PayloadObject options, PayloadObject beforeQuality) {
        String reviewText = reviewText(sourceContent, contentFormat);
        PayloadObject quality = beforeQuality == null || beforeQuality.isEmpty()
                ? toJsonObject(articleQualityService.evaluateQuality(reviewText, "markdown"))
                : beforeQuality;
        PayloadObject structure = paragraphStructure(reviewText);
        PayloadObject review = new PayloadObject();
        review.put("content_format", contentFormat);
        review.put("markdown_char_count", reviewText.length());
        review.put("quality_score", quality.get("composite_score"));
        review.put("should_humanize", true);
        review.put("auto_humanize_enabled", false);
        review.put("has_formulaic_skeleton", !matchedMarkers(reviewText, FORMULAIC_MARKERS, 5).isEmpty());
        review.put("has_fragmented_paragraphs", intValue(structure.get("very_short_paragraph_count"), 0) >= 2);
        review.put("has_stiff_list_structure", hasStiffListStructure(reviewText));
        review.put("paragraph_structure", structure);
        review.put("formulaic_hits", matchedMarkers(reviewText, FORMULAIC_MARKERS, 5));
        review.put("humanizer_hits", quality.object("humanizer") == null ? new PayloadObject() : quality.object("humanizer"));
        String tier = normalizedReduceAiTier(options);
        String tierLabel = reduceTierLabel(tier);
        review.put("reduce_ai_tier", tier);
        review.put("reduce_ai_tier_label", reduceTierLabel(review.string("reduce_ai_tier")));
        review.put("ai_taste_mode", "deep");
        List<String> reasons = new ArrayList<>();
        reasons.add("用户手动触发人味修订");
        if (Boolean.TRUE.equals(review.booleanObject("has_fragmented_paragraphs"))) {
            reasons.add("检测到段落偏碎");
        }
        if (Boolean.TRUE.equals(review.booleanObject("has_stiff_list_structure"))) {
            reasons.add("检测到列表腔");
        }
        if (Boolean.TRUE.equals(review.booleanObject("has_formulaic_skeleton"))) {
            reasons.add("检测到模型连接词/骨架句");
        }
        review.put("reasons", reasons);
        review.put("summary", String.join("；", reasons.subList(0, Math.min(3, reasons.size()))));
        review.put("local_ai_judgement_skipped", true);
        review.putNull("quality_score");
        review.put("formulaic_hits", new PayloadArray());
        review.put("humanizer_hits", new PayloadObject());
        review.put("has_formulaic_skeleton", false);
        review.put("has_stiff_list_structure", false);
        review.put("summary", "deep".equals(tier)
                ? "用户手动触发 AI 味降低；本地 AI 味评分已跳过。"
                : "用户手动触发" + tierLabel + "修；本地 AI 味评分已跳过。");
        return review;
    }

    /**
     * 回写修订结果字段。
     *
     * @param review        审阅结果
     * @param beforeBody    修订前正文
     * @param afterBody     修订后正文
     * @param contentFormat 正文格式
     * @param beforeQuality 修订前质量结果
     * @param options       修订选项
     * @param humanize      是否人味修订
     */
    private void applyReviewResult(PayloadObject review, String beforeBody, String afterBody, String contentFormat, PayloadObject beforeQuality, PayloadObject options, boolean humanize) {
        String beforeText = reviewText(beforeBody, contentFormat);
        String afterText = reviewText(afterBody, contentFormat);
        PayloadObject guard = lengthGuard(beforeText, afterText);
        double changeRatio = textChangeRatio(beforeText, afterText);
        String tier = normalizedReduceAiTier(options);
        boolean standardPath = humanize || "light".equals(tier) || "standard".equals(tier);
        review.put("changed", changeRatio > 0.0001);
        review.put("change_ratio", changeRatio);
        review.put("original_char_count", visibleCharCount(beforeText));
        review.put("final_char_count", visibleCharCount(afterText));
        review.put("length_guard", guard);
        review.put("needs_final_quality_check", true);
        review.put("quality_refresh_pending", true);
        review.put("applied_mode", standardPath ? "standard_humanized" : "humanized");
        review.put("message", "降低 AI 味道已完成，表格和文末提示已保留。");
        attachRewriteAcceptanceReview(review, beforeBody, afterBody);
        attachReduceAiWorkflowReviewFields(review, beforeBody, afterBody, contentFormat, beforeQuality, options, guard);
        PayloadObject postReduceQuality = new PayloadObject();
        postReduceQuality.put("source", "llm_pending");
        postReduceQuality.put("status", "pending");
        postReduceQuality.put("before_score", review.get("quality_score"));
        postReduceQuality.putNull("after_score");
        PayloadObject safeBeforeQuality = beforeQuality == null ? new PayloadObject() : beforeQuality;
        postReduceQuality.put("before_distribution", safeBeforeQuality.get("distribution"));
        postReduceQuality.putNull("after_distribution");
        postReduceQuality.put("message", "正文已更新；降低后的整体 AI 评分将异步刷新，不阻塞改稿成功返回。");
        review.put("post_reduce_quality", postReduceQuality);
        attachRewriteFailureDetails(review);
    }

    /**
     * 补充降 AI 工作流审阅字段。
     *
     * @param review        审阅结果
     * @param beforeBody    修订前正文
     * @param afterBody     修订后正文
     * @param contentFormat 正文格式
     * @param beforeQuality 修订前质量结果
     * @param options       修订选项
     * @param guard         长度保护结果
     */
    private void attachReduceAiWorkflowReviewFields(PayloadObject review, String beforeBody, String afterBody, String contentFormat, PayloadObject beforeQuality, PayloadObject options, PayloadObject guard) {
        if (review == null) {
            return;
        }
        PayloadObject quality = beforeQuality == null ? new PayloadObject() : beforeQuality;
        PayloadObject report = review.object("rewrite_report");
        if (report == null || report.isEmpty()) {
            report = quality.object("rewrite_report");
        }
        if (report != null && !report.isEmpty()) {
            review.put("rewrite_plan", reduceAiRewritePlanSummary(report, contentFormat));
            review.put("llm_diagnosis", reduceAiLlmDiagnosisSummary(report, contentFormat));
        }
        if (!"fast".equals(ContentPayloads.text(review.get("ai_taste_mode")).toLowerCase(Locale.ROOT))) {
            attachStandardRewriteReviewSummary(review, contentFormat, options);
        }
        attachReduceAiDistributionReview(review, beforeBody, afterBody, contentFormat, quality);
        attachReduceAiLengthHarness(review, beforeBody, afterBody, contentFormat, guard);
        attachReduceAiStyleAnchor(review, beforeBody, contentFormat);
        attachReduceAiBudgetSummary(review, contentFormat, options);
        attachChangedRewriteDebug(review);
        attachWeakFastRewriteSignal(review);
    }

    /**
     * 构造降 AI 修改计划摘要。
     *
     * @param report        大模型检测报告
     * @param contentFormat 正文格式
     * @return 修改计划摘要
     */
    private PayloadObject reduceAiRewritePlanSummary(PayloadObject report, String contentFormat) {
        PayloadObject safeReport = report == null ? new PayloadObject() : report;
        PayloadObject riskReport = safeReport.object("risk_report");
        PayloadArray blocks = safeArray(safeReport.array("blocks"));
        PayloadObject diagnosis = safeReport.object("llm_diagnosis");
        PayloadObject summary = new PayloadObject();
        summary.put("profile", ContentPayloads.valueOrEmpty(safeReport.get("profile")));
        summary.put("diagnosis_source", ContentPayloads.valueOrEmpty(safeReport.get("diagnosis_source")));
        summary.put("overall_ai_risk", diagnosis == null ? null : diagnosis.get("overall_ai_risk"));
        summary.put("risk_summary", diagnosis == null ? "" : ContentPayloads.valueOrEmpty(diagnosis.get("risk_summary")));
        summary.put("detector_simulation", diagnosis == null || diagnosis.object("detector_simulation") == null ? new PayloadObject() : diagnosis.object("detector_simulation"));
        summary.put("source_format", ContentPayloads.blankDefault(contentFormat, "markdown"));
        summary.put("block_strategy", ContentPayloads.valueOrEmpty(safeReport.get("block_strategy")));
        summary.put("output_contract", "reduce_ai consumes quality.rewrite_report.blocks from aigc_quality");
        summary.put("total_units", blocks.size());
        summary.put("diagnosis_labels", limitedArray(riskReport == null ? new PayloadArray() : safeArray(riskReport.array("risk_labels")), 8));
        summary.put("problem_count", safeArray(safeReport.array("problems")).size());
        summary.put("acceptance_check_count", safeArray(safeReport.array("acceptance_checks")).size());
        summary.put("block_count", blocks.size());
        return summary;
    }

    /**
     * 构造降 AI 大模型诊断摘要。
     *
     * @param report        大模型检测报告
     * @param contentFormat 正文格式
     * @return 诊断摘要
     */
    private PayloadObject reduceAiLlmDiagnosisSummary(PayloadObject report, String contentFormat) {
        PayloadObject safeReport = report == null ? new PayloadObject() : report;
        PayloadObject diagnosis = safeReport.object("llm_diagnosis");
        PayloadArray blocks = safeArray(safeReport.array("blocks"));
        PayloadArray highRiskIds = safeArray(safeReport.array("high_risk_block_ids"));
        PayloadObject summary = new PayloadObject();
        summary.put("profile", ContentPayloads.valueOrEmpty(safeReport.get("profile")));
        summary.put("source_format", ContentPayloads.blankDefault(contentFormat, "markdown"));
        summary.put("diagnosis_source", ContentPayloads.valueOrEmpty(safeReport.get("diagnosis_source")));
        summary.put("reused_detection", true);
        summary.put("overall_ai_risk", diagnosis == null ? null : diagnosis.get("overall_ai_risk"));
        summary.put("block_count", blocks.size());
        summary.put("high_risk_block_count", highRiskIds.size());
        summary.put("diagnosis_pipeline", safeReport.object("diagnosis_pipeline") == null ? new PayloadObject() : safeReport.object("diagnosis_pipeline"));
        return summary;
    }

    /**
     * 补充标准改写摘要。
     *
     * @param review        审阅结果
     * @param contentFormat 正文格式
     * @param options       修订选项
     */
    private void attachStandardRewriteReviewSummary(PayloadObject review, String contentFormat, PayloadObject options) {
        PayloadObject existing = review.object("standard_rewrite");
        if (existing != null && !existing.isEmpty()) {
            return;
        }
        PayloadObject blockRewrite = review.object("block_rewrite");
        int totalCount = standardRewriteTotalCount(review, blockRewrite);
        int rewrittenCount = review.booleanValue("changed") ? standardRewriteRewrittenCount(blockRewrite, totalCount) : 0;
        int failedCount = standardRewriteFailedCount(review);
        PayloadObject summary = new PayloadObject();
        summary.put("source_format", ContentPayloads.blankDefault(contentFormat, "markdown"));
        summary.put("total_count", Math.max(0, totalCount));
        summary.put("rewritten_count", Math.max(0, rewrittenCount));
        summary.put("preserved_count", Math.max(0, totalCount - rewrittenCount));
        summary.put("failed_count", Math.max(0, failedCount));
        summary.put("model_role", "strategy");
        summary.put("p_verification", false);
        summary.put("repair_rounds", 0);
        summary.put("strength", reduceAiStrength(options));
        summary.put("selection_strategy", standardRewriteSelectionStrategy(blockRewrite));
        review.put("standard_rewrite", summary);
    }

    /**
     * 读取标准改写总单元数。
     *
     * @param review        审阅结果
     * @param blockRewrite  块级改写摘要
     * @return 总单元数
     */
    private int standardRewriteTotalCount(PayloadObject review, PayloadObject blockRewrite) {
        if (blockRewrite != null && intValue(blockRewrite.get("target_count"), 0) > 0) {
            return intValue(blockRewrite.get("target_count"), 0);
        }
        int reportCount = reviewRewriteReportBlockCount(review);
        return reportCount > 0 ? reportCount : 1;
    }

    /**
     * 读取标准改写已处理单元数。
     *
     * @param blockRewrite 块级改写摘要
     * @param totalCount   总单元数
     * @return 已处理单元数
     */
    private int standardRewriteRewrittenCount(PayloadObject blockRewrite, int totalCount) {
        if (blockRewrite != null && blockRewrite.booleanValue("applied")) {
            return Math.max(0, intValue(blockRewrite.get("target_count"), totalCount));
        }
        return Math.max(0, totalCount);
    }

    /**
     * 读取标准改写失败单元数。
     *
     * @param review 审阅结果
     * @return 失败单元数
     */
    private int standardRewriteFailedCount(PayloadObject review) {
        PayloadObject detail = review == null ? null : review.object("partial_rewrite_detail");
        PayloadArray missing = detail == null ? null : detail.array("missing_indexes");
        return missing == null ? 0 : missing.size();
    }

    /**
     * 读取标准改写强度。
     *
     * @param options 修订选项
     * @return 改写强度
     */
    private String reduceAiStrength(PayloadObject options) {
        String tier = normalizedReduceAiTier(options);
        if ("deep".equals(tier)) {
            return "strong";
        }
        return "light".equals(tier) ? "light" : "standard";
    }

    /**
     * 读取标准改写选择策略。
     *
     * @param blockRewrite 块级改写摘要
     * @return 选择策略
     */
    private String standardRewriteSelectionStrategy(PayloadObject blockRewrite) {
        if (blockRewrite != null && blockRewrite.booleanValue("applied")) {
            return "llm_rewrite_report_blocks";
        }
        return "full";
    }

    /**
     * 补充分布审阅摘要。
     *
     * @param review        审阅结果
     * @param beforeBody    修订前正文
     * @param afterBody     修订后正文
     * @param contentFormat 正文格式
     * @param beforeQuality 修订前质量结果
     */
    private void attachReduceAiDistributionReview(PayloadObject review, String beforeBody, String afterBody, String contentFormat, PayloadObject beforeQuality) {
        if (review.object("distribution_review") != null) {
            return;
        }
        PayloadObject afterQuality = toJsonObject(articleQualityService.evaluateQuality(reviewText(afterBody, contentFormat), "markdown"));
        PayloadArray reasons = reduceAiDistributionReasons(beforeQuality, afterQuality);
        PayloadObject distributionReview = new PayloadObject();
        distributionReview.put("scope", "final");
        distributionReview.put("strict", "deep".equals(ContentPayloads.text(review.get("reduce_ai_tier"))));
        distributionReview.put("before", beforeQuality == null || beforeQuality.object("distribution") == null ? new PayloadObject() : beforeQuality.object("distribution"));
        distributionReview.put("after", afterQuality.object("distribution") == null ? new PayloadObject() : afterQuality.object("distribution"));
        distributionReview.put("reasons", reasons);
        review.put("distribution_review", distributionReview);
    }

    /**
     * 构造分布审阅原因列表。
     *
     * @param beforeQuality 修订前质量结果
     * @param afterQuality  修订后质量结果
     * @return 原因列表
     */
    private PayloadArray reduceAiDistributionReasons(PayloadObject beforeQuality, PayloadObject afterQuality) {
        PayloadArray reasons = new PayloadArray();
        PayloadObject before = beforeQuality == null ? null : beforeQuality.object("distribution");
        PayloadObject after = afterQuality == null ? null : afterQuality.object("distribution");
        double beforeAi = doubleValue(before == null ? null : before.get("ai"), 0.0);
        double afterAi = doubleValue(after == null ? null : after.get("ai"), 0.0);
        double beforeSuspect = doubleValue(before == null ? null : before.get("suspect"), 0.0);
        double afterSuspect = doubleValue(after == null ? null : after.get("suspect"), 0.0);
        if (afterAi > beforeAi + 1.0) {
            reasons.add("改后 AI 分布占比没有下降。");
        }
        if (afterSuspect > beforeSuspect + 8.0) {
            reasons.add("改后疑似 AI 分布占比偏高。");
        }
        return limitedArray(reasons, 4);
    }

    /**
     * 补充长度审阅列表。
     *
     * @param review        审阅结果
     * @param beforeBody    修订前正文
     * @param afterBody     修订后正文
     * @param contentFormat 正文格式
     * @param guard         长度保护结果
     */
    private void attachReduceAiLengthHarness(PayloadObject review, String beforeBody, String afterBody, String contentFormat, PayloadObject guard) {
        PayloadArray records = review.array("length_harness");
        if (records == null) {
            records = new PayloadArray();
        }
        PayloadObject record = new PayloadObject();
        record.put("original", visibleCharCount(reviewText(beforeBody, contentFormat)));
        record.put("rewritten", visibleCharCount(reviewText(afterBody, contentFormat)));
        record.put("min", guard == null ? null : guard.get("min"));
        record.put("max", guard == null ? null : guard.get("max"));
        record.put("ok", guard == null || guard.booleanValue("ok"));
        record.put("reason", guard == null ? "" : ContentPayloads.valueOrEmpty(guard.get("reason")));
        records.add(record);
        review.put("length_harness", limitedArray(records, 120));
    }

    /**
     * 补充原文风格锚点。
     *
     * @param review        审阅结果
     * @param beforeBody    修订前正文
     * @param contentFormat 正文格式
     */
    private void attachReduceAiStyleAnchor(PayloadObject review, String beforeBody, String contentFormat) {
        if (review.object("style_anchor") != null) {
            return;
        }
        PayloadObject anchor = new PayloadObject();
        anchor.put("source_format", ContentPayloads.blankDefault(contentFormat, "markdown"));
        anchor.put("fingerprint", styleFingerprint(beforeBody));
        review.put("style_anchor", anchor);
    }

    /**
     * 补充改写预算摘要。
     *
     * @param review        审阅结果
     * @param contentFormat 正文格式
     * @param options       修订选项
     */
    private void attachReduceAiBudgetSummary(PayloadObject review, String contentFormat, PayloadObject options) {
        if (review.object("rewrite_budget") != null) {
            return;
        }
        PayloadObject report = review.object("rewrite_report");
        PayloadArray blocks = report == null ? new PayloadArray() : safeArray(report.array("blocks"));
        int plannedUnits = Math.max(1, blocks.isEmpty() ? intValue(review.object("standard_rewrite") == null ? null : review.object("standard_rewrite").get("total_count"), 1) : blocks.size());
        int candidateUnits = rewriteCandidateCount(report);
        int highRiskUnits = safeArray(report == null ? null : report.array("high_risk_block_ids")).size();
        int configured = intValue(options == null ? null : options.get("reduce_ai_max_model_calls"), 0);
        int requiredCalls = plannedUnits * 2;
        int plannedCalls = requiredCalls + Math.min(Math.max(1, highRiskUnits) * 2, 12);
        boolean strict = "deep".equals(ContentPayloads.text(review.get("reduce_ai_tier")));
        int maxCalls = configured > 0
                ? Math.max(4, configured)
                : strict ? Math.max(requiredCalls, plannedCalls + Math.max(2, highRiskUnits * 2)) : Math.max(requiredCalls, plannedCalls);
        PayloadObject budget = new PayloadObject();
        budget.put("version", "aigc_reduce_budget_v1");
        budget.put("source_format", ContentPayloads.blankDefault(contentFormat, "markdown"));
        budget.put("planned_units", plannedUnits);
        budget.put("candidate_units", Math.max(0, candidateUnits));
        budget.put("high_risk_units", Math.max(0, highRiskUnits));
        budget.put("max_model_calls", maxCalls);
        budget.put("used_model_calls", reduceAiUsedModelCalls(review));
        budget.put("skipped_model_calls", 0);
        budget.put("exhausted", false);
        review.put("rewrite_budget", budget);
    }

    /**
     * 估算本轮降 AI 主链路已使用的模型调用次数。
     *
     * @param review 审阅结果
     * @return 调用次数
     */
    private int reduceAiUsedModelCalls(PayloadObject review) {
        int count = 0;
        PayloadObject markdownBatch = review == null ? null : review.object("markdown_block_batch_rewrite");
        PayloadObject htmlBatch = review == null ? null : review.object("html_block_batch_rewrite");
        if (markdownBatch != null && intValue(markdownBatch.get("batch_count"), 0) > 0) {
            count += intValue(markdownBatch.get("batch_count"), 0);
        }
        if (htmlBatch != null && intValue(htmlBatch.get("batch_count"), 0) > 0) {
            count += intValue(htmlBatch.get("batch_count"), 0);
        }
        if (count == 0 && review != null && review.booleanValue("changed")) {
            count = 1;
        }
        PayloadArray verification = review == null ? null : review.array("p_verification");
        return count + (verification == null ? 0 : verification.size());
    }

    /**
     * 把有效改写时的内部原因转为调试摘要。
     *
     * @param review 审阅结果
     */
    private void attachChangedRewriteDebug(PayloadObject review) {
        if (review == null || !review.booleanValue("changed")) {
            return;
        }
        PayloadArray reasons = review.array("rewrite_failure_reasons");
        if (reasons != null && !reasons.isEmpty()) {
            review.put("rewrite_debug", limitedArray(reasons, 6));
        }
    }

    /**
     * 补充快速模式弱改写提示。
     *
     * @param review 审阅结果
     */
    private void attachWeakFastRewriteSignal(PayloadObject review) {
        if (review == null || !"fast".equals(ContentPayloads.text(review.get("ai_taste_mode")))) {
            return;
        }
        double ratio = doubleValue(review.get("change_ratio"), 0.0);
        if (review.booleanValue("changed") && ratio > 0.0 && ratio < 0.06) {
            review.put("weak_rewrite", true);
            review.put("weak_rewrite_reason", "快速模式本轮可感知改动偏轻；正文已保存，但如果目标是显著降 AI 味，建议切换深度模式。");
        }
    }

    /**
     * 判断当前修订是否允许执行指导书残留返修。
     *
     * @param options 修订选项
     * @return 允许执行返修时返回 true
     */
    private boolean shouldRepairPrescriptionResiduals(PayloadObject options) {
        PayloadObject safeOptions = options == null ? new PayloadObject() : options;
        if (truthy(safeOptions.get("disable_reduce_ai_p_verification"))) {
            return false;
        }
        return "deep".equals(ContentPayloads.text(safeOptions.get("reduce_ai_tier")).toLowerCase(Locale.ROOT))
                && maxPrescriptionRepairRounds(safeOptions) > 0;
    }

    /**
     * 根据前置检测报告优先执行块级修订。
     *
     * @param user          当前用户
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param options       修订选项
     * @param contentFormat 正文格式
     * @param sourceBody    修订前正文
     * @param review        审阅结果
     * @param humanize      是否人味修订
     * @return 块级修订正文；没有可用块级产出时返回 null
     */
    private String rewriteBodyByDetectionBlocks(UserRefDTO user, PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, PayloadObject options, String contentFormat, String sourceBody, PayloadObject review, boolean humanize, WorkspaceModelCaller caller) {
        PayloadArray targets = initialBlockRewriteTargets(review, options, humanize);
        PayloadObject summary = initialBlockRewriteSummary(contentFormat, options, targets);
        if (targets.isEmpty()) {
            summary.put("applied", false);
            summary.put("reason", "no_target_blocks");
            review.put("block_rewrite", summary);
            return null;
        }
        String rewritten = null;
        if ("markdown".equals(contentFormat)) {
            rewritten = repairMarkdownBlocksByPrescription(user, account, article, sourcePayload, options, sourceBody, sourceBody, review, targets, caller);
        } else if ("html".equals(contentFormat)) {
            rewritten = repairHtmlBlocksByPrescription(user, account, article, sourcePayload, options, sourceBody, sourceBody, review, targets, caller);
        }
        if (rewritten == null || textChangeRatio(sourceBody, rewritten) <= 0.0001) {
            summary.put("applied", false);
            summary.put("reason", "no_usable_block_rewrite");
            review.put("block_rewrite", summary);
            return null;
        }
        summary.put("applied", true);
        summary.put("change_ratio", textChangeRatio(sourceBody, rewritten));
        review.put("block_rewrite", summary);
        return rewritten;
    }

    /**
     * 构造首次块级修订目标。
     *
     * @param review   审阅结果
     * @param options  修订选项
     * @param humanize 是否人味修订
     * @return 块级修订目标数组
     */
    private PayloadArray initialBlockRewriteTargets(PayloadObject review, PayloadObject options, boolean humanize) {
        PayloadArray result = new PayloadArray();
        PayloadObject report = review == null ? null : review.object("rewrite_report");
        PayloadArray blocks = report == null ? null : report.array("blocks");
        PayloadArray highRiskIds = report == null ? new PayloadArray() : report.array("high_risk_block_ids");
        if (blocks == null || blocks.isEmpty()) {
            return result;
        }
        String tier = ContentPayloads.text(options == null ? "" : options.get("reduce_ai_tier")).toLowerCase(Locale.ROOT);
        boolean rewriteBroadly = humanize || "standard".equals(tier);
        int limit = blockRepairTargetLimit(options);
        for (int i = 0; i < blocks.size() && result.size() < limit; i++) {
            PayloadObject block = blocks.object(i);
            if (block == null) {
                continue;
            }
            String blockId = ContentPayloads.valueOrEmpty(block.get("block_id"));
            boolean shouldRewrite = rewriteBroadly || shouldVerifyPrescriptionBlock(block, highRiskIds);
            if (!shouldRewrite) {
                continue;
            }
            String sourceHtmlText = textFromPossibleHtml(ContentPayloads.valueOrEmpty(block.get("source_html")));
            String originalBlock = firstNotBlank(block.get("source_text"), block.get("original_text"), block.get("selected_text"), sourceHtmlText, block.get("excerpt"));
            if (compactText(originalBlock).length() < 4) {
                continue;
            }
            PayloadObject diagnosis = block.object("llm_diagnosis");
            PayloadObject target = new PayloadObject();
            target.put("source", "llm_rewrite_report");
            target.put("block_id", blockId);
            target.put("heading", ContentPayloads.valueOrEmpty(block.get("heading")));
            target.put("role", ContentPayloads.valueOrEmpty(block.get("role")));
            target.put("original_block", clipText(originalBlock, 1200));
            target.put("current_evidence", clipText(originalBlock, 800));
            target.put("evidence_after", clipText(originalBlock, 500));
            target.put("issue", clipText(firstNotBlank(diagnosis == null ? "" : diagnosis.get("why_ai_like"), block.get("revision_directive")), 400));
            target.put("repair_instruction", clipText(firstNotBlank(block.get("revision_directive"), diagnosis == null ? "" : diagnosis.get("rewrite_goal")), 500));
            target.put("revision_directive", clipText(block.get("revision_directive"), 500));
            target.put("fix_actions", limitedArray(safeArray(block.array("fix_actions")), 8));
            target.put("acceptance_checks", limitedArray(safeArray(block.array("acceptance_checks")), 8));
            target.put("intensity", ContentPayloads.valueOrEmpty(block.get("intensity")));
            target.put("risk_weight", intValue(block.get("risk_weight"), 0));
            target.put("rewrite_mode", ContentPayloads.valueOrEmpty(block.get("rewrite_mode")));
            target.put("source_text", clipText(block.get("source_text"), 1200));
            target.put("source_html", clipText(block.get("source_html"), 1800));
            target.put("selected_text", clipText(block.get("selected_text"), 1200));
            target.put("html_anchor", ContentPayloads.valueOrEmpty(block.get("html_anchor")));
            target.put("source_unit_count", intValue(block.get("source_unit_count"), 1));
            target.put("casebook_cases", limitedArray(safeArray(block.array("casebook_cases")), 6));
            target.put("casebook_actions", limitedArray(safeArray(block.array("casebook_actions")), 6));
            copySourceIndexArrayIfPresent(target, block, 24);
            copySourcePartsArrayIfPresent(target, block, 24);
            if (block.containsKey("source_index")) {
                target.put("source_index", intValue(block.get("source_index"), -1));
            }
            if (block.containsKey("source_start")) {
                target.put("source_start", intValue(block.get("source_start"), -1));
            }
            if (block.containsKey("source_end")) {
                target.put("source_end", intValue(block.get("source_end"), -1));
            }
            result.add(target);
        }
        return result;
    }

    /**
     * 复制块级来源单元序号数组。
     *
     * @param target 目标对象
     * @param source 来源检测块
     * @param limit  最大数量
     */
    private void copySourceIndexArrayIfPresent(PayloadObject target, PayloadObject source, int limit) {
        PayloadArray indexes = firstJsonArray(source, "source_unit_indexes", "source_indexes", "unit_indexes", "source_indices", "unit_indices");
        if (target == null || indexes.isEmpty()) {
            return;
        }
        target.put("source_unit_indexes", limitedArray(indexes, limit));
    }

    /**
     * 复制块级来源片段数组。
     *
     * @param target 目标对象
     * @param source 来源检测块
     * @param limit  最大数量
     */
    private void copySourcePartsArrayIfPresent(PayloadObject target, PayloadObject source, int limit) {
        PayloadArray parts = firstJsonArray(source, "source_parts", "source_segments", "selected_parts");
        if (target == null || parts.isEmpty()) {
            return;
        }
        target.put("source_parts", limitedArray(parts, limit));
    }

    /**
     * 构造首次块级修订摘要。
     *
     * @param contentFormat 正文格式
     * @param options       修订选项
     * @param targets       修订目标
     * @return 修订摘要
     */
    private PayloadObject initialBlockRewriteSummary(String contentFormat, PayloadObject options, PayloadArray targets) {
        PayloadObject summary = new PayloadObject();
        summary.put("source", "llm_rewrite_report");
        summary.put("mode", "block_first");
        summary.put("content_format", contentFormat);
        summary.put("target_count", targets == null ? 0 : targets.size());
        summary.put("target_block_ids", blockTargetIds(targets));
        summary.put("target_limit", blockRepairTargetLimit(options));
        return summary;
    }

    /**
     * 读取块级修订目标 ID。
     *
     * @param targets 修订目标
     * @return 目标 ID 列表
     */
    private PayloadArray blockTargetIds(PayloadArray targets) {
        PayloadArray result = new PayloadArray();
        for (int i = 0; targets != null && i < targets.size(); i++) {
            PayloadObject target = targets.object(i);
            String blockId = ContentPayloads.valueOrEmpty(target == null ? "" : target.get("block_id"));
            if (!blockId.isBlank()) {
                result.add(blockId);
            }
        }
        return result;
    }

    /**
     * 读取块级局部修订目标上限。
     *
     * @param options 修订选项
     * @return 目标上限
     */
    private int blockRepairTargetLimit(PayloadObject options) {
        int configured = intValue(options == null ? null : options.get("reduce_ai_block_repair_limit"), 0);
        if (configured > 0) {
            return Math.max(1, Math.min(12, configured));
        }
        return 8;
    }

    /**
     * 补充修订后的事实和样式验收结果。
     *
     * @param review     审阅结果
     * @param beforeBody 修订前正文
     * @param afterBody  修订后正文
     */
    private void attachRewriteAcceptanceReview(PayloadObject review, String beforeBody, String afterBody) {
        PayloadObject factCheck = hardFactCheck(beforeBody, afterBody);
        PayloadObject styleDrift = detectStyleDrift(beforeBody, afterBody);
        PayloadObject prescriptionAcceptance = prescriptionAcceptanceReview(review, beforeBody, afterBody);
        review.put("hard_fact_check", factCheck);
        review.put("style_drift", styleDrift);
        review.put("prescription_acceptance", prescriptionAcceptance);
        PayloadArray factIssues = factCheck.array("issues");
        if (factIssues != null && !factIssues.isEmpty()) {
            appendRewriteFailureReason(review, "硬事实校验：" + joinArrayItems(factIssues, 3));
        }
        PayloadArray styleFlags = styleDrift.array("flags");
        if (styleFlags != null && !styleFlags.isEmpty()) {
            appendRewriteFailureReason(review, "样式漂移：" + joinArrayItems(styleFlags, 3));
        }
        PayloadArray unresolved = prescriptionAcceptance.array("unresolved");
        if (unresolved != null && !unresolved.isEmpty()) {
            appendRewriteFailureReason(review, "指导书验收：" + joinPrescriptionIssues(unresolved, 3));
        }
    }

    /**
     * 根据指导书残留执行一次定向返修。
     *
     * @param user          当前用户
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param options       修订选项
     * @param contentFormat 正文格式
     * @param beforeBody    修订前正文
     * @param rewritten     首轮修订正文
     * @param review        审阅结果
     * @return 返修后的正文；无法返修时返回首轮正文
     */
    private String repairRewriteByPrescription(UserRefDTO user, PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, PayloadObject options, String contentFormat, String beforeBody, String rewritten, PayloadObject review, WorkspaceModelCaller caller) {
        PayloadObject firstAcceptance = prescriptionAcceptanceReview(review, beforeBody, rewritten);
        PayloadArray unresolved = firstAcceptance.array("unresolved");
        int maxRounds = maxPrescriptionRepairRounds(options);
        String current = rewritten;
        PayloadArray currentUnresolved = unresolved;
        if (currentUnresolved == null || currentUnresolved.isEmpty()) {
            PayloadObject verification = pAcceptanceVerification(user, account, article, sourcePayload, options, contentFormat, beforeBody, current, review, firstAcceptance, new PayloadArray(), 0, maxRounds, caller);
            appendPVerification(review, verification);
            if (verification.booleanValue("pass")) {
                return current;
            }
            currentUnresolved = verificationRepairItems(verification);
            if (currentUnresolved.isEmpty()) {
                return current;
            }
        }
        for (int round = 1; round <= maxRounds && currentUnresolved != null && !currentUnresolved.isEmpty(); round++) {
            PayloadObject verification = basePVerification(round, maxRounds, currentUnresolved.size());
            try {
                String repaired = null;
                if ("markdown".equals(contentFormat)) {
                    repaired = repairMarkdownBlocksByPrescription(user, account, article, sourcePayload, options, beforeBody, current, review, currentUnresolved, caller);
                } else if ("html".equals(contentFormat)) {
                    repaired = repairHtmlBlocksByPrescription(user, account, article, sourcePayload, options, beforeBody, current, review, currentUnresolved, caller);
                }
                if (repaired == null) {
                    String sourceForModel = current;
                    HtmlProtection repairProtection = new HtmlProtection(sourceForModel, null);
                    if ("html".equals(contentFormat)) {
                        repairProtection = protectHtmlBlocks(sourceForModel);
                        sourceForModel = repairProtection.html();
                    }
                    String raw = invokeDetection(caller,
                            user,
                            TextModelRuntimeService.ROLE_EXECUTOR,
                            reductionSystemPrompt(caller, contentFormat),
                            prescriptionRepairUserPrompt(account, article, sourcePayload, options, contentFormat, beforeBody, sourceForModel, review, currentUnresolved),
                            0.28,
                            rewriteMaxTokens(current),
                            240
                    );
                    repaired = cleanModelBody(raw, contentFormat);
                    if ("html".equals(contentFormat)) {
                        repaired = restoreHtmlBlocks(repaired, toJsonObject(repairProtection.protectedBlocks()));
                    }
                }
                repaired = stripLeadingTitle(repaired, ContentPayloads.valueOrEmpty(article.getTitle()), contentFormat);
                validateRewriteBody(repaired, contentFormat);
                PayloadObject finalAcceptance = prescriptionAcceptanceReview(review, beforeBody, repaired);
                PayloadObject acceptanceVerification = pAcceptanceVerification(user, account, article, sourcePayload, options, contentFormat, beforeBody, repaired, review, finalAcceptance, currentUnresolved, round, maxRounds, caller);
                verification.putAll(acceptanceVerification);
                verification.put("applied", textChangeRatio(current, repaired) > 0.0001);
                appendPVerification(review, verification);
                current = repaired;
                if (verification.booleanValue("pass")) {
                    return current;
                }
                currentUnresolved = verificationRepairItems(verification);
            } catch (Exception ex) {
                if (caller != null) throw ex instanceof RuntimeException runtime ? runtime : new BusinessException(Code.AIGC_REWRITE_FAILED);
                String detail = ContentPayloads.valueOrEmpty(ex.getMessage());
                verification.put("applied", false);
                verification.put("pass", false);
                verification.put("error", ex.getClass().getSimpleName() + (detail.isBlank() ? "" : "：" + clipText(detail, 180)));
                appendPVerification(review, verification);
                return current;
            }
        }
        return current;
    }

    /**
     * 构造 P 级验收基础记录。
     *
     * @param round            返修轮次
     * @param maxRounds        最大返修轮次
     * @param unresolvedBefore 返修前未解决数量
     * @return 验收记录
     */
    private PayloadObject basePVerification(int round, int maxRounds, int unresolvedBefore) {
        PayloadObject verification = new PayloadObject();
        verification.put("source", "llm_rewrite_report");
        verification.put("attempted", round > 0);
        verification.put("rounds", Math.max(0, round));
        verification.put("max_rounds", maxRounds);
        verification.put("unresolved_before", Math.max(0, unresolvedBefore));
        return verification;
    }

    /**
     * 执行 P 级验收并合并确定性指导书验收结果。
     *
     * @param user             当前用户
     * @param account          当前账号
     * @param article          文章实体
     * @param sourcePayload    来源负载
     * @param options          修订选项
     * @param contentFormat    正文格式
     * @param beforeBody       修订前正文
     * @param currentBody      当前正文
     * @param review           审阅结果
     * @param acceptance       确定性指导书验收
     * @param unresolvedBefore 返修前未解决项
     * @param round            返修轮次
     * @param maxRounds        最大返修轮次
     * @return P 级验收记录
     */
    private PayloadObject pAcceptanceVerification(
            UserRefDTO user,
            PlatformAccountShellDTO account,
            TbArticle article,
            PayloadObject sourcePayload,
            PayloadObject options,
            String contentFormat,
            String beforeBody,
            String currentBody,
            PayloadObject review,
            PayloadObject acceptance,
            PayloadArray unresolvedBefore,
            int round,
            int maxRounds,
            WorkspaceModelCaller caller
    ) {
        PayloadObject verification = basePVerification(round, maxRounds, unresolvedBefore == null ? 0 : unresolvedBefore.size());
        PayloadObject safeAcceptance = acceptance == null ? new PayloadObject() : acceptance;
        PayloadArray deterministicUnresolved = safeAcceptance.array("unresolved") == null ? new PayloadArray() : safeAcceptance.array("unresolved");
        verification.put("block_acceptance", pAcceptanceBlockCoverage(review));
        verification.put("unresolved_after", safeAcceptance.intValue("unresolved_count"));
        verification.put("checks_after", safeAcceptance.array("checks") == null ? new PayloadArray() : limitedArray(safeAcceptance.array("checks"), 12));
        verification.put("unresolved", limitedArray(deterministicUnresolved, 12));
        verification.put("p_acceptance_attempted", false);
        if (!deterministicUnresolved.isEmpty()) {
            verification.put("pass", false);
            verification.put("summary", "确定性指导书验收仍有残留。");
            return verification;
        }

        PayloadObject blockVerification = pBlockAcceptanceVerification(user, account, article, sourcePayload, contentFormat, beforeBody, currentBody, review, round, caller);
        verification.put("block_p_acceptance", blockVerification);
        if (blockVerification.intValue("target_block_count") > 0) {
            PayloadObject aggregate = blockVerification.object("p_acceptance");
            PayloadArray repairItems = blockVerification.array("repair_items") == null ? new PayloadArray() : blockVerification.array("repair_items");
            verification.put("p_acceptance_attempted", blockVerification.intValue("attempted_count") > 0);
            verification.put("p_acceptance", aggregate == null ? new PayloadObject() : aggregate);
            verification.put("risk_level_after", aggregate == null ? "" : ContentPayloads.valueOrEmpty(aggregate.get("risk_level_after")));
            verification.put("style_drift", aggregate == null ? "" : ContentPayloads.valueOrEmpty(aggregate.get("style_drift")));
            verification.put("llm_unresolved_count", blockVerification.intValue("unresolved_count"));
            verification.put("llm_new_issue_count", blockVerification.intValue("new_issue_count"));
            verification.put("summary", ContentPayloads.blankDefault(blockVerification.get("summary"), "逐块 P 级验收完成。"));
            if (!repairItems.isEmpty()) {
                verification.put("unresolved", repairItems);
                verification.put("unresolved_after", repairItems.size());
                verification.put("pass", false);
                return verification;
            }
            verification.put("pass", blockVerification.booleanValue("pass"));
            return verification;
        }

        PayloadObject verdict = llmPrescriptionAcceptance(user, account, article, sourcePayload, options, contentFormat, beforeBody, currentBody, review, round, caller);
        verification.put("p_acceptance_attempted", !verdict.booleanValue("skipped"));
        verification.put("p_acceptance", pAcceptanceRecord(verdict));
        verification.put("risk_level_after", ContentPayloads.valueOrEmpty(verdict.get("risk_level_after")));
        verification.put("style_drift", ContentPayloads.valueOrEmpty(verdict.get("style_drift")));
        verification.put("llm_unresolved_count", safeArray(verdict.array("unresolved")).size());
        verification.put("llm_new_issue_count", safeArray(verdict.array("new_issues")).size());
        verification.put("summary", ContentPayloads.blankDefault(verdict.get("summary"), verdict.booleanValue("skipped") ? "P 级大模型验收已跳过。" : "P 级大模型验收完成。"));
        if (verdict.booleanValue("needs_repair")) {
            PayloadArray repairItems = pVerdictRepairItems(verdict);
            verification.put("unresolved", repairItems);
            verification.put("unresolved_after", repairItems.size());
            verification.put("pass", false);
            return verification;
        }
        verification.put("pass", verdict.booleanValue("pass"));
        return verification;
    }

    /**
     * 对每个检测块执行独立 P 级验收。
     *
     * @param user          当前用户
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param contentFormat 正文格式
     * @param beforeBody    修订前正文
     * @param currentBody   当前正文
     * @param review        审阅结果
     * @param round         返修轮次
     * @return 逐块验收记录
     */
    private PayloadObject pBlockAcceptanceVerification(UserRefDTO user, PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, String contentFormat, String beforeBody, String currentBody, PayloadObject review, int round, WorkspaceModelCaller caller) {
        PayloadArray blocks = pAcceptanceTargetBlocks(review);
        PayloadObject result = new PayloadObject();
        PayloadArray records = new PayloadArray();
        PayloadArray repairItems = new PayloadArray();
        PayloadArray resolved = new PayloadArray();
        int attempted = 0;
        int skipped = 0;
        int unresolvedCount = 0;
        int newIssueCount = 0;
        for (int i = 0; i < blocks.size(); i++) {
            PayloadObject block = blocks.object(i);
            PayloadObject verdict = llmBlockPrescriptionAcceptance(user, account, article, sourcePayload, contentFormat, beforeBody, currentBody, review, block, round, caller);
            PayloadObject normalizedVerdict = enrichBlockVerdict(verdict, block);
            if (normalizedVerdict.booleanValue("skipped")) {
                skipped++;
            } else {
                attempted++;
            }
            PayloadArray blockResolved = safeArray(normalizedVerdict.array("resolved"));
            for (Object item : blockResolved) {
                if (resolved.size() < 24) {
                    resolved.add(item);
                }
            }
            unresolvedCount += safeArray(normalizedVerdict.array("unresolved")).size();
            newIssueCount += safeArray(normalizedVerdict.array("new_issues")).size();
            PayloadArray blockRepairItems = pVerdictRepairItems(normalizedVerdict);
            for (Object item : blockRepairItems) {
                if (repairItems.size() < 24) {
                    repairItems.add(item);
                }
            }
            if (records.size() < 48) {
                records.add(pBlockAcceptanceRecord(block, normalizedVerdict));
            }
        }
        boolean needsRepair = !repairItems.isEmpty();
        PayloadObject aggregate = new PayloadObject();
        aggregate.put("pass", !needsRepair);
        aggregate.put("needs_repair", needsRepair);
        aggregate.put("skipped", attempted == 0 && skipped > 0);
        aggregate.put("risk_level_after", needsRepair ? "medium" : "low");
        aggregate.put("style_drift", "none");
        aggregate.put("summary", needsRepair ? "逐块 P 级验收发现仍需返修的检测块。" : "逐块 P 级验收通过。");
        aggregate.put("resolved", resolved);
        aggregate.put("unresolved", repairItems);
        aggregate.put("new_issues", new PayloadArray());
        result.put("source", "llm_rewrite_report_block_acceptance");
        result.put("target_block_count", blocks.size());
        result.put("attempted_count", attempted);
        result.put("skipped_count", skipped);
        result.put("unresolved_count", unresolvedCount);
        result.put("new_issue_count", newIssueCount);
        result.put("repair_items", repairItems);
        result.put("records", records);
        result.put("p_acceptance", pAcceptanceRecord(aggregate));
        result.put("pass", !needsRepair);
        result.put("needs_repair", needsRepair);
        result.put("summary", aggregate.string("summary"));
        return result;
    }

    /**
     * 查询需要逐块 P 级验收的检测块。
     *
     * @param review 审阅结果
     * @return 检测块数组
     */
    private PayloadArray pAcceptanceTargetBlocks(PayloadObject review) {
        PayloadArray result = new PayloadArray();
        PayloadObject report = review == null ? null : review.object("rewrite_report");
        PayloadArray blocks = report == null ? null : report.array("blocks");
        PayloadArray highRiskIds = report == null ? new PayloadArray() : report.array("high_risk_block_ids");
        if (blocks == null || blocks.isEmpty()) {
            return result;
        }
        for (int i = 0; i < blocks.size(); i++) {
            PayloadObject block = blocks.object(i);
            if (block != null && shouldVerifyPrescriptionBlock(block, highRiskIds)) {
                result.add(block);
            }
        }
        return result;
    }

    /**
     * 调用策略模型执行 P 级验收。
     *
     * @param user          当前用户
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param options       修订选项
     * @param contentFormat 正文格式
     * @param beforeBody    修订前正文
     * @param currentBody   当前正文
     * @param review        审阅结果
     * @param round         返修轮次
     * @return 归一化后的 P 级验收结果
     */
    private PayloadObject llmPrescriptionAcceptance(UserRefDTO user, PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, PayloadObject options, String contentFormat, String beforeBody, String currentBody, PayloadObject review, int round, WorkspaceModelCaller caller) {
        if (caller == null && !textModelRuntimeService.ready(user, TextModelRuntimeService.ROLE_STRATEGY)) {
            return skippedPAcceptance("P 级验收需要可用的策略模型。");
        }
        try {
            String raw = invokeDetection(caller,
                    user,
                    TextModelRuntimeService.ROLE_STRATEGY,
                    reviewPrompt(caller, Template.ACCEPT),
                    pAcceptanceUserPrompt(account, article, sourcePayload, contentFormat, beforeBody, currentBody, review, round),
                    0.12,
                    1400,
                    240
            );
            var verdict = parseModelJson(raw);
            if (caller != null && (verdict.get("pass") == null || !verdict.get("pass").isBoolean()
                    || verdict.get("needs_repair") == null || !verdict.get("needs_repair").isBoolean()))
                throw new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID);
            return normalizePAcceptanceVerdict(verdict);
        } catch (Exception ex) {
                if (caller != null) throw ex instanceof RuntimeException runtime ? runtime : new BusinessException(Code.AIGC_REWRITE_FAILED);
            String detail = ContentPayloads.valueOrEmpty(ex.getMessage());
            return skippedPAcceptance("P 级验收调用失败：" + ex.getClass().getSimpleName() + (detail.isBlank() ? "" : "：" + clipText(detail, 160)));
        }
    }

    /**
     * 调用策略模型执行单块 P 级验收。
     *
     * @param user          当前用户
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param contentFormat 正文格式
     * @param beforeBody    修订前正文
     * @param currentBody   当前正文
     * @param review        审阅结果
     * @param block         检测块
     * @param round         返修轮次
     * @return 单块验收结果
     */
    private PayloadObject llmBlockPrescriptionAcceptance(UserRefDTO user, PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, String contentFormat, String beforeBody, String currentBody, PayloadObject review, PayloadObject block, int round, WorkspaceModelCaller caller) {
        if (caller == null && !textModelRuntimeService.ready(user, TextModelRuntimeService.ROLE_STRATEGY)) {
            return skippedPAcceptance("P 级验收需要可用的策略模型。");
        }
        try {
            String raw = invokeDetection(caller,
                    user,
                    TextModelRuntimeService.ROLE_STRATEGY,
                    reviewPrompt(caller, Template.ACCEPT_BLOCK),
                    pBlockAcceptanceUserPrompt(account, article, sourcePayload, contentFormat, beforeBody, currentBody, review, block, round),
                    0.12,
                    1400,
                    240
            );
            var verdict = parseModelJson(raw);
            if (caller != null && (verdict.get("pass") == null || !verdict.get("pass").isBoolean()
                    || verdict.get("needs_repair") == null || !verdict.get("needs_repair").isBoolean()))
                throw new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID);
            return normalizePAcceptanceVerdict(verdict);
        } catch (Exception ex) {
                if (caller != null) throw ex instanceof RuntimeException runtime ? runtime : new BusinessException(Code.AIGC_REWRITE_FAILED);
            String detail = ContentPayloads.valueOrEmpty(ex.getMessage());
            return skippedPAcceptance("P 级验收调用失败：" + ex.getClass().getSimpleName() + (detail.isBlank() ? "" : "：" + clipText(detail, 160)));
        }
    }

    /**
     * 构造单块 P 级验收提示词。
     *
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param contentFormat 正文格式
     * @param beforeBody    修订前正文
     * @param currentBody   当前正文
     * @param review        审阅结果
     * @param block         检测块
     * @param round         返修轮次
     * @return 用户提示词
     */
    private String pBlockAcceptanceUserPrompt(PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, String contentFormat, String beforeBody, String currentBody, PayloadObject review, PayloadObject block, int round) {
        PayloadObject safeBlock = block == null ? new PayloadObject() : block;
        PayloadObject diagnosis = safeBlock.object("llm_diagnosis");
        String blockId = ContentPayloads.valueOrEmpty(safeBlock.get("block_id"));
        return """
                你是 AI 味降低流程里的块级验收官。请只判断当前检测块是否已经按诊断书修干净。

                文章信息：
                - 当前公众号：%s
                - 目标读者：%s
                - 文章标题：%s
                - 正文格式：%s
                - 验收轮次：%s

                当前检测块：
                - block_id：%s
                - role：%s
                - risk_level：%s
                - revision_directive：%s

                块级 fix_actions：
                %s

                块级 acceptance_checks：
                %s

                全局改写纲领：
                %s

                案例库验收参照：
                %s

                原文文风指纹：
                %s

                上一轮验收结论（如果有）：
                %s

                原始检测块：
                %s

                修订前全文参考：
                %s

                当前正文：
                %s

                只返回 JSON：
                {
                  "pass": true,
                  "needs_repair": false,
                  "risk_level_after": "low",
                  "style_drift": "none",
                  "resolved": ["已解决的问题"],
                  "unresolved": [{"block_id":"%s", "issue":"未解决项", "evidence_after":"当前正文证据", "repair_instruction":"只针对这一项怎么返工"}],
                  "new_issues": [{"block_id":"%s", "issue":"新增问题", "evidence_after":"证据", "repair_instruction":"怎么处理"}],
                  "summary": "一句话验收结论"
                }

                判定规则：
                - 只看当前 block_id 对应的问题是否已处理，不做泛泛全文评分。
                - 对照 revision_directive、fix_actions、acceptance_checks 逐条判断。
                - 原问题仍存在、只是同义词替换、或换成新的 AI 模板时，needs_repair=true。
                - 如果改写新增了不必要的破折号，或一个块里出现多处破折号，或用破折号代替真实句式重排，必须作为 new_issues 判 needs_repair=true。
                - 对照原文文风指纹：如果改写变成营销腔、通稿腔、讲课腔、口水腔，或明显改变判断强度、信息密度、句长节奏，必须作为 new_issues 判 needs_repair=true。
                - low、protect、light 块只允许轻触修订；如果低风险块被大幅重写、语气明显变了，也必须判 needs_repair=true。
                - 新增事实、案例、数字、来源、经历、立场或明显文风漂移时，needs_repair=true。
                - 如果问题基本解决，只剩轻微风格偏好，不要要求返工；目标是降低检测器会抓的 AI 证据，同时不新增事实。
                """.formatted(
                accountName(account),
                ContentPayloads.blankDefault(account == null ? "" : account.getAudience(), "行业关注者"),
                ContentPayloads.valueOrEmpty(article.getTitle()),
                contentFormat,
                round,
                blockId,
                ContentPayloads.valueOrEmpty(safeBlock.get("role")),
                ContentPayloads.valueOrEmpty(diagnosis == null ? safeBlock.get("risk_level") : diagnosis.get("risk_level")),
                clipText(safeBlock.get("revision_directive"), 240),
                PayloadObject.toJSONString(limitedArray(safeArray(safeBlock.array("fix_actions")), 8)),
                PayloadObject.toJSONString(limitedArray(safeArray(safeBlock.array("acceptance_checks")), 8)),
                clipText(review == null ? "" : review.object("rewrite_report") == null ? "" : review.object("rewrite_report").get("global_rewrite_guide"), 600),
                rewriteCasebookPrompt(safeBlock.array("casebook_cases"), 6),
                blockStyleAnchorPrompt(beforeBody),
                PayloadObject.toJSONString(previousBlockAcceptanceRecord(review, blockId)),
                clipPreserveEdges(firstNotBlank(safeBlock.get("source_text"), safeBlock.get("original_text"), safeBlock.get("excerpt")), 1200),
                clipPreserveEdges(beforeBody, Math.min(1600, rewritePromptBodyLimit(sourcePayload))),
                clipPreserveEdges(currentBody, Math.min(2600, rewritePromptBodyLimit(sourcePayload))),
                blockId,
                blockId
        ).strip();
    }

    /**
     * 构造块级验收使用的原文文风指纹。
     *
     * @param beforeBody 修订前正文
     * @return 文风指纹 JSON 文本
     */
    private String blockStyleAnchorPrompt(String beforeBody) {
        PayloadObject anchor = new PayloadObject();
        anchor.put("fingerprint", styleFingerprint(beforeBody));
        PayloadArray samples = new PayloadArray();
        for (String paragraph : splitParagraphs(textFromPossibleHtml(beforeBody))) {
            String value = ContentPayloads.valueOrEmpty(paragraph).strip();
            if (!value.isBlank()) {
                samples.add(clipText(value, 180));
            }
            if (samples.size() >= 3) {
                break;
            }
        }
        anchor.put("sample_paragraphs", samples);
        return PayloadObject.toJSONString(anchor);
    }

    /**
     * 读取当前检测块上一轮 P 级验收结论。
     *
     * @param review  审阅结果
     * @param blockId 检测块 ID
     * @return 上一轮验收记录，没有时返回空对象
     */
    private PayloadObject previousBlockAcceptanceRecord(PayloadObject review, String blockId) {
        String targetBlockId = ContentPayloads.text(blockId);
        if (review == null || targetBlockId.isBlank()) {
            return new PayloadObject();
        }
        PayloadArray rounds = review.array("p_verification");
        if (rounds == null || rounds.isEmpty()) {
            return new PayloadObject();
        }
        for (int i = rounds.size() - 1; i >= 0; i--) {
            PayloadObject round = rounds.object(i);
            PayloadObject blockAcceptance = round == null ? null : round.object("block_p_acceptance");
            PayloadArray records = blockAcceptance == null ? null : blockAcceptance.array("records");
            if (records == null) {
                continue;
            }
            for (int j = records.size() - 1; j >= 0; j--) {
                PayloadObject record = records.object(j);
                if (record != null && targetBlockId.equals(ContentPayloads.text(record.get("block_id")))) {
                    return record;
                }
            }
        }
        return new PayloadObject();
    }

    /**
     * 构造 P 级验收用户提示词。
     *
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param contentFormat 正文格式
     * @param beforeBody    修订前正文
     * @param currentBody   当前正文
     * @param review        审阅结果
     * @param round         返修轮次
     * @return 用户提示词
     */
    private String pAcceptanceUserPrompt(PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, String contentFormat, String beforeBody, String currentBody, PayloadObject review, int round) {
        return """
                请验收当前正文是否真正执行了 AI 味降低指导书。

                账号与文章：
                - 当前公众号：%s
                - 目标读者：%s
                - 文章标题：%s
                - 正文格式：%s
                - 验收轮次：%s

                验收依据：
                %s

                案例库验收参照：
                %s

                块级验收清单：
                %s

                修订前正文：
                %s

                当前正文：
                %s

                只返回 JSON，结构如下：
                {
                  "pass": true,
                  "needs_repair": false,
                  "risk_level_after": "low",
                  "style_drift": "none",
                  "summary": "一句话说明验收结论",
                  "unresolved": [
                    {"block_id":"", "issue":"仍未解决的问题", "evidence_after":"当前正文证据", "repair_instruction":"下一轮只该怎么修"}
                  ],
                  "new_issues": [
                    {"issue":"新增问题", "evidence_after":"当前正文证据", "repair_instruction":"下一轮只该怎么修"}
                  ]
                }

                验收规则：
                - pass=true 只能在原高风险证据已处理、没有新增事实、文风未明显漂移时给出。
                - needs_repair=true 时必须给出 unresolved 或 new_issues。
                - risk_level_after 只能是 low、medium、high。
                - style_drift 只能是 none、minor、major。
                - 不要根据检测意见新增事实、案例、来源、经历、数字或立场。
                """.formatted(
                accountName(account),
                ContentPayloads.blankDefault(account == null ? "" : account.getAudience(), "行业关注者"),
                ContentPayloads.valueOrEmpty(article.getTitle()),
                contentFormat,
                round,
                PayloadObject.toJSONString(review == null ? new PayloadObject() : review.object("rewrite_report")),
                rewriteCasebookPrompt(rewriteCasebookCases(null, review, 8), 8),
                pAcceptanceBlockPrompt(review),
                clipPreserveEdges(beforeBody, Math.min(2400, rewritePromptBodyLimit(sourcePayload))),
                clipPreserveEdges(currentBody, Math.min(3200, rewritePromptBodyLimit(sourcePayload)))
        ).strip();
    }

    /**
     * 构造 P 级验收的块级覆盖摘要。
     *
     * @param review 审阅结果
     * @return 块级覆盖摘要
     */
    private PayloadObject pAcceptanceBlockCoverage(PayloadObject review) {
        PayloadObject result = new PayloadObject();
        PayloadObject report = review == null ? null : review.object("rewrite_report");
        PayloadArray blocks = report == null ? null : report.array("blocks");
        PayloadArray items = new PayloadArray();
        int acceptanceCheckCount = 0;
        int fixActionCount = 0;
        if (blocks != null) {
            for (int i = 0; i < blocks.size(); i++) {
                PayloadObject block = blocks.object(i);
                if (block == null) {
                    continue;
                }
                PayloadArray checks = safeArray(block.array("acceptance_checks"));
                PayloadArray actions = safeArray(block.array("fix_actions"));
                acceptanceCheckCount += checks.size();
                fixActionCount += actions.size();
                PayloadObject item = new PayloadObject();
                PayloadObject diagnosis = block.object("llm_diagnosis");
                item.put("block_id", ContentPayloads.valueOrEmpty(block.get("block_id")));
                item.put("role", ContentPayloads.valueOrEmpty(block.get("role")));
                item.put("risk_level", ContentPayloads.valueOrEmpty(diagnosis == null ? block.get("risk_level") : diagnosis.get("risk_level")));
                item.put("candidate", block.booleanValue("candidate"));
                item.put("revision_directive", clipText(block.get("revision_directive"), 180));
                item.put("fix_action_count", actions.size());
                item.put("acceptance_check_count", checks.size());
                item.put("acceptance_checks", limitedArray(checks, 4));
                if (items.size() < 24) {
                    items.add(item);
                }
            }
        }
        result.put("source", "llm_rewrite_report");
        result.put("total_blocks", blocks == null ? 0 : blocks.size());
        result.put("covered_blocks", items.size());
        result.put("fix_action_count", fixActionCount);
        result.put("acceptance_check_count", acceptanceCheckCount);
        result.put("items", items);
        return result;
    }

    /**
     * 构造 P 级验收提示词中的块级清单。
     *
     * @param review 审阅结果
     * @return 块级清单 JSON 文本
     */
    private String pAcceptanceBlockPrompt(PayloadObject review) {
        PayloadObject coverage = pAcceptanceBlockCoverage(review);
        PayloadArray items = coverage.array("items");
        if (items == null || items.isEmpty()) {
            return "[]";
        }
        return PayloadObject.toJSONString(items);
    }

    /**
     * 把单块验收结果补齐当前检测块信息。
     *
     * @param verdict 验收结果
     * @param block   检测块
     * @return 补齐后的验收结果
     */
    private PayloadObject enrichBlockVerdict(PayloadObject verdict, PayloadObject block) {
        PayloadObject result = verdict == null ? new PayloadObject() : new PayloadObject(verdict);
        String blockId = ContentPayloads.valueOrEmpty(block == null ? "" : block.get("block_id"));
        String heading = ContentPayloads.valueOrEmpty(block == null ? "" : block.get("heading"));
        enrichBlockVerdictItems(result.array("resolved"), blockId, heading, false);
        enrichBlockVerdictItems(result.array("unresolved"), blockId, heading, true);
        enrichBlockVerdictItems(result.array("new_issues"), blockId, heading, true);
        return result;
    }

    /**
     * 给单块验收数组补齐块 ID 和标题。
     *
     * @param items       验收数组
     * @param blockId     检测块 ID
     * @param heading     检测块标题
     * @param repairItems 是否是返修输入
     */
    private void enrichBlockVerdictItems(PayloadArray items, String blockId, String heading, boolean repairItems) {
        if (items == null) {
            return;
        }
        for (int i = 0; i < items.size(); i++) {
            Object raw = items.get(i);
            if (raw instanceof PayloadObject item) {
                item.putIfAbsent("block_id", blockId);
                item.putIfAbsent("heading", heading);
                if (repairItems && ContentPayloads.text(item.get("repair_instruction")).isBlank()) {
                    item.put("repair_instruction", firstNotBlank(item.get("revision_directive"), item.get("issue"), item.get("summary")));
                }
            }
        }
    }

    /**
     * 构造单块 P 级验收记录。
     *
     * @param block   检测块
     * @param verdict 验收结果
     * @return 单块验收记录
     */
    private PayloadObject pBlockAcceptanceRecord(PayloadObject block, PayloadObject verdict) {
        PayloadObject safeBlock = block == null ? new PayloadObject() : block;
        PayloadObject safeVerdict = verdict == null ? new PayloadObject() : verdict;
        PayloadObject record = new PayloadObject();
        record.put("block_id", ContentPayloads.valueOrEmpty(safeBlock.get("block_id")));
        record.put("role", ContentPayloads.valueOrEmpty(safeBlock.get("role")));
        record.put("pass", safeVerdict.booleanValue("pass"));
        record.put("needs_repair", safeVerdict.booleanValue("needs_repair"));
        record.put("skipped", safeVerdict.booleanValue("skipped"));
        record.put("risk_level_after", ContentPayloads.valueOrEmpty(safeVerdict.get("risk_level_after")));
        record.put("style_drift", ContentPayloads.valueOrEmpty(safeVerdict.get("style_drift")));
        record.put("summary", ContentPayloads.valueOrEmpty(safeVerdict.get("summary")));
        record.put("resolved", limitedArray(safeArray(safeVerdict.array("resolved")), 6));
        record.put("unresolved", limitedArray(safeArray(safeVerdict.array("unresolved")), 6));
        record.put("new_issues", limitedArray(safeArray(safeVerdict.array("new_issues")), 6));
        return record;
    }

    /**
     * 归一化 P 级验收模型结果。
     *
     * @param raw 原始模型结果
     * @return 归一化验收结果
     */
    private PayloadObject normalizePAcceptanceVerdict(PayloadObject raw) {
        if (raw == null || raw.isEmpty() || !hasPAcceptanceShape(raw)) {
            return skippedPAcceptance("P 级验收没有返回可解析的验收 JSON。");
        }
        PayloadObject verdict = new PayloadObject(raw);
        PayloadArray unresolved = safeArray(verdict.array("unresolved"));
        PayloadArray newIssues = safeArray(verdict.array("new_issues"));
        PayloadArray resolved = safeArray(verdict.array("resolved"));
        String riskLevel = normalizeRiskLevel(verdict.get("risk_level_after"));
        String styleDrift = normalizeStyleDrift(verdict.get("style_drift"));
        boolean needsRepair = verdict.booleanValue("needs_repair")
                || !unresolved.isEmpty()
                || !newIssues.isEmpty()
                || "high".equals(riskLevel);
        if ("major".equals(styleDrift)) {
            needsRepair = true;
            PayloadObject driftIssue = new PayloadObject();
            driftIssue.put("issue", "文风漂移明显");
            driftIssue.put("evidence_after", ContentPayloads.valueOrEmpty(verdict.get("summary")));
            driftIssue.put("repair_instruction", "按原文文风收回语气、句长节奏、判断强度和信息密度。");
            newIssues.add(driftIssue);
        }
        if ("medium".equals(riskLevel) && (!unresolved.isEmpty() || !newIssues.isEmpty())) {
            needsRepair = true;
        }
        verdict.put("risk_level_after", riskLevel);
        verdict.put("style_drift", styleDrift);
        verdict.put("resolved", resolved);
        verdict.put("unresolved", unresolved);
        verdict.put("new_issues", newIssues);
        verdict.put("needs_repair", needsRepair);
        verdict.put("pass", verdict.booleanValue("pass") && !needsRepair);
        verdict.put("skipped", false);
        return verdict;
    }

    /**
     * 判断模型结果是否像 P 级验收结构。
     *
     * @param raw 原始模型结果
     * @return 是验收结构时返回 true
     */
    private boolean hasPAcceptanceShape(PayloadObject raw) {
        return raw.containsKey("pass")
                || raw.containsKey("needs_repair")
                || raw.containsKey("risk_level_after")
                || raw.containsKey("style_drift")
                || raw.containsKey("unresolved")
                || raw.containsKey("new_issues");
    }

    /**
     * 构造跳过状态的 P 级验收结果。
     *
     * @param summary 摘要
     * @return 跳过结果
     */
    private PayloadObject skippedPAcceptance(String summary) {
        PayloadObject result = new PayloadObject();
        result.put("pass", true);
        result.put("needs_repair", false);
        result.put("skipped", true);
        result.put("risk_level_after", "");
        result.put("style_drift", "");
        result.put("unresolved", new PayloadArray());
        result.put("new_issues", new PayloadArray());
        result.put("summary", ContentPayloads.valueOrEmpty(summary));
        return result;
    }

    /**
     * 构造写入验收记录的 P 级结果摘要。
     *
     * @param verdict P 级验收结果
     * @return 摘要对象
     */
    private PayloadObject pAcceptanceRecord(PayloadObject verdict) {
        PayloadObject record = new PayloadObject();
        PayloadObject safeVerdict = verdict == null ? new PayloadObject() : verdict;
        record.put("pass", safeVerdict.booleanValue("pass"));
        record.put("needs_repair", safeVerdict.booleanValue("needs_repair"));
        record.put("skipped", safeVerdict.booleanValue("skipped"));
        record.put("risk_level_after", ContentPayloads.valueOrEmpty(safeVerdict.get("risk_level_after")));
        record.put("style_drift", ContentPayloads.valueOrEmpty(safeVerdict.get("style_drift")));
        record.put("summary", ContentPayloads.valueOrEmpty(safeVerdict.get("summary")));
        record.put("resolved", limitedArray(safeArray(safeVerdict.array("resolved")), 8));
        record.put("unresolved", limitedArray(safeArray(safeVerdict.array("unresolved")), 8));
        record.put("new_issues", limitedArray(safeArray(safeVerdict.array("new_issues")), 8));
        return record;
    }

    /**
     * 把 P 级验收失败项转为下一轮返修输入。
     *
     * @param verdict P 级验收结果
     * @return 返修输入数组
     */
    private PayloadArray pVerdictRepairItems(PayloadObject verdict) {
        PayloadArray result = new PayloadArray();
        appendPRepairItems(result, verdict == null ? null : verdict.array("unresolved"), "p_unresolved");
        appendPRepairItems(result, verdict == null ? null : verdict.array("new_issues"), "p_new_issue");
        return limitedArray(result, 12);
    }

    /**
     * 追加 P 级返修输入。
     *
     * @param target 目标数组
     * @param source 来源数组
     * @param prefix 默认块 ID 前缀
     */
    private void appendPRepairItems(PayloadArray target, PayloadArray source, String prefix) {
        PayloadArray values = safeArray(source);
        for (int i = 0; i < values.size(); i++) {
            PayloadObject sourceItem = values.object(i);
            if (sourceItem == null) {
                continue;
            }
            PayloadObject item = new PayloadObject();
            item.put("block_id", ContentPayloads.blankDefault(sourceItem.get("block_id"), prefix + "_" + (i + 1)));
            item.put("heading", ContentPayloads.valueOrEmpty(sourceItem.get("heading")));
            item.put("summary", firstNotBlank(sourceItem.get("issue"), sourceItem.get("summary")));
            item.put("revision_directive", firstNotBlank(sourceItem.get("repair_instruction"), sourceItem.get("revision_directive")));
            item.put("evidence_after", ContentPayloads.valueOrEmpty(sourceItem.get("evidence_after")));
            item.put("source", prefix);
            item.put("needs_repair", true);
            target.add(item);
        }
    }

    /**
     * 从验收记录读取下一轮返修输入。
     *
     * @param verification 验收记录
     * @return 返修输入数组
     */
    private PayloadArray verificationRepairItems(PayloadObject verification) {
        return limitedArray(safeArray(verification == null ? null : verification.array("unresolved")), 12);
    }

    /**
     * 追加段落级验收记录。
     *
     * @param review       审阅结果
     * @param verification 验收记录
     */
    private void appendPVerification(PayloadObject review, PayloadObject verification) {
        if (review == null || verification == null || verification.isEmpty()) {
            return;
        }
        PayloadArray records = review.array("p_verification");
        if (records == null) {
            records = new PayloadArray();
            review.put("p_verification", records);
        }
        if (records.size() < 120) {
            records.add(verification);
        }
    }

    /**
     * 补充结构化改写失败原因。
     *
     * @param review 审阅结果
     */
    private void attachRewriteFailureDetails(PayloadObject review) {
        PayloadObject details = new PayloadObject();
        PayloadArray categories = new PayloadArray();
        PayloadObject lengthGuard = review.object("length_guard");
        if (lengthGuard != null && !lengthGuard.booleanValue("ok")) {
            PayloadObject item = new PayloadObject();
            item.put("ok", false);
            item.put("reason", ContentPayloads.valueOrEmpty(lengthGuard.get("reason")));
            item.put("min", lengthGuard.get("min"));
            item.put("max", lengthGuard.get("max"));
            details.put("length_guard", item);
            categories.add("length_guard");
        }
        PayloadObject hardFact = review.object("hard_fact_check");
        if (hardFact != null && !hardFact.booleanValue("ok")) {
            PayloadObject item = new PayloadObject();
            item.put("ok", false);
            item.put("critical", hardFact.booleanValue("critical"));
            PayloadArray issues = hardFact.array("issues");
            item.put("issue_count", issues == null ? 0 : issues.size());
            item.put("issues", issues == null ? new PayloadArray() : limitedArray(issues, 8));
            details.put("hard_fact", item);
            categories.add("hard_fact");
        }
        PayloadObject styleDrift = review.object("style_drift");
        if (styleDrift != null && !styleDrift.booleanValue("ok")) {
            PayloadObject item = new PayloadObject();
            item.put("ok", false);
            item.put("severity", ContentPayloads.valueOrEmpty(styleDrift.get("severity")));
            PayloadArray flags = styleDrift.array("flags");
            item.put("flag_count", flags == null ? 0 : flags.size());
            item.put("flags", flags == null ? new PayloadArray() : limitedArray(flags, 8));
            details.put("style_drift", item);
            categories.add("style_drift");
        }
        PayloadObject acceptance = review.object("prescription_acceptance");
        if (acceptance != null && acceptance.booleanValue("needs_repair")) {
            PayloadObject item = new PayloadObject();
            item.put("needs_repair", true);
            item.put("checked_blocks", acceptance.intValue("checked_blocks"));
            item.put("unresolved_count", acceptance.intValue("unresolved_count"));
            PayloadArray unresolved = acceptance.array("unresolved");
            item.put("unresolved", unresolved == null ? new PayloadArray() : limitedArray(unresolved, 12));
            details.put("prescription", item);
            categories.add("prescription");
        }
        if (review.booleanValue("no_effective_rewrite")) {
            PayloadObject item = new PayloadObject();
            item.put("message", ContentPayloads.valueOrEmpty(review.get("message")));
            item.put("change_ratio", review.get("change_ratio"));
            item.put("applied_mode", ContentPayloads.valueOrEmpty(review.get("applied_mode")));
            details.put("no_effective_rewrite", item);
            categories.add("no_effective_rewrite");
        }
        PayloadArray reasons = review.array("rewrite_failure_reasons");
        if (reasons != null && !reasons.isEmpty()) {
            details.put("raw_reasons", limitedArray(reasons, 6));
        }
        review.put("rewrite_failure_categories", categories);
        review.put("rewrite_failure_details", details);
    }

    /**
     * 校验最终正文是否处理了检测报告里的高风险块。
     *
     * @param review     审阅结果
     * @param beforeBody 修订前正文
     * @param afterBody  修订后正文
     * @return 指导书验收结果
     */
    private PayloadObject prescriptionAcceptanceReview(PayloadObject review, String beforeBody, String afterBody) {
        PayloadObject report = review == null ? null : review.object("rewrite_report");
        PayloadArray blocks = report == null ? null : report.array("blocks");
        PayloadArray highRiskIds = report == null ? new PayloadArray() : report.array("high_risk_block_ids");
        PayloadArray checked = new PayloadArray();
        PayloadArray unresolved = new PayloadArray();
        PayloadArray skipped = new PayloadArray();
        String beforeCompact = compactText(textFromPossibleHtml(beforeBody));
        String afterCompact = compactText(textFromPossibleHtml(afterBody));
        if (blocks != null) {
            for (int i = 0; i < blocks.size(); i++) {
                PayloadObject block = blocks.object(i);
                if (block == null || !shouldVerifyPrescriptionBlock(block, highRiskIds)) {
                    continue;
                }
                PayloadObject row = prescriptionBlockReview(block, beforeCompact, afterCompact);
                if (row.booleanValue("skipped")) {
                    skipped.add(row);
                } else {
                    checked.add(row);
                    if (row.booleanValue("needs_repair")) {
                        unresolved.add(row);
                    }
                }
            }
        }
        PayloadObject result = new PayloadObject();
        result.put("source", "llm_rewrite_report");
        result.put("total_blocks", blocks == null ? 0 : blocks.size());
        result.put("checked_blocks", checked.size());
        result.put("skipped_blocks", skipped.size());
        result.put("unresolved_count", unresolved.size());
        result.put("pass", unresolved.isEmpty());
        result.put("needs_repair", !unresolved.isEmpty());
        result.put("checks", limitedArray(checked, 24));
        result.put("unresolved", limitedArray(unresolved, 12));
        result.put("skipped", limitedArray(skipped, 12));
        return result;
    }

    /**
     * 判断检测块是否需要指导书验收。
     *
     * @param block       检测块
     * @param highRiskIds 高风险块 ID 列表
     * @return 需要验收时返回 true
     */
    private boolean shouldVerifyPrescriptionBlock(PayloadObject block, PayloadArray highRiskIds) {
        String blockId = ContentPayloads.text(block == null ? "" : block.get("block_id"));
        PayloadObject diagnosis = block == null ? null : block.object("llm_diagnosis");
        String level = ContentPayloads.text(diagnosis == null ? block == null ? "" : block.get("risk_level") : diagnosis.get("risk_level")).toLowerCase();
        boolean candidate = block != null && Boolean.TRUE.equals(block.booleanObject("candidate"));
        boolean listedHighRisk = arrayContainsText(highRiskIds, blockId);
        boolean hasDirective = !ContentPayloads.text(block == null ? "" : block.get("revision_directive")).isBlank();
        PayloadArray checks = block == null ? null : block.array("acceptance_checks");
        return listedHighRisk || candidate || Set.of("high", "medium").contains(level) || hasDirective || (checks != null && !checks.isEmpty());
    }

    /**
     * 校验单个检测块是否仍有高风险摘录残留。
     *
     * @param block         检测块
     * @param beforeCompact 修订前压缩文本
     * @param afterCompact  修订后压缩文本
     * @return 单块验收结果
     */
    private PayloadObject prescriptionBlockReview(PayloadObject block, String beforeCompact, String afterCompact) {
        String blockId = ContentPayloads.blankDefault(block.get("block_id"), "block");
        String excerpt = compactText(firstNotBlank(block.get("excerpt"), block.get("text"), block.get("source_excerpt")));
        PayloadObject diagnosis = block.object("llm_diagnosis");
        String level = ContentPayloads.text(diagnosis == null ? block.get("risk_level") : diagnosis.get("risk_level")).toLowerCase();
        String directive = clipText(block.get("revision_directive"), 220);
        PayloadObject row = new PayloadObject();
        row.put("block_id", blockId);
        row.put("heading", ContentPayloads.valueOrEmpty(block.get("heading")));
        row.put("risk_level", level);
        row.put("revision_directive", directive);
        row.put("acceptance_check_count", block.array("acceptance_checks") == null ? 0 : block.array("acceptance_checks").size());
        if (excerpt.length() < 8) {
            row.put("skipped", true);
            row.put("summary", "检测块缺少可定位原文摘录。");
            return row;
        }
        boolean existedBefore = beforeCompact.contains(excerpt);
        boolean remainsAfter = afterCompact.contains(excerpt);
        row.put("skipped", !existedBefore);
        row.put("excerpt_matched_before", existedBefore);
        row.put("excerpt_remaining_after", remainsAfter);
        row.put("needs_repair", existedBefore && remainsAfter);
        if (!existedBefore) {
            row.put("summary", "检测块摘录未在当前正文中定位，跳过确定性验收。");
        } else if (remainsAfter) {
            row.put("summary", "原高风险摘录仍完整残留。");
        } else {
            row.put("summary", "原高风险摘录已发生可见改动。");
        }
        return row;
    }

    /**
     * 校验修订后是否保留硬事实。
     *
     * @param original  原正文
     * @param rewritten 修订正文
     * @return 硬事实校验结果
     */
    private PayloadObject hardFactCheck(String original, String rewritten) {
        String originalText = textFromPossibleHtml(original);
        String rewrittenCompact = compactText(textFromPossibleHtml(rewritten));
        PayloadArray issues = new PayloadArray();
        int criticalMissing = 0;
        criticalMissing += appendMissingFacts(issues, extractFacts(DATE_FACT_PATTERN, originalText, 80), rewrittenCompact, "时间", 2, true);
        criticalMissing += appendMissingFacts(issues, extractFacts(NUMBER_FACT_PATTERN, originalText, 80), rewrittenCompact, "数字", 6, true);
        appendMissingFacts(issues, extractFacts(PRODUCT_FACT_PATTERN, originalText, 80), rewrittenCompact, "公司/产品/术语", 6, false);
        PayloadArray quotes = extractFacts(QUOTE_FACT_PATTERN, originalText, 80);
        PayloadArray missingQuotes = missingFacts(quotes, rewrittenCompact, 2);
        if (missingQuotes.size() >= 2) {
            issues.add("多处直接引号内容被删改：" + joinArrayItems(missingQuotes, 2));
        }
        boolean critical = criticalMissing >= 4;
        if (critical) {
            issues.add(0, "critical: hard facts drift");
        }
        PayloadObject result = new PayloadObject();
        result.put("ok", issues.isEmpty());
        result.put("critical", critical);
        result.put("issues", limitedArray(issues, 8));
        return result;
    }

    /**
     * 追加缺失事实问题。
     *
     * @param issues           问题列表
     * @param facts            原文事实
     * @param rewrittenCompact 修订后压缩文本
     * @param label            事实标签
     * @param displayLimit     展示数量
     * @param criticalCounter  是否计入关键缺失
     * @return 关键缺失数量
     */
    private int appendMissingFacts(PayloadArray issues, PayloadArray facts, String rewrittenCompact, String label, int displayLimit, boolean criticalCounter) {
        PayloadArray missing = missingFacts(facts, rewrittenCompact, displayLimit);
        if (missing.isEmpty()) {
            return 0;
        }
        issues.add(label + "缺失：" + joinArrayItems(missing, displayLimit));
        return criticalCounter ? missing.size() : 0;
    }

    /**
     * 查询缺失事实。
     *
     * @param facts            原文事实
     * @param rewrittenCompact 修订后压缩文本
     * @param limit            返回数量
     * @return 缺失事实列表
     */
    private PayloadArray missingFacts(PayloadArray facts, String rewrittenCompact, int limit) {
        PayloadArray result = new PayloadArray();
        for (Object item : facts) {
            String fact = ContentPayloads.text(item);
            if (!fact.isBlank() && !rewrittenCompact.contains(fact)) {
                result.add(fact);
            }
            if (result.size() >= Math.max(limit, 1)) {
                break;
            }
        }
        return result;
    }

    /**
     * 抽取文本里的事实片段。
     *
     * @param pattern 匹配规则
     * @param text    文本
     * @param limit   最大数量
     * @return 事实片段列表
     */
    private PayloadArray extractFacts(Pattern pattern, String text, int limit) {
        PayloadArray result = new PayloadArray();
        Matcher matcher = pattern.matcher(ContentPayloads.valueOrEmpty(text));
        while (matcher.find() && result.size() < limit) {
            String value = compactText(matcher.group());
            if (!value.isBlank() && !result.contains(value)) {
                result.add(value);
            }
        }
        return result;
    }

    /**
     * 检测修订后是否出现样式漂移。
     *
     * @param original  原正文
     * @param rewritten 修订正文
     * @return 样式漂移结果
     */
    private PayloadObject detectStyleDrift(String original, String rewritten) {
        PayloadObject before = styleFingerprint(original);
        PayloadObject after = styleFingerprint(rewritten);
        PayloadArray flags = new PayloadArray();
        int beforeLength = Math.max(intValue(before.get("compact_length"), 0), 1);
        int afterLength = Math.max(intValue(after.get("compact_length"), 0), 1);
        double lengthRatio = afterLength * 1.0 / beforeLength;
        if (lengthRatio < 0.72) {
            flags.add("正文明显变短：" + String.format(Locale.ROOT, "%.2f", lengthRatio));
        } else if (lengthRatio > 1.28) {
            flags.add("正文明显变长：" + String.format(Locale.ROOT, "%.2f", lengthRatio));
        }
        int beforeData = intValue(before.get("data_anchor_count"), 0);
        int afterData = intValue(after.get("data_anchor_count"), 0);
        if (beforeData >= 6 && afterData < (int) (beforeData * 0.72)) {
            flags.add("事实锚点下降过多：" + beforeData + "->" + afterData);
        }
        int beforeParagraphs = Math.max(intValue(before.get("paragraph_count"), 0), 1);
        int afterParagraphs = intValue(after.get("paragraph_count"), 0);
        if (Math.abs(afterParagraphs - beforeParagraphs) > Math.max(3, (int) (beforeParagraphs * 0.35))) {
            flags.add("段落数量漂移：" + beforeParagraphs + "->" + afterParagraphs);
        }
        double beforeSentenceAvg = doubleValue(before.get("avg_sentence_len"), 0.0);
        double afterSentenceAvg = doubleValue(after.get("avg_sentence_len"), 0.0);
        if (beforeSentenceAvg >= 8 && afterSentenceAvg >= 8) {
            double sentenceRatio = afterSentenceAvg / beforeSentenceAvg;
            if (sentenceRatio < 0.65 || sentenceRatio > 1.45) {
                flags.add("句子平均长度漂移：" + beforeSentenceAvg + "->" + afterSentenceAvg);
            }
        }
        int beforeHeading = intValue(before.get("heading_count"), 0);
        int afterHeading = intValue(after.get("heading_count"), 0);
        if (Math.abs(afterHeading - beforeHeading) > 1) {
            flags.add("标题结构漂移：" + beforeHeading + "->" + afterHeading);
        }
        int beforeQuotes = intValue(before.get("quote_count"), 0);
        int afterQuotes = intValue(after.get("quote_count"), 0);
        if (beforeQuotes >= 1 && afterQuotes < beforeQuotes) {
            flags.add("引用数量减少：" + beforeQuotes + "->" + afterQuotes);
        }
        String beforeText = textFromPossibleHtml(original);
        String afterText = textFromPossibleHtml(rewritten);
        if (!ORAL_STYLE_PATTERN.matcher(beforeText).find() && ORAL_STYLE_PATTERN.matcher(afterText).find()) {
            flags.add("口语化漂移过头");
        }
        if (countMatches(REPORT_STYLE_PATTERN, afterText) > countMatches(REPORT_STYLE_PATTERN, beforeText)) {
            flags.add("报告腔/总结腔增加");
        }
        boolean highRisk = false;
        for (Object item : flags) {
            String flag = ContentPayloads.text(item);
            if (flag.startsWith("正文明显变短") || flag.startsWith("事实锚点下降过多") || flag.startsWith("标题结构漂移") || flag.startsWith("引用数量减少")) {
                highRisk = true;
                break;
            }
        }
        PayloadObject result = new PayloadObject();
        result.put("ok", flags.isEmpty());
        result.put("severity", highRisk ? "high" : (flags.isEmpty() ? "none" : "medium"));
        result.put("flags", limitedArray(flags, 8));
        result.put("before", before);
        result.put("after", after);
        return result;
    }

    /**
     * 构造正文样式指纹。
     *
     * @param text 正文
     * @return 样式指纹
     */
    private PayloadObject styleFingerprint(String text) {
        String raw = ContentPayloads.valueOrEmpty(text);
        String plain = textFromPossibleHtml(raw);
        List<String> paragraphs = splitParagraphs(plain);
        List<String> sentences = splitSentences(plain);
        List<Integer> paragraphLengths = lengths(paragraphs);
        List<Integer> sentenceLengths = lengths(sentences);
        int compactLength = compactText(plain).length();
        int dataAnchorCount = countMatches(DATA_ANCHOR_PATTERN, plain);
        PayloadObject result = new PayloadObject();
        result.put("compact_length", compactLength);
        result.put("paragraph_count", paragraphs.size());
        result.put("avg_paragraph_len", averageLength(paragraphLengths));
        result.put("sentence_count", sentences.size());
        result.put("avg_sentence_len", averageLength(sentenceLengths));
        result.put("sentence_cv", coefficientOfVariation(sentenceLengths));
        result.put("heading_count", countMatches(HEADING_COUNT_PATTERN, raw));
        result.put("list_count", countMatches(LIST_LINE_PATTERN, plain));
        result.put("quote_count", countMatches(STYLE_QUOTE_PATTERN, plain));
        result.put("data_anchor_count", dataAnchorCount);
        result.put("data_density", roundDouble(dataAnchorCount * 1.0 / Math.max(compactLength, 1)));
        return result;
    }

    /**
     * 把 HTML 或 Markdown 转成可见文本。
     *
     * @param text 原文本
     * @return 可见文本
     */
    private String textFromPossibleHtml(String text) {
        String value = ContentPayloads.valueOrEmpty(text);
        if (value.contains("<") && value.contains(">")) {
            return htmlText(value);
        }
        return value;
    }

    /**
     * 压缩文本空白。
     *
     * @param text 原文本
     * @return 压缩后文本
     */
    private String compactText(String text) {
        return ContentPayloads.valueOrEmpty(text).replaceAll("\\s+", "").strip();
    }

    /**
     * 拆分段落。
     *
     * @param text 原文本
     * @return 段落列表
     */
    private List<String> splitParagraphs(String text) {
        String value = ContentPayloads.valueOrEmpty(text).strip();
        if (value.isBlank()) {
            return List.of();
        }
        String[] parts = value.split("\\n\\s*\\n+");
        List<String> result = filteredTextBlocks(parts, 4);
        if (result.size() <= 1 && value.contains("\n")) {
            result = filteredTextBlocks(value.split("\\n+"), 4);
        }
        return result;
    }

    /**
     * 拆分句子。
     *
     * @param text 原文本
     * @return 句子列表
     */
    private List<String> splitSentences(String text) {
        return filteredTextBlocks(ContentPayloads.valueOrEmpty(text).split("[。！？!?；;\\n]"), 6);
    }

    /**
     * 过滤文本块。
     *
     * @param parts     原文本块
     * @param minLength 最小压缩长度
     * @return 过滤后的文本块
     */
    private List<String> filteredTextBlocks(String[] parts, int minLength) {
        List<String> result = new ArrayList<>();
        for (String part : parts) {
            String item = ContentPayloads.valueOrEmpty(part).strip();
            if (compactText(item).length() >= minLength) {
                result.add(item);
            }
        }
        return result;
    }

    /**
     * 计算文本块压缩长度。
     *
     * @param values 文本块
     * @return 长度列表
     */
    private List<Integer> lengths(List<String> values) {
        List<Integer> result = new ArrayList<>();
        for (String value : values) {
            result.add(compactText(value).length());
        }
        return result;
    }

    /**
     * 计算平均长度。
     *
     * @param values 长度列表
     * @return 平均长度
     */
    private double averageLength(List<Integer> values) {
        if (values == null || values.isEmpty()) {
            return 0.0;
        }
        int total = 0;
        for (Integer value : values) {
            total += value == null ? 0 : value;
        }
        return roundDouble(total * 1.0 / values.size());
    }

    /**
     * 计算变异系数。
     *
     * @param values 长度列表
     * @return 变异系数
     */
    private double coefficientOfVariation(List<Integer> values) {
        if (values == null || values.size() < 2) {
            return 0.0;
        }
        double average = averageLength(values);
        if (average <= 0.0) {
            return 0.0;
        }
        double variance = 0.0;
        for (Integer value : values) {
            double number = value == null ? 0.0 : value;
            variance += Math.pow(number - average, 2);
        }
        return roundDouble(Math.sqrt(variance / values.size()) / average);
    }

    /**
     * 统计正则命中次数。
     *
     * @param pattern 匹配规则
     * @param text    文本
     * @return 命中次数
     */
    private int countMatches(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(ContentPayloads.valueOrEmpty(text));
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    /**
     * 追加改写失败原因。
     *
     * @param review 审阅结果
     * @param reason 原因
     */
    private void appendRewriteFailureReason(PayloadObject review, String reason) {
        String value = ContentPayloads.valueOrEmpty(reason).strip();
        if (value.isBlank()) {
            return;
        }
        PayloadArray reasons = review.array("rewrite_failure_reasons");
        if (reasons == null) {
            reasons = new PayloadArray();
            review.put("rewrite_failure_reasons", reasons);
        }
        if (!reasons.contains(value) && reasons.size() < 6) {
            reasons.add(value);
        }
    }

    /**
     * 拼接数组前几项。
     *
     * @param values 数组
     * @param limit  最大数量
     * @return 拼接结果
     */
    private String joinArrayItems(PayloadArray values, int limit) {
        List<String> result = new ArrayList<>();
        if (values == null) {
            return "";
        }
        for (int i = 0; i < values.size() && result.size() < limit; i++) {
            String text = ContentPayloads.text(values.get(i));
            if (!text.isBlank()) {
                result.add(text);
            }
        }
        return String.join("；", result);
    }

    /**
     * 拼接指导书验收问题。
     *
     * @param values 问题数组
     * @param limit  最大数量
     * @return 拼接文本
     */
    private String joinPrescriptionIssues(PayloadArray values, int limit) {
        List<String> result = new ArrayList<>();
        if (values == null) {
            return "";
        }
        for (int i = 0; i < values.size() && result.size() < limit; i++) {
            PayloadObject item = values.object(i);
            if (item == null) {
                continue;
            }
            String text = firstNotBlank(item.get("block_id"), item.get("heading"));
            String summary = ContentPayloads.text(item.get("summary"));
            if (!summary.isBlank()) {
                text = text.isBlank() ? summary : text + " " + summary;
            }
            if (!text.isBlank()) {
                result.add(text);
            }
        }
        return String.join("；", result);
    }

    /**
     * 判断数组是否包含指定文本。
     *
     * @param values 数组
     * @param target 目标文本
     * @return 包含时返回 true
     */
    private boolean arrayContainsText(PayloadArray values, String target) {
        String expected = ContentPayloads.text(target);
        if (expected.isBlank() || values == null) {
            return false;
        }
        for (Object value : values) {
            if (expected.equals(ContentPayloads.text(value))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 限制数组长度。
     *
     * @param source 原数组
     * @param limit  最大数量
     * @return 限长数组
     */
    private PayloadArray limitedArray(PayloadArray source, int limit) {
        PayloadArray result = new PayloadArray();
        if (source == null) {
            return result;
        }
        for (int i = 0; i < source.size() && result.size() < limit; i++) {
            result.add(source.get(i));
        }
        return result;
    }

    /**
     * 返回安全数组。
     *
     * @param source 原数组
     * @return 非空数组
     */
    private PayloadArray safeArray(PayloadArray source) {
        return source == null ? new PayloadArray() : source;
    }

    /**
     * 构造全文修订系统提示词。
     *
     * @param contentFormat 正文格式
     * @return 系统提示词
     */
    private String reductionSystemPrompt(WorkspaceModelCaller caller, String contentFormat) {
        String output = "html".equals(contentFormat)
                ? "只返回修订后的公众号正文 HTML 片段，不输出 html/body/head/doctype，不输出解释。"
                : "只返回修订后的公众号正文 Markdown，不输出标题、解释、修改说明或代码块。";
        return reviewPrompt(caller, Template.REWRITE) + "\n\n输出要求：\n" + output;
    }

    /**
     * 构造全文修订用户提示词。
     *
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param options       修订选项
     * @param contentFormat 正文格式
     * @param sourceContent 待修订正文
     * @param review        审阅结果
     * @param quality       修订前质量
     * @param humanize      是否人味修订
     * @return 用户提示词
     */
    private String reductionUserPrompt(PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, PayloadObject options, String contentFormat, String sourceContent, PayloadObject review, PayloadObject quality, boolean humanize) {
        return """
                账号与主题：
                - 当前公众号：%s
                - 写作人格：%s
                - 目标读者：%s
                - 文章标题：%s
                - 正文格式：%s
                - 修订强度：%s

                本轮审阅信号：
                %s

                质量检测摘要：
                %s

                %s

                案例库修订参照：
                %s

                降 AI 写作规则：
                %s

                待修订正文：
                %s

                修订要求：
                - 直接输出修订后的完整正文。
                - 保留正文里的事实锚点、章节任务、表格、引用、卡片语义和正文配图占位属性。
                - 不新增事实，不删除有效信息，不把正文改成摘要。
                - HTML 正文必须保留可发布语义标签；Markdown 正文不要输出 H1。
                - 不输出“已修改”“修改说明”“建议”“检查结果”等正文外内容。
                """.formatted(
                accountName(account),
                ContentPayloads.valueOrEmpty(account == null ? "" : account.getWritingPersona()),
                ContentPayloads.blankDefault(account == null ? "" : account.getAudience(), "行业关注者"),
                ContentPayloads.valueOrEmpty(article.getTitle()),
                contentFormat,
                humanize ? "人味修订" : reduceTierLabel(ContentPayloads.blankDefault(options.get("reduce_ai_tier"), "standard")),
                PayloadObject.toJSONString(review),
                PayloadObject.toJSONString(quality == null ? new PayloadObject() : quality),
                thirdPartyReportPromptBlock(options),
                rewriteCasebookPrompt(rewriteCasebookCases(quality, review, 8), 8),
                lowAiRules(),
                truthy(sourcePayload.get("workspace_exact_body")) ? sourceContent : clipPreserveEdges(sourceContent, rewritePromptBodyLimit(sourcePayload))
        ).strip();
    }

    /**
     * 构造指导书残留返修提示词。
     *
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param options       修订选项
     * @param contentFormat 正文格式
     * @param beforeBody    首轮修订前正文
     * @param currentBody   当前待返修正文
     * @param review        审阅结果
     * @param unresolved    未通过验收的指导块
     * @return 返修提示词
     */
    private String prescriptionRepairUserPrompt(PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, PayloadObject options, String contentFormat, String beforeBody, String currentBody, PayloadObject review, PayloadArray unresolved) {
        PayloadArray repairTargets = prescriptionRepairTargets(review, unresolved);
        return """
                账号与主题：
                - 当前公众号：%s
                - 写作人格：%s
                - 目标读者：%s
                - 文章标题：%s
                - 正文格式：%s
                - 修订强度：%s

                本轮只处理以下未通过验收的指导块：
                %s

                局部返工输入：
                %s

                案例库修订参照：
                %s

                原始正文参考：
                %s

                当前待返修正文：
                %s

                返修要求：
                - 直接输出返修后的完整正文。
                - 这次是局部返工，不是新一轮自由改写；只处理“局部返工输入”列出的目标块。
                - 没有列入目标块的段落、HTML 结构、正文配图占位和自然表达保持原样，不要顺手润色。
                - 必须消除未通过验收块里的完整原高风险摘录，不能只做标点或同义词表面替换。
                - 如果失败项涉及破折号或节奏，不要继续加破折号；用句号、逗号、冒号、分号、拆句或句序重排解决。
                - 保留原文事实、数字、时间、公司/产品名、引用、表格、卡片和正文配图占位属性。
                - 不新增事实、案例、来源、经历、数字或立场。
                - HTML 正文必须保留可发布语义标签；Markdown 正文不要输出 H1。
                - 不输出“已修改”“修改说明”“建议”“检查结果”等正文外内容。
                """.formatted(
                accountName(account),
                ContentPayloads.valueOrEmpty(account == null ? "" : account.getWritingPersona()),
                ContentPayloads.blankDefault(account == null ? "" : account.getAudience(), "行业关注者"),
                ContentPayloads.valueOrEmpty(article.getTitle()),
                contentFormat,
                reduceTierLabel(ContentPayloads.blankDefault(options.get("reduce_ai_tier"), "standard")),
                PayloadObject.toJSONString(limitedArray(unresolved, 8)),
                PayloadObject.toJSONString(repairTargets),
                rewriteCasebookPrompt(rewriteCasebookCases(null, review, 8), 8),
                clipPreserveEdges(beforeBody, Math.min(2800, rewritePromptBodyLimit(sourcePayload))),
                clipPreserveEdges(currentBody, rewritePromptBodyLimit(sourcePayload))
        ).strip();
    }

    /**
     * 构造指导书返修的块级目标。
     *
     * @param review     审阅结果
     * @param unresolved 未通过验收的指导块
     * @return 块级返工目标
     */
    private PayloadArray prescriptionRepairTargets(PayloadObject review, PayloadArray unresolved) {
        PayloadArray result = new PayloadArray();
        PayloadArray items = safeArray(unresolved);
        for (int i = 0; i < items.size() && result.size() < 12; i++) {
            PayloadObject item = items.object(i);
            if (item == null) {
                continue;
            }
            String blockId = ContentPayloads.valueOrEmpty(item.get("block_id"));
            PayloadObject block = reportBlockById(review, blockId);
            PayloadObject target = new PayloadObject();
            target.put("block_id", blockId);
            target.put("heading", firstNotBlank(item.get("heading"), block.get("heading")));
            target.put("role", ContentPayloads.valueOrEmpty(block.get("role")));
            target.put("source", ContentPayloads.valueOrEmpty(item.get("source")));
            target.put("original_block", clipText(firstNotBlank(block.get("source_text"), block.get("original_text"), block.get("excerpt")), 1200));
            target.put("current_evidence", clipText(item.get("evidence_after"), 500));
            target.put("failure_summary", clipText(firstNotBlank(item.get("summary"), item.get("issue")), 400));
            target.put("repair_instruction", clipText(firstNotBlank(item.get("revision_directive"), item.get("repair_instruction")), 500));
            target.put("revision_directive", clipText(block.get("revision_directive"), 500));
            target.put("fix_actions", limitedArray(safeArray(block.array("fix_actions")), 8));
            target.put("acceptance_checks", limitedArray(safeArray(block.array("acceptance_checks")), 8));
            target.put("source_text", clipText(block.get("source_text"), 1200));
            target.put("source_html", clipText(block.get("source_html"), 1800));
            target.put("selected_text", clipText(block.get("selected_text"), 1200));
            target.put("html_anchor", ContentPayloads.valueOrEmpty(block.get("html_anchor")));
            target.put("source_unit_count", intValue(block.get("source_unit_count"), 1));
            target.put("casebook_cases", limitedArray(safeArray(block.array("casebook_cases")), 6));
            target.put("casebook_actions", limitedArray(safeArray(block.array("casebook_actions")), 6));
            copySourceIndexArrayIfPresent(target, block, 24);
            copySourcePartsArrayIfPresent(target, block, 24);
            if (block.containsKey("source_index")) {
                target.put("source_index", intValue(block.get("source_index"), -1));
            }
            if (block.containsKey("source_start")) {
                target.put("source_start", intValue(block.get("source_start"), -1));
            }
            if (block.containsKey("source_end")) {
                target.put("source_end", intValue(block.get("source_end"), -1));
            }
            target.put("previous_verdict", previousBlockAcceptanceRecord(review, blockId));
            result.add(target);
        }
        return result;
    }

    /**
     * 按检测块 ID 查询识别报告块。
     *
     * @param review  审阅结果
     * @param blockId 检测块 ID
     * @return 检测块；不存在时返回空对象
     */
    private PayloadObject reportBlockById(PayloadObject review, String blockId) {
        String targetBlockId = ContentPayloads.text(blockId);
        if (review == null || targetBlockId.isBlank()) {
            return new PayloadObject();
        }
        PayloadObject report = review.object("rewrite_report");
        PayloadArray blocks = report == null ? null : report.array("blocks");
        if (blocks == null) {
            return new PayloadObject();
        }
        for (int i = 0; i < blocks.size(); i++) {
            PayloadObject block = blocks.object(i);
            if (block != null && targetBlockId.equals(ContentPayloads.text(block.get("block_id")))) {
                return block;
            }
        }
        return new PayloadObject();
    }

    /**
     * 按块级返工目标执行 Markdown 局部返修。
     *
     * @param user          当前用户
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param options       修订选项
     * @param beforeBody    首轮修订前正文
     * @param currentBody   当前正文
     * @param review        审阅结果
     * @param unresolved    未通过验收的指导块
     * @return 合回后的 Markdown；无法定位任何块时返回 null
     */
    private String repairMarkdownBlocksByPrescription(UserRefDTO user, PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, PayloadObject options, String beforeBody, String currentBody, PayloadObject review, PayloadArray unresolved, WorkspaceModelCaller caller) {
        PayloadArray targets = prescriptionRepairTargets(review, unresolved);
        if (targets.isEmpty()) {
            return null;
        }
        String result = ContentPayloads.valueOrEmpty(currentBody);
        boolean repairedAny = false;
        int limit = blockRepairTargetLimit(options);
        String batchRepaired = tryRepairMarkdownBlocksByBatch(user, account, article, sourcePayload, options, beforeBody, result, review, targets, limit, caller);
        if (batchRepaired != null) {
            return batchRepaired;
        }
        for (int i = 0; i < targets.size() && i < limit; i++) {
            PayloadObject target = targets.object(i);
            MarkdownRepairRange range = locateMarkdownRepairRange(result, target);
            if (range == null) {
                continue;
            }
            String raw = invokeDetection(caller,
                    user,
                    TextModelRuntimeService.ROLE_EXECUTOR,
                    reviewPrompt(caller, Template.MD_BLOCK),
                    markdownBlockRepairUserPrompt(account, article, sourcePayload, options, beforeBody, range.markdown(), review, target),
                    0.54,
                    Math.max(1200, Math.min(3600, (int) (range.markdown().length() * 1.8) + 800)),
                    240
            );
            String repairedBlock = cleanModelBody(raw, "markdown");
            repairedBlock = stripLeadingTitle(repairedBlock, ContentPayloads.valueOrEmpty(article.getTitle()), "markdown");
            if (compactText(repairedBlock).length() < 4) {
                continue;
            }
            result = replaceMarkdownRange(result, range, repairedBlock);
            repairedAny = true;
        }
        return repairedAny ? result : null;
    }

    /**
     * 尝试批量执行 Markdown 块级返工。
     *
     * @param user          当前用户
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param options       修订选项
     * @param beforeBody    首轮修订前正文
     * @param currentBody   当前 Markdown 正文
     * @param review        审阅结果
     * @param targets       块级返工目标
     * @param limit         最大目标数量
     * @return 批量合回后的 Markdown；批量不可用时返回 null
     */
    private String tryRepairMarkdownBlocksByBatch(UserRefDTO user, PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, PayloadObject options, String beforeBody, String currentBody, PayloadObject review, PayloadArray targets, int limit, WorkspaceModelCaller caller) {
        List<MarkdownBatchRepairTarget> batchTargets = markdownBatchRepairTargets(currentBody, targets, limit);
        if (batchTargets.size() <= 1 || markdownBatchRangesOverlap(batchTargets)) {
            return null;
        }
        List<List<MarkdownBatchRepairTarget>> batches = markdownFastRepairBatches(batchTargets, options);
        if (batches.isEmpty()) {
            return null;
        }
        LinkedHashMap<Integer, String> rewritten = new LinkedHashMap<>();
        int failedBatchCount = 0;
        for (int i = 0; i < batches.size(); i++) {
            List<MarkdownBatchRepairTarget> batch = batches.get(i);
            Map<Integer, String> batchResult = invokeMarkdownBatchRepair(user, account, article, sourcePayload, options, beforeBody, review, batch, batchTargets.size(), i + 1, batches.size(), caller);
            if (batchResult.isEmpty()) {
                failedBatchCount++;
                continue;
            }
            rewritten.putAll(batchResult);
        }
        if (rewritten.isEmpty()) {
            return null;
        }
        PayloadObject batchSummary = new PayloadObject();
        batchSummary.put("source", "llm_rewrite_report_markdown_batch");
        batchSummary.put("target_count", batchTargets.size());
        batchSummary.put("rewritten_count", rewritten.size());
        batchSummary.put("batch_count", batches.size());
        batchSummary.put("failed_batch_count", failedBatchCount);
        batchSummary.put("partial", rewritten.size() < batchTargets.size());
        batchSummary.put("missing_target_indices", missingMarkdownBatchTargetIndexes(batchTargets, rewritten));
        if (review != null) {
            review.put("markdown_block_batch_rewrite", batchSummary);
            attachFastRewriteReviewSummary(review, "markdown", batchTargets.size(), rewritten.size(), batches.size(), failedBatchCount, batchSummary.array("missing_target_indices"));
        }
        return mergeMarkdownBatchRepairResults(currentBody, batchTargets, rewritten);
    }

    /**
     * 计算 Markdown 批量返工未返回可用结果的目标序号。
     *
     * @param targets   批量目标
     * @param rewritten 已解析的返工结果
     * @return 缺失目标序号
     */
    private PayloadArray missingMarkdownBatchTargetIndexes(List<MarkdownBatchRepairTarget> targets, Map<Integer, String> rewritten) {
        PayloadArray result = new PayloadArray();
        if (targets == null) {
            return result;
        }
        for (MarkdownBatchRepairTarget target : targets) {
            if (target != null && (rewritten == null || !rewritten.containsKey(target.index()))) {
                result.add(target.index());
            }
        }
        return result;
    }

    /**
     * 补充快速批量修订返回摘要。
     *
     * @param review           审阅结果
     * @param sourceFormat     正文格式
     * @param candidateCount   候选块数量
     * @param rewrittenCount   已改写块数量
     * @param batchCount       批次数量
     * @param failedBatchCount 失败批次数量
     * @param missingIndexes   缺失目标序号
     */
    private void attachFastRewriteReviewSummary(PayloadObject review, String sourceFormat, int candidateCount, int rewrittenCount, int batchCount, int failedBatchCount, PayloadArray missingIndexes) {
        if (review == null) {
            return;
        }
        if (!"fast".equals(ContentPayloads.text(review.get("ai_taste_mode")).toLowerCase(Locale.ROOT))) {
            return;
        }
        int totalCount = reviewRewriteReportBlockCount(review);
        PayloadObject fastRewrite = new PayloadObject();
        fastRewrite.put("source_format", ContentPayloads.blankDefault(sourceFormat, "markdown"));
        fastRewrite.put("total_count", totalCount);
        fastRewrite.put("candidate_count", Math.max(0, candidateCount));
        fastRewrite.put("rewritten_count", Math.max(0, rewrittenCount));
        fastRewrite.put("preserved_count", Math.max(0, totalCount - Math.max(0, rewrittenCount)));
        fastRewrite.put("batch_count", Math.max(0, batchCount));
        fastRewrite.put("failed_batch_count", Math.max(0, failedBatchCount));
        fastRewrite.put("model_role", "executor");
        review.put("fast_rewrite", fastRewrite);
        PayloadArray safeMissing = safeArray(missingIndexes);
        if (!safeMissing.isEmpty()) {
            PayloadObject detail = new PayloadObject();
            detail.put("source_format", ContentPayloads.blankDefault(sourceFormat, "markdown"));
            detail.put("rewritten_count", Math.max(0, rewrittenCount));
            detail.put("total_count", totalCount);
            detail.put("missing_indexes", limitedArray(safeMissing, 20));
            review.put("partial_rewrite", true);
            review.put("partial_rewrite_detail", detail);
        }
    }

    /**
     * 统计审阅报告里的检测块总数。
     *
     * @param review 审阅结果
     * @return 检测块总数
     */
    private int reviewRewriteReportBlockCount(PayloadObject review) {
        PayloadObject report = review == null ? null : review.object("rewrite_report");
        PayloadArray blocks = report == null ? null : report.array("blocks");
        return blocks == null ? 0 : blocks.size();
    }

    /**
     * 执行一个 Markdown 批量返工批次。
     *
     * @param user          当前用户
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param options       修订选项
     * @param beforeBody    首轮修订前正文
     * @param review        审阅结果
     * @param batch         当前批次
     * @param totalTargets  总目标数
     * @param batchIndex    批次序号
     * @param batchCount    批次数量
     * @return 批次内目标序号到 Markdown 文本的映射
     */
    private Map<Integer, String> invokeMarkdownBatchRepair(UserRefDTO user, PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, PayloadObject options, String beforeBody, PayloadObject review, List<MarkdownBatchRepairTarget> batch, int totalTargets, int batchIndex, int batchCount, WorkspaceModelCaller caller) {
        if (batch == null || batch.isEmpty()) {
            return Map.of();
        }
        int totalChars = batch.stream().mapToInt(item -> visibleCharCount(item.range().markdown())).sum();
        try {
            String raw = invokeDetection(caller,
                    user,
                    TextModelRuntimeService.ROLE_EXECUTOR,
                    reviewPrompt(caller, Template.MD_BATCH),
                    markdownBatchBlockRepairUserPrompt(account, article, sourcePayload, options, beforeBody, review, batch, totalTargets, batchIndex, batchCount),
                    0.72,
                    fastBatchRepairMaxTokens(totalChars, batch.size()),
                    240
            );
            return parseMarkdownBatchRepairTexts(raw, article, batch);
        } catch (RuntimeException ignored) {
            if (caller != null) throw ignored;
            return Map.of();
        }
    }

    /**
     * 构造 Markdown 批量返工系统提示词。
     *
     * @return 系统提示词
     */


    /**
     * 构造 Markdown 批量返工用户提示词。
     *
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param options       修订选项
     * @param beforeBody    首轮修订前正文
     * @param review        审阅结果
     * @param batch         当前批次
     * @param totalTargets  总目标数
     * @param batchIndex    批次序号
     * @param batchCount    批次数量
     * @return 用户提示词
     */
    private String markdownBatchBlockRepairUserPrompt(PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, PayloadObject options, String beforeBody, PayloadObject review, List<MarkdownBatchRepairTarget> batch, int totalTargets, int batchIndex, int batchCount) {
        return """
                [FAST BATCH MARKDOWN REWRITE]
                这是快速降 AI 味改写：一次性处理本次改写块，不要把每个块当成独立任务逐个输出解释。
                第一阶段 AI 味识别已经完成，本阶段只执行识别输出物里的整改单。

                全局改写纲领：
                %s

                案例库修订参照：
                %s

                阶段边界：
                - 不重新诊断，不输出评分、原因、清单或建议。
                - 每个改写块必须按自己的 revision_directive / fix_actions / acceptance_checks 执行。
                - 保留原文事实、数字、公司名、产品名、术语、判断边界、标题层级、列表、引用和表格语义。
                - 不新增事实，不扩写新案例，不把文章改成另一篇。
                - 快速模式允许综合考虑相邻块的口味统一，但输出仍按输入 index 分块返回，不能合并 JSON 项。
                - 不要用批量破折号制造真人感；该拆句、换句首、重做转场和段尾，就直接改。

                账号口味参考：
                - 账号：%s
                - 目标读者：%s
                - 风格说明：%s
                - 语气：%s
                - 修订强度：%s
                - 原始承载格式：markdown

                原文文风指纹：
                %s

                原始正文参考：
                %s

                输出要求：
                - 只返回 JSON，不要 Markdown 代码块，不要解释。
                - JSON 格式必须是：{"chunks":[{"index":1,"text":"改写后的当前块 Markdown"}]}
                - 必须返回输入里的每一个 index，index 不能改。
                - text 是该块改写后的完整 Markdown 文本，不要返回全文，不要返回未输入的块。
                - 普通正文不能只换同义词；要优先消除检测识别出的模板转场、机械解释链、句首同构、段尾升格和句长过齐。
                - 每个 chunks[i].text 的读者可见字数必须接近该块 original_visible_chars，允许约 15%% 浮动；不要靠删减或扩写来降 AI。

                当前批次：%d/%d
                改写块总数：%d / 全文目标块数：%d
                改写块输入：
                %s
                """.formatted(
                clipText(review == null || review.object("rewrite_report") == null ? "" : review.object("rewrite_report").get("global_rewrite_guide"), 1200),
                rewriteCasebookPrompt(rewriteCasebookCases(null, review, 8), 8),
                accountName(account),
                ContentPayloads.blankDefault(account == null ? "" : account.getAudience(), "行业关注者"),
                ContentPayloads.valueOrEmpty(account == null ? "" : account.getWritingPersona()),
                ContentPayloads.blankDefault(account == null ? "" : account.getTone(), "沿用原稿语气"),
                reduceTierLabel(ContentPayloads.blankDefault(options.get("reduce_ai_tier"), "standard")),
                blockStyleAnchorPrompt(beforeBody),
                clipPreserveEdges(beforeBody, Math.min(1600, rewritePromptBodyLimit(sourcePayload))),
                batchIndex,
                batchCount,
                batch.size(),
                totalTargets,
                markdownBatchInputJson(batch).toJsonString()
        ).strip();
    }

    /**
     * 构造 Markdown 批量返工输入 JSON。
     *
     * @param batch 当前批次
     * @return 输入对象
     */
    private PayloadObject markdownBatchInputJson(List<MarkdownBatchRepairTarget> batch) {
        PayloadObject result = new PayloadObject();
        PayloadArray chunks = new PayloadArray();
        for (MarkdownBatchRepairTarget target : batch) {
            PayloadObject source = toJsonObject(target.target());
            PayloadObject chunk = new PayloadObject();
            chunk.put("index", target.index());
            chunk.put("block_id", ContentPayloads.blankDefault(source.get("block_id"), "block_%03d".formatted(target.index())));
            chunk.put("role", ContentPayloads.blankDefault(source.get("role"), "section"));
            chunk.put("intensity", ContentPayloads.blankDefault(source.get("intensity"), "light"));
            chunk.put("rewrite_mode", ContentPayloads.blankDefault(source.get("rewrite_mode"), "single"));
            chunk.put("risk_weight", intValue(source.get("risk_weight"), 0));
            chunk.put("original_visible_chars", visibleCharCount(target.range().markdown()));
            chunk.put("revision_directive", clipText(firstNotBlank(source.get("revision_directive"), source.get("repair_instruction")), 900));
            chunk.put("fix_actions", limitedArray(safeArray(source.array("fix_actions")), 5));
            chunk.put("acceptance_checks", limitedArray(safeArray(source.array("acceptance_checks")), 4));
            chunk.put("casebook_cases", limitedArray(safeArray(source.array("casebook_cases")), 4));
            chunk.put("casebook_actions", limitedArray(safeArray(source.array("casebook_actions")), 4));
            chunk.put("text", target.range().markdown());
            chunks.add(chunk);
        }
        result.put("chunks", chunks);
        return result;
    }

    /**
     * 解析 Markdown 批量返工模型结果。
     *
     * @param raw     模型返回文本
     * @param article 文章实体
     * @param batch   当前批次
     * @return 目标序号到 Markdown 文本的映射
     */
    private Map<Integer, String> parseMarkdownBatchRepairTexts(String raw, TbArticle article, List<MarkdownBatchRepairTarget> batch) {
        LinkedHashMap<Integer, String> result = new LinkedHashMap<>();
        if (batch == null || batch.isEmpty()) {
            return result;
        }
        LinkedHashMap<Integer, MarkdownBatchRepairTarget> targetByIndex = new LinkedHashMap<>();
        for (MarkdownBatchRepairTarget target : batch) {
            targetByIndex.put(target.index(), target);
        }
        PayloadObject data;
        try {
            data = parseModelJson(raw);
        } catch (Exception ignored) {
            return result;
        }
        PayloadArray chunks = data.array("chunks");
        if (chunks == null || chunks.isEmpty()) {
            chunks = data.array("blocks");
        }
        if (chunks == null || chunks.isEmpty()) {
            return result;
        }
        for (int i = 0; i < chunks.size(); i++) {
            PayloadObject chunk = chunks.object(i);
            if (chunk == null) {
                continue;
            }
            int index = intValue(firstNotBlank(chunk.get("index"), chunk.get("block_index")), 0);
            MarkdownBatchRepairTarget target = targetByIndex.get(index);
            if (target == null) {
                continue;
            }
            String text = firstNotBlank(chunk.get("text"), chunk.get("markdown"), chunk.get("content"));
            String cleaned = cleanModelBody(text, "markdown");
            cleaned = stripLeadingTitle(cleaned, ContentPayloads.valueOrEmpty(article == null ? "" : article.getTitle()), "markdown");
            if (compactText(cleaned).length() < 4) {
                continue;
            }
            result.put(index, cleaned);
        }
        return result;
    }

    /**
     * 构造可批量处理的 Markdown 返工目标。
     *
     * @param currentBody 当前 Markdown 正文
     * @param targets     原始目标
     * @param limit       最大目标数量
     * @return 批量目标
     */
    private List<MarkdownBatchRepairTarget> markdownBatchRepairTargets(String currentBody, PayloadArray targets, int limit) {
        List<MarkdownBatchRepairTarget> result = new ArrayList<>();
        String body = ContentPayloads.valueOrEmpty(currentBody);
        for (int i = 0; targets != null && i < targets.size() && i < limit; i++) {
            PayloadObject target = targets.object(i);
            MarkdownRepairRange range = locateMarkdownRepairRange(body, target);
            if (range == null) {
                continue;
            }
            result.add(new MarkdownBatchRepairTarget(result.size() + 1, toJsonNode(target), range));
        }
        return result;
    }

    /**
     * 判断 Markdown 批量目标范围是否存在重叠。
     *
     * @param targets 批量目标
     * @return 存在重叠时返回 true
     */
    private boolean markdownBatchRangesOverlap(List<MarkdownBatchRepairTarget> targets) {
        List<MarkdownRepairRange> ranges = new ArrayList<>();
        for (MarkdownBatchRepairTarget target : targets) {
            ranges.add(target.range());
        }
        ranges.sort((left, right) -> Integer.compare(left.start(), right.start()));
        int previousEnd = -1;
        for (MarkdownRepairRange range : ranges) {
            if (range.start() < previousEnd) {
                return true;
            }
            previousEnd = Math.max(previousEnd, range.end());
        }
        return false;
    }

    /**
     * 按字符预算拆分 Markdown 批量返工批次。
     *
     * @param targets 批量目标
     * @param options 修订选项
     * @return 批次数组
     */
    private List<List<MarkdownBatchRepairTarget>> markdownFastRepairBatches(List<MarkdownBatchRepairTarget> targets, PayloadObject options) {
        List<List<MarkdownBatchRepairTarget>> batches = new ArrayList<>();
        if (targets == null || targets.isEmpty()) {
            return batches;
        }
        int charLimit = markdownFastBatchCharLimit(options);
        int itemLimit = 12;
        List<MarkdownBatchRepairTarget> current = new ArrayList<>();
        int currentChars = 0;
        for (MarkdownBatchRepairTarget target : targets) {
            int chars = Math.max(1, visibleCharCount(target.range().markdown()));
            if (!current.isEmpty() && (currentChars + chars > charLimit || current.size() >= itemLimit)) {
                batches.add(current);
                current = new ArrayList<>();
                currentChars = 0;
            }
            current.add(target);
            currentChars += chars;
        }
        if (!current.isEmpty()) {
            batches.add(current);
        }
        return batches;
    }

    /**
     * 读取 Markdown 快速批量返工字符预算。
     *
     * @param options 修订选项
     * @return 字符预算
     */
    private int markdownFastBatchCharLimit(PayloadObject options) {
        int configured = intValue(options == null ? null : options.get("reduce_ai_fast_batch_chars"), 0);
        if (configured <= 0) {
            return 8000;
        }
        return Math.max(4200, Math.min(14000, configured));
    }

    /**
     * 合回 Markdown 批量返工结果。
     *
     * @param currentBody 当前 Markdown 正文
     * @param targets     批量目标
     * @param rewritten   返工结果
     * @return 合回后的 Markdown
     */
    private String mergeMarkdownBatchRepairResults(String currentBody, List<MarkdownBatchRepairTarget> targets, Map<Integer, String> rewritten) {
        List<MarkdownBatchReplacement> replacements = new ArrayList<>();
        for (MarkdownBatchRepairTarget target : targets) {
            String text = rewritten.get(target.index());
            if (!ContentPayloads.valueOrEmpty(text).isBlank()) {
                replacements.add(new MarkdownBatchReplacement(target.range(), text));
            }
        }
        replacements.sort((left, right) -> Integer.compare(right.range().start(), left.range().start()));
        String result = ContentPayloads.valueOrEmpty(currentBody);
        for (MarkdownBatchReplacement replacement : replacements) {
            MarkdownRepairRange range = replacement.range();
            String text = ContentPayloads.valueOrEmpty(replacement.text()).strip();
            int start = Math.max(0, Math.min(result.length(), range.start()));
            int end = Math.max(start, Math.min(result.length(), range.end()));
            result = result.substring(0, start) + text + result.substring(end);
        }
        return result.replaceAll("\\n{3,}", "\n\n").strip();
    }

    /**
     * 构造 Markdown 块级返修系统提示词。
     *
     * @return 系统提示词
     */


    /**
     * 构造 Markdown 块级返修用户提示词。
     *
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param options       修订选项
     * @param beforeBody    首轮修订前正文
     * @param currentBlock  当前块
     * @param review        审阅结果
     * @param target        块级返工目标
     * @return 用户提示词
     */
    private String markdownBlockRepairUserPrompt(PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, PayloadObject options, String beforeBody, String currentBlock, PayloadObject review, PayloadObject target) {
        return """
                这是一次局部返工，不是新一轮自由改写。请只重修当前块。

                账号与文章：
                - 当前公众号：%s
                - 写作人格：%s
                - 目标读者：%s
                - 文章标题：%s
                - 修订强度：%s

                局部返工输入：
                %s

                原文文风指纹：
                %s

                全局改写纲领：
                %s

                案例库修订参照：
                %s

                硬边界：
                - 只输出返工后的当前块 Markdown，不输出全文。
                - 不新增事实、数据、案例、来源、经历、数字、公司内部信息或新结论。
                - 保留原文事实、数字、公司名、产品名、标题、列表和引用结构。
                - 改后字数接近当前块，允许约 15%% 浮动；不要压缩成摘要，也不要扩写新内容。
                - 不要改成另一种文风，不要继续做同义词替换。
                - 如果失败项涉及破折号或节奏，不要继续加破折号；用句号、逗号、冒号、分号、拆句或句序重排解决。

                原始正文参考：
                %s

                当前块：
                %s
                """.formatted(
                accountName(account),
                ContentPayloads.valueOrEmpty(account == null ? "" : account.getWritingPersona()),
                ContentPayloads.blankDefault(account == null ? "" : account.getAudience(), "行业关注者"),
                ContentPayloads.valueOrEmpty(article.getTitle()),
                reduceTierLabel(ContentPayloads.blankDefault(options.get("reduce_ai_tier"), "standard")),
                PayloadObject.toJSONString(target == null ? new PayloadObject() : target),
                blockStyleAnchorPrompt(beforeBody),
                clipText(review == null ? "" : review.object("rewrite_report") == null ? "" : review.object("rewrite_report").get("global_rewrite_guide"), 600),
                rewriteCasebookPrompt(target == null ? null : target.array("casebook_cases"), 6),
                clipPreserveEdges(beforeBody, Math.min(1600, rewritePromptBodyLimit(sourcePayload))),
                clipPreserveEdges(currentBlock, 1800)
        ).strip();
    }

    /**
     * 按检测块目标执行 HTML 局部返工。
     *
     * @param user          当前用户
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param options       修订选项
     * @param beforeBody    首轮修订前正文
     * @param currentBody   当前 HTML 正文
     * @param review        审阅结果
     * @param unresolved    未通过验收的指导块
     * @return 合回后的 HTML；无法安全定位任何块时返回 null
     */
    private String repairHtmlBlocksByPrescription(UserRefDTO user, PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, PayloadObject options, String beforeBody, String currentBody, PayloadObject review, PayloadArray unresolved, WorkspaceModelCaller caller) {
        PayloadArray targets = prescriptionRepairTargets(review, unresolved);
        if (targets.isEmpty()) {
            return null;
        }
        String result = ContentPayloads.valueOrEmpty(currentBody);
        boolean repairedAny = false;
        int limit = blockRepairTargetLimit(options);
        String batchRepaired = tryRepairHtmlBlocksByBatch(user, account, article, sourcePayload, options, beforeBody, result, review, targets, limit, caller);
        if (batchRepaired != null) {
            return batchRepaired;
        }
        for (int i = 0; i < targets.size() && i < limit; i++) {
            PayloadObject target = targets.object(i);
            HtmlRepairGroup group = locateHtmlRepairGroup(result, target);
            if (group == null) {
                continue;
            }
            List<String> itemIds = htmlRepairItemIds(group.ranges());
            String raw = invokeDetection(caller,
                    user,
                    TextModelRuntimeService.ROLE_EXECUTOR,
                    reviewPrompt(caller, Template.HTML_BLOCK),
                    htmlBlockRepairUserPrompt(account, article, sourcePayload, options, beforeBody, group, itemIds, review, target),
                    0.54,
                    Math.max(900, Math.min(3200, (int) (group.visibleText().length() * 2.2) + 900)),
                    240
            );
            if (caller != null) requireWorkspaceRepairItems(parseModelJson(raw), itemIds);
            PayloadObject repairedTexts = parseHtmlBlockRepairTexts(raw, itemIds);
            if (repairedTexts.isEmpty()) {
                continue;
            }
            result = replaceHtmlRanges(result, group.ranges(), itemIds, repairedTexts);
            repairedAny = true;
        }
        return repairedAny ? result : null;
    }

    /**
     * 尝试批量执行 HTML 块级返工。
     *
     * @param user          当前用户
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param options       修订选项
     * @param beforeBody    首轮修订前正文
     * @param currentBody   当前 HTML 正文
     * @param review        审阅结果
     * @param targets       块级返工目标
     * @param limit         最大目标数量
     * @return 批量合回后的 HTML；批量不可用时返回 null
     */
    private String tryRepairHtmlBlocksByBatch(UserRefDTO user, PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, PayloadObject options, String beforeBody, String currentBody, PayloadObject review, PayloadArray targets, int limit, WorkspaceModelCaller caller) {
        List<HtmlBatchRepairTarget> batchTargets = htmlBatchRepairTargets(currentBody, targets, limit);
        if (batchTargets.size() <= 1 || htmlBatchRangesOverlap(batchTargets)) {
            return null;
        }
        List<List<HtmlBatchRepairTarget>> batches = htmlFastRepairBatches(batchTargets, options);
        if (batches.isEmpty()) {
            return null;
        }
        LinkedHashMap<Integer, PayloadObject> rewritten = new LinkedHashMap<>();
        int failedBatchCount = 0;
        for (int i = 0; i < batches.size(); i++) {
            List<HtmlBatchRepairTarget> batch = batches.get(i);
            Map<Integer, PayloadObject> batchResult = invokeHtmlBatchRepair(user, account, article, sourcePayload, options, beforeBody, review, batch, batchTargets.size(), i + 1, batches.size(), caller);
            if (batchResult.isEmpty()) {
                failedBatchCount++;
                continue;
            }
            rewritten.putAll(batchResult);
        }
        if (rewritten.isEmpty()) {
            return null;
        }
        PayloadObject batchSummary = new PayloadObject();
        batchSummary.put("source", "llm_rewrite_report_html_batch");
        batchSummary.put("target_count", batchTargets.size());
        batchSummary.put("rewritten_count", rewritten.size());
        batchSummary.put("batch_count", batches.size());
        batchSummary.put("failed_batch_count", failedBatchCount);
        batchSummary.put("partial", rewritten.size() < batchTargets.size());
        batchSummary.put("missing_target_indices", missingHtmlBatchTargetIndexes(batchTargets, rewritten));
        if (review != null) {
            review.put("html_block_batch_rewrite", batchSummary);
            attachFastRewriteReviewSummary(review, "html", batchTargets.size(), rewritten.size(), batches.size(), failedBatchCount, batchSummary.array("missing_target_indices"));
        }
        return mergeHtmlBatchRepairResults(currentBody, batchTargets, rewritten);
    }

    /**
     * 计算 HTML 批量返工未返回可用结果的目标序号。
     *
     * @param targets   批量目标
     * @param rewritten 已解析的返工结果
     * @return 缺失目标序号
     */
    private PayloadArray missingHtmlBatchTargetIndexes(List<HtmlBatchRepairTarget> targets, Map<Integer, PayloadObject> rewritten) {
        PayloadArray result = new PayloadArray();
        if (targets == null) {
            return result;
        }
        for (HtmlBatchRepairTarget target : targets) {
            if (target != null && (rewritten == null || !rewritten.containsKey(target.index()))) {
                result.add(target.index());
            }
        }
        return result;
    }

    /**
     * 执行一个 HTML 批量返工批次。
     *
     * @param user          当前用户
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param options       修订选项
     * @param beforeBody    首轮修订前正文
     * @param review        审阅结果
     * @param batch         当前批次
     * @param totalTargets  总目标数
     * @param batchIndex    批次序号
     * @param batchCount    批次数量
     * @return 批次内目标序号到文本映射的结果
     */
    private Map<Integer, PayloadObject> invokeHtmlBatchRepair(UserRefDTO user, PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, PayloadObject options, String beforeBody, PayloadObject review, List<HtmlBatchRepairTarget> batch, int totalTargets, int batchIndex, int batchCount, WorkspaceModelCaller caller) {
        if (batch == null || batch.isEmpty()) {
            return Map.of();
        }
        int totalChars = batch.stream().mapToInt(item -> visibleCharCount(item.group().visibleText())).sum();
        int totalItems = batch.stream().mapToInt(item -> item.itemIds().size()).sum();
        try {
            String raw = invokeDetection(caller,
                    user,
                    TextModelRuntimeService.ROLE_EXECUTOR,
                    reviewPrompt(caller, Template.HTML_BATCH),
                    htmlBatchBlockRepairUserPrompt(account, article, sourcePayload, options, beforeBody, review, batch, totalTargets, batchIndex, batchCount),
                    0.72,
                    htmlBatchRepairMaxTokens(totalChars, totalItems),
                    240
            );
            if (caller != null) {
                var groups = parseModelJson(raw).array("groups");
                if (groups == null || groups.size() != batch.size()) throw new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID);
                var seen = new HashSet<Integer>();
                for (int index = 0; index < groups.size(); index++) {
                    var group = groups.object(index);
                    int groupIndex = intValue(group == null ? null : group.get("index"), -1);
                    var target = batch.stream().filter(item -> item.index() == groupIndex).findFirst().orElse(null);
                    if (target == null || !seen.add(groupIndex)) throw new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID);
                    requireWorkspaceRepairItems(group, target.itemIds());
                }
            }
            return parseHtmlBatchRepairTexts(raw, batch);
        } catch (RuntimeException ignored) {
            if (caller != null) throw ignored;
            return Map.of();
        }
    }

    /**
     * 构造 HTML 批量返工系统提示词。
     *
     * @return 系统提示词
     */


    /**
     * 构造 HTML 批量返工用户提示词。
     *
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param options       修订选项
     * @param beforeBody    首轮修订前正文
     * @param review        审阅结果
     * @param batch         当前批次
     * @param totalTargets  总目标数
     * @param batchIndex    批次序号
     * @param batchCount    批次数量
     * @return 用户提示词
     */
    private String htmlBatchBlockRepairUserPrompt(PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, PayloadObject options, String beforeBody, PayloadObject review, List<HtmlBatchRepairTarget> batch, int totalTargets, int batchIndex, int batchCount) {
        return """
                [FAST BATCH HTML REWRITE]
                这是快速降 AI 味改写：一次性处理本批 HTML 改写块，不要按块逐个输出解释。
                第一阶段 AI 味识别已经完成，本阶段只执行识别输出物里的整改单。

                全局改写纲领：
                %s

                案例库修订参照：
                %s

                阶段边界：
                - 不重新诊断，不输出评分、原因、清单或建议。
                - 每个改写块必须按自己的 revision_directive / fix_actions / acceptance_checks 执行。
                - 只改文本节点 text，不改 HTML 标签、id、class、style、data-*、表格结构和模板块。
                - 保留原文事实、数字、公司名、产品名、术语、判断边界和标题层级。
                - 不新增事实，不扩写新案例，不把文章改成另一篇。
                - 快速模式允许综合考虑相邻块的口味统一，但输出仍按输入 index 和 item id 返回，不能合并 JSON 项。
                - 不要用批量破折号制造真人感；该拆句、换句首、重做转场和段尾，就直接改。

                账号口味参考：
                - 账号：%s
                - 目标读者：%s
                - 写作人格：%s
                - 语气：%s
                - 修订强度：%s

                原文文风指纹：
                %s

                原始正文参考：
                %s

                输出要求：
                - 只返回 JSON，不要 Markdown 代码块，不要解释。
                - JSON 格式必须是：{"groups":[{"index":1,"items":[{"id":"原 id","text":"改写后的文本"}]}]}
                - 必须返回输入里的每一个 index；每个 group 必须返回输入里的每一个 item id，id 不能改。
                - 只输出 text，不要输出 HTML 标签。
                - 普通正文不能只换同义词；要优先消除检测识别出的模板转场、机械解释链、句首同构、段尾升格和句长过齐。
                - 每个 group 改后合计读者可见字数必须接近 original_visible_chars，允许约 15%% 浮动；不要靠删减或扩写来降 AI。

                当前批次：%d/%d
                改写块总数：%d / 全文目标块数：%d
                改写块输入：
                %s
                """.formatted(
                clipText(review == null || review.object("rewrite_report") == null ? "" : review.object("rewrite_report").get("global_rewrite_guide"), 1200),
                rewriteCasebookPrompt(rewriteCasebookCases(null, review, 8), 8),
                accountName(account),
                ContentPayloads.blankDefault(account == null ? "" : account.getAudience(), "行业关注者"),
                ContentPayloads.valueOrEmpty(account == null ? "" : account.getWritingPersona()),
                ContentPayloads.blankDefault(account == null ? "" : account.getTone(), "沿用原稿语气"),
                reduceTierLabel(ContentPayloads.blankDefault(options.get("reduce_ai_tier"), "standard")),
                blockStyleAnchorPrompt(beforeBody),
                clipPreserveEdges(beforeBody, Math.min(1600, rewritePromptBodyLimit(sourcePayload))),
                batchIndex,
                batchCount,
                batch.size(),
                totalTargets,
                htmlBatchInputJson(batch).toJsonString()
        ).strip();
    }

    /**
     * 构造 HTML 批量返工输入 JSON。
     *
     * @param batch 当前批次
     * @return 输入对象
     */
    private PayloadObject htmlBatchInputJson(List<HtmlBatchRepairTarget> batch) {
        PayloadObject result = new PayloadObject();
        PayloadArray groups = new PayloadArray();
        for (HtmlBatchRepairTarget target : batch) {
            PayloadObject source = toJsonObject(target.target());
            PayloadObject group = new PayloadObject();
            group.put("index", target.index());
            group.put("block_id", ContentPayloads.blankDefault(source.get("block_id"), "html_block_%03d".formatted(target.index())));
            group.put("role", ContentPayloads.blankDefault(source.get("role"), "section"));
            group.put("heading", ContentPayloads.valueOrEmpty(source.get("heading")));
            group.put("intensity", ContentPayloads.blankDefault(source.get("intensity"), "medium"));
            group.put("rewrite_mode", ContentPayloads.blankDefault(source.get("rewrite_mode"), "conservative"));
            group.put("risk_weight", intValue(source.get("risk_weight"), 0));
            group.put("original_visible_chars", visibleCharCount(target.group().visibleText()));
            group.put("revision_directive", clipText(firstNotBlank(source.get("revision_directive"), source.get("repair_instruction")), 900));
            group.put("fix_actions", limitedArray(safeArray(source.array("fix_actions")), 5));
            group.put("acceptance_checks", limitedArray(safeArray(source.array("acceptance_checks")), 4));
            group.put("casebook_cases", limitedArray(safeArray(source.array("casebook_cases")), 4));
            group.put("casebook_actions", limitedArray(safeArray(source.array("casebook_actions")), 4));
            group.put("items", htmlRepairItemsJson(target.group().ranges(), target.itemIds()));
            groups.add(group);
        }
        result.put("groups", groups);
        return result;
    }

    /**
     * 解析 HTML 批量返工模型结果。
     *
     * @param raw    模型返回文本
     * @param batch  当前批次
     * @return 目标序号到文本映射
     */
    private Map<Integer, PayloadObject> parseHtmlBatchRepairTexts(String raw, List<HtmlBatchRepairTarget> batch) {
        LinkedHashMap<Integer, PayloadObject> result = new LinkedHashMap<>();
        if (batch == null || batch.isEmpty()) {
            return result;
        }
        LinkedHashMap<Integer, HtmlBatchRepairTarget> targetByIndex = new LinkedHashMap<>();
        for (HtmlBatchRepairTarget target : batch) {
            targetByIndex.put(target.index(), target);
        }
        PayloadObject data;
        try {
            data = parseModelJson(raw);
        } catch (Exception ignored) {
            return result;
        }
        PayloadArray groups = data.array("groups");
        if (groups == null || groups.isEmpty()) {
            groups = data.array("blocks");
        }
        if (groups == null || groups.isEmpty()) {
            return result;
        }
        for (int i = 0; i < groups.size(); i++) {
            PayloadObject group = groups.object(i);
            if (group == null) {
                continue;
            }
            int index = intValue(firstNotBlank(group.get("index"), group.get("block_index")), 0);
            HtmlBatchRepairTarget target = targetByIndex.get(index);
            PayloadArray items = group.array("items");
            if (target == null || items == null || items.isEmpty()) {
                continue;
            }
            PayloadObject wrapper = new PayloadObject();
            wrapper.put("items", items);
            PayloadObject parsed = parseHtmlBlockRepairTexts(wrapper.toJsonString(), target.itemIds());
            if (!parsed.isEmpty()) {
                result.put(index, parsed);
            }
        }
        return result;
    }

    /**
     * 构造可批量处理的 HTML 返工目标。
     *
     * @param currentBody 当前 HTML 正文
     * @param targets     原始目标
     * @param limit       最大目标数量
     * @return 批量目标
     */
    private List<HtmlBatchRepairTarget> htmlBatchRepairTargets(String currentBody, PayloadArray targets, int limit) {
        List<HtmlBatchRepairTarget> result = new ArrayList<>();
        for (int i = 0; targets != null && i < targets.size() && i < limit; i++) {
            PayloadObject target = targets.object(i);
            HtmlRepairGroup group = locateHtmlRepairGroup(currentBody, target);
            if (group == null || group.ranges().isEmpty()) {
                continue;
            }
            if (htmlRepairGroupOverlaps(result, group)) {
                continue;
            }
            result.add(new HtmlBatchRepairTarget(result.size() + 1, toJsonNode(target), group, htmlRepairItemIds(group.ranges())));
        }
        return result;
    }

    /**
     * 判断候选 HTML 返修组是否与已选批量目标重叠。
     *
     * @param selected 已选批量目标
     * @param group    候选返修组
     * @return 存在重叠时返回 true
     */
    private boolean htmlRepairGroupOverlaps(List<HtmlBatchRepairTarget> selected, HtmlRepairGroup group) {
        if (selected == null || group == null || group.ranges() == null) {
            return false;
        }
        for (HtmlBatchRepairTarget target : selected) {
            if (target == null || target.group() == null || target.group().ranges() == null) {
                continue;
            }
            for (HtmlRepairRange existing : target.group().ranges()) {
                for (HtmlRepairRange candidate : group.ranges()) {
                    if (htmlRangesOverlap(existing, candidate)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * 判断批量目标范围是否存在重叠。
     *
     * @param targets 批量目标
     * @return 存在重叠时返回 true
     */
    private boolean htmlBatchRangesOverlap(List<HtmlBatchRepairTarget> targets) {
        List<HtmlRepairRange> ranges = new ArrayList<>();
        for (HtmlBatchRepairTarget target : targets) {
            ranges.addAll(target.group().ranges());
        }
        ranges.sort((left, right) -> Integer.compare(left.start(), right.start()));
        int previousEnd = -1;
        for (HtmlRepairRange range : ranges) {
            if (range.start() < previousEnd) {
                return true;
            }
            previousEnd = Math.max(previousEnd, range.end());
        }
        return false;
    }

    /**
     * 按字符预算拆分 HTML 批量返工批次。
     *
     * @param targets 批量目标
     * @param options 修订选项
     * @return 批次数组
     */
    private List<List<HtmlBatchRepairTarget>> htmlFastRepairBatches(List<HtmlBatchRepairTarget> targets, PayloadObject options) {
        List<List<HtmlBatchRepairTarget>> batches = new ArrayList<>();
        if (targets == null || targets.isEmpty()) {
            return batches;
        }
        int charLimit = htmlFastBatchCharLimit(options);
        int itemLimit = 10;
        List<HtmlBatchRepairTarget> current = new ArrayList<>();
        int currentChars = 0;
        for (HtmlBatchRepairTarget target : targets) {
            int chars = Math.max(1, visibleCharCount(target.group().visibleText()));
            if (!current.isEmpty() && (currentChars + chars > charLimit || current.size() >= itemLimit)) {
                batches.add(current);
                current = new ArrayList<>();
                currentChars = 0;
            }
            current.add(target);
            currentChars += chars;
        }
        if (!current.isEmpty()) {
            batches.add(current);
        }
        return batches;
    }

    /**
     * 读取 HTML 快速批量返工字符预算。
     *
     * @param options 修订选项
     * @return 字符预算
     */
    private int htmlFastBatchCharLimit(PayloadObject options) {
        int configured = intValue(options == null ? null : options.get("reduce_ai_fast_batch_chars"), 0);
        if (configured <= 0) {
            return 9000;
        }
        return Math.max(4200, Math.min(14000, configured));
    }

    /**
     * 计算快速批量返工最大输出 token。
     *
     * @param totalChars 可见字符数量
     * @param itemCount  文本单元数量
     * @return 最大输出 token
     */
    private int fastBatchRepairMaxTokens(int totalChars, int itemCount) {
        return Math.min(20000, Math.max(4096, (int) (Math.max(0, totalChars) * 1.35) + Math.max(1, itemCount) * 220 + 1000));
    }

    /**
     * 计算 HTML 批量返工最大输出 token。
     *
     * @param totalChars 可见字符数量
     * @param itemCount  文本节点数量
     * @return 最大输出 token
     */
    private int htmlBatchRepairMaxTokens(int totalChars, int itemCount) {
        return fastBatchRepairMaxTokens(totalChars, itemCount);
    }

    /**
     * 合回 HTML 批量返工结果。
     *
     * @param currentBody 当前 HTML 正文
     * @param targets     批量目标
     * @param rewritten   返工结果
     * @return 合回后的 HTML
     */
    private String mergeHtmlBatchRepairResults(String currentBody, List<HtmlBatchRepairTarget> targets, Map<Integer, PayloadObject> rewritten) {
        List<HtmlBatchTextReplacement> replacements = new ArrayList<>();
        for (HtmlBatchRepairTarget target : targets) {
            PayloadObject textById = rewritten.get(target.index());
            if (textById == null || textById.isEmpty()) {
                continue;
            }
            List<HtmlRepairRange> ranges = target.group().ranges();
            List<String> itemIds = target.itemIds();
            for (int i = 0; i < ranges.size() && i < itemIds.size(); i++) {
                String text = ContentPayloads.valueOrEmpty(textById.get(itemIds.get(i)));
                if (!text.isBlank()) {
                    replacements.add(new HtmlBatchTextReplacement(ranges.get(i), text));
                }
            }
        }
        replacements.sort((left, right) -> Integer.compare(right.range().start(), left.range().start()));
        String result = ContentPayloads.valueOrEmpty(currentBody);
        for (HtmlBatchTextReplacement replacement : replacements) {
            result = replaceHtmlRange(result, replacement.range(), replacement.text());
        }
        return result;
    }

    /**
     * 构造 HTML 块级返修系统提示词。
     *
     * @return 系统提示词
     */


    /**
     * 构造 HTML 块级返修用户提示词。
     *
     * @param account       当前账号
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param options       修订选项
     * @param beforeBody    首轮修订前正文
     * @param group         当前 HTML 返修组
     * @param itemIds       当前返修组文本节点 ID
     * @param review        审阅结果
     * @param target        块级返工目标
     * @return 用户提示词
     */
    private String htmlBlockRepairUserPrompt(PlatformAccountShellDTO account, TbArticle article, PayloadObject sourcePayload, PayloadObject options, String beforeBody, HtmlRepairGroup group, List<String> itemIds, PayloadObject review, PayloadObject target) {
        return """
                这是一次 HTML 语义块局部返工，不是新一轮自由改写。请只重修当前块里的可见文本。

                账号与文章：
                - 当前公众号：%s
                - 写作人格：%s
                - 目标读者：%s
                - 文章标题：%s
                - 修订强度：%s

                局部返工输入：
                %s

                原文文风指纹：
                %s

                全局改写纲领：
                %s

                案例库修订参照：
                %s

                硬边界：
                - 只返回 JSON，不要 Markdown，不要代码块，不要解释。
                - JSON 格式必须是：{"items":[{"id":"原 id","text":"返工后的文本"}]}
                - 必须返回下面“待返工文本节点”里的每一个 id，id 不能改。
                - 只改 text，不要输出 HTML 标签。
                - 服务端会保留原 HTML 外层标签和属性，只把 text 合回对应文本节点。
                - 不新增事实、数据、案例、来源、经历、数字、公司内部信息或新结论。
                - 保留原文事实、数字、公司名、产品名、时间和风险边界。
                - 改后所有 text 合计字数接近当前块，允许约 15%% 浮动；不要压缩成摘要，也不要扩写新内容。
                - 不要改成另一种文风，不要继续做同义词替换。
                - 如果失败项涉及破折号或节奏，不要继续加破折号；用句号、逗号、冒号、分号、拆句或句序重排解决。

                原始正文参考：
                %s

                当前 HTML 块：
                %s

                待返工文本节点：
                %s
                """.formatted(
                accountName(account),
                ContentPayloads.valueOrEmpty(account == null ? "" : account.getWritingPersona()),
                ContentPayloads.blankDefault(account == null ? "" : account.getAudience(), "行业关注者"),
                ContentPayloads.valueOrEmpty(article.getTitle()),
                reduceTierLabel(ContentPayloads.blankDefault(options.get("reduce_ai_tier"), "standard")),
                PayloadObject.toJSONString(target == null ? new PayloadObject() : target),
                blockStyleAnchorPrompt(beforeBody),
                clipText(review == null ? "" : review.object("rewrite_report") == null ? "" : review.object("rewrite_report").get("global_rewrite_guide"), 600),
                rewriteCasebookPrompt(target == null ? null : target.array("casebook_cases"), 6),
                clipPreserveEdges(beforeBody, Math.min(1600, rewritePromptBodyLimit(sourcePayload))),
                clipText(group.html(), 1800),
                clipText(htmlRepairItemsJson(group.ranges(), itemIds).toJsonString(), 1400)
        ).strip();
    }

    /**
     * 解析 HTML 块级返修模型结果中的文本节点。
     *
     * @param raw         模型返回
     * @param expectedIds 期望返回的文本节点 ID
     * @return 可合回的文本节点映射；无效时返回空对象
     */
    private PayloadObject parseHtmlBlockRepairTexts(String raw, List<String> expectedIds) {
        PayloadObject result = new PayloadObject();
        if (expectedIds == null || expectedIds.isEmpty()) {
            return result;
        }
        try {
            PayloadObject data = parseModelJson(raw);
            PayloadArray items = data.array("items");
            if (items != null) {
                for (int i = 0; i < items.size(); i++) {
                    PayloadObject item = items.object(i);
                    if (item == null) {
                        continue;
                    }
                    String itemId = ContentPayloads.text(item.get("id"));
                    if (expectedIds.size() == 1 && (itemId.isBlank() || items.size() == 1)) {
                        itemId = expectedIds.getFirst();
                    }
                    if (!expectedIds.contains(itemId)) {
                        continue;
                    }
                    String text = sanitizeHtmlRepairText(item.get("text"));
                    if (!text.isBlank()) {
                        result.put(itemId, text);
                    }
                }
            }
        } catch (Exception ignored) {
            // 模型偶尔会直接返回文本，下面按纯文本兜底解析。
        }
        if (expectedIds.size() == 1 && result.isEmpty()) {
            String fallback = sanitizeHtmlRepairText(cleanModelBody(raw, "markdown"));
            if (!fallback.isBlank()) {
                result.put(expectedIds.getFirst(), fallback);
            }
        }
        for (String expectedId : expectedIds) {
            if (!result.containsKey(expectedId)) {
                return new PayloadObject();
            }
        }
        return result;
    }

    /**
     * 清理 HTML 局部返工文本。
     *
     * @param value 原始文本
     * @return 安全文本
     */
    private String sanitizeHtmlRepairText(Object value) {
        String text = ContentPayloads.valueOrEmpty(value).strip();
        text = text.replaceFirst("^(?:修改后|改写后|返工后|优化后)[:：]\\s*", "").strip();
        if (text.isBlank() || TAG_PATTERN.matcher(text).find()) {
            return "";
        }
        return text;
    }

    /**
     * 定位 HTML 中需要局部返工的安全文本组。
     *
     * @param html   当前 HTML 正文
     * @param target 块级返工目标
     * @return 文本组；无法安全定位时返回 null
     */
    private HtmlRepairGroup locateHtmlRepairGroup(String html, PayloadObject target) {
        List<HtmlRepairRange> ranges = htmlRepairRanges(html);
        if (ranges.isEmpty()) {
            return null;
        }
        HtmlRepairGroup rangeGroup = locateHtmlRepairGroupBySourceRange(ranges, target);
        if (rangeGroup != null) {
            return rangeGroup;
        }
        HtmlRepairGroup sourceIndexGroup = locateHtmlRepairGroupBySourceIndexes(ranges, target);
        if (sourceIndexGroup != null) {
            return sourceIndexGroup;
        }
        PayloadArray needles = new PayloadArray();
        if (target != null) {
            needles.add(target.get("current_evidence"));
            needles.add(target.get("original_block"));
            needles.add(target.get("selected_text"));
            needles.add(target.get("failure_summary"));
            needles.add(target.get("evidence_after"));
            needles.add(target.get("source_text"));
            needles.add(target.get("source_html"));
            needles.add(target.get("excerpt"));
        }
        for (Object rawNeedle : needles) {
            String needle = compactText(textFromPossibleHtml(ContentPayloads.valueOrEmpty(rawNeedle)));
            if (needle.length() < 6) {
                continue;
            }
            HtmlRepairGroup group = locateHtmlRepairGroupByNeedle(ranges, needle);
            if (group != null) {
                return group;
            }
        }
        String heading = ContentPayloads.text(target == null ? "" : target.get("heading"));
        if (!heading.isBlank()) {
            for (HtmlRepairRange range : ranges) {
                if (compactText(range.visibleText()).contains(compactText(heading))) {
                    return htmlRepairGroup(List.of(range));
                }
            }
        }
        return null;
    }

    /**
     * 按检测报告里的 HTML 来源坐标定位返修组。
     *
     * @param ranges 候选文本块
     * @param target 块级返工目标
     * @return 返修组；坐标不可用时返回 null
     */
    private HtmlRepairGroup locateHtmlRepairGroupBySourceRange(List<HtmlRepairRange> ranges, PayloadObject target) {
        int sourceStart = intValue(target == null ? null : target.get("source_start"), -1);
        int sourceEnd = intValue(target == null ? null : target.get("source_end"), -1);
        if (sourceStart < 0 || sourceEnd <= sourceStart) {
            return null;
        }
        List<HtmlRepairRange> matched = new ArrayList<>();
        for (HtmlRepairRange range : ranges) {
            if (range.end() <= sourceStart || range.start() >= sourceEnd) {
                continue;
            }
            matched.add(range);
        }
        if (matched.isEmpty()) {
            return null;
        }
        return htmlRepairGroup(matched.size() > 6 ? matched.subList(0, 6) : matched);
    }

    /**
     * 按检测报告里的 HTML 来源单元序号定位返修组。
     *
     * @param ranges 候选文本块
     * @param target 块级返工目标
     * @return 返修组；序号不可用时返回 null
     */
    private HtmlRepairGroup locateHtmlRepairGroupBySourceIndexes(List<HtmlRepairRange> ranges, PayloadObject target) {
        List<Integer> sourceIndexes = sourceIndexesFromTarget(target);
        List<HtmlRepairRange> sourceRanges = htmlSourceIndexRanges(ranges);
        if (sourceRanges.isEmpty() || sourceIndexes.isEmpty()) {
            return null;
        }
        List<HtmlRepairRange> matched = new ArrayList<>();
        for (Integer sourceIndex : sourceIndexes) {
            if (sourceIndex == null) {
                continue;
            }
            int rangeIndex = sourceIndex - 1;
            if (rangeIndex < 0 || rangeIndex >= sourceRanges.size()) {
                continue;
            }
            HtmlRepairRange range = sourceRanges.get(rangeIndex);
            if (range != null && !matched.contains(range)) {
                matched.add(range);
            }
            if (matched.size() >= 6) {
                break;
            }
        }
        if (matched.isEmpty()) {
            return null;
        }
        return htmlRepairGroup(matched);
    }

    /**
     * 过滤出参与来源序号映射的 HTML 正文范围。
     *
     * @param ranges 候选文本块
     * @return 非标题正文范围
     */
    private List<HtmlRepairRange> htmlSourceIndexRanges(List<HtmlRepairRange> ranges) {
        List<HtmlRepairRange> result = new ArrayList<>();
        for (HtmlRepairRange range : ranges == null ? List.<HtmlRepairRange>of() : ranges) {
            if (range == null || ContentPayloads.valueOrEmpty(range.tagName()).matches("h[1-6]")) {
                continue;
            }
            result.add(range);
        }
        return result;
    }

    /**
     * 从块级返工目标中读取来源单元序号。
     *
     * @param target 块级返工目标
     * @return 去重后的来源序号列表
     */
    private List<Integer> sourceIndexesFromTarget(PayloadObject target) {
        List<Integer> indexes = new ArrayList<>();
        if (target == null) {
            return indexes;
        }
        appendSourceIndex(indexes, target.get("source_index"));
        appendSourceIndex(indexes, target.get("source_parts"));
        appendSourceIndex(indexes, target.get("source_unit_indexes"));
        appendSourceIndex(indexes, target.get("source_units"));
        appendSourceIndex(indexes, target.get("source_indexes"));
        appendSourceIndex(indexes, target.get("unit_indexes"));
        appendSourceIndex(indexes, target.get("source_indices"));
        appendSourceIndex(indexes, target.get("unit_indices"));
        return indexes;
    }

    /**
     * 追加一个来源单元序号。
     *
     * @param indexes 已收集序号
     * @param raw     原始序号或对象
     */
    private void appendSourceIndex(List<Integer> indexes, Object raw) {
        if (raw instanceof JsonNode node && node.isArray()) {
            for (JsonNode value : node) appendSourceIndex(indexes, value);
            return;
        }
        if (raw instanceof JsonNode node && node.isObject()) {
            appendSourceIndex(indexes, firstNotBlank(node.get("source_index"), node.get("index"), node.get("id"), node.get("unit_index")));
            return;
        }
        String text = ContentPayloads.text(raw);
        Matcher rangeMatcher = Pattern.compile("^(\\d+)\\s*[-~至到]\\s*(\\d+)$").matcher(text);
        if (rangeMatcher.find()) {
            int start = intValue(rangeMatcher.group(1), -1);
            int end = intValue(rangeMatcher.group(2), -1);
            if (start > 0 && end > 0) {
                int step = start <= end ? 1 : -1;
                for (int index = start; index != end + step; index += step) {
                    appendSourceIndexValue(indexes, index);
                }
            }
            return;
        }
        for (String part : text.split("[,\\s，、]+")) {
            if (!part.isBlank()) {
                appendSourceIndexValue(indexes, intValue(part, -1));
            }
        }
    }

    /**
     * 追加已经解析出的来源单元序号。
     *
     * @param indexes 已收集序号
     * @param index   来源序号
     */
    private void appendSourceIndexValue(List<Integer> indexes, int index) {
        if (index > 0 && !indexes.contains(index)) {
            indexes.add(index);
        }
    }

    /**
     * 按目标文本定位 HTML 返修组。
     *
     * @param ranges 候选文本块
     * @param needle 目标文本
     * @return 返修组；无法定位时返回 null
     */
    private HtmlRepairGroup locateHtmlRepairGroupByNeedle(List<HtmlRepairRange> ranges, String needle) {
        List<HtmlRepairRange> contained = new ArrayList<>();
        for (HtmlRepairRange range : ranges) {
            String body = compactText(range.visibleText());
            if (body.length() < 4) {
                continue;
            }
            if (body.contains(needle)) {
                return htmlRepairGroup(List.of(range));
            }
            if (needle.contains(body)) {
                contained.add(range);
            }
        }
        if (contained.isEmpty()) {
            return null;
        }
        return htmlRepairGroup(contained.size() > 6 ? contained.subList(0, 6) : contained);
    }

    /**
     * 构造 HTML 返修组。
     *
     * @param ranges 文本块列表
     * @return 返修组
     */
    private HtmlRepairGroup htmlRepairGroup(List<HtmlRepairRange> ranges) {
        List<HtmlRepairRange> safeRanges = ranges == null ? List.of() : new ArrayList<>(ranges);
        String html = safeRanges.stream()
                .map(HtmlRepairRange::html)
                .reduce("", (left, right) -> left.isBlank() ? right : left + "\n" + right);
        String visible = safeRanges.stream()
                .map(HtmlRepairRange::visibleText)
                .reduce("", (left, right) -> left.isBlank() ? right : left + "\n\n" + right);
        return new HtmlRepairGroup(safeRanges, html, visible);
    }

    /**
     * 拆分可安全局部替换的 HTML 文本块。
     *
     * @param html HTML 正文
     * @return HTML 范围列表
     */
    private List<HtmlRepairRange> htmlRepairRanges(String html) {
        String value = ContentPayloads.valueOrEmpty(html);
        List<HtmlRepairRange> ranges = new ArrayList<>();
        Matcher matcher = Pattern.compile("(?is)<(p|h[1-6]|li|blockquote)\\b([^>]*)>(.*?)</\\1>").matcher(value);
        while (matcher.find()) {
            String tagName = ContentPayloads.text(matcher.group(1)).toLowerCase();
            String attributes = ContentPayloads.valueOrEmpty(matcher.group(2));
            String innerHtml = ContentPayloads.valueOrEmpty(matcher.group(3));
            String block = matcher.group();
            if (!isSafeHtmlRepairRange(block, innerHtml)) {
                continue;
            }
            String visible = htmlText(block);
            if (compactText(visible).length() >= 4) {
                ranges.add(new HtmlRepairRange(
                        matcher.start(),
                        matcher.end(),
                        tagName,
                        "<" + tagName + attributes + ">",
                        "</" + tagName + ">",
                        block,
                        visible,
                        false
                ));
            }
        }
        ranges.addAll(htmlRepairLeafTextRanges(value));
        ranges.sort((left, right) -> Integer.compare(left.start(), right.start()));
        return nonOverlappingHtmlRepairRanges(ranges);
    }

    /**
     * 移除 HTML 候选范围里的父子重叠项。
     *
     * @param ranges 原始候选范围
     * @return 不重叠的候选范围
     */
    private List<HtmlRepairRange> nonOverlappingHtmlRepairRanges(List<HtmlRepairRange> ranges) {
        List<HtmlRepairRange> result = new ArrayList<>();
        if (ranges == null || ranges.isEmpty()) {
            return result;
        }
        List<HtmlRepairRange> sorted = new ArrayList<>(ranges);
        sorted.sort((left, right) -> {
            int startCompare = Integer.compare(left.start(), right.start());
            if (startCompare != 0) {
                return startCompare;
            }
            return Integer.compare((left.end() - left.start()), (right.end() - right.start()));
        });
        for (HtmlRepairRange candidate : sorted) {
            boolean overlap = false;
            for (HtmlRepairRange accepted : result) {
                if (htmlRangesOverlap(accepted, candidate)) {
                    overlap = true;
                    break;
                }
            }
            if (!overlap) {
                result.add(candidate);
            }
        }
        result.sort((left, right) -> Integer.compare(left.start(), right.start()));
        return result;
    }

    /**
     * 判断两个 HTML 范围是否重叠。
     *
     * @param left  左侧范围
     * @param right 右侧范围
     * @return 重叠时返回 true
     */
    private boolean htmlRangesOverlap(HtmlRepairRange left, HtmlRepairRange right) {
        if (left == null || right == null) {
            return false;
        }
        return left.start() < right.end() && right.start() < left.end();
    }

    /**
     * 拆分复杂 HTML 容器里的安全叶子文本节点。
     *
     * @param html HTML 正文
     * @return 叶子文本节点范围列表
     */
    private List<HtmlRepairRange> htmlRepairLeafTextRanges(String html) {
        String value = ContentPayloads.valueOrEmpty(html);
        List<HtmlRepairRange> ranges = new ArrayList<>();
        List<HtmlTagFrame> stack = new ArrayList<>();
        int index = 0;
        while (index < value.length()) {
            int tagStart = value.indexOf('<', index);
            int textEnd = tagStart < 0 ? value.length() : tagStart;
            appendHtmlRepairLeafTextRange(value, index, textEnd, stack, ranges);
            if (tagStart < 0) {
                break;
            }
            int tagEnd = findHtmlTagEnd(value, tagStart);
            if (tagEnd < 0) {
                break;
            }
            String tagToken = value.substring(tagStart, tagEnd + 1);
            updateHtmlTagStack(stack, tagToken);
            index = tagEnd + 1;
        }
        return ranges;
    }

    /**
     * 尝试追加一个安全 HTML 叶子文本范围。
     *
     * @param html    HTML 正文
     * @param start   文本开始位置
     * @param end     文本结束位置
     * @param stack   当前标签栈
     * @param ranges  范围集合
     */
    private void appendHtmlRepairLeafTextRange(String html, int start, int end, List<HtmlTagFrame> stack, List<HtmlRepairRange> ranges) {
        if (start >= end || stack.isEmpty()) {
            return;
        }
        String rawText = html.substring(start, end);
        String visible = htmlText(rawText);
        boolean anchored = stack.getLast().openTag().contains("data-pip-text-node=");
        if (compactText(visible).length() < 4 || hasBlockedHtmlRepairAncestor(stack) || !anchored && hasBlockHtmlRepairAncestor(stack)) {
            return;
        }
        String lower = rawText.toLowerCase(Locale.ROOT);
        if (lower.contains("__pip_studio_protected_html_")) {
            return;
        }
        HtmlTagFrame parent = stack.getLast();
        ranges.add(new HtmlRepairRange(
                start,
                end,
                anchored ? stack.stream().filter(frame -> frame.tagName().matches("h[1-6]") || Set.of("p", "li", "blockquote").contains(frame.tagName()))
                        .reduce((first, last) -> last).orElse(parent).tagName() : parent.tagName(),
                "",
                "",
                leafHtmlContext(parent, rawText),
                visible,
                true
        ));
    }

    /**
     * 更新 HTML 标签栈。
     *
     * @param stack    当前标签栈
     * @param tagToken 标签文本
     */
    private void updateHtmlTagStack(List<HtmlTagFrame> stack, String tagToken) {
        String tagName = htmlTagName(tagToken);
        if (tagName.isBlank() || isHtmlSpecialTag(tagToken)) {
            return;
        }
        if (isHtmlClosingTag(tagToken)) {
            for (int i = stack.size() - 1; i >= 0; i--) {
                if (tagName.equals(stack.get(i).tagName())) {
                    stack.subList(i, stack.size()).clear();
                    return;
                }
            }
            return;
        }
        if (!isHtmlSelfClosingTag(tagToken, tagName)) {
            stack.add(new HtmlTagFrame(tagName, tagToken));
        }
    }

    /**
     * 查找 HTML 标签结束位置。
     *
     * @param html  HTML 正文
     * @param start 标签开始位置
     * @return 标签结束位置；未找到时返回 -1
     */
    private int findHtmlTagEnd(String html, int start) {
        char quote = 0;
        for (int i = start + 1; i < html.length(); i++) {
            char current = html.charAt(i);
            if ((current == '"' || current == '\'') && (quote == 0 || quote == current)) {
                quote = quote == 0 ? current : 0;
            } else if (current == '>' && quote == 0) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 解析 HTML 标签名。
     *
     * @param tagToken 标签文本
     * @return 标签名
     */
    private String htmlTagName(String tagToken) {
        Matcher matcher = Pattern.compile("^\\s*</?\\s*([a-zA-Z][a-zA-Z0-9-]*)").matcher(ContentPayloads.valueOrEmpty(tagToken));
        return matcher.find() ? matcher.group(1).toLowerCase(Locale.ROOT) : "";
    }

    /**
     * 判断是否为 HTML 特殊标签。
     *
     * @param tagToken 标签文本
     * @return 是特殊标签时返回 true
     */
    private boolean isHtmlSpecialTag(String tagToken) {
        String value = ContentPayloads.valueOrEmpty(tagToken).strip();
        return value.startsWith("<!--") || value.startsWith("<!") || value.startsWith("<?");
    }

    /**
     * 判断是否为 HTML 闭合标签。
     *
     * @param tagToken 标签文本
     * @return 是闭合标签时返回 true
     */
    private boolean isHtmlClosingTag(String tagToken) {
        return ContentPayloads.valueOrEmpty(tagToken).strip().startsWith("</");
    }

    /**
     * 判断是否为 HTML 自闭合标签。
     *
     * @param tagToken 标签文本
     * @param tagName  标签名
     * @return 是自闭合标签时返回 true
     */
    private boolean isHtmlSelfClosingTag(String tagToken, String tagName) {
        String value = ContentPayloads.valueOrEmpty(tagToken).strip();
        return value.endsWith("/>")
                || Set.of("area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr").contains(tagName);
    }

    /**
     * 判断标签栈中是否存在块级返修标签。
     *
     * @param stack 标签栈
     * @return 存在时返回 true
     */
    private boolean hasBlockHtmlRepairAncestor(List<HtmlTagFrame> stack) {
        for (HtmlTagFrame frame : stack) {
            if (frame.tagName().matches("h[1-6]") || Set.of("p", "li", "blockquote").contains(frame.tagName())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断标签栈中是否存在不可返修的保护结构。
     *
     * @param stack 标签栈
     * @return 存在时返回 true
     */
    private boolean hasBlockedHtmlRepairAncestor(List<HtmlTagFrame> stack) {
        for (HtmlTagFrame frame : stack) {
            String tagName = frame.tagName();
            String lowerTag = frame.openTag().toLowerCase(Locale.ROOT);
            if (Set.of("script", "style", "table", "figure", "svg", "pre", "code", "button", "input", "textarea", "select", "option", "iframe", "video", "audio", "canvas").contains(tagName)
                    || lowerTag.contains("data-template-block")
                    || lowerTag.contains("data-standard-tail")
                    || lowerTag.contains("data-generated-inline-image")
                    || lowerTag.contains("data-ai-inline-image-slot")
                    || lowerTag.contains("data-protected-html-block")
                    || lowerTag.contains("__pip_studio_protected_html_")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 构造叶子文本节点的提示词上下文。
     *
     * @param parent  父标签
     * @param rawText 原始文本
     * @return HTML 上下文
     */
    private String leafHtmlContext(HtmlTagFrame parent, String rawText) {
        return parent.openTag() + rawText + "</" + parent.tagName() + ">";
    }

    /**
     * 构造 HTML 局部返修文本节点 ID。
     *
     * @param ranges 文本块列表
     * @return 文本节点 ID 列表
     */
    private List<String> htmlRepairItemIds(List<HtmlRepairRange> ranges) {
        int size = ranges == null ? 0 : ranges.size();
        List<String> result = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            result.add(size == 1 ? "current" : "b1_t" + (i + 1));
        }
        return result;
    }

    /**
     * 构造 HTML 局部返修文本节点 JSON。
     *
     * @param ranges  文本块列表
     * @param itemIds 文本节点 ID
     * @return 文本节点数组
     */
    private PayloadArray htmlRepairItemsJson(List<HtmlRepairRange> ranges, List<String> itemIds) {
        PayloadArray items = new PayloadArray();
        for (int i = 0; ranges != null && itemIds != null && i < ranges.size() && i < itemIds.size(); i++) {
            HtmlRepairRange range = ranges.get(i);
            PayloadObject item = new PayloadObject();
            item.put("id", itemIds.get(i));
            item.put("tag", range.tagName());
            item.put("text", range.visibleText());
            items.add(item);
        }
        return items;
    }

    /**
     * 判断 HTML 范围是否适合纯文本合回。
     *
     * @param block     完整 HTML 块
     * @param innerHtml 块内 HTML
     * @return 可安全合回时返回 true
     */
    private boolean isSafeHtmlRepairRange(String block, String innerHtml) {
        String lowerBlock = ContentPayloads.valueOrEmpty(block).toLowerCase(Locale.ROOT);
        if (lowerBlock.contains("data-pip-text-node=")
                || lowerBlock.contains("data-template-block")
                || lowerBlock.contains("data-standard-tail")
                || lowerBlock.contains("data-generated-inline-image")
                || lowerBlock.contains("data-ai-inline-image-slot")
                || lowerBlock.contains("data-protected-html-block")
                || lowerBlock.contains("__pip_studio_protected_html_")) {
            return false;
        }
        return !HTML_REPAIR_UNSAFE_INNER_TAG_PATTERN.matcher(ContentPayloads.valueOrEmpty(innerHtml)).find();
    }

    /**
     * 替换 HTML 里的目标文本块。
     *
     * @param html HTML 正文
     * @param range 目标范围
     * @param text 新文本
     * @return 替换后的 HTML
     */
    private String replaceHtmlRange(String html, HtmlRepairRange range, String text) {
        String value = ContentPayloads.valueOrEmpty(html);
        String replacement = escapeHtmlText(ContentPayloads.valueOrEmpty(text).strip());
        if (!range.html().contains("data-pip-text-node=")) replacement = replacement.replace("\n", "<br />");
        if (!range.textNodeOnly()) {
            replacement = range.openTag() + replacement + range.closeTag();
        }
        String prefix = value.substring(0, Math.max(0, range.start()));
        String suffix = value.substring(Math.min(value.length(), range.end()));
        return prefix + replacement + suffix;
    }

    /**
     * 替换 HTML 里的多个目标文本块。
     *
     * @param html     HTML 正文
     * @param ranges   目标范围列表
     * @param itemIds  文本节点 ID 列表
     * @param textById 新文本映射
     * @return 替换后的 HTML
     */
    private String replaceHtmlRanges(String html, List<HtmlRepairRange> ranges, List<String> itemIds, PayloadObject textById) {
        String result = ContentPayloads.valueOrEmpty(html);
        for (int i = ranges.size() - 1; i >= 0; i--) {
            String itemId = itemIds.get(i);
            String text = ContentPayloads.valueOrEmpty(textById.get(itemId));
            result = replaceHtmlRange(result, ranges.get(i), text);
        }
        return result;
    }

    /**
     * 转义合回 HTML 文本块的特殊字符。
     *
     * @param text 原始文本
     * @return HTML 安全文本
     */
    private String escapeHtmlText(String text) {
        return ContentPayloads.valueOrEmpty(text)
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    /**
     * 定位 Markdown 中需要局部返修的块。
     *
     * @param markdown 当前 Markdown 正文
     * @param target   块级返工目标
     * @return 块范围；无法定位时返回 null
     */
    private MarkdownRepairRange locateMarkdownRepairRange(String markdown, PayloadObject target) {
        List<MarkdownRepairRange> ranges = markdownRepairRanges(markdown);
        if (ranges.isEmpty()) {
            return null;
        }
        PayloadArray needles = new PayloadArray();
        if (target != null) {
            needles.add(target.get("current_evidence"));
            needles.add(target.get("original_block"));
            needles.add(target.get("selected_text"));
            needles.add(target.get("evidence_after"));
            needles.add(target.get("source_text"));
        }
        for (Object rawNeedle : needles) {
            String needle = compactText(ContentPayloads.valueOrEmpty(rawNeedle));
            if (needle.length() < 6) {
                continue;
            }
            for (MarkdownRepairRange range : ranges) {
                String body = compactText(range.markdown());
                if (body.contains(needle) || needle.contains(body)) {
                    return range;
                }
            }
        }
        String heading = ContentPayloads.text(target == null ? "" : target.get("heading"));
        if (!heading.isBlank()) {
            for (MarkdownRepairRange range : ranges) {
                String body = compactText(range.markdown());
                if (body.contains(compactText(heading))) {
                    return range;
                }
            }
        }
        return null;
    }

    /**
     * 拆分 Markdown 段落范围。
     *
     * @param markdown Markdown 正文
     * @return 段落范围列表
     */
    private List<MarkdownRepairRange> markdownRepairRanges(String markdown) {
        String value = ContentPayloads.valueOrEmpty(markdown);
        List<MarkdownRepairRange> ranges = new ArrayList<>();
        Matcher matcher = Pattern.compile("(?s)\\S.*?(?=\\n\\s*\\n|\\z)").matcher(value);
        while (matcher.find()) {
            String block = matcher.group().strip();
            if (compactText(block).length() >= 4) {
                ranges.add(new MarkdownRepairRange(matcher.start(), matcher.end(), block));
            }
        }
        return ranges;
    }

    /**
     * 替换 Markdown 里的目标范围。
     *
     * @param markdown Markdown 正文
     * @param range    目标范围
     * @param block    新块
     * @return 替换后的正文
     */
    private String replaceMarkdownRange(String markdown, MarkdownRepairRange range, String block) {
        String value = ContentPayloads.valueOrEmpty(markdown);
        String replacement = ContentPayloads.valueOrEmpty(block).strip();
        String prefix = value.substring(0, Math.max(0, range.start()));
        String suffix = value.substring(Math.min(value.length(), range.end()));
        return (prefix + replacement + suffix).replaceAll("\\n{3,}", "\n\n").strip();
    }

    /**
     * 构造用户外部检测反馈提示词片段。
     *
     * @param options 修订选项
     * @return 提示词片段
     */
    private String thirdPartyReportPromptBlock(PayloadObject options) {
        String report = thirdPartyReport(options);
        if (report.isBlank()) {
            return "";
        }
        return """
                用户提供的检测反馈/备注：
                %s

                使用边界：
                - 这份反馈只用于锁定必须处理的 AI 味风险，不作为事实依据。
                - 不得根据反馈新增事实、来源、案例、经历、数字或立场。
                """.formatted(report).strip();
    }

    /**
     * 读取用户外部检测反馈。
     *
     * @param options 修订选项
     * @return 检测反馈文本
     */
    private String thirdPartyReport(PayloadObject options) {
        if (options == null || options.isEmpty()) {
            return "";
        }
        return clipText(firstNotBlank(
                options.get("report"),
                options.get("third_party_report"),
                options.get("ai_report")
        ), 1200);
    }

    /**
     * 修订提示词中的低 AI 写作规则。
     *
     * @return 规则文本
     */
    private String lowAiRules() {
        return """
                - 不要使用“近年来、随着、值得关注、不容忽视、具有重要意义、未来可期、综上所述”等套话。
                - 不写上帝视角，要把判断落到具名对象、具体数字、业务动作、成本口径或现实约束。
                - 主段落保持自然推导，避免一句话一段、连续短段、三点列表和工整排比。
                - 允许保留克制态度、犹豫和边界，但不要表演人格，不编朋友经历或采访。
                - 结尾自然停住，不补关注引导、不升华、不写“拭目以待”。
                """;
    }

    /**
     * 保护 HTML 中不应被模型改写的结构块。
     *
     * @param html 原 HTML
     * @return 保护后的 HTML 和占位映射
     */
    private HtmlProtection protectHtmlBlocks(String html) {
        String sourceHtml = ContentPayloads.valueOrEmpty(html);
        List<HtmlProtectionRange> ranges = collectHtmlProtectionRanges(sourceHtml);
        PayloadObject blocks = new PayloadObject();
        if (ranges.isEmpty()) {
            return new HtmlProtection(sourceHtml, toJsonNode(blocks));
        }
        StringBuilder protectedHtml = new StringBuilder(sourceHtml);
        List<HtmlProtectionReplacement> replacements = new ArrayList<>();
        for (int i = 0; i < ranges.size(); i++) {
            HtmlProtectionRange range = ranges.get(i);
            String key = "__PIP_STUDIO_PROTECTED_HTML_" + (i + 1) + "__";
            blocks.put(key, sourceHtml.substring(range.start(), range.end()));
            replacements.add(new HtmlProtectionReplacement(range, key));
        }
        for (int i = replacements.size() - 1; i >= 0; i--) {
            HtmlProtectionReplacement replacement = replacements.get(i);
            HtmlProtectionRange range = replacement.range();
            String placeholder = "<p data-protected-html-block=\"" + replacement.key() + "\">" + replacement.key() + "</p>";
            protectedHtml.replace(range.start(), range.end(), placeholder);
        }
        return new HtmlProtection(protectedHtml.toString(), toJsonNode(blocks));
    }

    /**
     * 收集全文改写时需要整体保护的 HTML 范围。
     *
     * @param html HTML 正文
     * @return 不重叠的保护范围
     */
    private List<HtmlProtectionRange> collectHtmlProtectionRanges(String html) {
        String value = ContentPayloads.valueOrEmpty(html);
        List<HtmlProtectionRange> ranges = new ArrayList<>();
        List<HtmlProtectionFrame> stack = new ArrayList<>();
        int index = 0;
        while (index < value.length()) {
            int tagStart = value.indexOf('<', index);
            if (tagStart < 0) {
                break;
            }
            int tagEnd = findHtmlTagEnd(value, tagStart);
            if (tagEnd < 0) {
                break;
            }
            String tagToken = value.substring(tagStart, tagEnd + 1);
            appendHtmlProtectionTagRange(value, tagStart, tagEnd + 1, tagToken, stack, ranges);
            index = tagEnd + 1;
        }
        return nonOverlappingHtmlProtectionRanges(ranges);
    }

    /**
     * 根据当前标签更新保护栈并补充保护范围。
     *
     * @param html     HTML 正文
     * @param start    标签开始位置
     * @param end      标签结束位置后一位
     * @param tagToken 标签文本
     * @param stack    标签栈
     * @param ranges   保护范围集合
     */
    private void appendHtmlProtectionTagRange(String html, int start, int end, String tagToken, List<HtmlProtectionFrame> stack, List<HtmlProtectionRange> ranges) {
        if (isHtmlSpecialTag(tagToken)) {
            return;
        }
        String tagName = htmlTagName(tagToken);
        if (tagName.isBlank()) {
            return;
        }
        if (isHtmlClosingTag(tagToken)) {
            closeHtmlProtectionFrame(stack, tagName, end, ranges);
            return;
        }
        boolean selfProtected = isSelfProtectedHtmlElement(tagName, tagToken);
        boolean propagatesToParent = propagatesHtmlProtectionToParent(tagName, tagToken);
        if (propagatesToParent) {
            markHtmlProtectionAncestors(stack);
        }
        if (isHtmlSelfClosingTag(tagToken, tagName)) {
            if (selfProtected || propagatesToParent) {
                ranges.add(new HtmlProtectionRange(start, Math.min(end, html.length())));
            }
            return;
        }
        stack.add(new HtmlProtectionFrame(tagName, start, selfProtected || propagatesToParent));
    }

    /**
     * 关闭指定标签并根据栈帧状态记录保护范围。
     *
     * @param stack  标签栈
     * @param tagName 标签名
     * @param end    闭合标签结束位置后一位
     * @param ranges 保护范围集合
     */
    private void closeHtmlProtectionFrame(List<HtmlProtectionFrame> stack, String tagName, int end, List<HtmlProtectionRange> ranges) {
        for (int i = stack.size() - 1; i >= 0; i--) {
            HtmlProtectionFrame frame = stack.get(i);
            if (!tagName.equals(frame.tagName)) {
                continue;
            }
            List<HtmlProtectionFrame> closingFrames = new ArrayList<>(stack.subList(i, stack.size()));
            stack.subList(i, stack.size()).clear();
            for (HtmlProtectionFrame closingFrame : closingFrames) {
                if (closingFrame.selfProtected || closingFrame.descendantProtected) {
                    ranges.add(new HtmlProtectionRange(closingFrame.start, end));
                }
            }
            return;
        }
    }

    /**
     * 标记当前所有父级标签需要整体保护。
     *
     * @param stack 标签栈
     */
    private void markHtmlProtectionAncestors(List<HtmlProtectionFrame> stack) {
        for (HtmlProtectionFrame frame : stack) {
            frame.descendantProtected = true;
        }
    }

    /**
     * 判断当前标签自身是否需要整体保护。
     *
     * @param tagName  标签名
     * @param tagToken 标签文本
     * @return 需要保护时返回 true
     */
    private boolean isSelfProtectedHtmlElement(String tagName, String tagToken) {
        String lowerName = ContentPayloads.valueOrEmpty(tagName).toLowerCase(Locale.ROOT);
        if (Set.of("table", "figure", "svg", "img").contains(lowerName)) {
            return true;
        }
        if (htmlAttributeEquals(tagToken, "data-template-block", "image")
                || htmlAttributeEquals(tagToken, "data-generated-inline-image", "1")
                || htmlAttributeEquals(tagToken, "data-ai-inline-image-slot", "1")
                || htmlAttributeEquals(tagToken, "data-standard-tail", "1")) {
            return true;
        }
        return hasHtmlAttribute(tagToken, "data-generated-inline-image")
                || hasHtmlAttribute(tagToken, "data-ai-inline-image-slot");
    }

    /**
     * 判断当前标签是否要求父级容器也整体保护。
     *
     * @param tagName  标签名
     * @param tagToken 标签文本
     * @return 需要向父级传播保护时返回 true
     */
    private boolean propagatesHtmlProtectionToParent(String tagName, String tagToken) {
        String lowerName = ContentPayloads.valueOrEmpty(tagName).toLowerCase(Locale.ROOT);
        return Set.of("img", "svg").contains(lowerName)
                || htmlAttributeEquals(tagToken, "data-generated-inline-image", "1")
                || htmlAttributeEquals(tagToken, "data-ai-inline-image-slot", "1");
    }

    /**
     * 判断 HTML 标签属性是否等于目标值。
     *
     * @param tagToken 标签文本
     * @param attrName 属性名
     * @param expected 目标值
     * @return 属性值匹配时返回 true
     */
    private boolean htmlAttributeEquals(String tagToken, String attrName, String expected) {
        String value = htmlAttributeValue(tagToken, attrName);
        return !value.isBlank() && value.equalsIgnoreCase(ContentPayloads.valueOrEmpty(expected));
    }

    /**
     * 判断 HTML 标签是否包含指定属性。
     *
     * @param tagToken 标签文本
     * @param attrName 属性名
     * @return 包含属性时返回 true
     */
    private boolean hasHtmlAttribute(String tagToken, String attrName) {
        return !htmlAttributeValue(tagToken, attrName).isBlank();
    }

    /**
     * 读取 HTML 标签属性值。
     *
     * @param tagToken 标签文本
     * @param attrName 属性名
     * @return 属性值
     */
    private String htmlAttributeValue(String tagToken, String attrName) {
        Matcher matcher = Pattern.compile("(?is)\\b" + Pattern.quote(attrName) + "\\s*=\\s*(?:(['\"])(.*?)\\1|([^\\s>]+))")
                .matcher(ContentPayloads.valueOrEmpty(tagToken));
        if (!matcher.find()) {
            return "";
        }
        return ContentPayloads.valueOrEmpty(firstNotBlank(matcher.group(2), matcher.group(3))).strip();
    }

    /**
     * 合并保护范围，保留最外层保护块。
     *
     * @param ranges 原始范围
     * @return 不重叠范围
     */
    private List<HtmlProtectionRange> nonOverlappingHtmlProtectionRanges(List<HtmlProtectionRange> ranges) {
        List<HtmlProtectionRange> result = new ArrayList<>();
        if (ranges == null || ranges.isEmpty()) {
            return result;
        }
        List<HtmlProtectionRange> sorted = new ArrayList<>(ranges);
        sorted.sort((left, right) -> {
            int startCompare = Integer.compare(left.start(), right.start());
            if (startCompare != 0) {
                return startCompare;
            }
            return Integer.compare(right.end() - right.start(), left.end() - left.start());
        });
        for (HtmlProtectionRange candidate : sorted) {
            if (candidate.start() < 0 || candidate.end() <= candidate.start()) {
                continue;
            }
            boolean overlap = false;
            for (HtmlProtectionRange accepted : result) {
                if (accepted.start() < candidate.end() && candidate.start() < accepted.end()) {
                    overlap = true;
                    break;
                }
            }
            if (!overlap) {
                result.add(candidate);
            }
        }
        result.sort((left, right) -> Integer.compare(left.start(), right.start()));
        return result;
    }

    /**
     * 还原被保护的 HTML 结构块。
     *
     * @param html   模型返回 HTML
     * @param blocks 占位映射
     * @return 还原后的 HTML
     */
    private String restoreHtmlBlocks(String html, PayloadObject blocks) {
        String restored = ContentPayloads.valueOrEmpty(html);
        if (blocks == null || blocks.isEmpty()) {
            return restored;
        }
        for (String key : blocks.keySet()) {
            String value = ContentPayloads.valueOrEmpty(blocks.get(key));
            Pattern tagPattern = Pattern.compile("(?is)<(p|div|section|span)[^>]*data-protected-html-block=[\"']" + Pattern.quote(key) + "[\"'][^>]*>.*?</\\1>");
            Matcher matcher = tagPattern.matcher(restored);
            if (matcher.find()) {
                restored = matcher.replaceAll(Matcher.quoteReplacement(value));
                continue;
            }
            if (restored.contains(key)) {
                restored = restored.replace(key, value);
                continue;
            }
            return "";
        }
        return restored;
    }

    /**
     * 清理模型返回正文。
     *
     * @param raw           模型返回
     * @param contentFormat 正文格式
     * @return 清理后的正文
     */
    private String cleanModelBody(String raw, String contentFormat) {
        String cleaned = ContentPayloads.valueOrEmpty(raw).strip();
        cleaned = MARKDOWN_FENCE_START_PATTERN.matcher(cleaned).replaceFirst("");
        cleaned = MARKDOWN_FENCE_END_PATTERN.matcher(cleaned).replaceFirst("");
        if ("html".equals(contentFormat)) {
            cleaned = cleaned.replaceAll("(?is)^\\s*<!doctype[^>]*>", "");
            cleaned = cleaned.replaceAll("(?is)</?html[^>]*>", "");
            cleaned = cleaned.replaceAll("(?is)<head[^>]*>.*?</head>", "");
            cleaned = cleaned.replaceAll("(?is)</?body[^>]*>", "");
        }
        return cleaned.strip();
    }

    /**
     * 去掉模型重复输出的正文标题。
     *
     * @param body          正文
     * @param title         文章标题
     * @param contentFormat 正文格式
     * @return 去标题后的正文
     */
    private String stripLeadingTitle(String body, String title, String contentFormat) {
        if ("html".equals(contentFormat)) {
            Matcher matcher = HTML_TITLE_PATTERN.matcher(body);
            if (matcher.find() && htmlText(matcher.group(1)).equals(title)) {
                return body.substring(matcher.end()).strip();
            }
            return body;
        }
        Matcher matcher = MARKDOWN_TITLE_PATTERN.matcher(body);
        if (matcher.find() && ContentPayloads.text(matcher.group(1)).equals(title)) {
            return body.substring(matcher.end()).strip();
        }
        return body;
    }

    /**
     * 校验模型修订正文。
     *
     * @param body          正文
     * @param contentFormat 正文格式
     */
    private void validateRewriteBody(String body, String contentFormat) {
        String value = ContentPayloads.valueOrEmpty(body);
        if (value.isBlank()) {
            throw new BusinessException(Code.AIGC_REWRITE_FAILED);
        }
        if ("html".equals(contentFormat) && !looksLikeHtmlFragment(value)) {
            throw new BusinessException(Code.AIGC_REWRITE_FAILED);
        }
        String compact = value.replaceAll("\\s+", "");
        for (String marker : ADVICE_MARKERS) {
            if (compact.contains(marker)) {
                throw new BusinessException(Code.AIGC_REWRITE_FAILED);
            }
        }
    }

    /**
     * 判断文本是否像 HTML 正文片段。
     *
     * @param html HTML 文本
     * @return 是 HTML 片段时返回 true
     */
    private boolean looksLikeHtmlFragment(String html) {
        return Pattern.compile("(?is)<(?:p|h[1-6]|section|article|div|blockquote|ul|ol|li|table|figure)\\b").matcher(ContentPayloads.valueOrEmpty(html)).find();
    }

    /**
     * 构造质量检测响应里的文章对象。
     *
     * @param article 文章实体
     * @param quality 质量结果
     * @return 文章响应
     */
    private PayloadObject articleQualityPayload(TbArticle article, PayloadObject quality) {
        PayloadObject result = new PayloadObject();
        result.put("id", article.getId());
        result.put("title", ContentPayloads.valueOrEmpty(article.getTitle()));
        result.put("status", ContentPayloads.valueOrEmpty(article.getStatus()));
        result.put("updated_at", formatDateTime(article.getUpdateTime()));
        result.put("quality", quality == null ? new PayloadObject() : quality);
        result.put("source_payload", parsePayloadObject(article.getSourcePayloadJson()));
        return result;
    }

    /**
     * 校验文章是否属于当前工作区。
     *
     * @param userId     用户 ID
     * @param articleId  文章 ID
     * @return 工作区校验结果
     */
    private WorkspaceArticleResult resolveWorkspaceArticle(Long userId, Long articleId) {
        TbArticle article = articleId == null ? null : articleMapper.selectById(articleId);
        if (article == null || !Objects.equals(article.getUserId(), userId)) {
            return new WorkspaceArticleResult(null, Code.ARTICLE_NOT_FOUND);
        }
        PlatformAccountShellDTO activeAccount = platformAccountService.activeShellOrNull(userId);
        if (activeAccount == null) {
            return new WorkspaceArticleResult(null, Code.ACCOUNT_NOT_BOUND);
        }
        if (!Objects.equals(article.getAccountId(), activeAccount.getId())) {
            return new WorkspaceArticleResult(null, Code.NOT_OPERATE_OTHERS);
        }
        return new WorkspaceArticleResult(article, Code.SUCCESS);
    }

    /**
     * 解析请求负载对象。
     *
     * @param payload 原始负载
     * @return JSON 负载
     */
    private PayloadObject objectPayload(Object payload) {
        if (payload instanceof PayloadObject object) {
            return new PayloadObject(object);
        }
        if (payload instanceof JsonNode node) {
            return toJsonObject(node);
        }
        PayloadObject result = new PayloadObject();
        if (payload instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getKey() != null) {
                    result.put(String.valueOf(entry.getKey()), entry.getValue());
                }
            }
        }
        return result;
    }

    private void requireAigcCommand(UserRefDTO user, PayloadObject payload, String expectedCommandType) {
        Long commandId = aigcCommandId(payload);
        if (commandId == null) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        Long workspaceId = workspaceApplicationService.ensureDefaultWorkspaceId(
                user.userId(),
                ContentPayloads.valueOrEmpty(user.name())
        );
        CommandRefDTO command = commandApplicationService.requireApprovedCommandRef(workspaceId, commandId);
        if (!expectedCommandType.equals(command.commandType())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        if (!Objects.equals(command.operatorUserId(), user.userId())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
    }

    private Long aigcCommandId(PayloadObject payload) {
        if (payload == null) {
            return null;
        }
        return longValue(firstNotBlank(payload.get("commandId"), payload.get("command_id")));
    }

    private Long longValue(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        String text = ContentPayloads.text(value);
        if (text.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /**
     * 解析正文格式。
     *
     * @param templateKind    模板类型
     * @param requestedFormat 请求格式
     * @return 正文格式
     */
    private String resolveContentFormat(Object templateKind, Object requestedFormat) {
        String requested = ContentPayloads.text(requestedFormat).toLowerCase();
        if ("markdown".equals(requested) || "html".equals(requested)) {
            return requested;
        }
        String kind = ContentPayloads.text(templateKind).toLowerCase();
        if (Set.of("html_template", "system_theme", "learned_theme").contains(kind)) {
            return "html";
        }
        return "markdown";
    }

    /**
     * 生成审阅使用的纯文本。
     *
     * @param content       正文
     * @param contentFormat 正文格式
     * @return 纯文本
     */
    private String reviewText(String content, String contentFormat) {
        if ("html".equals(contentFormat)) {
            return htmlText(content);
        }
        return ContentPayloads.valueOrEmpty(content)
                .replace("\r\n", "\n")
                .replace("\r", "\n")
                .replaceAll("[ \\t\\x0B\\f]+", " ")
                .replaceAll(" *\\n *", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .strip();
    }

    /**
     * 提取 HTML 可见文本。
     *
     * @param html HTML 片段
     * @return 可见文本
     */
    private String htmlText(String html) {
        String withoutScript = SCRIPT_STYLE_PATTERN.matcher(ContentPayloads.valueOrEmpty(html)).replaceAll(" ");
        String withBreaks = withoutScript
                .replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("(?i)</p\\s*>", "\n")
                .replaceAll("(?i)</h[1-6]\\s*>", "\n")
                .replaceAll("(?i)</li\\s*>", "\n");
        String stripped = TAG_PATTERN.matcher(withBreaks).replaceAll(" ");
        return stripped.replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replaceAll("[ \\t\\x0B\\f\\r]+", " ")
                .replaceAll("\\n\\s+", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .strip();
    }

    /**
     * 计算段落结构指标。
     *
     * @param text 文本
     * @return 结构指标
     */
    private PayloadObject paragraphStructure(String text) {
        String value = ContentPayloads.valueOrEmpty(text).strip();
        PayloadObject result = new PayloadObject();
        if (value.isBlank()) {
            result.put("paragraph_count", 0);
            result.put("short_paragraph_count", 0);
            result.put("very_short_paragraph_count", 0);
            result.put("short_ratio", 0.0);
            result.put("expected_paragraphs", 0);
            return result;
        }
        String[] blocks = value.split("\\n\\s*\\n+");
        int paragraphCount = 0;
        int shortCount = 0;
        int veryShortCount = 0;
        int charCount = 0;
        for (String block : blocks) {
            String normalized = block.replaceAll("(?m)^#{1,6}\\s+", "").replaceAll("\\s+", "");
            if (normalized.isBlank()) {
                continue;
            }
            paragraphCount++;
            charCount += normalized.length();
            if (normalized.length() < 80) {
                shortCount++;
            }
            if (normalized.length() < 40) {
                veryShortCount++;
            }
        }
        int expected = Math.max(1, (int) Math.ceil(charCount / 220.0));
        result.put("paragraph_count", paragraphCount);
        result.put("short_paragraph_count", shortCount);
        result.put("very_short_paragraph_count", veryShortCount);
        result.put("short_ratio", paragraphCount == 0 ? 0.0 : roundDouble(shortCount * 1.0 / paragraphCount));
        result.put("expected_paragraphs", expected);
        return result;
    }

    /**
     * 判断正文是否有明显列表结构。
     *
     * @param text 文本
     * @return 存在列表结构时返回 true
     */
    private boolean hasStiffListStructure(String text) {
        Matcher listMatcher = Pattern.compile("(?m)^\\s*(?:[-*+]|\\d+[.)、])\\s+\\S+").matcher(ContentPayloads.valueOrEmpty(text));
        int listCount = 0;
        while (listMatcher.find()) {
            listCount++;
            if (listCount >= 3) {
                return true;
            }
        }
        Matcher orderedMatcher = Pattern.compile("(?:第一|第二|第三|第四|第五)[，,、]").matcher(ContentPayloads.valueOrEmpty(text));
        int orderedCount = 0;
        while (orderedMatcher.find()) {
            orderedCount++;
            if (orderedCount >= 3) {
                return true;
            }
        }
        return false;
    }

    /**
     * 收集命中的短语标记。
     *
     * @param text    文本
     * @param markers 候选标记
     * @param limit   最大数量
     * @return 命中项
     */
    private List<String> matchedMarkers(String text, List<String> markers, int limit) {
        List<String> result = new ArrayList<>();
        String compact = ContentPayloads.valueOrEmpty(text).replaceAll("\\s+", "");
        for (String marker : markers) {
            if (result.size() >= limit) {
                break;
            }
            String needle = ContentPayloads.valueOrEmpty(marker).replaceAll("\\s+", "");
            if (!needle.isBlank() && compact.contains(needle) && !result.contains(marker)) {
                result.add(marker);
            }
        }
        return result;
    }

    /**
     * 计算长度保护字段。
     *
     * @param beforeText 修订前文本
     * @param afterText  修订后文本
     * @return 长度保护结果
     */
    private PayloadObject lengthGuard(String beforeText, String afterText) {
        int original = visibleCharCount(beforeText);
        int min = Math.max(1, original - Math.max(24, (int) Math.floor(original * 0.15)));
        int max = original + Math.max(24, (int) Math.ceil(original * 0.15));
        int actual = visibleCharCount(afterText);
        boolean ok = original == 0 || (actual >= min && actual <= max);
        PayloadObject guard = new PayloadObject();
        guard.put("min", min);
        guard.put("max", max);
        guard.put("ok", ok);
        guard.put("soft", true);
        guard.put("reason", ok ? "" : "修订后正文长度偏离原文范围");
        return guard;
    }

    /**
     * 计算文本变化比例。
     *
     * @param beforeText 修订前文本
     * @param afterText  修订后文本
     * @return 变化比例
     */
    private double textChangeRatio(String beforeText, String afterText) {
        String before = ContentPayloads.valueOrEmpty(beforeText).replaceAll("\\s+", "");
        String after = ContentPayloads.valueOrEmpty(afterText).replaceAll("\\s+", "");
        if (before.isBlank() && after.isBlank()) {
            return 0.0;
        }
        if (before.equals(after)) {
            return 0.0;
        }
        int max = Math.max(before.length(), after.length());
        int same = 0;
        int min = Math.min(before.length(), after.length());
        for (int i = 0; i < min; i++) {
            if (before.charAt(i) == after.charAt(i)) {
                same++;
            }
        }
        return roundDouble(Math.max(0.0, Math.min(1.0, 1.0 - same * 1.0 / Math.max(max, 1))));
    }

    /**
     * 统计可见字符数。
     *
     * @param text 文本
     * @return 字符数
     */
    private int visibleCharCount(String text) {
        return ContentPayloads.valueOrEmpty(text).replaceAll("\\s+", "").length();
    }

    /**
     * 根据正文长度估算改写输出 token 上限。
     *
     * @param body 正文
     * @return token 上限
     */
    private int rewriteMaxTokens(String body) {
        int chars = Math.max(1200, ContentPayloads.valueOrEmpty(body).length());
        return Math.max(4096, Math.min(16000, (int) (chars * 1.8) + 2200));
    }

    /**
     * 返回提示词正文片段保留长度。
     *
     * @param sourcePayload 来源负载
     * @return 最大长度
     */
    private int rewritePromptBodyLimit(PayloadObject sourcePayload) {
        String wordCount = ContentPayloads.text(sourcePayload == null ? null : sourcePayload.get("word_count_range"));
        if (wordCount.startsWith("5000")) {
            return 24000;
        }
        if (wordCount.startsWith("4000")) {
            return 22000;
        }
        return 18000;
    }

    /**
     * 返回检测提示词正文片段保留长度。
     *
     * @param detectionMode 检测模式
     * @return 最大长度
     */
    private int detectionPromptBodyLimit(String detectionMode) {
        return "fast".equals(ContentPayloads.text(detectionMode)) ? 18000 : 26000;
    }

    /**
     * 解析质量检测模式。
     *
     * @param article  文章实体
     * @param options  请求选项
     * @return 检测模式
     */
    private String qualityDetectionMode(TbArticle article, PayloadObject options) {
        // 当前公开检测入口统一使用深度模式，避免请求参数触发额外检测分支。
        return "deep";
    }

    /**
     * 解析模型返回的 JSON 对象。
     *
     * @param raw 模型返回文本
     * @return JSON 对象
     */
    private PayloadObject parseModelJson(String raw) {
        String text = ContentPayloads.valueOrEmpty(raw).strip()
                .replaceFirst("(?is)^```\\w*\\s*", "")
                .replaceFirst("(?is)\\s*```$", "")
                .strip();
        Matcher matcher = JSON_OBJECT_PATTERN.matcher(text);
        if (matcher.find()) {
            text = matcher.group();
        }
        try {
            PayloadObject result = PayloadObject.parseObject(text);
            if (result == null || result.isEmpty()) {
                throw new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID);
            }
            return result;
        } catch (Exception ex) {
            throw new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID, ex);
        }
    }

    /**
     * 计算大模型检测展示分数。
     *
     * @param report 模型检测报告
     * @return AI 味分数
     */
    private double llmDetectionScore(PayloadObject report) {
        PayloadObject diagnosis = report == null ? null : report.object("llm_diagnosis");
        if (diagnosis != null && diagnosis.containsKey("overall_ai_risk")) {
            return clampScore(doubleValue(diagnosis.get("overall_ai_risk"), 0.0));
        }
        PayloadArray blocks = report == null ? null : report.array("blocks");
        if (blocks == null || blocks.isEmpty()) {
            throw new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID);
        }
        double total = 0.0;
        int count = 0;
        for (int i = 0; i < blocks.size(); i++) {
            PayloadObject block = blocks.object(i);
            PayloadObject blockDiagnosis = block == null ? null : block.object("llm_diagnosis");
            total += riskWeight(blockDiagnosis == null ? "" : blockDiagnosis.string("risk_level"));
            count++;
        }
        return clampScore(total / Math.max(count, 1));
    }

    /**
     * 构造展示用的块级检测结果。
     *
     * @param report 模型检测报告
     * @return 块级展示列表
     */
    private PayloadArray llmDetectionBlocksForUi(PayloadObject report) {
        PayloadArray source = report == null ? null : report.array("blocks");
        PayloadArray rows = new PayloadArray();
        if (source == null) {
            return rows;
        }
        for (int i = 0; i < source.size(); i++) {
            PayloadObject block = source.object(i);
            if (block == null) {
                continue;
            }
            PayloadObject diagnosis = block.object("llm_diagnosis");
            if (diagnosis == null) {
                diagnosis = new PayloadObject();
            }
            String riskLevel = ContentPayloads.text(diagnosis.get("risk_level"));
            PayloadArray labels = normalizeTextArray(diagnosis.array("risk_labels"), 8);
            PayloadObject row = new PayloadObject();
            row.put("index", i + 1);
            row.put("heading", ContentPayloads.valueOrEmpty(block.get("heading")));
            row.put("level", riskLevelForUi(riskLevel));
            row.put("label", labels.isEmpty() ? riskLevelLabel(riskLevel) : joinLabels(labels, 3));
            row.put("reason", clipText(firstNotBlank(diagnosis.get("why_ai_like"), block.get("revision_directive")), 240));
            row.put("score", riskWeight(riskLevel));
            row.put("source", "llm_primary");
            row.put("excerpt", clipText(block.get("excerpt"), 220));
            rows.add(row);
        }
        return rows;
    }

    /**
     * 构造大模型检测分布。
     *
     * @param blocks    块级展示列表
     * @param diagnosis 全文诊断
     * @return 分布对象
     */
    private PayloadObject llmDetectionDistribution(PayloadArray blocks, PayloadObject diagnosis) {
        PayloadObject raw = diagnosis == null ? null : diagnosis.object("distribution");
        if (raw != null && !raw.isEmpty()) {
            PayloadObject result = new PayloadObject();
            result.put("human", roundDouble(doubleValue(raw.get("human"), 0.0)));
            result.put("suspect", roundDouble(doubleValue(raw.get("suspect"), 0.0)));
            result.put("ai", roundDouble(doubleValue(raw.get("ai"), 0.0)));
            return result;
        }
        int human = 0;
        int suspect = 0;
        int ai = 0;
        for (int i = 0; i < blocks.size(); i++) {
            PayloadObject block = blocks.object(i);
            String level = ContentPayloads.text(block == null ? "" : block.get("level"));
            if ("ai".equals(level)) {
                ai++;
            } else if ("human".equals(level) || "likely_human".equals(level)) {
                human++;
            } else {
                suspect++;
            }
        }
        int total = Math.max(1, human + suspect + ai);
        PayloadObject result = new PayloadObject();
        result.put("human", roundDouble(human * 100.0 / total));
        result.put("suspect", roundDouble(suspect * 100.0 / total));
        result.put("ai", roundDouble(ai * 100.0 / total));
        return result;
    }

    /**
     * 构造大模型检测后的人味摘要字段。
     *
     * @param score     AI 味分数
     * @param diagnosis 全文诊断
     * @param report    模型检测报告
     * @return 人味摘要字段
     */
    private PayloadObject llmHumanizerPayload(double score, PayloadObject diagnosis, PayloadObject report) {
        PayloadArray labels = normalizeTextArray(diagnosis == null ? null : diagnosis.array("risk_labels"), 8);
        PayloadArray blocks = report == null ? null : report.array("blocks");
        if (blocks != null) {
            for (int i = 0; i < blocks.size() && labels.size() < 8; i++) {
                PayloadObject block = blocks.object(i);
                PayloadObject blockDiagnosis = block == null ? null : block.object("llm_diagnosis");
                PayloadArray blockLabels = normalizeTextArray(blockDiagnosis == null ? null : blockDiagnosis.array("risk_labels"), 8);
                for (Object item : blockLabels) {
                    String text = ContentPayloads.text(item);
                    if (!text.isBlank() && !labels.contains(text) && labels.size() < 8) {
                        labels.add(text);
                    }
                }
            }
        }
        PayloadObject signals = new PayloadObject();
        signals.put("source", "llm_primary");
        PayloadObject result = new PayloadObject();
        result.put("score", score);
        result.put("labels", labels);
        result.put("examples", new PayloadArray());
        String summary = ContentPayloads.valueOrEmpty(diagnosis == null ? "" : diagnosis.get("risk_summary")).strip();
        result.put("summary", summary.isBlank() ? "大模型已完成主观 AI 味识别，并生成修改指导书。" : "大模型识别：" + summary);
        result.put("signals", signals);
        return result;
    }

    /**
     * 归一化文本数组。
     *
     * @param source 原数组
     * @param limit  最大数量
     * @return 文本数组
     */
    private PayloadArray normalizeTextArray(PayloadArray source, int limit) {
        PayloadArray result = new PayloadArray();
        if (source == null) {
            return result;
        }
        for (Object item : source) {
            String text = clipText(item, 80);
            if (!text.isBlank() && !result.contains(text)) {
                result.add(text);
            }
            if (result.size() >= limit) {
                break;
            }
        }
        return result;
    }

    /**
     * 判断质量结果是否能直接作为降 AI 前置检测报告复用。
     *
     * @param quality       质量结果
     * @param detectionMode 检测模式
     * @return 可以复用时返回 true
     */
    private boolean hasReusableLlmDetection(PayloadObject quality, String detectionMode) {
        return (hasLlmDetectionGuide(quality) || hasNoRewriteCandidateSignal(quality))
                && hasQualityScore(quality)
                && ContentPayloads.text(detectionMode).equals(llmDetectionMode(quality));
    }

    /**
     * 判断质量结果是否包含大模型生成的修改指导书。
     *
     * @param quality 质量结果
     * @return 包含指导书时返回 true
     */
    private boolean hasLlmDetectionGuide(PayloadObject quality) {
        if (quality == null || quality.isEmpty()) {
            return false;
        }
        PayloadObject report = quality.object("rewrite_report");
        if (report == null || report.isEmpty()) {
            return false;
        }
        if (!"llm_primary".equals(ContentPayloads.text(report.get("diagnosis_source")))) {
            return false;
        }
        PayloadArray blocks = report.array("blocks");
        if (blocks == null || blocks.isEmpty()) {
            return false;
        }
        String source = firstNotBlank(quality.get("score_source"), quality.get("detection_source"));
        return "llm_primary".equals(source);
    }

    /**
     * 判断质量结果是否包含有效分数。
     *
     * @param quality 质量结果
     * @return 包含有效分数时返回 true
     */
    private boolean hasQualityScore(PayloadObject quality) {
        if (quality == null || !quality.containsKey("composite_score")) {
            return false;
        }
        Object value = quality.get("composite_score");
        if (value instanceof Number number) {
            return !Double.isNaN(number.doubleValue());
        }
        try {
            double parsed = Double.parseDouble(ContentPayloads.text(value));
            return !Double.isNaN(parsed);
        } catch (Exception ignored) {
            return false;
        }
    }

    /**
     * 读取质量结果中的大模型检测模式。
     *
     * @param quality 质量结果
     * @return 检测模式
     */
    private String llmDetectionMode(PayloadObject quality) {
        if (quality == null || quality.isEmpty()) {
            return "";
        }
        PayloadObject report = quality.object("rewrite_report");
        PayloadObject pipeline = report == null ? null : report.object("diagnosis_pipeline");
        PayloadObject detection = quality.object("llm_detection");
        return firstNotBlank(
                report == null ? "" : report.get("detection_mode"),
                pipeline == null ? "" : pipeline.get("mode"),
                detection == null ? "" : detection.get("mode")
        ).toLowerCase();
    }

    /**
     * 拼接前几个标签。
     *
     * @param labels 标签数组
     * @param limit  最大数量
     * @return 拼接文本
     */
    private String joinLabels(PayloadArray labels, int limit) {
        List<String> values = new ArrayList<>();
        for (int i = 0; i < labels.size() && values.size() < limit; i++) {
            String text = ContentPayloads.text(labels.get(i));
            if (!text.isBlank()) {
                values.add(text);
            }
        }
        return String.join("、", values);
    }

    /**
     * 把模型风险等级映射为展示等级。
     *
     * @param riskLevel 模型风险等级
     * @return 展示等级
     */
    private String riskLevelForUi(String riskLevel) {
        return switch (ContentPayloads.text(riskLevel)) {
            case "high" -> "ai";
            case "medium" -> "suspect";
            case "protect" -> "human";
            default -> "likely_human";
        };
    }

    /**
     * 归一化 P 级验收风险等级。
     *
     * @param value 原始风险等级
     * @return 风险等级
     */
    private String normalizeRiskLevel(Object value) {
        String text = ContentPayloads.text(value).toLowerCase(Locale.ROOT);
        return switch (text) {
            case "high", "medium", "low" -> text;
            default -> "";
        };
    }

    /**
     * 归一化文风漂移等级。
     *
     * @param value 原始漂移等级
     * @return 漂移等级
     */
    private String normalizeStyleDrift(Object value) {
        String text = ContentPayloads.text(value).toLowerCase(Locale.ROOT);
        return switch (text) {
            case "major", "minor", "none" -> text;
            default -> "";
        };
    }

    /**
     * 返回风险等级默认标签。
     *
     * @param riskLevel 模型风险等级
     * @return 默认标签
     */
    private String riskLevelLabel(String riskLevel) {
        return switch (ContentPayloads.text(riskLevel)) {
            case "high" -> "AI 味高";
            case "medium" -> "AI 味可疑";
            case "protect" -> "应保护表达";
            default -> "AI 味较低";
        };
    }

    /**
     * 返回风险等级权重分。
     *
     * @param riskLevel 模型风险等级
     * @return 分数
     */
    private double riskWeight(String riskLevel) {
        return switch (ContentPayloads.text(riskLevel)) {
            case "high" -> 82.0;
            case "medium" -> 52.0;
            case "protect" -> 12.0;
            default -> 24.0;
        };
    }

    /**
     * 返回文章质量标签。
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
     * 限制 AI 味分数范围。
     *
     * @param score 原始分数
     * @return 范围内分数
     */
    private double clampScore(double score) {
        return roundDouble(Math.max(0.0, Math.min(100.0, score)));
    }

    /**
     * 截断文本。
     *
     * @param value 原始值
     * @param limit 最大长度
     * @return 截断后的文本
     */
    private String clipText(Object value, int limit) {
        String text = ContentPayloads.valueOrEmpty(value).strip();
        if (limit <= 0 || text.length() <= limit) {
            return text;
        }
        return text.substring(0, Math.max(0, limit)).strip();
    }

    /**
     * 保留文本头尾并截断中部。
     *
     * @param value 文本
     * @param max   最大长度
     * @return 截断文本
     */
    private String clipPreserveEdges(String value, int max) {
        String text = ContentPayloads.valueOrEmpty(value);
        if (text.length() <= max) {
            return text;
        }
        int edge = Math.max(200, max / 2 - 40);
        return text.substring(0, Math.min(edge, text.length())) + "\n\n……中间内容已省略……\n\n" + text.substring(Math.max(0, text.length() - edge));
    }

    /**
     * 返回第一个非空文本。
     *
     * @param values 候选值
     * @return 非空文本
     */
    private String firstNotBlank(Object... values) {
        for (Object value : values) {
            String text = ContentPayloads.text(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    /**
     * 归一化降 AI 修订强度。
     *
     * @param options 修订选项
     * @return 修订强度
     */
    private String normalizedReduceAiTier(PayloadObject options) {
        String tier = firstNotBlank(
                options == null ? "" : options.get("reduce_ai_tier"),
                options == null ? "" : options.get("ai_reduce_tier"),
                options == null ? "" : options.get("repair_tier"),
                options == null ? "" : options.get("rewrite_tier"),
                "standard"
        ).toLowerCase(Locale.ROOT);
        if (Set.of("fast", "quick", "light", "quick_fix", "快修", "快速", "轻度", "轻修").contains(tier)) {
            return "light";
        }
        if (Set.of("precision", "precise", "deep", "deep_refine", "fine", "refine", "精修", "深修", "深度").contains(tier)) {
            return "deep";
        }
        return "standard";
    }

    /**
     * 返回降 AI 改写强度。
     *
     * @param tier 修订强度
     * @return 改写强度
     */
    private String reduceAiStrength(String tier) {
        return switch (ContentPayloads.text(tier)) {
            case "light" -> "light";
            case "deep" -> "strong";
            default -> "standard";
        };
    }

    /**
     * 归一化降 AI 目标。
     *
     * @param options 修订选项
     * @return 降 AI 目标
     */
    private String normalizedReduceAiTarget(PayloadObject options) {
        String target = firstNotBlank(
                options == null ? "" : options.get("target"),
                options == null ? "" : options.get("reduce_ai_target"),
                "general"
        ).toLowerCase(Locale.ROOT);
        return Set.of("general", "wechat", "strict", "academic").contains(target) ? target : "general";
    }

    /**
     * 返回修订强度文案。
     *
     * @param tier 修订强度
     * @return 中文文案
     */
    private String reduceTierLabel(String tier) {
        return switch (ContentPayloads.text(tier)) {
            case "light" -> "轻度";
            case "deep" -> "深度";
            default -> "标准";
        };
    }

    /**
     * 读取指导书残留返修最大轮次数。
     *
     * @param options 修订选项
     * @return 返修轮次数，范围 0 到 3
     */
    private int maxPrescriptionRepairRounds(PayloadObject options) {
        PayloadObject safeOptions = options == null ? new PayloadObject() : options;
        return Math.max(0, Math.min(3, intValue(safeOptions.get("reduce_ai_p_repair_rounds"), 2)));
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
        String text = ContentPayloads.text(value).toLowerCase(Locale.ROOT);
        if (text.isBlank()) {
            return false;
        }
        return !Set.of("0", "false", "off", "no", "否", "关闭").contains(text);
    }

    /**
     * 读取整数值。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return 整数
     */
    private int intValue(Object value, int defaultValue) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(ContentPayloads.text(value));
        } catch (Exception ignored) {
            return defaultValue;
        }
    }

    /**
     * 读取浮点值。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return 浮点值
     */
    private double doubleValue(Object value, double defaultValue) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return Double.parseDouble(ContentPayloads.text(value));
        } catch (Exception ignored) {
            return defaultValue;
        }
    }

    /**
     * 保留三位小数。
     *
     * @param value 原始值
     * @return 四舍五入值
     */
    private double roundDouble(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }

    /**
     * 返回账号名称。
     *
     * @param account 账号实体
     * @return 账号名称
     */
    private String accountName(PlatformAccountShellDTO account) {
        return ContentPayloads.blankDefault(account == null ? "" : account.getName(), "当前平台账号");
    }

    /**
     * 构造错误响应。
     *
     * @return 动作响应结果
     */
    private OperationResult failure(Code code) {
        Code resolved = code == null ? Code.PARAM_VERIFY_FAILED : code;
        PayloadObject payload = new PayloadObject();
        payload.put("ok", false);
        payload.put("message", resolved.getMessage());

        return operationResult(resolved, payload);
    }

    /**
     * 格式化日期时间。
     *
     * @param value 日期时间
     * @return 文本
     */
    private String formatDateTime(LocalDateTime value) {
        return value == null ? "" : DATE_TIME_FORMATTER.format(value);
    }

    /**
     * 动作接口响应结果。
     *
     * @param payload    业务响应数据
     */
    record OperationResult(Code code, JsonNode payload) {

        OperationResult {
            code = code == null ? Code.SUCCESS : code;
            if (payload == null) {
                payload = OBJECT_MAPPER.createObjectNode();
            }
        }

        boolean success() {
            return Code.SUCCESS.equals(code);
        }
    }

    /**
     * AIGC typed 动作响应。
     *
     * @param code       业务错误码
     * @param payload    typed 响应数据
     * @param message    提示文案
     * @param <T>        响应 VO 类型
     */
    public record AigcResult<T>(Code code, T payload, String message) {
        public AigcResult {
            code = code == null ? Code.SUCCESS : code;
            message = ContentPayloads.valueOrEmpty(message);
        }

        public boolean success() {
            return Code.SUCCESS.equals(code);
        }
    }

    /**
     * 工作区文章校验结果。
     *
     * @param article    文章实体
     * @param code       校验结果错误码
     */
    private record WorkspaceArticleResult(TbArticle article, Code code) {
    }

    /**
     * 正文内容对象。
     *
     * @param contentFormat 正文格式
     * @param body          正文内容
     */
    private record ContentBundle(String contentFormat, String body) {
    }

    /**
     * 降 AI 前置检测结果。
     *
     * @param quality      质量结果
     * @param errorMessage 错误文案
     */
    private record PreflightDetectionResult(JsonNode quality, String errorMessage) {
        PreflightDetectionResult {
            quality = quality == null ? OBJECT_MAPPER.createObjectNode() : quality;
        }
    }

    /**
     * HTML 保护结果。
     *
     * @param html            保护后的 HTML
     * @param protectedBlocks 占位映射
     */
    private record HtmlProtection(String html, JsonNode protectedBlocks) {
        HtmlProtection {
            protectedBlocks = protectedBlocks == null ? OBJECT_MAPPER.createObjectNode() : protectedBlocks;
        }
    }

    /**
     * HTML 保护范围。
     *
     * @param start 开始位置
     * @param end   结束位置
     */
    private record HtmlProtectionRange(int start, int end) {
    }

    /**
     * HTML 保护替换项。
     *
     * @param range 保护范围
     * @param key   占位键
     */
    private record HtmlProtectionReplacement(HtmlProtectionRange range, String key) {
    }

    /**
     * HTML 保护标签栈元素。
     */
    private static final class HtmlProtectionFrame {
        private final String tagName;
        private final int start;
        private final boolean selfProtected;
        private boolean descendantProtected;

        /**
         * 创建 HTML 保护标签栈元素。
         *
         * @param tagName       标签名
         * @param start         标签开始位置
         * @param selfProtected 当前标签是否需要保护
         */
        private HtmlProtectionFrame(String tagName, int start, boolean selfProtected) {
            this.tagName = tagName;
            this.start = start;
            this.selfProtected = selfProtected;
        }
    }

    /**
     * HTML 局部返修范围。
     *
     * @param start       开始位置
     * @param end         结束位置
     * @param tagName     标签名称
     * @param openTag     原始开始标签
     * @param closeTag    原始结束标签
     * @param html        范围内 HTML
     * @param visibleText 范围内可见文本
     * @param textNodeOnly 是否只替换文本节点
     */
    private record HtmlRepairRange(int start, int end, String tagName, String openTag, String closeTag, String html, String visibleText, boolean textNodeOnly) {
    }

    /**
     * HTML 标签栈元素。
     *
     * @param tagName 标签名
     * @param openTag 原始开始标签
     */
    private record HtmlTagFrame(String tagName, String openTag) {
    }

    /**
     * HTML 局部返修文本组。
     *
     * @param ranges      文本块列表
     * @param html        文本组 HTML
     * @param visibleText 文本组可见文本
     */
    private record HtmlRepairGroup(List<HtmlRepairRange> ranges, String html, String visibleText) {
    }

    /**
     * HTML 批量返工目标。
     *
     * @param index   批量目标序号
     * @param target  原始返工目标
     * @param group   HTML 文本组
     * @param itemIds 文本节点 ID
     */
    private record HtmlBatchRepairTarget(int index, JsonNode target, HtmlRepairGroup group, List<String> itemIds) {
        HtmlBatchRepairTarget {
            target = target == null ? OBJECT_MAPPER.createObjectNode() : target;
        }
    }

    /**
     * HTML 批量返工文本替换项。
     *
     * @param range 文本范围
     * @param text  替换文本
     */
    private record HtmlBatchTextReplacement(HtmlRepairRange range, String text) {
    }

    /**
     * Markdown 批量返工目标。
     *
     * @param index  批量目标序号
     * @param target 原始返工目标
     * @param range  Markdown 块范围
     */
    private record MarkdownBatchRepairTarget(int index, JsonNode target, MarkdownRepairRange range) {
        MarkdownBatchRepairTarget {
            target = target == null ? OBJECT_MAPPER.createObjectNode() : target;
        }
    }

    /**
     * Markdown 批量返工文本替换项。
     *
     * @param range Markdown 块范围
     * @param text  替换文本
     */
    private record MarkdownBatchReplacement(MarkdownRepairRange range, String text) {
    }

    /**
     * 长文分块规划结果。
     *
     * @param planning        规划元数据
     * @param blocks          规划块
     * @param modelNormalized 是否使用模型规划块
     * @param modelCalled     是否调用过规划模型
     */
    private record LongFormPlanningResult(JsonNode planning, JsonNode blocks, boolean modelNormalized, boolean modelCalled) {
        LongFormPlanningResult {
            planning = planning == null ? OBJECT_MAPPER.createObjectNode() : planning;
            blocks = blocks == null ? OBJECT_MAPPER.createArrayNode() : blocks;
        }
    }

    /**
     * 长文 JSON 阶段调用结果。
     *
     * @param data              阶段 JSON 数据
     * @param callCount         阶段模型调用次数
     * @param retryCalls        阶段重试次数
     * @param retrySuccessCount 阶段重试成功次数
     */
    private record LongFormJsonStageResult(JsonNode data, int callCount, int retryCalls, int retrySuccessCount) {
        LongFormJsonStageResult {
            data = data == null ? OBJECT_MAPPER.createObjectNode() : data;
        }
    }

    /**
     * 长文兜底来源块。
     *
     * @param text            可见文本
     * @param sourceHtml      来源 HTML
     * @param heading         块标题
     * @param htmlAnchor      HTML 锚点
     * @param sourceUnitCount 来源文本单元数量
     * @param sourceKind      来源类型
     * @param sourceParts     来源片段
     * @param start           来源开始位置
     * @param end             来源结束位置
     */
    private record LongFormSourceBlock(String text, String sourceHtml, String heading, String htmlAnchor, int sourceUnitCount, String sourceKind, JsonNode sourceParts, int start, int end) {
        LongFormSourceBlock {
            sourceParts = sourceParts == null ? OBJECT_MAPPER.createArrayNode() : sourceParts;
        }
    }

    /**
     * Markdown 局部返修范围。
     *
     * @param start    开始位置
     * @param end      结束位置
     * @param markdown 范围内 Markdown
     */
    private record MarkdownRepairRange(int start, int end, String markdown) {
    }
}
