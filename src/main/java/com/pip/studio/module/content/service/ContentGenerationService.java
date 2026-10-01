package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.ai.service.TextModelRuntimeService;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.entity.TbArticle;
import com.pip.studio.module.content.entity.TbArticleVersion;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.content.mapper.TbArticleMapper;
import com.pip.studio.module.content.mapper.TbArticleVersionMapper;
import com.pip.studio.module.billing.service.BillingService;
import com.pip.studio.module.content.entity.TbContentItem;
import com.pip.studio.module.content.model.form.ArticleGenerationForm;
import com.pip.studio.module.content.model.vo.ArticleGenerationTaskVO;
import com.pip.studio.module.ai.model.dto.ModelProfileSnapshot;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.model.dto.QueueSettingsSnapshot;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.content.model.dto.WebpageReferenceDTO;
import com.pip.studio.module.material.model.dto.PersonaPresetProfileDTO;
import com.pip.studio.module.material.model.dto.ArticleContentPlanSnapshot;
import com.pip.studio.module.material.model.dto.InlineImageGenerationResult;
import com.pip.studio.module.material.model.dto.InlineImageGenerationItem;
import com.pip.studio.module.material.service.ArticleMediaService;
import com.pip.studio.module.operation.service.OperatingBriefService;
import com.pip.studio.module.operation.service.OperationPlanningService;
import com.pip.studio.module.operation.model.dto.OperatingBriefSnapshotRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.execution.service.JobCenterService;
import com.pip.studio.module.material.model.dto.TemplateAssetPackSnapshot;
import com.pip.studio.module.material.service.PersonaPresetReferenceService;
import com.pip.studio.module.material.service.TemplateService;
import com.pip.studio.module.user.service.UserReferenceService;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 文章生成服务，负责文章创作任务提交、执行和流式事件输出。
 */
@Service
@RequiredArgsConstructor
public class ContentGenerationService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * 默认文章排版主题。
     */
    private static final String DEFAULT_THEME_NAME = "professional-clean";
    /**
     * 默认模板类型。
     */
    private static final String DEFAULT_TEMPLATE_KIND = "system_theme";
    /**
     * 默认模板作用域。
     */
    private static final String DEFAULT_TEMPLATE_SCOPE = "system";
    /**
     * 默认模板键。
     */
    private static final String DEFAULT_TEMPLATE_KEY = "professional-clean";
    /**
     * 默认文章字数范围。
     */
    private static final String DEFAULT_WORD_COUNT_RANGE = "2000-3000";
    /**
     * 默认正文输出格式。
     */
    private static final String DEFAULT_CONTENT_FORMAT = "html";
    /**
     * 默认文章标题。
     */
    private static final String DEFAULT_TITLE = "未命名文章";
    /**
     * 结构化槽位生成失败提示。
     */
    private static final String STRUCTURED_SLOT_FAILURE_MESSAGE = "正文结构化槽位生成失败：模型没有按规划 sections、plan_section_id、图片和组件槽位返回有效 JSON。请重新生成或换一个更稳定的正文模型。";
    /**
     * 默认人味修订最大尝试次数。
     */
    private static final int DEFAULT_MAX_HUMANIZE_ATTEMPTS = 2;
    /**
     * 文章标题最小字符数。
     */
    private static final int ARTICLE_TITLE_MIN_CHARS = 20;
    /**
     * 文章标题最大字符数。
     */
    private static final int ARTICLE_TITLE_MAX_CHARS = 28;
    /**
     * 微信标题最大字符数。
     */
    private static final int WECHAT_TITLE_MAX_CHARS = 64;
    /**
     * 摘要最大字节数。
     */
    private static final int DIGEST_MAX_BYTES = 120;
    /**
     * 微信摘要近似中文字符数。
     */
    private static final int WECHAT_DIGEST_APPROX_CJK_CHARS = 54;
    /**
     * HTML 中脚本和样式块匹配规则。
     */
    private static final Pattern SCRIPT_STYLE_PATTERN = Pattern.compile("(?is)<(script|style)[^>]*>.*?</\\1>");
    /**
     * HTML 标签清理匹配规则。
     */
    private static final Pattern TAG_PATTERN = Pattern.compile("(?is)<[^>]+>");
    /**
     * HTML 一级标题匹配规则。
     */
    private static final Pattern HTML_TITLE_PATTERN = Pattern.compile("(?is)<h1\\b[^>]*>(.*?)</h1>");
    /**
     * Markdown 标题匹配规则。
     */
    private static final Pattern MARKDOWN_TITLE_PATTERN = Pattern.compile("^\\s{0,3}(#{1,6})\\s+(.+?)\\s*$");
    /**
     * HTML 小节标题匹配规则。
     */
    private static final Pattern HTML_SECTION_HEADING_PATTERN = Pattern.compile("(?is)<h[2-4]\\b[^>]*>(.*?)</h[2-4]>");
    /**
     * HTML 起始标签匹配规则。
     */
    private static final Pattern HTML_OPENING_TAG_PATTERN = Pattern.compile("(?is)<([a-z0-9]+)\\b[^>]*>");
    /**
     * 模板槽位匹配规则。
     */
    private static final Pattern TEMPLATE_SLOT_PATTERN = Pattern.compile("\\{\\{\\s*([^{}]+?)\\s*}}");
    /**
     * Markdown 小节标题匹配规则。
     */
    private static final Pattern MARKDOWN_SECTION_HEADING_PATTERN = Pattern.compile("(?m)^#{2,4}\\s+(.+)$");
    /**
     * 事实优先级识别规则。
     */
    private static final Pattern FACT_PRIORITY_PATTERN = Pattern.compile("(?:\\d|%|亿|万|美元|人民币|元|年|月|日|季度|Q[1-4]|OpenAI|Anthropic|Google|Meta|微软|英伟达|NVIDIA|字节|腾讯|阿里|Karpathy|GPT|Claude|Gemini|成本|亏损|收入|利润|调用|推理|训练|部署|预算|交付|增长|下降|发布|上线)", Pattern.CASE_INSENSITIVE);
    /**
     * 用户可见内部控制字段识别规则。
     */
    private static final Pattern VISIBLE_INTERNAL_CONTROL_FIELD_PATTERN = Pattern.compile("(?i)(?:\\bcmp[_-]?\\d+\\b|\\bimg[_-]?\\d+\\b|\\bcomponent_slot\\b|\\btemplate_component_name\\b|\\bplan_section_id\\b|\\bcomponent_id\\b|\\bimage_id\\b|\\bimage_prompt\\b|\\bgeneration_prompt\\b|\\bslot_reason\\b|生图提示词)");
    /**
     * 泄露组件规划文本识别规则。
     */
    private static final Pattern LEAKED_COMPONENT_PLAN_TEXT_PATTERN = Pattern.compile("(?is)^\\s*(cmp[_-]?\\d+)(?:\\s*(?:component[_\\s-]*slot|component|placeholder|结构组件|组件槽位|对比组件|卡片组件|引用组件))?\\s*[：:]\\s*\\S.*$");
    /**
     * 图片说明中生图提示词细节识别规则。
     */
    private static final Pattern IMAGE_CAPTION_PROMPT_DETAIL_PATTERN = Pattern.compile("(?:\\b\\d+\\s*[:：]\\s*\\d+\\b|横版|竖版|尺寸|分辨率|风格|配色|色调|镜头|构图|光影|景深|背景|渐变|高清|超清|水印|二维码|不要文字|无文字|prompt|提示词|海报感|插画风|写实|3d|3D|矢量|像素)", Pattern.CASE_INSENSITIVE);
    /**
     * 标准关注引导文案。
     */
    private static final String STANDARD_FOLLOW_TEXT = "如果这篇内容对你判断产业变化有帮助，欢迎关注，后面继续拆硬数据背后的产业逻辑。";
    /**
     * 标准风险提示文案。
     */
    private static final String STANDARD_RISK_TEXT = "本文仅为产业逻辑分析，不构成任何投资建议。算力行业技术迭代速度快，存在技术路线变更、政策监管、市场竞争加剧等多种风险因素。投资有风险，决策需谨慎。";
    /**
     * 账号配置真值识别集合。
     */
    private static final List<String> ACCOUNT_CONFIG_TRUE_VALUES = List.of("1", "true", "yes", "on", "开", "开启", "是", "需要", "显示", "保留");
    /**
     * 账号配置假值识别集合。
     */
    private static final List<String> ACCOUNT_CONFIG_FALSE_VALUES = List.of("0", "false", "no", "off", "关", "关闭", "否", "不要", "不需要", "隐藏", "去掉");
    /**
     * 账号配置自动值识别集合。
     */
    private static final List<String> ACCOUNT_CONFIG_AUTO_VALUES = List.of("auto", "自动", "默认", "按内容", "跟随内容");
    /**
     * 关注引导识别标记集合。
     */
    private static final List<String> FOLLOW_CTA_MARKERS = List.of("欢迎关注", "关注公众号", "关注本号", "关注这个号", "欢迎继续关注", "欢迎持续关注", "点个关注", "欢迎订阅", "欢迎点个在看", "欢迎星标");
    /**
     * 持续关注引导识别标记集合。
     */
    private static final List<String> FOLLOW_CTA_CONTINUATION_MARKERS = List.of("后面继续", "后续继续", "持续更新", "后面还会", "后续还会", "继续拆", "持续拆", "更多这类内容", "第一时间看到", "产业逻辑", "本公众号", "这个号");
    /**
     * 投资相关表达识别标记集合。
     */
    private static final List<String> INVESTMENT_RELATED_MARKERS = List.of("市值", "投资", "股票", "财报", "证券", "股价", "基金", "二级市场", "估值");
    /**
     * 来源文本读取字符上限。
     */
    private static final int SOURCE_TEXT_READ_LIMIT = 12000;
    /**
     * 正文模型使用来源文本上限。
     */
    private static final int WRITER_SOURCE_LIMIT = 9800;
    /**
     * 文章智能体规划器标识。
     */
    private static final String ARTICLE_AGENT_PLANNER = "adaptive_quality_loop";
    /**
     * 文章智能体工具序列。
     */
    private static final List<String> ARTICLE_AGENT_TOOLS = List.of(
            "collect_source",
            "plan_outline",
            "generate_draft",
            "evaluate_quality",
            "save_article"
    );
    /**
     * 规划阶段不参与正文组件选择的模板组件类型。
     */
    private static final List<String> PLANNING_EXCLUDED_TEMPLATE_COMPONENT_TYPES = List.of(
            "page_container",
            "cover",
            "section_header",
            "subsection_header",
            "paragraph_block",
            "image_card",
            "footer",
            "svg_decoration",
            "animation"
    );
    /**
     * 模板组件到语义 HTML 元素的映射。
     */
    private static final Map<String, String> TEMPLATE_COMPONENT_SEMANTIC_ELEMENT = Map.ofEntries(
            Map.entry("intro", "paragraph"),
            Map.entry("section_header", "paragraph"),
            Map.entry("subsection_header", "paragraph"),
            Map.entry("section_card", "paragraph"),
            Map.entry("paragraph_block", "paragraph"),
            Map.entry("conclusion", "paragraph"),
            Map.entry("key_point", "blockquote"),
            Map.entry("quote", "blockquote"),
            Map.entry("warning", "blockquote"),
            Map.entry("data_card", "table"),
            Map.entry("chart", "table"),
            Map.entry("comparison", "table"),
            Map.entry("list_card", "cards"),
            Map.entry("image_grid", "cards"),
            Map.entry("timeline", "cards"),
            Map.entry("hot_list", "cards"),
            Map.entry("trend_list", "cards"),
            Map.entry("process", "cards"),
            Map.entry("tags", "cards"),
            Map.entry("image_card", "paragraph")
    );
    /**
     * 文章智能体工具说明映射。
     */
    private static final Map<String, String> ARTICLE_AGENT_TOOL_DESCRIPTIONS = Map.of(
            "collect_source", "整理来源、抓取链接或文件内容，并形成可供写作使用的素材包。",
            "plan_outline", "基于账号、模板和素材决定写作策略、HTML 槽位和初始骨架。",
            "generate_draft", "调用正文模型生成正文；仅在生成后检测开启时执行全文降 AI。",
            "evaluate_quality", "在保存前评估 AI 味、段落结构和 Humanizer 信号。",
            "save_article", "把整理好的成稿和质量结果落库成草稿。"
    );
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
            "建议你",
            "这一段可以",
            "这一节可以"
    );
    /**
     * 内部模板兜底句识别标记集合。
     */
    private static final List<String> INTERNAL_TEMPLATE_MARKERS = List.of(
            "这篇先不绕远。围绕",
            "热闹很容易写。难的是写完之后，读者能带走一个判断",
            "先记一笔，过一阵再回头看"
    );
    /**
     * AI 骨架化连接词识别集合。
     */
    private static final List<String> AI_SKELETON_PHRASES = List.of(
            "首先",
            "其次",
            "此外",
            "与此同时",
            "进一步来看",
            "由此可见",
            "综上所述",
            "总的来说",
            "值得注意的是",
            "本质上",
            "不可否认的是",
            "我们可以看到"
    );
    /**
     * 人味修订模式化表达识别集合。
     */
    private static final List<String> HUMANIZER_PATTERN_PHRASES = List.of(
            "具有重要意义",
            "发挥重要作用",
            "引发广泛关注",
            "未来可期",
            "让我们拭目以待",
            "专家认为",
            "业内人士指出",
            "一些观察者认为",
            "这意味着",
            "真正关键在于",
            "从这个角度看"
    );
    /**
     * 网页正文可读 ID 识别集合。
     */
    private static final List<String> READABLE_ID_TOKENS = List.of(
            "js_content",
            "content",
            "article",
            "article-content",
            "post-content",
            "entry-content",
            "main-content",
            "detail-content",
            "content-body",
            "article-body",
            "rich_media_content"
    );
    /**
     * 网页正文可读 class 识别集合。
     */
    private static final List<String> READABLE_CLASS_TOKENS = List.of(
            "rich_media_content",
            "article",
            "article-content",
            "article-body",
            "post-content",
            "entry-content",
            "main-content",
            "detail-content",
            "content",
            "content-body",
            "markdown-body",
            "prose"
    );
    /**
     * 网页正文抽取时忽略的噪声标签集合。
     */
    private static final List<String> NOISY_HTML_TAGS = List.of(
            "noscript",
            "svg",
            "header",
            "footer",
            "nav",
            "aside",
            "form",
            "button",
            "select",
            "textarea",
            "iframe"
    );
    /**
     * 网页正文抽取时忽略的噪声属性关键词集合。
     */
    private static final List<String> NOISY_ATTRIBUTE_TOKENS = List.of(
            "comment",
            "comments",
            "footer",
            "header",
            "nav",
            "navbar",
            "sidebar",
            "related",
            "recommend",
            "recommendation",
            "share",
            "social",
            "advertisement",
            "ads",
            "ad",
            "cookie",
            "subscribe",
            "newsletter",
            "modal",
            "popup"
    );
    /**
     * 来源页面被拦截或验证时的页面标记集合。
     */
    private static final List<String> SOURCE_BLOCKED_PAGE_MARKERS = List.of(
            "just a moment",
            "checking your browser",
            "verify you are human",
            "enable javascript and cookies",
            "access denied",
            "are you a robot",
            "captcha",
            "cloudflare",
            "请在微信客户端打开链接",
            "当前环境异常",
            "访问过于频繁",
            "安全验证",
            "人机验证",
            "请完成验证",
            "内容不存在",
            "该内容已被发布者删除",
            "网页无法打开"
    );

    private final TbArticleMapper articleMapper;
    private final TbArticleVersionMapper articleVersionMapper;
    private final UserReferenceService userReferenceService;
    private final PersonaPresetReferenceService personaPresetReferenceService;
    private final PlatformAccountService platformAccountService;
    private final JobCenterService jobCenterService;
    private final TextModelRuntimeService textModelRuntimeService;
    private final ArticleQualityService articleQualityService;
    private final ArticleRewriteCasebookService articleRewriteCasebookService;
    private final ArticleMediaService articleMediaService;
    private final ArticleGeneratedContentSanitizer generatedContentSanitizer;
    private final TemplateService templateService;
    private final ContentService contentApplicationService;
    private final CommandService commandApplicationService;
    private final JobService jobApplicationService;
    private final OperatingBriefService operatingBriefApplicationService;
    private final OperationPlanningService operationPlanningApplicationService;
    private final WorkspaceService workspaceApplicationService;
    private final BillingService billingApplicationService;
    private final WebpageReferenceService webpageReferenceService;

    /**
     * 提交文章生成任务并返回 Controller 可直接消费的 typed 响应。
     *
     * @param user 当前用户
     * @param form 文章生成表单
     * @return 任务提交结果
     */
    public ArticleGenerationResult submitGenerationTask(UserRefDTO user, ArticleGenerationForm form) {
        GenerationOperationResult result = enqueueArticleGeneration(user, generationFields(form), form == null ? null : form.getFile());
        return toGenerationResult(result);
    }

    /**
     * 提交文章生成任务并返回 Controller 可直接消费的 typed 响应。
     *
     * @param userId 当前用户 ID
     * @param form   文章生成表单
     * @return 任务提交结果
     */
    public ArticleGenerationResult submitGenerationTask(Long userId, ArticleGenerationForm form) {
        UserRefDTO user = requireUser(userId);
        if (user == null) {
            return toGenerationResult(failure(Code.USER_NOT_FOUND));
        }
        return submitGenerationTask(user, form);
    }

    /**
     * 将 Controller 表单转换为当前生成服务内部任务协议。
     *
     * @param form 文章生成表单
     * @return 内部字段
     */
    Map<String, String> generationFields(ArticleGenerationForm form) {
        Map<String, String> fields = new LinkedHashMap<>();
        if (form == null) {
            return fields;
        }
        putField(fields, "source_type", form.getSourceType());
        putField(fields, "custom_title", form.getCustomTitle());
        putField(fields, "hotspot_id", form.getHotspotId());
        putField(fields, "hotspot_title", form.getHotspotTitle());
        putField(fields, "hotspot_source", form.getHotspotSource());
        putField(fields, "hotspot_url", form.getHotspotUrl());
        putField(fields, "hotspot_summary", form.getHotspotSummary());
        putField(fields, "hotspot_published_at", form.getHotspotPublishedAt());
        putField(fields, "hotspot_tags", form.getHotspotTags());
        putField(fields, "hotspot_item_id", form.getHotspotItemId());
        putField(fields, "hotspot_topic_id", form.getHotspotTopicId());
        putField(fields, "expansion_id", form.getExpansionId());
        putField(fields, "expansion_item_id", form.getExpansionItemId());
        putField(fields, "content_form", form.getContentForm());
        putField(fields, "core_viewpoint", form.getCoreViewpoint());
        putField(fields, "outline", form.getOutline());
        putField(fields, "reference_links", form.getReferenceLinks());
        putField(fields, "risk_tips", form.getRiskTips());
        putField(fields, "target_account_id", form.getTargetAccountId());
        putField(fields, "target_platform_key", form.getTargetPlatformKey());
        putField(fields, "source_url", form.getSourceUrl());
        putField(fields, "source_excerpt_manual", form.getSourceExcerptManual());
        putField(fields, "keywords", form.getKeywords());
        putField(fields, "theme_name", form.getThemeName());
        putField(fields, "template_scope", form.getTemplateScope());
        putField(fields, "template_kind", form.getTemplateKind());
        putField(fields, "template_key", form.getTemplateKey());
        putField(fields, "template_label", form.getTemplateLabel());
        putField(fields, "content_format", form.getContentFormat());
        putField(fields, "word_count_range", form.getWordCountRange());
        putField(fields, "run_quality_check", form.getRunQualityCheck());
        putField(fields, "follow_enabled", form.getFollowEnabled());
        putField(fields, "risk_mode", form.getRiskMode());
        putField(fields, "follow_text", form.getFollowText());
        putField(fields, "risk_text", form.getRiskText());
        if (form.getCommandId() != null) {
            fields.put("commandId", String.valueOf(form.getCommandId()));
        }
        return fields;
    }

    /**
     * 提交文章生成任务。
     *
     * @param user       当前用户
     * @param formFields 表单字段
     * @param file       上传文件
     * @return 任务提交结果
     */
    private GenerationOperationResult enqueueArticleGeneration(UserRefDTO user, Map<String, String> formFields, MultipartFile file) {
        PlatformAccountShellDTO account = platformAccountService.activeShellOrNull(user.userId());
        if (account == null) {
            return failure(Code.ACCOUNT_NOT_BOUND);
        }
        try {
            PayloadObject payload = buildGenerationPayload(formFields, file);
            String sourceType = blankDefault(field(formFields, "source_type"), "hotspot");
            WorkspaceShellDTO workspace = workspaceApplicationService.ensureDefaultWorkspaceShell(user.userId(), user.name());
            payload.put("workspaceId", workspace.id());
            payload.put("workspace_id", workspace.id());
            CommandRefDTO original = commandFromFields(user, account, workspace.id(), formFields);
            CommandRefDTO command = original == null
                    ? createArticleGenerationCommand(user, account, workspace, sourceType, payload) : original;
            if (original != null) {
                requireMatchingArticleCommandRequest(original, sourceType, payload);
            }
            Long commandId = command == null ? null : command.commandId();
            PayloadObject input = new PayloadObject();
            input.put("source_type", sourceType);
            input.put("payload", payload);
            if (commandId != null) {
                input.put("commandId", commandId);
            }

            PayloadObject policy = generationPolicy();
            String traceId = command == null ? UUID.randomUUID().toString() : blankDefault(command.traceId(), UUID.randomUUID().toString());
            JobCreateForm jobRequest = new JobCreateForm();
            jobRequest.setWorkspaceId(workspace.id());
            jobRequest.setCommandId(commandId);
            jobRequest.setAccountId(account.getId());
            jobRequest.setJobType("article_generate");
            jobRequest.setInputJson(ContentPayloads.toJsonString(input));
            jobRequest.setMessage("正在准备写作素材");
            jobRequest.setMaxAttempts(intValue(policy.get("max_attempts"), 2));
            jobRequest.setTimeoutSeconds(intValue(policy.get("timeout_seconds"), 180));
            JobRefDTO task = jobApplicationService.createOrReplayLegacyArticleGenerationRef(
                    articleGenerationContext(user, account, workspace, traceId), jobRequest);

            PayloadObject response = new PayloadObject();
            response.put("ok", true);
            response.put("task_id", task == null ? null : task.jobId());
            if (commandId != null) {
                response.put("commandId", commandId);
            }
            return operationResult(Code.SUCCESS, response);
        } catch (Exception ex) {
            return failure(Code.ARTICLE_GENERATION_FAILED);
        }
    }

    /**
     * 将任务提交结果转换为 typed 用例响应。
     *
     * @param result 内部任务提交结果
     * @return Controller 响应对象
     */
    ArticleGenerationResult toGenerationResult(GenerationOperationResult result) {
        Code code = code(result);
        return new ArticleGenerationResult(
                code,
                toTask(result),
                operationMessage(result)
        );
    }

    /**
     * 将任务提交结果转换为 VO。
     *
     * @param result 内部任务提交结果
     * @return 任务提交 VO
     */
    ArticleGenerationTaskVO toTask(GenerationOperationResult result) {
        JsonNode payload = payload(result);
        Long taskId = nodeLong(payload, "taskId");
        Long commandId = nodeLong(payload, "commandId");
        return ArticleGenerationTaskVO.builder()
                .ok(Boolean.TRUE.equals(nodeBoolean(payload, "ok")))
                .taskId(taskId)
                .commandId(commandId)
                .message(nodeText(payload, "message"))
                .build();
    }

    /**
     * 读取任务提交结果中的提示文案。
     *
     * @param result 内部任务提交结果
     * @return 提示文案
     */
    String operationMessage(GenerationOperationResult result) {
        if (result == null) {
            return "";
        }
        String message = ContentPayloads.valueOrEmpty(result.message());
        return message.isBlank() ? nodeText(payload(result), "message") : message;
    }

    GenerationOperationResult operationResult(Code code, PayloadObject payload) {
        return operationResult(code, toCamelNode(payload));
    }

    GenerationOperationResult operationResult(Code code, JsonNode payload) {
        return new GenerationOperationResult(code, payload);
    }

    GenerationOperationResult operationResult(Code code, JsonNode payload, String message) {
        return new GenerationOperationResult(code, payload, message);
    }

    private JsonNode payload(GenerationOperationResult result) {
        return result == null ? OBJECT_MAPPER.createObjectNode() : result.payload();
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

    private PayloadObject toJsonObject(JsonNode node) {
        if (node == null || node.isNull() || !node.isObject()) {
            return new PayloadObject();
        }
        try {
            return PayloadObject.parse(OBJECT_MAPPER.writeValueAsString(node));
        } catch (Exception ignored) {
            return new PayloadObject();
        }
    }

    private ObjectNode toObjectNode(PayloadObject payload) {
        JsonNode node = toJsonNode(payload);
        return node instanceof ObjectNode object ? object : OBJECT_MAPPER.createObjectNode();
    }

    private void applyQualityFields(PayloadObject output, PayloadObject quality, boolean skipped, int maxAttempts) {
        applyQualityFields(output, quality, skipped, maxAttempts, null, 0);
    }

    private void applyQualityFields(PayloadObject output, PayloadObject quality, boolean skipped, int maxAttempts, PayloadObject draftReview, int attempts) {
        ObjectNode outputNode = toObjectNode(output);
        articleQualityService.applyQualityFields(
                outputNode,
                toObjectNode(quality),
                skipped,
                maxAttempts,
                toObjectNode(draftReview),
                attempts
        );
        output.putAll(toJsonObject(outputNode));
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

    private String nodeText(JsonNode payload, String key) {
        JsonNode value = payload == null ? null : payload.get(key);
        return value == null || value.isNull() ? "" : value.asText("");
    }

    private Long nodeLong(JsonNode payload, String key) {
        try {
            JsonNode value = payload == null ? null : payload.get(key);
            if (value == null || value.isNull()) {
                return null;
            }
            if (value.isNumber()) {
                return value.asLong();
            }
            String text = value.asText("").trim();
            return text.isBlank() ? null : Long.parseLong(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    private Boolean nodeBoolean(JsonNode payload, String key) {
        JsonNode value = payload == null ? null : payload.get(key);
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        String text = value.asText("").trim().toLowerCase(Locale.ROOT);
        if (text.isBlank()) {
            return null;
        }
        return "1".equals(text) || "true".equals(text) || "yes".equals(text) || "on".equals(text);
    }

    private void putField(Map<String, String> fields, String key, Object value) {
        if (value == null) {
            return;
        }
        fields.put(key, String.valueOf(value));
    }

    private GenerationOperationResult failure(Code code) {
        return operationResult(code == null ? Code.PARAM_VERIFY_FAILED : code, OBJECT_MAPPER.createObjectNode());
    }

    private Code code(GenerationOperationResult result) {
        return result == null || result.code() == null ? Code.PARAM_VERIFY_FAILED : result.code();
    }

    private UserRefDTO requireUser(Long userId) {
        return userReferenceService.userRef(userId);
    }

    /**
     * 为文章生成兼容入口创建平台 Command。
     *
     * @param user       当前用户
     * @param account    当前平台账号
     * @param workspace  当前工作空间
     * @param sourceType 来源类型
     * @param payload    文章生成 payload
     * @return Command 记录
     */
    private CommandRefDTO createArticleGenerationCommand(UserRefDTO user, PlatformAccountShellDTO account, WorkspaceShellDTO workspace, String sourceType, PayloadObject payload) {
        String traceId = UUID.randomUUID().toString();
        CommandCreateForm request = new CommandCreateForm();
        request.setWorkspaceId(workspace.id());
        request.setActivePlatformAccountId(account == null ? null : account.getId());
        request.setCommandType("content.generate_article");
        request.setCommandSource("web");
        request.setIdempotencyKey("");
        request.setRiskLevel("normal");
        request.setRequiresConfirmation(false);
        request.setRequestJson(articleGenerationCommandRequestJson(account, sourceType, payload));
        request.setPolicySnapshotJson("{}");
        request.setMetaJson(articleGenerationCommandMetaJson());
        return commandApplicationService.createCommandRef(articleGenerationContext(user, account, workspace, traceId), request);
    }

    private WorkspaceRequestContext articleGenerationContext(UserRefDTO user, PlatformAccountShellDTO account, WorkspaceShellDTO workspace, String traceId) {
        return WorkspaceRequestContext.builder()
                .workspaceId(workspace == null ? null : workspace.id())
                .operatorUserId(user == null ? null : user.userId())
                .requestSource("web")
                .activePlatformAccountId(account == null ? null : account.getId())
                .activePlatformKey(account == null ? null : account.getPlatformKey())
                .traceId(traceId)
                .build();
    }

    /**
     * 构造文章生成 Command 请求摘要。
     *
     * @param account    当前平台账号
     * @param sourceType 来源类型
     * @param payload    文章生成 payload
     * @return 请求 JSON
     */
    private String articleGenerationCommandRequestJson(PlatformAccountShellDTO account, String sourceType, PayloadObject payload) {
        PayloadObject request = new PayloadObject();
        PayloadObject safePayload = payload == null ? new PayloadObject() : payload;
        request.put("accountId", account == null ? null : account.getId());
        request.put("sourceType", ContentPayloads.valueOrEmpty(sourceType));
        request.put("contentFormat", ContentPayloads.valueOrEmpty(safePayload.get("content_format")));
        request.put("templateKey", ContentPayloads.valueOrEmpty(safePayload.get("template_key")));
        request.put("templateKind", ContentPayloads.valueOrEmpty(safePayload.get("template_kind")));
        request.put("hotspotId", longValue(firstNotBlank(safePayload.get("hotspotId"), safePayload.get("hotspot_id"))));
        request.put("hotspotTitle", ContentPayloads.valueOrEmpty(safePayload.get("hotspot_title")));
        request.put("hotspotItemId", ContentPayloads.valueOrEmpty(safePayload.get("hotspot_item_id")));
        request.put("hotspotTopicId", ContentPayloads.valueOrEmpty(safePayload.get("hotspot_topic_id")));
        request.put("expansionId", ContentPayloads.valueOrEmpty(safePayload.get("expansion_id")));
        request.put("expansionItemId", ContentPayloads.valueOrEmpty(safePayload.get("expansion_item_id")));
        request.put("contentForm", ContentPayloads.valueOrEmpty(safePayload.get("content_form")));
        request.put("targetAccountId", ContentPayloads.valueOrEmpty(safePayload.get("target_account_id")));
        request.put("targetPlatformKey", ContentPayloads.valueOrEmpty(safePayload.get("target_platform_key")));
        request.put("customTitle", ContentPayloads.valueOrEmpty(safePayload.get("custom_title")));
        request.put("sourceUrl", ContentPayloads.valueOrEmpty(safePayload.get("source_url")));
        request.put("payloadHash", DigestUtil.sha256Hex(ContentPayloads.toJsonString(safePayload)));
        return request.toJsonString();
    }

    /** 旧网页 Command 的有限摘要只校验已记录字段；其他来源缺完整生成输入时不自动执行。 */
    private void requireMatchingArticleCommandRequest(CommandRefDTO command, String sourceType, PayloadObject payload) {
        JsonNode request = com.pip.studio.common.util.JsonPayloads.parseJson(command.requestJson());
        if (request == null || !request.isObject() || !request.has("sourceType")
                || !request.has("contentFormat")
                || !"web".equals(command.commandSource()) && !request.has("payloadHash")) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        if (!com.pip.studio.common.util.JsonPayloads.nodeText(request.get("sourceType")).equals(sourceType)) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        if (request.has("payloadHash")) {
            if (!DigestUtil.sha256Hex(ContentPayloads.toJsonString(payload))
                    .equals(request.path("payloadHash").asText())) {
                throw new BusinessException(Code.COMMAND_STATUS_INVALID);
            }
            return;
        }
        // 历史网页命令只有附件存在标记，没有冻结原文件字节；不能据此重启收费任务。
        if ("file".equals(sourceType) || request.path("hasFile").asBoolean()
                || !ContentPayloads.valueOrEmpty(payload.get("file_name")).isBlank()) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        Map<String, String> fields = Map.ofEntries(
                Map.entry("sourceType", sourceType),
                Map.entry("contentFormat", ContentPayloads.valueOrEmpty(payload.get("content_format"))),
                Map.entry("customTitle", ContentPayloads.valueOrEmpty(payload.get("custom_title"))),
                Map.entry("hotspotId", ContentPayloads.valueOrEmpty(payload.get("hotspot_id"))),
                Map.entry("hotspotTitle", ContentPayloads.valueOrEmpty(payload.get("hotspot_title"))),
                Map.entry("contentForm", ContentPayloads.valueOrEmpty(payload.get("content_form"))),
                Map.entry("coreViewpoint", ContentPayloads.valueOrEmpty(payload.get("core_viewpoint"))),
                Map.entry("targetAccountId", ContentPayloads.valueOrEmpty(payload.get("target_account_id"))),
                Map.entry("targetPlatformKey", ContentPayloads.valueOrEmpty(payload.get("target_platform_key"))),
                Map.entry("sourceUrl", ContentPayloads.valueOrEmpty(payload.get("source_url"))),
                Map.entry("templateKey", ContentPayloads.valueOrEmpty(payload.get("template_key"))),
                Map.entry("templateKind", ContentPayloads.valueOrEmpty(payload.get("template_kind"))),
                Map.entry("wordCountRange", ContentPayloads.valueOrEmpty(payload.get("word_count_range"))));
        for (var field : fields.entrySet()) {
            if (request.has(field.getKey())
                    && !com.pip.studio.common.util.JsonPayloads.nodeText(request.get(field.getKey()))
                        .equals(field.getValue().strip())) {
                throw new BusinessException(Code.COMMAND_STATUS_INVALID);
            }
        }
        if (request.has("hasFile") && request.path("hasFile").asBoolean()
                != !ContentPayloads.valueOrEmpty(payload.get("file_name")).isBlank()) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        for (var entry : Map.of("referenceLinks", "reference_links", "riskTips", "risk_tips").entrySet()) {
            if (request.has(entry.getKey())
                    && !textArrayField(Map.of(entry.getValue(),
                        com.pip.studio.common.util.JsonPayloads.nodeText(request.get(entry.getKey()))),
                        entry.getValue()).equals(payload.get(entry.getValue()))) {
                throw new BusinessException(Code.COMMAND_STATUS_INVALID);
            }
        }
        if (request.has("keywords") && !splitList(
                com.pip.studio.common.util.JsonPayloads.nodeText(request.get("keywords")), ",")
                .equals(payload.get("keywords"))) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
    }

    /**
     * 构造文章生成 Command 元数据。
     *
     * @return 元数据 JSON
     */
    private String articleGenerationCommandMetaJson() {
        PayloadObject meta = new PayloadObject();
        meta.put("commandEntry", "/content/item/generateStream");
        meta.put("taskType", "article_generate");
        meta.put("service", "ContentGenerationService");
        return meta.toJsonString();
    }

    /**
     * 从兼容表单中读取 Command ID，并校验它属于当前 workspace。
     *
     * @param user 当前原操作者
     * @param account 当前绑定账号
     * @param workspaceId 当前 workspace ID
     * @param formFields  表单字段
     * @return 经身份核对的原 Command；未传则返回 null
     */
    private CommandRefDTO commandFromFields(UserRefDTO user, PlatformAccountShellDTO account,
            Long workspaceId, Map<String, String> formFields) {
        Long commandId = longValue(firstNotBlank(field(formFields, "commandId"), field(formFields, "command_id")));
        if (commandId == null) return null;
        CommandRefDTO original = commandApplicationService.requireCommandRef(workspaceId, commandId);
        if (!Objects.equals(original.operatorUserId(), user.userId())
                || !"content.generate_article".equals(original.commandType())
                || original.activePlatformAccountId() != null
                    && !Objects.equals(original.activePlatformAccountId(), account.getId())) {
            throw new BusinessException(Code.COMMAND_NOT_FOUND);
        }
        return original;
    }

    /**
     * 执行已认领的文章生成任务。
     *
     * @param task 已认领任务
     */
    public void executeGenerationTask(JobRefDTO task) {
        PayloadObject input = parsePayloadObject(task.getInputJson());
        PayloadObject payload = input.object("payload");
        if (payload == null) {
            payload = new PayloadObject();
        }
        String sourceType = blankDefault(input.get("source_type"), "hotspot");
        String contentFormat = resolveContentFormat(payload.get("template_kind"), payload.get("content_format"));
        try {
            workspaceApplicationService.requirePermission(task.getWorkspaceId(), task.getUserId(), WorkspacePermissionEnum.CONTENT_WRITE);
            UserRefDTO user = userReferenceService.userRef(task.getUserId());
            PlatformAccountShellDTO account = platformAccountService.shellForContext(
                    WorkspaceRequestContext.builder().workspaceId(task.getWorkspaceId()).operatorUserId(task.getUserId()).build(),
                    task.getAccountId());
            if (user == null || account == null) {
                finishJob(task.getId(), "failed", taskOutput(contentFormat, "collect_source", "", null, null), "任务账号信息不存在。");
                return;
            }
            UserRefDTO userRef = user;
            if (!textModelRuntimeService.ready(userRef, TextModelRuntimeService.ROLE_EXECUTOR)) {
                finishJob(task.getId(), "failed", taskOutput(contentFormat, "generate_draft", "", null, null), "正文模型配置不完整，请在个人中心补全协议、Base URL、模型名称和 API Key 后再生成。");
                return;
            }
            boolean runQualityCheck = articleQualityService.shouldRunQualityCheck(toObjectNode(payload));
            int maxHumanizeAttempts = maxHumanizeAttempts(payload);
            mergeJobOutput(task.getId(), "running", agentBootOutput(contentFormat, maxHumanizeAttempts, runQualityCheck), "正在准备写作素材");
            PayloadObject collectStartOutput = taskOutput(contentFormat, "collect_source", "", null, null);
            collectStartOutput.putAll(agentStepPatch(task.getId(), "collect_source", "先整理素材和事实来源。", 0, maxHumanizeAttempts, ""));
            mergeJobOutput(task.getId(), "running", collectStartOutput, "正在整理素材");
            ensureNotCanceled(task.getId());

            payload = applyDefaultTemplateGenerationFlags(enrichPayloadWithSources(sourceType, payload));
            contentFormat = resolveContentFormat(payload.get("template_kind"), payload.get("content_format"));
            payload.put("content_format", contentFormat);
            validateSourceMaterialOrThrow(sourceType, payload);
            payload = attachOperatingBrief(user, account, payload, "article.generate:" + task.getId());
            PayloadObject collectOutput = taskOutput(contentFormat, "collect_source", "", null, null);
            mergeJobOutput(task.getId(), "running", collectOutput, "写作素材已整理");
            ensureNotCanceled(task.getId());

            PayloadObject contentPlan = buildContentPlan(user, account, sourceType, payload, contentFormat);
            PayloadObject planOutput = taskOutput(contentFormat, "plan_outline", "", contentPlan, null);
            planOutput.putAll(agentStepPatch(task.getId(), "plan_outline", "先决定结构、模板槽位和起稿策略。", 0, maxHumanizeAttempts, ""));
            mergeJobOutput(task.getId(), "running", planOutput, "写作规划已准备好");
            ensureNotCanceled(task.getId());

            PayloadObject draftOutput = taskOutput(contentFormat, "generate_draft", "", contentPlan, null);
            draftOutput.putAll(agentStepPatch(task.getId(), "generate_draft", "调用正文模型生成正文；仅在生成后检测开启时执行全文降 AI。", 0, maxHumanizeAttempts, ""));
            mergeJobOutput(task.getId(), "running", draftOutput, "正在写正文");
            GeneratedContent generated = generateContent(user, account, sourceType, payload, contentFormat, contentPlan);
            mergePromptPackTraceIfPresent(task.getId(), payload);
            contentPlan = enrichContentPlanWithGeneratedSections(contentPlan, generated.body(), contentFormat, payload);
            DraftRefinementResult refinement = refineDraftBeforeQuality(
                    user,
                    account,
                    sourceType,
                    payload,
                    contentFormat,
                    contentPlan,
                    generated,
                    task.getId(),
                    runQualityCheck,
                    maxHumanizeAttempts
            );
            generated = refinement.generated();
            PayloadObject draftReview = toJsonObject(refinement.draftReview());
            ensureNotCanceled(task.getId());

            PayloadObject quality = evaluateGeneratedQuality(task.getId(), generated.body(), contentFormat, runQualityCheck, maxHumanizeAttempts, draftReview, refinement.humanizeAttempts());
            ensureNotCanceled(task.getId());

            GeneratedContent saveGenerated = new GeneratedContent(generated.title(), finalizeGeneratedBodyForSave(generated.body(), contentFormat, payload, account));
            SavedArticle saved = saveGeneratedArticle(user, account, sourceType, payload, contentFormat, saveGenerated, contentPlan, task.getId(), quality, runQualityCheck);
            recordArticleGenerationUsage(task, user, sourceType, payload, contentFormat, saveGenerated, saved, quality, refinement.humanizeAttempts(), runQualityCheck);
            PayloadObject output = taskOutput(contentFormat, "save_article", saveGenerated.body(), contentPlan, saved.articleId());
            output.put("contentItemId", saved.contentItemId());
            output.put("content_item_id", saved.contentItemId());
            output.put("draft_review", draftReview);
            output.put("draft_refined", refinement.draftRefined());
            applyQualityFields(output, quality, !runQualityCheck, maxHumanizeAttempts, draftReview, refinement.humanizeAttempts());
            PayloadObject inlineImages = scheduleInlineImagesIfNeeded(user, account, saved.articleId(), contentFormat, contentPlan, task.getId());
            if (inlineImages != null) {
                output.put("inline_images", inlineImages);
            }
            String retryReason = qualityRetryReasonFromOutput(output);
            output.putAll(agentStepPatch(
                    task.getId(),
                    "save_article",
                    saveArticleAgentReason(retryReason, refinement.humanizeAttempts()),
                    refinement.humanizeAttempts(),
                    maxHumanizeAttempts,
                    retryReason
            ));
            output.putAll(agentFinishPatch(output, refinement.humanizeAttempts(), maxHumanizeAttempts, retryReason));
            finishJob(task.getId(), "completed", output, completionMessage(inlineImages));
        } catch (TaskCanceledException ex) {
            finishJob(task.getId(), "canceled", currentOutput(task.getId()), "任务已取消");
        } catch (Exception ex) {
            PayloadObject output = currentOutput(task.getId());
            output.put("error", ContentPayloads.valueOrEmpty(ex.getMessage()));
            finishJob(task.getId(), "failed", output, "生成失败：" + ContentPayloads.valueOrEmpty(ex.getMessage()));
        }
    }

    /**
     * 输出文章生成任务的 NDJSON 事件流。
     *
     * @param taskId       任务 ID
     * @param outputStream 响应输出流
     * @throws IOException 输出失败时抛出
     */
    public void writeGenerationEvents(Long taskId, OutputStream outputStream) throws IOException {
        String lastText = "";
        String lastStatusSignature = "";
        writeNdjson(outputStream, acceptedEvent(taskId));
        while (true) {
            JobRefDTO task = jobApplicationService.findJobRef(taskId);
            if (task == null) {
                PayloadObject event = new PayloadObject();
                event.put("type", "error");
                event.put("task_id", taskId);
                event.put("message", "任务不存在或已失效。");
                writeNdjson(outputStream, event);
                return;
            }
            PayloadObject output = parsePayloadObject(task.getOutputJson());
            String partialContent = output.containsKey("partial_content") ? ContentPayloads.valueOrEmpty(output.get("partial_content")) : null;
            if (partialContent != null && !partialContent.equals(lastText)) {
                if (partialContent.startsWith(lastText)) {
                    String delta = partialContent.substring(lastText.length());
                    if (!delta.isBlank()) {
                        writeNdjson(outputStream, deltaEvent(taskId, output, partialContent, delta));
                    }
                } else {
                    writeNdjson(outputStream, replaceEvent(taskId, output, partialContent));
                }
                lastText = partialContent;
            }

            String signature = statusSignature(task, output);
            if (!signature.equals(lastStatusSignature)) {
                lastStatusSignature = signature;
                writeNdjson(outputStream, statusEvent(task, output));
            }

            String status = ContentPayloads.text(task.getStatus());
            if ("completed".equals(status)) {
                writeNdjson(outputStream, completeEvent(task, output, lastText));
                return;
            }
            if ("failed".equals(status) || "canceled".equals(status)) {
                writeNdjson(outputStream, errorEvent(task));
                return;
            }
            sleepBeforeNextEvent();
        }
    }

    /**
     * 构造任务提交成功事件。
     *
     * @param taskId 任务 ID
     * @return 事件对象
     */
    private PayloadObject acceptedEvent(Long taskId) {
        PayloadObject event = new PayloadObject();
        event.put("type", "accepted");
        event.put("task_id", taskId);
        event.put("status", "queued");
        event.put("stage", "queued");
        event.put("message", "正在准备写作素材。");
        return event;
    }

    /**
     * 构造增量正文事件。
     *
     * @param taskId         任务 ID
     * @param output         任务输出
     * @param partialContent 当前完整正文
     * @param delta          新增正文
     * @return 事件对象
     */
    private PayloadObject deltaEvent(Long taskId, PayloadObject output, String partialContent, String delta) {
        PayloadObject event = new PayloadObject();
        event.put("type", "delta");
        event.put("task_id", taskId);
        event.put("delta", delta);
        event.put("content", partialContent);
        event.put("content_format", blankDefault(output.get("content_format"), "markdown"));
        event.put("stage", ContentPayloads.valueOrEmpty(output.get("stage")));
        event.put("char_count", partialContent.length());
        return event;
    }

    /**
     * 构造全文替换事件。
     *
     * @param taskId         任务 ID
     * @param output         任务输出
     * @param partialContent 当前完整正文
     * @return 事件对象
     */
    private PayloadObject replaceEvent(Long taskId, PayloadObject output, String partialContent) {
        PayloadObject event = new PayloadObject();
        event.put("type", "replace");
        event.put("task_id", taskId);
        event.put("content", partialContent);
        event.put("content_format", blankDefault(output.get("content_format"), "markdown"));
        event.put("stage", ContentPayloads.valueOrEmpty(output.get("stage")));
        event.put("char_count", partialContent.length());
        return event;
    }

    /**
     * 构造任务状态事件。
     *
     * @param task   任务实体
     * @param output 任务输出
     * @return 事件对象
     */
    private PayloadObject statusEvent(JobRefDTO task, PayloadObject output) {
        PayloadObject event = new PayloadObject();
        event.put("type", "status");
        event.put("task_id", task.getId());
        event.put("status", ContentPayloads.valueOrEmpty(task.getStatus()));
        event.put("stage", ContentPayloads.valueOrEmpty(output.get("stage")));
        event.put("message", ContentPayloads.valueOrEmpty(task.getMessage()));
        Long contentItemId = contentItemIdForGenerationEvent(task, output);
        if (contentItemId != null) {
            event.put("contentItemId", contentItemId);
        }
        if (output.get("inline_images") != null) {
            event.put("inline_images", output.get("inline_images"));
        }
        if (output.get("content_plan") != null) {
            event.put("content_plan", output.get("content_plan"));
        }
        return event;
    }

    /**
     * 构造任务完成事件。
     *
     * @param task     任务实体
     * @param output   任务输出
     * @param lastText 最后输出正文
     * @return 事件对象
     */
    private PayloadObject completeEvent(JobRefDTO task, PayloadObject output, String lastText) {
        TbArticle article = task.getArticleId() == null ? null : articleMapper.selectById(task.getArticleId());
        PayloadObject sourcePayload = article == null ? new PayloadObject() : parsePayloadObject(article.getSourcePayloadJson());
        PayloadObject quality = article == null ? new PayloadObject() : parsePayloadObject(article.getQualityJson());
        String contentFormat = blankDefault(sourcePayload.get("content_format"), blankDefault(output.get("content_format"), "markdown"));
        String finalContent = article == null ? lastText : articleSourceContent(article, contentFormat);
        Long contentItemId = contentItemIdForGenerationEvent(task, output);

        PayloadObject event = new PayloadObject();
        event.put("type", "complete");
        event.put("task_id", task.getId());
        event.put("status", "completed");
        event.put("message", ContentPayloads.blankDefault(task.getMessage(), "草稿已生成"));
        event.put("contentItemId", contentItemId);
        event.put("title", article == null ? "" : ContentPayloads.valueOrEmpty(article.getTitle()));
        event.put("content_format", contentFormat);
        event.put("content", finalContent);
        event.put("char_count", finalContent.length());
        event.put("quality_label", blankDefault(output.get("quality_label"), ContentPayloads.valueOrEmpty(quality.get("label"))));
        event.put("composite_score", output.get("composite_score") == null ? quality.get("composite_score") : output.get("composite_score"));
        event.put("quality_sections", output.get("quality_sections") == null ? nullToArray(quality.array("sections")) : output.get("quality_sections"));
        event.put("quality_paragraphs", output.get("quality_paragraphs") == null ? nullToArray(quality.array("paragraphs")) : output.get("quality_paragraphs"));
        event.put("quality_distribution", output.get("quality_distribution") == null ? new PayloadObject() : output.get("quality_distribution"));
        event.put("quality_humanizer", output.get("quality_humanizer") == null ? new PayloadObject() : output.get("quality_humanizer"));
        event.put("content_plan", output.get("content_plan") == null ? sourcePayload.getOrDefault("content_plan", new PayloadObject()) : output.get("content_plan"));
        event.put("inline_images", output.get("inline_images") == null ? new PayloadObject() : output.get("inline_images"));
        return event;
    }

    /**
     * 构造任务错误事件。
     *
     * @param task 任务实体
     * @return 事件对象
     */
    private PayloadObject errorEvent(JobRefDTO task) {
        PayloadObject event = new PayloadObject();
        event.put("type", "error");
        event.put("task_id", task.getId());
        event.put("status", ContentPayloads.valueOrEmpty(task.getStatus()));
        event.put("message", ContentPayloads.blankDefault(task.getMessage(), "生成已停止"));
        return event;
    }

    /**
     * 构造任务状态签名。
     *
     * @param task   任务实体
     * @param output 任务输出
     * @return 状态签名
     */
    private String statusSignature(JobRefDTO task, PayloadObject output) {
        return String.join("|",
                ContentPayloads.valueOrEmpty(task.getStatus()),
                ContentPayloads.valueOrEmpty(output.get("stage")),
                ContentPayloads.valueOrEmpty(task.getMessage()),
                String.valueOf(task.getArticleId()),
                ContentPayloads.toJsonString(output.getOrDefault("content_plan", new PayloadObject()))
        );
    }

    /**
     * 构造文章生成负载。
     *
     * @param formFields 表单字段
     * @param file       上传文件
     * @return 任务负载
     * @throws IOException 文件保存失败时抛出
     */
    private PayloadObject buildGenerationPayload(Map<String, String> formFields, MultipartFile file) throws IOException {
        PayloadObject payload = new PayloadObject();
        payload.put("hotspot_id", field(formFields, "hotspot_id").strip());
        payload.put("custom_title", field(formFields, "custom_title").strip());
        payload.put("hotspot_title", field(formFields, "hotspot_title").strip());
        payload.put("hotspot_source", field(formFields, "hotspot_source").strip());
        payload.put("hotspot_url", field(formFields, "hotspot_url").strip());
        payload.put("hotspot_summary", field(formFields, "hotspot_summary").strip());
        payload.put("hotspot_published_at", field(formFields, "hotspot_published_at").strip());
        payload.put("hotspot_tags", splitList(field(formFields, "hotspot_tags"), "[,，/|]"));
        payload.put("hotspot_item_id", field(formFields, "hotspot_item_id").strip());
        payload.put("hotspot_topic_id", field(formFields, "hotspot_topic_id").strip());
        payload.put("expansion_id", field(formFields, "expansion_id").strip());
        payload.put("expansion_item_id", field(formFields, "expansion_item_id").strip());
        payload.put("content_form", field(formFields, "content_form").strip());
        payload.put("core_viewpoint", field(formFields, "core_viewpoint").strip());
        payload.put("outline", textArrayField(formFields, "outline"));
        payload.put("reference_links", textArrayField(formFields, "reference_links"));
        payload.put("risk_tips", textArrayField(formFields, "risk_tips"));
        payload.put("target_account_id", field(formFields, "target_account_id").strip());
        payload.put("target_platform_key", field(formFields, "target_platform_key").strip());
        payload.put("source_url", field(formFields, "source_url").strip());
        payload.put("source_excerpt_manual", field(formFields, "source_excerpt_manual").strip());
        payload.put("theme_name", blankDefault(field(formFields, "theme_name"), DEFAULT_THEME_NAME));
        payload.put("template_kind", field(formFields, "template_kind").strip());
        payload.put("template_key", field(formFields, "template_key").strip());
        payload.put("template_scope", blankDefault(field(formFields, "template_scope"), DEFAULT_TEMPLATE_SCOPE));
        payload.put("template_label", field(formFields, "template_label").strip());
        payload.put("content_format", blankDefault(field(formFields, "content_format"), DEFAULT_CONTENT_FORMAT));
        payload.put("word_count_range", blankDefault(field(formFields, "word_count_range"), DEFAULT_WORD_COUNT_RANGE));
        payload.put("run_quality_check", field(formFields, "run_quality_check").strip());
        payload.put("follow_enabled", field(formFields, "follow_enabled").strip());
        payload.put("risk_mode", field(formFields, "risk_mode").strip());
        payload.put("follow_text", field(formFields, "follow_text").strip());
        payload.put("risk_text", field(formFields, "risk_text").strip());
        payload.put("keywords", splitList(field(formFields, "keywords"), ","));
        if (file != null && !file.isEmpty() && !ContentPayloads.valueOrEmpty(file.getOriginalFilename()).isBlank()) {
            String originalName = ContentPayloads.valueOrEmpty(file.getOriginalFilename());
            payload.put("file_name", originalName);
            try (var stream = file.getInputStream()) {
                payload.put("file_sha256", DigestUtil.sha256Hex(stream));
            }
            payload.put("source_excerpt", readUploadExcerpt(file, SOURCE_TEXT_READ_LIMIT));
            payload.put("title", blankDefault(payload.get("custom_title"), originalName));
        }
        return payload;
    }

    /**
     * 调用正文模型生成内容。
     *
     * @param user          当前用户
     * @param account       当前账号
     * @param sourceType    来源类型
     * @param payload       生成负载
     * @param contentFormat 正文格式
     * @param contentPlan   内容规划
     * @return 生成结果
     */
    private GeneratedContent generateContent(UserRefDTO user, PlatformAccountShellDTO account, String sourceType, PayloadObject payload, String contentFormat, PayloadObject contentPlan) {
        String seedTitle = seedTitle(sourceType, payload);
        if (useStructuredSlotContent(payload, contentFormat)) {
            GeneratedContent structured = generateStructuredHtmlSlotContent(user, account, sourceType, payload, contentPlan, seedTitle);
            if (structured == null) {
                throw new BusinessException(Code.ARTICLE_MODEL_OUTPUT_INVALID);
            }
            return structured;
        }
        String systemPrompt = generationSystemPrompt(sourceType, contentFormat, titleLock(sourceType, payload), payload);
        String prompt = generationPrompt(account, sourceType, payload, seedTitle, contentFormat, contentPlan);
        String sourceBlock = clipPreserveEdges(writerSourcePacket(sourceType, payload, contentPlan, sourcePacket(sourceType, payload)), 11000);
        payload.put("prompt_pack_trace", promptPackTrace(contentFormat, sourceType, payload, systemPrompt, prompt, sourceBlock, ""));
        String generated = textModelRuntimeService.invokeText(
                user,
                TextModelRuntimeService.ROLE_EXECUTOR,
                systemPrompt,
                prompt,
                0.85,
                maxTokensForWordCount(payload.get("word_count_range"), contentFormat),
                240
        );
        raiseIfModelRefusal(generated);
        String body = cleanGeneratedBody(generated, contentFormat);
        raiseIfModelRefusal(body);
        String title = extractGeneratedTitle(body, contentFormat, seedTitle);
        if ("html".equals(contentFormat)) {
            body = stripLeadingHtmlTitle(body, title);
        } else {
            body = stripLeadingMarkdownTitle(body, title);
        }
        validateGeneratedContent(body, contentFormat);
        return new GeneratedContent(title, body.strip());
    }

    private PayloadObject attachOperatingBrief(UserRefDTO user, PlatformAccountShellDTO account, PayloadObject payload, String snapshotReason) {
        PayloadObject next = payload == null ? new PayloadObject() : payload;
        if (next.get("operatingBriefSnapshotId") != null || next.get("operating_brief_snapshot_id") != null) {
            return next;
        }
        if (user == null || user.userId() == null || account == null || account.getId() == null) {
            return next;
        }
        WorkspaceShellDTO workspace = workspaceApplicationService.ensureDefaultWorkspaceShell(user.userId(), user.name());
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(workspace.id())
                .operatorUserId(user.userId())
                .requestSource("articleGeneration")
                .activePlatformAccountId(account.getId())
                .activePlatformKey(account.getPlatformKey())
                .traceId(UUID.randomUUID().toString())
                .build();
        OperatingBriefSnapshotRefDTO snapshot = operatingBriefApplicationService.createSnapshotRefForContext(context, snapshotReason);
        if (snapshot == null) {
            return next;
        }
        next.put("operatingBriefSnapshotId", snapshot.operatingBriefSnapshotId());
        next.put("operating_brief_snapshot_id", snapshot.operatingBriefSnapshotId());
        next.put("operatingBrief", PayloadObject.parse(snapshot.briefJson()));
        next.put("operating_brief_prompt", operatingBriefApplicationService.briefPromptText(snapshot, 1800));
        return next;
    }

    /**
     * 使用结构化槽位方式生成 HTML 正文。
     *
     * @param user        当前用户
     * @param account     当前账号
     * @param sourceType  来源类型
     * @param payload     生成负载
     * @param contentPlan 内容规划
     * @param seedTitle   默认标题
     * @return 生成结果；模型返回不合格时返回 null
     */
    private GeneratedContent generateStructuredHtmlSlotContent(UserRefDTO user, PlatformAccountShellDTO account, String sourceType, PayloadObject payload, PayloadObject contentPlan, String seedTitle) {
        String systemPrompt = structuredSlotSystemPrompt(sourceType, titleLock(sourceType, payload));
        String userPrompt = structuredSlotContentPrompt(account, sourceType, payload, contentPlan, seedTitle);
        String sourceBlock = clipPreserveEdges(writerSourcePacket(sourceType, payload, contentPlan, sourcePacket(sourceType, payload)), 9800);
        PayloadObject trace = promptPackTrace("html", sourceType, payload, systemPrompt, userPrompt, sourceBlock, "slot_content");
        PayloadObject slotPlanTrace = contentPlan == null ? null : contentPlan.object("_prompt_pack_trace");
        if (slotPlanTrace != null && !slotPlanTrace.isEmpty()) {
            trace.put("slot_plan_trace", slotPlanTrace);
        }
        payload.put("prompt_pack_trace", trace);
        String raw = textModelRuntimeService.invokeText(
                user,
                TextModelRuntimeService.ROLE_EXECUTOR,
                systemPrompt,
                userPrompt,
                0.25,
                maxTokensForWordCount(payload.get("word_count_range"), "html"),
                240
        );
        PayloadObject parsed = parseModelJsonObject(raw);
        PayloadObject normalized = normalizeStructuredSlotContent(parsed, contentPlan, titleLock(sourceType, payload).isBlank() ? seedTitle : firstNotBlank(payload.get("custom_title"), payload.get("title"), seedTitle));
        if (normalized == null) {
            return null;
        }
        GeneratedContent rendered = buildSemanticHtmlFromSlotContent(normalized, payload);
        raiseIfModelRefusal(rendered.body());
        String body = cleanGeneratedBody(rendered.body(), "html");
        raiseIfModelRefusal(body);
        String title = extractGeneratedTitle(body, "html", rendered.title());
        body = stripLeadingHtmlTitle(body, title);
        validateGeneratedContent(body, "html");
        validateStructuredHtmlAnchors(body, normalized);
        return new GeneratedContent(title, body.strip());
    }

    /**
     * 构造结构化槽位模型系统提示词。
     *
     * @param sourceType 来源类型
     * @param titleLock  标题锁定要求
     * @return 系统提示词
     */
    private String structuredSlotSystemPrompt(String sourceType, String titleLock) {
        return """
                你是严谨的 JSON 内容填槽器。只返回 JSON。

                JSON 内容填槽协议：
                - 你要直接写最终正文内容，再放进 JSON 槽位；不要把关键判断和正文质感留给后续改写。
                - 槽位顺序不是八股结构，每节写法要按内容差异变化。
                - 结构规划里的 heading 是内部标签，不是必须照抄的正文标题；写最终 heading 时必须按正文语气重新拟定。
                - lead_paragraphs 必须是真实开场正文，先用具体信息交代最小背景；不要让文章一开头就是悬空判断、小标题、加粗导语或引用块。
                - paragraphs 必须是成稿自然段，不要继承参考材料的一句话一段排版；每个主体 paragraph 通常承载 2-4 句和一个完整逻辑。
                - 标点按语境选择：轻承接或自然停顿可用逗号，解释说明可用冒号；破折号只用于必要插入、语义突转或引语语气，不要把普通承接批量写成“—/——”。
                - 模板组件只在内容需要时使用；优先服从第一阶段 component_plan 里的 component_id、component_type 和插入位置，没有真实内容需求就不要额外新增结构组件。

                低 AI 写作底线：
                %s

                素材入口规则：
                %s

                标题锁定：
                %s

                JSON 输出协议：
                - 只返回一个合法 JSON 对象，不输出 HTML、Markdown、代码块、解释或检查过程。
                """.formatted(
                lowAiRulesBlock(),
                sourceRules(sourceType),
                clipText(titleLock, 520)
        ).strip();
    }

    /**
     * 在质量检查前处理首稿正文，并输出客户端可见的最终正文流。
     *
     * @param user            当前用户
     * @param account         当前账号
     * @param sourceType      来源类型
     * @param payload         生成负载
     * @param contentFormat   正文格式
     * @param contentPlan     内容规划
     * @param generated       首稿内容
     * @param taskId          任务 ID
     * @param runQualityCheck 是否执行质量检查
     * @return 草稿处理结果
     */
    private DraftRefinementResult refineDraftBeforeQuality(UserRefDTO user, PlatformAccountShellDTO account, String sourceType, PayloadObject payload, String contentFormat, PayloadObject contentPlan, GeneratedContent generated, Long taskId, boolean runQualityCheck, int maxHumanizeAttempts) {
        PayloadObject draftReview;
        GeneratedContent finalGenerated;
        String finalStage;
        String finalMessage;
        String outputMessage;
        int humanizeAttempts = 0;
        if (runQualityCheck) {
            draftReview = draftRefinementReview(postDraftReducePayload(payload, contentFormat), generated.body(), contentFormat);
            draftReview.put("raw_title", generated.title());
            draftReview.put("raw_char_count", ContentPayloads.valueOrEmpty(generated.body()).length());
            PayloadObject stageOutput = new PayloadObject();
            stageOutput.put("stage", "post_draft_reduce_ai");
            stageOutput.put("partial_char_count", ContentPayloads.valueOrEmpty(generated.body()).length());
            stageOutput.put("content_format", contentFormat);
            mergeJobOutput(taskId, "running", stageOutput, "初稿已完成，正在参考案例库全文降 AI");
            ensureNotCanceled(taskId);
            try {
                finalGenerated = applyPostDraftAiReduction(user, account, sourceType, payload, generated, contentFormat, contentPlan, draftReview);
                draftReview.put("auto_post_draft_reduce_ai", true);
                draftReview.put("auto_post_draft_reduce_ai_failed", false);
            } catch (Exception ex) {
                finalGenerated = new GeneratedContent(generated.title(), finalizeDraftBody(generated.body(), contentFormat, contentPlan));
                draftReview = draftRefinementReview(payload, generated.body(), contentFormat);
                draftReview.put("raw_title", generated.title());
                draftReview.put("raw_char_count", ContentPayloads.valueOrEmpty(generated.body()).length());
                draftReview.put("auto_post_draft_reduce_ai", true);
                draftReview.put("auto_post_draft_reduce_ai_failed", true);
                draftReview.put("auto_post_draft_reduce_ai_error", clipText(ContentPayloads.valueOrEmpty(ex.getMessage()), 500));
                PayloadObject failureOutput = new PayloadObject();
                failureOutput.put("stage", "post_draft_reduce_ai");
                failureOutput.put("partial_char_count", ContentPayloads.valueOrEmpty(finalGenerated.body()).length());
                failureOutput.put("content_format", contentFormat);
                mergeJobOutput(taskId, "running", failureOutput, "全文降 AI 未拿到可用结果，保留首稿继续保存");
            }
            finalStage = "post_draft_reduce_ai";
            finalMessage = "正在输出降 AI 后正文";
            outputMessage = "降 AI 后正文已输出";
        } else {
            draftReview = draftRefinementReview(payload, generated.body(), contentFormat);
            draftReview.put("raw_title", generated.title());
            draftReview.put("raw_char_count", ContentPayloads.valueOrEmpty(generated.body()).length());
            finalGenerated = new GeneratedContent(generated.title(), finalizeDraftBody(generated.body(), contentFormat, contentPlan));
            draftReview.put("auto_post_draft_reduce_ai", false);
            draftReview.put("auto_post_draft_reduce_ai_skipped", true);
            finalStage = "generate_draft";
            finalMessage = "正在输出生成正文";
            outputMessage = "正文已输出";
        }

        boolean draftRefined = (Boolean.TRUE.equals(draftReview.booleanObject("auto_post_draft_reduce_ai"))
                && !Boolean.TRUE.equals(draftReview.booleanObject("auto_post_draft_reduce_ai_failed")));
        emitFinalContent(taskId, finalGenerated.body(), contentFormat, finalStage, finalMessage, contentPlan);
        PayloadObject patch = new PayloadObject();
        patch.put("draft_review", draftReview);
        patch.put("draft_refined", draftRefined);
        mergeJobOutput(taskId, "running", patch, outputMessage);
        return new DraftRefinementResult(finalGenerated, toJsonNode(draftReview), draftRefined, humanizeAttempts);
    }

    /**
     * 读取 HTML 标签属性值。
     *
     * @param tag      HTML 开始标签
     * @param attrName 属性名
     * @return 属性值；不存在时返回空字符串
     */
    private String htmlAttribute(String tag, String attrName) {
        String source = ContentPayloads.valueOrEmpty(tag);
        String name = ContentPayloads.valueOrEmpty(attrName);
        if (source.isBlank() || name.isBlank()) {
            return "";
        }
        Matcher matcher = Pattern.compile("(?is)\\b" + Pattern.quote(name) + "\\s*=\\s*([\"'])(.*?)\\1").matcher(source);
        return matcher.find() ? decodeHtmlEntities(matcher.group(2)) : "";
    }

    /**
     * 调用正文模型执行质检前全文降 AI。
     *
     * @param user          当前用户
     * @param account       当前账号
     * @param sourceType    来源类型
     * @param payload       生成负载
     * @param generated     首稿内容
     * @param contentFormat 正文格式
     * @param contentPlan   内容规划
     * @param draftReview   草稿审阅结果
     * @return 修订后的正文
     */
    private GeneratedContent applyPostDraftAiReduction(UserRefDTO user, PlatformAccountShellDTO account, String sourceType, PayloadObject payload, GeneratedContent generated, String contentFormat, PayloadObject contentPlan, PayloadObject draftReview) {
        PayloadObject rewritePayload = postDraftReducePayload(payload, contentFormat);
        String raw = textModelRuntimeService.invokeText(
                user,
                TextModelRuntimeService.ROLE_EXECUTOR,
                postDraftReductionSystemPrompt(contentFormat),
                postDraftReductionPrompt(account, sourceType, rewritePayload, generated.title(), generated.body(), contentFormat, draftReview),
                0.35,
                maxTokensForWordCount(payload.get("word_count_range"), contentFormat),
                240
        );
        raiseIfModelRefusal(raw);
        String body = cleanGeneratedBody(raw, contentFormat);
        raiseIfModelRefusal(body);
        String title = extractGeneratedTitle(body, contentFormat, generated.title());
        body = "html".equals(contentFormat) ? stripLeadingHtmlTitle(body, title) : stripLeadingMarkdownTitle(body, title);
        body = finalizeDraftBody(body, contentFormat, contentPlan);
        validateGeneratedContent(body, contentFormat);
        applyDraftReviewResult(draftReview, generated.body(), body, generated.title(), title, contentFormat);
        return new GeneratedContent(title, body.strip());
    }

    /**
     * 构造质检前全文降 AI 使用的负载快照。
     *
     * @param payload       原始生成负载
     * @param contentFormat 正文格式
     * @return 降 AI 负载
     */
    private PayloadObject postDraftReducePayload(PayloadObject payload, String contentFormat) {
        PayloadObject rewritePayload = payload == null ? new PayloadObject() : new PayloadObject(payload);
        rewritePayload.put("content_format", contentFormat);
        rewritePayload.put("force_humanize_rewrite", true);
        rewritePayload.put("manual_humanize_rewrite", true);
        rewritePayload.put("reduce_ai_rate", true);
        rewritePayload.put("reduce_ai_prompt_only_pipeline", true);
        rewritePayload.put("reduce_ai_strength", "standard");
        rewritePayload.put("reduce_ai_tier", "standard");
        rewritePayload.put("reduce_ai_target", "full_text");
        rewritePayload.put("ai_taste_mode", "deep");
        rewritePayload.put("reduce_ai_mode", "post_draft_auto");
        rewritePayload.put("reduce_ai_allow_second_pass", false);
        rewritePayload.put("reduce_ai_source", "post_draft_auto");
        rewritePayload.put("disable_reduce_ai_p_verification", true);
        rewritePayload.put("reduce_ai_p_repair_rounds", 0);
        return rewritePayload;
    }

    /**
     * 构造全文降 AI 系统提示词。
     *
     * @param contentFormat 正文格式
     * @return 系统提示词
     */
    private String postDraftReductionSystemPrompt(String contentFormat) {
        String output = "html".equals(contentFormat)
                ? "只返回修订后的公众号正文 HTML 片段，不输出 html/body/head/doctype，不输出解释。"
                : "只返回修订后的公众号正文 Markdown，不输出标题、解释、修改说明或代码块。";
        return """
                你是公众号成稿编辑，负责在事实、主题、结构和信息密度不漂移的前提下，降低正文里的 AI 痕迹。
                你的任务是直接交付可发布正文，不是输出修改建议。

                工作边界：
                - 保留事实、数字、对象、因果边界和主要段落顺序。
                - 压掉模板连接词、总结腔、宣传腔、空泛升格、模糊归因和过齐段落节奏。
                - 不编新增案例、采访、朋友经历、后台私信、公司内部信息或素材外结论。
                - 不把正文改短成摘要，也不要为了降 AI 大幅扩写。
                - 标点按语义选择，不能靠连续短段或批量破折号制造真人感。

                输出要求：
                %s
                """.formatted(output).strip();
    }

    /**
     * 构造全文降 AI 用户提示词。
     *
     * @param account       当前账号
     * @param sourceType    来源类型
     * @param payload       降 AI 负载
     * @param title         文章标题
     * @param body          待修订正文
     * @param contentFormat 正文格式
     * @param draftReview   草稿审阅结果
     * @return 用户提示词
     */
    private String postDraftReductionPrompt(PlatformAccountShellDTO account, String sourceType, PayloadObject payload, String title, String body, String contentFormat, PayloadObject draftReview) {
        String sourcePacket = sourcePacket(sourceType, payload);
        return """
                账号与主题：
                - 当前公众号：%s
                - 写作人格：%s
                - 目标读者：%s
                - 文章标题：%s
                - 正文格式：%s

                素材边界：
                %s

                本轮审阅信号：
                %s

                降 AI 写作规则：
                %s

                案例库修订参照：
                %s

                待修订正文：
                %s

                修订要求：
                - 直接输出修订后的完整正文。
                - 保留正文里的事实锚点、章节任务、表格/引用/卡片语义和正文配图占位属性。
                - HTML 正文必须保留可发布语义标签；Markdown 正文不要输出 H1。
                - 不输出“已修改”“修改说明”“建议”“检查结果”等正文外内容。
                """.formatted(
                accountName(account),
                accountText(account == null ? null : account.getWritingPersona()),
                blankDefault(account == null ? null : account.getAudience(), "行业关注者"),
                ContentPayloads.valueOrEmpty(title),
                contentFormat,
                clipPreserveEdges(sourcePacket, 4200),
                ContentPayloads.toJsonString(draftReview),
                lowAiRulesBlock(),
                writingCasebookReference(),
                clipPreserveEdges(body, 16000)
        ).strip();
    }

    /**
     * 构造草稿审阅结果。
     *
     * @param payload       生成负载
     * @param sourceContent 正文内容
     * @param contentFormat 正文格式
     * @return 草稿审阅结果
     */
    private PayloadObject draftRefinementReview(PayloadObject payload, String sourceContent, String contentFormat) {
        String normalizedFormat = "html".equals(contentFormat) ? "html" : "markdown";
        String reviewText = reviewText(sourceContent, normalizedFormat);
        PayloadObject quality = reviewText.isBlank() ? new PayloadObject() : toJsonObject(articleQualityService.evaluateQuality(reviewText, "markdown"));
        double score = doubleValue(quality.get("composite_score"), 0.0);
        PayloadObject structure = paragraphStructure(reviewText);
        PayloadArray formulaicHits = matchedPhrases(reviewText, AI_SKELETON_PHRASES, 5);
        PayloadObject humanizerHits = humanizerHits(reviewText);
        boolean forceHumanize = truthy(payload == null ? null : payload.get("force_humanize_rewrite"));
        boolean formulaic = !formulaicHits.isEmpty();
        boolean fragmented = intValue(structure.get("very_short_paragraph_count"), 0) >= 2
                || doubleValue(structure.get("short_ratio"), 0.0) >= 0.35
                || intValue(structure.get("paragraph_count"), 0) > intValue(structure.get("expected_paragraphs"), 0) + 4;
        boolean listLike = hasStiffListStructure(reviewText);
        boolean shouldHumanize = forceHumanize;

        PayloadArray reasons = new PayloadArray();
        if (forceHumanize) {
            reasons.add("用户手动触发人味修订");
        } else {
            reasons.add("已关闭自动真人化改写");
        }
        if (fragmented) {
            reasons.add("检测到段落偏碎");
        }
        if (listLike) {
            reasons.add("检测到列表腔");
        }
        if (formulaic) {
            reasons.add("检测到模型连接词/骨架句：" + joinArray(formulaicHits));
        }

        PayloadObject review = new PayloadObject();
        review.put("content_format", normalizedFormat);
        review.put("markdown_char_count", reviewText.length());
        review.put("quality_score", score);
        review.put("should_humanize", shouldHumanize);
        review.put("auto_humanize_enabled", false);
        review.put("has_formulaic_skeleton", formulaic);
        review.put("has_fragmented_paragraphs", fragmented);
        review.put("has_stiff_list_structure", listLike);
        review.put("paragraph_structure", structure);
        review.put("formulaic_hits", formulaicHits);
        review.put("humanizer_hits", humanizerHits);
        review.put("reasons", reasons);
        review.put("summary", joinArray(limitArray(reasons, 3)));
        review.put("reduce_ai_tier", "standard");
        review.put("reduce_ai_tier_label", "标准");
        if (truthy(payload == null ? null : payload.get("reduce_ai_prompt_only_pipeline"))) {
            review.putNull("quality_score");
            review.put("local_ai_judgement_skipped", true);
            review.put("formulaic_hits", new PayloadArray());
            review.put("humanizer_hits", new PayloadObject());
            review.put("has_formulaic_skeleton", false);
            review.put("has_stiff_list_structure", false);
            review.put("summary", "用户手动触发标准修；本地 AI 味评分已跳过。");
        }
        return review;
    }

    /**
     * 回写全文降 AI 的审阅结果字段。
     *
     * @param draftReview   草稿审阅结果
     * @param beforeBody    修订前正文
     * @param afterBody     修订后正文
     * @param beforeTitle   修订前标题
     * @param afterTitle    修订后标题
     * @param contentFormat 正文格式
     */
    private void applyDraftReviewResult(PayloadObject draftReview, String beforeBody, String afterBody, String beforeTitle, String afterTitle, String contentFormat) {
        String beforeText = reviewText(beforeBody, contentFormat);
        String afterText = reviewText(afterBody, contentFormat);
        PayloadObject lengthGuard = lengthGuard(beforeText, afterText);
        boolean changed = !ContentPayloads.valueOrEmpty(beforeBody).equals(ContentPayloads.valueOrEmpty(afterBody))
                || !ContentPayloads.valueOrEmpty(beforeTitle).equals(ContentPayloads.valueOrEmpty(afterTitle));
        draftReview.put("changed", changed);
        draftReview.put("change_ratio", textChangeRatio(beforeText, afterText));
        draftReview.put("original_char_count", visibleCharCount(beforeText));
        draftReview.put("final_char_count", visibleCharCount(afterText));
        draftReview.put("length_guard", lengthGuard);
        if (Boolean.TRUE.equals(draftReview.booleanObject("should_humanize"))
                && doubleValue(draftReview.get("change_ratio"), 0.0) > 0) {
            draftReview.put("applied_mode", "humanized");
        } else if (changed) {
            draftReview.put("applied_mode", "cleanup_only");
        } else {
            draftReview.put("applied_mode", "finalized");
        }
    }

    /**
     * 对最终正文做格式收尾处理。
     *
     * @param body          正文内容
     * @param contentFormat 正文格式
     * @param contentPlan   内容规划
     * @return 收尾后的正文
     */
    private String finalizeDraftBody(String body, String contentFormat, PayloadObject contentPlan) {
        String value = ContentPayloads.valueOrEmpty(body).strip();
        if ("html".equals(contentFormat)) {
            String finalized = articleMediaService.applyInlineImagePlaceholders(value, articleContentPlanSnapshot(contentPlan));
            return annotateHtmlPlanAnchors(finalized, contentPlan).strip();
        }
        return value;
    }

    /**
     * 生成保存形态正文，追加账号标准文末并清理模型手写文末。
     *
     * @param body          正文内容
     * @param contentFormat 正文格式
     * @param payload       生成负载
     * @param account       当前账号
     * @return 保存形态正文
     */
    private String finalizeGeneratedBodyForSave(String body, String contentFormat, PayloadObject payload, PlatformAccountShellDTO account) {
        String value = ContentPayloads.valueOrEmpty(body).strip();
        AccountTailConfig config = resolveAccountTailConfig(payload, account);
        String title = payloadPrimaryTitle(payload);
        if ("html".equals(contentFormat)) {
            String cleaned = cleanGeneratedBody(value, "html");
            cleaned = stripExistingStandardTailHtml(cleaned);
            cleaned = stripLeadingHtmlTitle(cleaned, title);
            cleaned = stripDisabledTailBlocksHtml(cleaned, config);
            String tailHtml = standardTailSectionHtml(config);
            return ensureOpeningParagraphBeforeFirstHeading(String.join("\n", List.of(cleaned, tailHtml)).strip());
        }
        String cleaned = cleanGeneratedBody(value, "markdown");
        cleaned = stripLeadingMarkdownTitle(cleaned, title);
        cleaned = stripExistingStandardTailMarkdown(cleaned, payload, account);
        cleaned = stripDisabledTailCtaMarkdown(cleaned, config);
        String tailMarkdown = standardTailMarkdown(config);
        return String.join("\n\n", List.of(cleaned, tailMarkdown)).strip();
    }

    /**
     * 读取保存前去重使用的主标题。
     *
     * @param payload 生成负载
     * @return 主标题；没有可用标题时返回空字符串
     */
    private String payloadPrimaryTitle(PayloadObject payload) {
        if (payload == null) {
            return "";
        }
        for (String key : List.of("editor_default_title", "generated_title", "custom_title", "title", "hotspot_title")) {
            String value = ContentPayloads.valueOrEmpty(payload.get(key)).strip();
            if (!value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    /**
     * 移除 HTML 正文里已经存在的标准文末或模型手写文末。
     *
     * @param html HTML 正文
     * @return 清理后的 HTML
     */
    private String stripExistingStandardTailHtml(String html) {
        String current = Pattern.compile("(?is)<(p|section|div)\\b(?=[^>]*\\bdata-standard-tail\\s*=\\s*([\"'])1\\2)[^>]*>.*?</\\1>")
                .matcher(ContentPayloads.valueOrEmpty(html))
                .replaceAll("");
        return Pattern.compile("(?is)<(p|section|div)\\b[^>]*>.*?</\\1>")
                .matcher(current)
                .replaceAll(matchResult -> isExistingStandardTailText(htmlText(matchResult.group())) ? "" : matchResult.group())
                .strip();
    }

    /**
     * 移除配置关闭时模型写在尾部的关注或风险提示。
     *
     * @param html   HTML 正文
     * @param config 文末配置
     * @return 清理后的 HTML
     */
    private String stripDisabledTailBlocksHtml(String html, AccountTailConfig config) {
        String current = ContentPayloads.valueOrEmpty(html).strip();
        while (!current.isBlank()) {
            List<HtmlTopLevelNode> nodes = htmlTopLevelContentNodes(current);
            if (nodes.isEmpty()) {
                break;
            }
            HtmlTopLevelNode last = nodes.get(nodes.size() - 1);
            String text = htmlText(last.html()).strip();
            boolean emptyRemovable = text.isBlank() && !Pattern.compile("(?is)<(?:img|table|pre|svg)\\b").matcher(last.html()).find();
            boolean disabledFollow = !config.followEnabled() && looksLikeFollowCtaText(text);
            boolean disabledRisk = !config.riskEnabled() && (text.contains("本文仅为产业逻辑分析") || text.startsWith("风险提示"));
            if (!emptyRemovable && !disabledFollow && !disabledRisk) {
                break;
            }
            current = (current.substring(0, last.start()) + current.substring(last.end())).strip();
        }
        return current;
    }

    /**
     * 移除 Markdown 正文里已经存在的标准文末。
     *
     * @param markdown Markdown 正文
     * @param payload  生成负载
     * @param account  当前账号
     * @return 清理后的 Markdown
     */
    private String stripExistingStandardTailMarkdown(String markdown, PayloadObject payload, PlatformAccountShellDTO account) {
        String value = ContentPayloads.valueOrEmpty(markdown).strip();
        for (String text : standardTailCandidateTexts(payload, account)) {
            if (text.isBlank()) {
                continue;
            }
            String escaped = Pattern.quote(text);
            value = Pattern.compile("(?m)^\\s*>+\\s*(?:风险提示[:：])?\\s*" + escaped + "\\s*$").matcher(value).replaceAll("").strip();
            value = Pattern.compile("(?m)^\\s*(?:风险提示[:：])?\\s*" + escaped + "\\s*$").matcher(value).replaceAll("").strip();
            value = Pattern.compile("(?is)<p[^>]*>\\s*(?:风险提示[:：])?\\s*" + escaped + "\\s*</p>").matcher(value).replaceAll("").strip();
        }
        return value.replaceAll("\\n{3,}", "\n\n").strip();
    }

    /**
     * 移除配置关闭时 Markdown 尾部的关注或风险提示。
     *
     * @param markdown Markdown 正文
     * @param config   文末配置
     * @return 清理后的 Markdown
     */
    private String stripDisabledTailCtaMarkdown(String markdown, AccountTailConfig config) {
        List<String> blocks = new ArrayList<>();
        for (String block : ContentPayloads.valueOrEmpty(markdown).strip().split("\\n{2,}")) {
            if (!block.strip().isBlank()) {
                blocks.add(block.strip());
            }
        }
        while (!blocks.isEmpty()) {
            String candidate = TAG_PATTERN.matcher(blocks.get(blocks.size() - 1).replaceAll("(?m)^\\s*>+\\s*", "")).replaceAll("").strip();
            boolean remove = candidate.isBlank()
                    || (!config.followEnabled() && looksLikeFollowCtaText(candidate))
                    || (!config.riskEnabled() && (candidate.contains("本文仅为产业逻辑分析") || candidate.startsWith("风险提示")));
            if (!remove) {
                break;
            }
            blocks.remove(blocks.size() - 1);
        }
        return String.join("\n\n", blocks).strip();
    }

    /**
     * 判断文本是否是标准文末提示。
     *
     * @param text 可见文本
     * @return 是标准文末时返回 true
     */
    private boolean isExistingStandardTailText(String text) {
        String value = ContentPayloads.valueOrEmpty(text).strip();
        return value.contains(STANDARD_FOLLOW_TEXT)
                || value.contains(STANDARD_RISK_TEXT)
                || value.contains("本文仅为产业逻辑分析")
                || looksLikeFollowCtaText(value);
    }

    /**
     * 构造标准文末候选文本。
     *
     * @param payload 生成负载
     * @param account 当前账号
     * @return 候选文本列表
     */
    private List<String> standardTailCandidateTexts(PayloadObject payload, PlatformAccountShellDTO account) {
        AccountTailConfig config = resolveAccountTailConfig(payload, account);
        List<String> values = new ArrayList<>();
        for (String value : List.of(STANDARD_FOLLOW_TEXT, STANDARD_RISK_TEXT, config.followText(), config.riskText())) {
            String text = ContentPayloads.valueOrEmpty(value).strip();
            if (!text.isBlank() && !values.contains(text)) {
                values.add(text);
            }
        }
        return values;
    }

    /**
     * 构造标准 HTML 文末区块。
     *
     * @param config 文末配置
     * @return HTML 文末区块
     */
    private String standardTailSectionHtml(AccountTailConfig config) {
        List<String> paragraphs = new ArrayList<>();
        if (config.followEnabled() && !config.followText().isBlank()) {
            paragraphs.add(standardTailParagraphHtml(config.followText(), "follow"));
        }
        if (config.riskEnabled() && !config.riskText().isBlank()) {
            paragraphs.add(standardTailParagraphHtml(config.riskText(), "risk"));
        }
        if (paragraphs.isEmpty()) {
            return "";
        }
        return "<section data-template-block=\"cta\" data-standard-tail=\"1\" "
                + "style=\"display: block; box-sizing: border-box; margin: 26px 0 8px !important; "
                + "padding: 0 !important; background: transparent !important; border: 0 !important;\">"
                + String.join("", paragraphs)
                + "</section>";
    }

    /**
     * 构造标准文末段落。
     *
     * @param text 文案
     * @param tone 类型
     * @return HTML 段落
     */
    private String standardTailParagraphHtml(String text, String tone) {
        if ("risk".equals(tone)) {
            return "<p style=\"background-color: #FFF1F0 !important; padding: 12px 16px !important; "
                    + "border-radius: 6px !important; margin: 12px 0 0 !important; color: #cf1322 !important; "
                    + "line-height: 1.85 !important;\">风险提示：" + htmlEscape(text) + "</p>";
        }
        return "<p style=\"background-color: #E8F3FF !important; padding: 12px 16px !important; "
                + "border-radius: 6px !important; margin: 20px 0 0 !important; color: #1d2129 !important; "
                + "line-height: 1.85 !important;\">" + htmlEscape(text) + "</p>";
    }

    /**
     * 构造 Markdown 保存形态的标准文末。
     *
     * @param config 文末配置
     * @return 文末 HTML 段落文本
     */
    private String standardTailMarkdown(AccountTailConfig config) {
        List<String> parts = new ArrayList<>();
        if (config.followEnabled() && !config.followText().isBlank()) {
            parts.add(standardTailParagraphHtml(config.followText(), "follow"));
        }
        if (config.riskEnabled() && !config.riskText().isBlank()) {
            parts.add(standardTailParagraphHtml(config.riskText(), "risk"));
        }
        return String.join("\n\n", parts);
    }

    /**
     * 根据内容规划补齐 HTML 正文小节和结构组件锚点。
     *
     * @param body        HTML 正文
     * @param contentPlan 内容规划
     * @return 补齐规划锚点后的 HTML 正文
     */
    private String annotateHtmlPlanAnchors(String body, PayloadObject contentPlan) {
        String html = wrapTopLevelHtmlTextNodesAsParagraphs(ContentPayloads.valueOrEmpty(body).strip());
        PayloadArray sections = htmlPlanSections(contentPlan);
        if (sections.size() < 2) {
            return ensureOpeningParagraphBeforeFirstHeading(html);
        }
        html = removeLeakedHtmlComponentPlanNodes(html, contentPlan, sections);
        List<HtmlTopLevelNode> headings = mainHtmlPlanHeadings(html);
        if (!headings.isEmpty() && headings.size() < sections.size()) {
            html = normalizeExistingHtmlPlanAnchorRoles(html, sections);
        } else if (!headings.isEmpty()) {
            html = repairPreferredHtmlPlanAnchors(html, sections);
            html = annotateExistingHtmlPlanSections(html, sections);
            html = repairPreferredHtmlPlanAnchors(html, sections);
            html = annotateMissingHtmlPlanNodes(html, sections);
            html = repairPreferredHtmlPlanAnchors(html, sections);
            html = annotateExistingHtmlPlanSections(html, sections);
        } else {
            html = annotateMissingHtmlPlanNodes(html, sections);
            html = repairPreferredHtmlPlanAnchors(html, sections);
        }
        html = annotateHtmlPlanComponents(html, contentPlan, sections);
        return ensureOpeningParagraphBeforeFirstHeading(normalizeExistingHtmlPlanAnchorRoles(html, sections)).strip();
    }

    /**
     * 把顶层裸文本转换为段落或标题节点。
     *
     * @param html HTML 正文
     * @return 转换后的 HTML 正文
     */
    private String wrapTopLevelHtmlTextNodesAsParagraphs(String html) {
        String source = ContentPayloads.valueOrEmpty(html);
        if (source.isBlank()) {
            return "";
        }
        StringBuilder result = new StringBuilder();
        Matcher matcher = Pattern.compile("(?is)<([a-z][a-z0-9:-]*)\\b[^>]*>").matcher(source);
        int cursor = 0;
        while (matcher.find(cursor)) {
            result.append(topLevelTextSegmentToHtml(source.substring(cursor, matcher.start())));
            String tagName = matcher.group(1).toLowerCase();
            String openingTag = matcher.group();
            boolean selfClosing = openingTag.endsWith("/>") || List.of("br", "hr", "img", "input", "meta", "link").contains(tagName);
            String element = selfClosing ? openingTag : extractElementHtml(source, matcher.start(), tagName);
            int end = Math.min(source.length(), matcher.start() + Math.max(openingTag.length(), element.length()));
            result.append(source, matcher.start(), end);
            cursor = Math.max(matcher.end(), end);
        }
        result.append(topLevelTextSegmentToHtml(source.substring(cursor)));
        return result.toString().strip();
    }

    /**
     * 把一段顶层文本转换为 HTML 节点。
     *
     * @param rawText 顶层文本
     * @return HTML 节点文本
     */
    private String topLevelTextSegmentToHtml(String rawText) {
        String raw = ContentPayloads.valueOrEmpty(rawText);
        if (raw.isBlank()) {
            return "";
        }
        List<String> blocks = new ArrayList<>();
        for (String block : raw.split("\\n\\s*\\n+")) {
            String normalized = block.replaceAll("\\s*\\n\\s*", " ").strip();
            if (normalized.isBlank()) {
                continue;
            }
            Matcher heading = Pattern.compile("^(#{2,6})\\s+(.+)$").matcher(normalized);
            if (heading.find()) {
                int level = Math.min(6, heading.group(1).length());
                blocks.add("<h" + level + ">" + htmlEscape(heading.group(2).strip()) + "</h" + level + ">");
            } else {
                blocks.add("<p>" + htmlEscape(normalized) + "</p>");
            }
        }
        return blocks.isEmpty() ? "" : String.join("\n", blocks) + "\n";
    }

    /**
     * 确保首个正文标题前存在开场段落。
     *
     * @param html HTML 正文
     * @return 修复后的 HTML 正文
     */
    private String ensureOpeningParagraphBeforeFirstHeading(String html) {
        String current = wrapTopLevelHtmlTextNodesAsParagraphs(html);
        List<HtmlTopLevelNode> nodes = htmlTopLevelContentNodes(current);
        if (nodes.isEmpty() || !List.of("h2", "h3").contains(nodes.get(0).tagName())) {
            return current.strip();
        }
        HtmlTopLevelNode firstHeading = nodes.get(0);
        HtmlTopLevelNode leadNode = null;
        for (int i = 1; i < nodes.size(); i++) {
            HtmlTopLevelNode node = nodes.get(i);
            if (List.of("h2", "h3").contains(node.tagName())) {
                break;
            }
            boolean paragraphLead = "p".equals(node.tagName()) && !htmlText(node.html()).isBlank();
            boolean sectionLead = "section".equals(node.tagName())
                    && "lead".equals(ContentPayloads.valueOrEmpty(htmlAttribute(node.openingTag(), "data-template-block")).toLowerCase())
                    && !htmlText(node.html()).isBlank();
            if (paragraphLead || sectionLead) {
                leadNode = node;
                break;
            }
        }
        if (leadNode == null) {
            return current.strip();
        }
        StringBuilder result = new StringBuilder(current);
        result.delete(leadNode.start(), leadNode.end());
        result.insert(firstHeading.start(), leadNode.html().strip() + "\n");
        return result.toString().strip();
    }

    /**
     * 读取可用于 HTML 锚点归一的小节规划。
     *
     * @param contentPlan 内容规划
     * @return 规范小节数组
     */
    private PayloadArray htmlPlanSections(PayloadObject contentPlan) {
        PayloadArray source = nullToArray(contentPlan == null ? null : contentPlan.array("sections"));
        PayloadArray sections = new PayloadArray();
        int fallbackTarget = source.isEmpty() ? 300 : Math.max(180, 2400 / Math.max(1, source.size()));
        for (int i = 0; i < source.size(); i++) {
            PayloadObject section = source.object(i);
            if (section == null) {
                continue;
            }
            PayloadObject normalized = normalizePlanSection(section, sections.size() + 1, fallbackTarget);
            if (normalized != null) {
                sections.add(normalized);
            }
        }
        return sections;
    }

    /**
     * 移除模型误写进正文的组件规划文本。
     *
     * @param html        HTML 正文
     * @param contentPlan 内容规划
     * @param sections    规范小节数组
     * @return 清理后的 HTML 正文
     */
    private String removeLeakedHtmlComponentPlanNodes(String html, PayloadObject contentPlan, PayloadArray sections) {
        PayloadObject componentPlan = normalizeComponentPlan(contentPlan == null ? null : contentPlan.get("component_plan"), sections, new PayloadObject());
        PayloadArray components = nullToArray(componentPlan.array("items"));
        List<String> plannedIds = new ArrayList<>();
        for (int i = 0; i < components.size(); i++) {
            PayloadObject component = components.object(i);
            String componentId = safePlanAnchorId(component == null ? "" : component.get("component_id"));
            if (!componentId.isBlank() && !plannedIds.contains(componentId)) {
                plannedIds.add(componentId);
            }
        }
        if (plannedIds.isEmpty()) {
            return html;
        }
        List<HtmlTagReplacement> removals = new ArrayList<>();
        for (HtmlTopLevelNode node : htmlElementNodesByTags(html, List.of("p", "div", "section", "span", "li"))) {
            if (!List.of("p", "div", "section", "span", "li").contains(node.tagName())) {
                continue;
            }
            if (htmlHasAttribute(node.openingTag(), "data-plan-component-id") || "component".equals(htmlAttribute(node.openingTag(), "data-plan-anchor-role"))) {
                continue;
            }
            if (List.of("div", "section").contains(node.tagName()) && Pattern.compile("(?is)<(?:p|div|section|article)\\b").matcher(htmlInnerContent(node)).find()) {
                continue;
            }
            if (Pattern.compile("(?is)<(?:img|svg|table|blockquote|ul|ol)\\b").matcher(node.html()).find()) {
                continue;
            }
            Matcher leaked = LEAKED_COMPONENT_PLAN_TEXT_PATTERN.matcher(htmlText(node.html()));
            if (leaked.find() && plannedIds.contains(safePlanAnchorId(leaked.group(1)))) {
                if (isRangeContainedByReplacement(node.start(), node.end(), removals)) {
                    continue;
                }
                removals.add(new HtmlTagReplacement(node.start(), node.end(), ""));
            }
        }
        return applyHtmlTagReplacements(html, removals);
    }

    /**
     * 规范已存在的小节锚点角色和序号。
     *
     * @param html     HTML 正文
     * @param sections 规范小节数组
     * @return 规范后的 HTML 正文
     */
    private String normalizeExistingHtmlPlanAnchorRoles(String html, PayloadArray sections) {
        Map<String, PayloadObject> sectionsById = sectionsByPlanId(sections);
        List<HtmlTagReplacement> replacements = new ArrayList<>();
        for (HtmlTopLevelNode node : htmlTopLevelContentNodes(html)) {
            if (isInlinePlanNode(node)) {
                continue;
            }
            String planSectionId = safePlanAnchorId(htmlAttribute(node.openingTag(), "data-plan-section-id"));
            PayloadObject section = sectionsById.get(planSectionId);
            if (section == null) {
                continue;
            }
            replacements.add(replaceHtmlNodeOpeningTag(node, htmlPlanSectionOpeningTag(node.openingTag(), section, intValue(section.get("plan_section_index"), 1))));
        }
        return applyHtmlTagReplacements(html, replacements);
    }

    /**
     * 按主标题顺序给 HTML 正文补齐规划小节锚点。
     *
     * @param html     HTML 正文
     * @param sections 规范小节数组
     * @return 补齐后的 HTML 正文
     */
    private String annotateExistingHtmlPlanSections(String html, PayloadArray sections) {
        List<HtmlTopLevelNode> topNodes = htmlTopLevelContentNodes(html);
        List<HtmlTopLevelNode> headings = mainHtmlPlanHeadings(html);
        if (headings.isEmpty() || sections == null || sections.isEmpty()) {
            return html;
        }
        List<String> usedIds = existingPlanSectionIds(topNodes);
        List<HtmlTagReplacement> replacements = new ArrayList<>();
        for (int headingIndex = 0; headingIndex < headings.size(); headingIndex++) {
            HtmlTopLevelNode heading = headings.get(headingIndex);
            if (!safePlanAnchorId(htmlAttribute(heading.openingTag(), "data-plan-section-id")).isBlank()) {
                continue;
            }
            PayloadObject section = bestSectionForHtmlNode(heading, sections, usedIds, Math.min(headingIndex, sections.size() - 1));
            String sectionId = planSectionAnchorId(section);
            if (section == null || sectionId.isBlank() || usedIds.contains(sectionId)) {
                continue;
            }
            int fallbackIndex = intValue(section.get("plan_section_index"), Math.min(headingIndex + 1, sections.size()));
            replacements.add(replaceHtmlNodeOpeningTag(heading, htmlPlanSectionOpeningTag(heading.openingTag(), section, fallbackIndex)));
            usedIds.add(sectionId);
        }
        return applyHtmlTagReplacements(html, replacements);
    }

    /**
     * 给没有标题锚点的 HTML 主体块补齐规划小节锚点。
     *
     * @param html     HTML 正文
     * @param sections 规范小节数组
     * @return 补齐后的 HTML 正文
     */
    private String annotateMissingHtmlPlanNodes(String html, PayloadArray sections) {
        String current = html;
        while (true) {
            List<String> usedIds = existingPlanSectionIds(current);
            PayloadObject missingSection = null;
            int missingIndex = 0;
            for (int i = 0; i < sections.size(); i++) {
                PayloadObject section = sections.object(i);
                String sectionId = planSectionAnchorId(section);
                if (!sectionId.isBlank() && !usedIds.contains(sectionId)) {
                    missingSection = section;
                    missingIndex = i + 1;
                    break;
                }
            }
            if (missingSection == null) {
                return current;
            }
            HtmlTopLevelNode bestNode = null;
            int bestScore = 0;
            for (HtmlTopLevelNode node : htmlTopLevelContentNodes(current)) {
                if (!isPlanAnchorCandidate(node)) {
                    continue;
                }
                int score = htmlPlanSectionScore(node, missingSection);
                if (score > bestScore) {
                    bestNode = node;
                    bestScore = score;
                }
            }
            if (bestNode == null) {
                return current;
            }
            int minScore = List.of("section", "table", "blockquote").contains(bestNode.tagName()) ? 36 : 42;
            if (bestScore < minScore) {
                return current;
            }
            current = applyHtmlTagReplacements(
                    current,
                    List.of(replaceHtmlNodeOpeningTag(bestNode, htmlPlanSectionOpeningTag(bestNode.openingTag(), missingSection, missingIndex)))
            );
        }
    }

    /**
     * 把表格或引用类小节锚点修正到更合适的语义节点上。
     *
     * @param html     HTML 正文
     * @param sections 规范小节数组
     * @return 修正后的 HTML 正文
     */
    private String repairPreferredHtmlPlanAnchors(String html, PayloadArray sections) {
        String current = html;
        for (int i = 0; i < sections.size(); i++) {
            PayloadObject section = sections.object(i);
            String preferredTag = preferredPlanAnchorTag(section);
            String planSectionId = planSectionAnchorId(section);
            if (preferredTag.isBlank() || planSectionId.isBlank()) {
                continue;
            }
            List<HtmlTopLevelNode> nodes = htmlTopLevelContentNodes(current);
            List<HtmlTopLevelNode> currentNodes = new ArrayList<>();
            List<HtmlTopLevelNode> preferredNodes = new ArrayList<>();
            for (HtmlTopLevelNode node : nodes) {
                if (isInlinePlanNode(node)) {
                    continue;
                }
                String nodeSectionId = safePlanAnchorId(htmlAttribute(node.openingTag(), "data-plan-section-id"));
                if (planSectionId.equals(nodeSectionId)) {
                    currentNodes.add(node);
                }
                if (nodeMatchesPreferredPlanAnchor(node, preferredTag) && (nodeSectionId.isBlank() || planSectionId.equals(nodeSectionId))) {
                    preferredNodes.add(node);
                }
            }
            if (preferredNodes.isEmpty()) {
                continue;
            }
            int currentBest = 0;
            for (HtmlTopLevelNode node : currentNodes) {
                currentBest = Math.max(currentBest, htmlPlanSectionScore(node, section));
            }
            HtmlTopLevelNode bestNode = null;
            int bestScore = 0;
            for (HtmlTopLevelNode node : preferredNodes) {
                int score = htmlPlanSectionScore(node, section);
                if (score > bestScore) {
                    bestNode = node;
                    bestScore = score;
                }
            }
            if (bestNode == null || bestScore < 42 || (hasPlanSectionAnchor(bestNode) && currentNodes.contains(bestNode))) {
                continue;
            }
            if (!currentNodes.isEmpty() && bestScore < currentBest + 8) {
                continue;
            }
            List<HtmlTagReplacement> replacements = new ArrayList<>();
            for (HtmlTopLevelNode node : currentNodes) {
                if (node.start() != bestNode.start()) {
                    replacements.add(replaceHtmlNodeOpeningTag(node, clearHtmlPlanSectionOpeningTag(node.openingTag())));
                }
            }
            replacements.add(replaceHtmlNodeOpeningTag(bestNode, htmlPlanSectionOpeningTag(bestNode.openingTag(), section, i + 1)));
            current = applyHtmlTagReplacements(current, replacements);
        }
        return current;
    }

    /**
     * 给规划中的结构组件补齐组件锚点属性。
     *
     * @param html        HTML 正文
     * @param contentPlan 内容规划
     * @param sections    规范小节数组
     * @return 补齐后的 HTML 正文
     */
    private String annotateHtmlPlanComponents(String html, PayloadObject contentPlan, PayloadArray sections) {
        PayloadObject componentPlan = normalizeComponentPlan(contentPlan == null ? null : contentPlan.get("component_plan"), sections, new PayloadObject());
        PayloadArray components = nullToArray(componentPlan.array("items"));
        String current = html;
        List<Integer> usedStarts = new ArrayList<>();
        for (int i = 0; i < components.size(); i++) {
            PayloadObject component = components.object(i);
            if (component == null) {
                continue;
            }
            String componentType = normalizeComponentType(ContentPayloads.valueOrEmpty(component.get("component_type")));
            HtmlTopLevelNode bestNode = null;
            int bestScore = 0;
            int candidateCount = 0;
            for (HtmlTopLevelNode node : componentCandidateNodes(current, componentType)) {
                if (usedStarts.contains(node.start())) {
                    continue;
                }
                candidateCount++;
                int score = htmlPlanComponentScore(node, component);
                if (score > bestScore) {
                    bestNode = node;
                    bestScore = score;
                }
            }
            if (bestNode == null || (bestScore < 24 && candidateCount > 1)) {
                continue;
            }
            current = applyHtmlTagReplacements(
                    current,
                    List.of(replaceHtmlNodeOpeningTag(bestNode, htmlPlanComponentOpeningTag(bestNode.openingTag(), component, i + 1)))
            );
            usedStarts.add(bestNode.start());
        }
        return current;
    }

    /**
     * 读取 HTML 顶层内容节点。
     *
     * @param html HTML 正文
     * @return 顶层内容节点
     */
    private List<HtmlTopLevelNode> htmlTopLevelContentNodes(String html) {
        String source = ContentPayloads.valueOrEmpty(html);
        List<HtmlTopLevelNode> nodes = new ArrayList<>();
        Matcher matcher = Pattern.compile("(?is)<([a-z][a-z0-9:-]*)\\b[^>]*>").matcher(source);
        int scanIndex = 0;
        while (matcher.find(scanIndex)) {
            String tagName = matcher.group(1).toLowerCase();
            String openingTag = matcher.group();
            boolean selfClosing = openingTag.endsWith("/>") || List.of("br", "hr", "img", "input", "meta", "link").contains(tagName);
            String element = selfClosing ? openingTag : extractElementHtml(source, matcher.start(), tagName);
            int end = Math.min(source.length(), matcher.start() + Math.max(openingTag.length(), element.length()));
            String nodeHtml = source.substring(matcher.start(), end);
            if (isMeaningfulTopLevelHtmlNode(nodeHtml)) {
                nodes.add(new HtmlTopLevelNode(tagName, matcher.start(), matcher.end(), end, openingTag, nodeHtml));
            }
            scanIndex = Math.max(matcher.end(), end);
        }
        return nodes;
    }

    /**
     * 按标签名读取 HTML 文本中的元素节点，包含嵌套节点。
     *
     * @param html     HTML 正文
     * @param tagNames 标签名列表
     * @return 匹配到的元素节点
     */
    private List<HtmlTopLevelNode> htmlElementNodesByTags(String html, List<String> tagNames) {
        String source = ContentPayloads.valueOrEmpty(html);
        List<String> expected = new ArrayList<>();
        for (String tagName : tagNames == null ? List.<String>of() : tagNames) {
            String normalized = ContentPayloads.valueOrEmpty(tagName).toLowerCase(Locale.ROOT);
            if (!normalized.isBlank() && !expected.contains(normalized)) {
                expected.add(normalized);
            }
        }
        if (source.isBlank() || expected.isEmpty()) {
            return List.of();
        }
        List<HtmlTopLevelNode> nodes = new ArrayList<>();
        Matcher matcher = Pattern.compile("(?is)<([a-z][a-z0-9:-]*)\\b[^>]*>").matcher(source);
        while (matcher.find()) {
            String tagName = matcher.group(1).toLowerCase(Locale.ROOT);
            if (!expected.contains(tagName)) {
                continue;
            }
            String openingTag = matcher.group();
            boolean selfClosing = openingTag.endsWith("/>") || List.of("br", "hr", "img", "input", "meta", "link").contains(tagName);
            String element = selfClosing ? openingTag : extractElementHtml(source, matcher.start(), tagName);
            int end = Math.min(source.length(), matcher.start() + Math.max(openingTag.length(), element.length()));
            nodes.add(new HtmlTopLevelNode(tagName, matcher.start(), matcher.end(), end, openingTag, source.substring(matcher.start(), end)));
        }
        return nodes;
    }

    /**
     * 判断指定范围是否已经被现有替换范围完整覆盖。
     *
     * @param start        起始位置
     * @param end          结束位置
     * @param replacements 替换范围
     * @return 已被覆盖时返回 true
     */
    private boolean isRangeContainedByReplacement(int start, int end, List<HtmlTagReplacement> replacements) {
        for (HtmlTagReplacement replacement : replacements == null ? List.<HtmlTagReplacement>of() : replacements) {
            if (start >= replacement.start() && end <= replacement.end()) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断顶层 HTML 节点是否包含正文内容。
     *
     * @param html 节点 HTML
     * @return 包含正文内容时返回 true
     */
    private boolean isMeaningfulTopLevelHtmlNode(String html) {
        return !htmlText(html).isBlank() || Pattern.compile("(?is)<(?:img|table|pre|blockquote|ul|ol|section|article)\\b").matcher(ContentPayloads.valueOrEmpty(html)).find();
    }

    /**
     * 读取 HTML 顶层节点的内部内容。
     *
     * @param node HTML 顶层节点
     * @return 内部 HTML
     */
    private String htmlInnerContent(HtmlTopLevelNode node) {
        String html = ContentPayloads.valueOrEmpty(node == null ? "" : node.html());
        String openingTag = ContentPayloads.valueOrEmpty(node == null ? "" : node.openingTag());
        if (html.length() <= openingTag.length()) {
            return "";
        }
        Matcher closing = Pattern.compile("(?is)</" + Pattern.quote(node.tagName()) + ">\\s*$").matcher(html);
        int end = closing.find() ? closing.start() : html.length();
        return html.substring(Math.min(openingTag.length(), html.length()), Math.max(Math.min(openingTag.length(), html.length()), end));
    }

    /**
     * 读取主体小节标题节点。
     *
     * @param html HTML 正文
     * @return 主体小节标题节点
     */
    private List<HtmlTopLevelNode> mainHtmlPlanHeadings(String html) {
        String source = ContentPayloads.valueOrEmpty(html);
        List<HtmlTopLevelNode> headings = new ArrayList<>();
        Matcher matcher = Pattern.compile("(?is)<(h2|h3)\\b[^>]*>").matcher(source);
        while (matcher.find()) {
            String tagName = matcher.group(1).toLowerCase(Locale.ROOT);
            String openingTag = matcher.group();
            String element = extractElementHtml(source, matcher.start(), tagName);
            int end = Math.min(source.length(), matcher.start() + Math.max(openingTag.length(), element.length()));
            String nodeHtml = source.substring(matcher.start(), end);
            if (isMainHtmlPlanHeading(source, matcher.start(), tagName, nodeHtml)) {
                headings.add(new HtmlTopLevelNode(tagName, matcher.start(), matcher.end(), end, openingTag, nodeHtml));
            }
        }
        return headings;
    }

    /**
     * 从已解析的顶层节点中读取主体小节标题节点。
     *
     * @param nodes 顶层内容节点
     * @return 主体小节标题节点
     */
    private List<HtmlTopLevelNode> mainHtmlPlanHeadings(List<HtmlTopLevelNode> nodes) {
        List<HtmlTopLevelNode> headings = new ArrayList<>();
        for (HtmlTopLevelNode node : nodes == null ? List.<HtmlTopLevelNode>of() : nodes) {
            if (isMainHtmlPlanHeading("", -1, node.tagName(), node.html())) {
                headings.add(node);
            }
        }
        return headings;
    }

    /**
     * 判断标题节点是否属于正文主体小节标题。
     *
     * @param source  完整 HTML 正文
     * @param start   标题开始位置
     * @param tagName 标签名
     * @param nodeHtml 标题节点 HTML
     * @return 主体小节标题时返回 true
     */
    private boolean isMainHtmlPlanHeading(String source, int start, String tagName, String nodeHtml) {
        if (!List.of("h2", "h3").contains(ContentPayloads.valueOrEmpty(tagName).toLowerCase(Locale.ROOT))) {
            return false;
        }
        String html = ContentPayloads.valueOrEmpty(nodeHtml);
        if (Pattern.compile("(?is)data-standard-tail\\s*=\\s*([\"'])1\\1").matcher(html).find()) {
            return false;
        }
        if (start >= 0 && hasOpenHtmlAncestorWithAttribute(source, start, "data-standard-tail", "1")) {
            return false;
        }
        return !"h3".equals(ContentPayloads.valueOrEmpty(tagName).toLowerCase(Locale.ROOT))
                || !hasOpenHtmlAncestorWithAttribute(source, start, "data-template-block", "cards");
    }

    /**
     * 判断指定位置是否处在带目标属性的未闭合祖先元素内。
     *
     * @param html      HTML 正文
     * @param position  目标位置
     * @param attrName  属性名
     * @param attrValue 属性值
     * @return 存在匹配祖先时返回 true
     */
    private boolean hasOpenHtmlAncestorWithAttribute(String html, int position, String attrName, String attrValue) {
        String source = ContentPayloads.valueOrEmpty(html);
        if (position <= 0 || position > source.length()) {
            return false;
        }
        List<HtmlAncestorTag> stack = new ArrayList<>();
        Matcher matcher = Pattern.compile("(?is)</?([a-z][a-z0-9:-]*)\\b[^>]*>").matcher(source);
        matcher.region(0, position);
        while (matcher.find()) {
            String token = matcher.group();
            String tagName = matcher.group(1).toLowerCase(Locale.ROOT);
            if (token.startsWith("</")) {
                for (int i = stack.size() - 1; i >= 0; i--) {
                    if (stack.get(i).tagName().equals(tagName)) {
                        stack.subList(i, stack.size()).clear();
                        break;
                    }
                }
            } else if (!token.endsWith("/>") && !List.of("br", "hr", "img", "input", "meta", "link").contains(tagName)) {
                stack.add(new HtmlAncestorTag(tagName, token));
            }
        }
        for (HtmlAncestorTag ancestor : stack) {
            String value = ContentPayloads.valueOrEmpty(htmlAttribute(ancestor.openingTag(), attrName));
            if (value.equalsIgnoreCase(ContentPayloads.valueOrEmpty(attrValue))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断节点是否已有小节锚点。
     *
     * @param node HTML 顶层节点
     * @return 已有小节锚点时返回 true
     */
    private boolean hasPlanSectionAnchor(HtmlTopLevelNode node) {
        return !safePlanAnchorId(htmlAttribute(node.openingTag(), "data-plan-section-id")).isBlank();
    }

    /**
     * 判断节点是否是图片或组件等非正文锚点。
     *
     * @param node HTML 顶层节点
     * @return 非正文锚点时返回 true
     */
    private boolean isInlinePlanNode(HtmlTopLevelNode node) {
        String role = ContentPayloads.valueOrEmpty(htmlAttribute(node.openingTag(), "data-plan-anchor-role")).toLowerCase();
        return "image".equals(role)
                || "video".equals(role)
                || "component".equals(role)
                || htmlHasAttribute(node.openingTag(), "data-image-id")
                || htmlHasAttribute(node.openingTag(), "data-ai-inline-image-slot")
                || htmlHasAttribute(node.openingTag(), "data-generated-inline-image")
                || htmlHasAttribute(node.openingTag(), "data-plan-component-id");
    }

    /**
     * 判断节点是否适合作为补锚点候选。
     *
     * @param node HTML 顶层节点
     * @return 适合作为正文锚点时返回 true
     */
    private boolean isPlanAnchorCandidate(HtmlTopLevelNode node) {
        if (List.of("h1", "h2", "h3", "h4", "h5", "h6").contains(node.tagName())) {
            return false;
        }
        if (Pattern.compile("(?is)data-standard-tail\\s*=\\s*([\"'])1\\1").matcher(node.html()).find()) {
            return false;
        }
        return !hasPlanSectionAnchor(node) && !isInlinePlanNode(node);
    }

    /**
     * 收集当前 HTML 已使用的小节锚点 ID。
     *
     * @param html HTML 正文
     * @return 小节锚点 ID 列表
     */
    private List<String> existingPlanSectionIds(String html) {
        return existingPlanSectionIds(htmlTopLevelContentNodes(html));
    }

    /**
     * 从已解析的顶层节点中收集当前 HTML 已使用的小节锚点 ID。
     *
     * @param nodes 顶层内容节点
     * @return 小节锚点 ID 列表
     */
    private List<String> existingPlanSectionIds(List<HtmlTopLevelNode> nodes) {
        List<String> ids = new ArrayList<>();
        for (HtmlTopLevelNode node : nodes == null ? List.<HtmlTopLevelNode>of() : nodes) {
            if (!isInlinePlanNode(node)) {
                String id = safePlanAnchorId(htmlAttribute(node.openingTag(), "data-plan-section-id"));
                if (!id.isBlank() && !ids.contains(id)) {
                    ids.add(id);
                }
            }
        }
        return ids;
    }


    /**
     * 按小节 ID 构建小节映射。
     *
     * @param sections 小节数组
     * @return 小节映射
     */
    private Map<String, PayloadObject> sectionsByPlanId(PayloadArray sections) {
        Map<String, PayloadObject> result = new LinkedHashMap<>();
        for (int i = 0; i < sections.size(); i++) {
            PayloadObject section = sections.object(i);
            String sectionId = planSectionAnchorId(section);
            if (!sectionId.isBlank()) {
                result.put(sectionId, section);
            }
        }
        return result;
    }

    /**
     * 给节点选择最匹配的规划小节。
     *
     * @param node          HTML 节点
     * @param sections      小节数组
     * @param usedIds       已使用小节 ID
     * @param fallbackIndex 默认小节下标
     * @return 匹配小节
     */
    private PayloadObject bestSectionForHtmlNode(HtmlTopLevelNode node, PayloadArray sections, List<String> usedIds, int fallbackIndex) {
        PayloadObject bestSection = null;
        int bestScore = 0;
        for (int i = 0; i < sections.size(); i++) {
            PayloadObject section = sections.object(i);
            String sectionId = planSectionAnchorId(section);
            if (sectionId.isBlank() || usedIds.contains(sectionId)) {
                continue;
            }
            int score = htmlPlanSectionScore(node, section);
            if (score > bestScore) {
                bestScore = score;
                bestSection = section;
            }
        }
        if (bestSection != null && bestScore >= 48) {
            return bestSection;
        }
        PayloadObject fallback = fallbackIndex >= 0 && fallbackIndex < sections.size() ? sections.object(fallbackIndex) : null;
        if (fallback != null && !usedIds.contains(planSectionAnchorId(fallback))) {
            return fallback;
        }
        for (int i = 0; i < sections.size(); i++) {
            PayloadObject section = sections.object(i);
            if (!usedIds.contains(planSectionAnchorId(section))) {
                return section;
            }
        }
        return null;
    }

    /**
     * 计算 HTML 节点和规划小节的匹配分。
     *
     * @param node    HTML 节点
     * @param section 规划小节
     * @return 匹配分
     */
    private int htmlPlanSectionScore(HtmlTopLevelNode node, PayloadObject section) {
        String nodeText = anchorDescriptorKey(htmlText(node.html()));
        if (nodeText.isBlank() || section == null) {
            return 0;
        }
        List<Object> parts = new ArrayList<>();
        parts.add(section.get("heading"));
        parts.add(section.get("goal"));
        parts.add(section.get("evidence_anchor"));
        parts.add(planSectionAnchorText(section));
        int score = anchorDescriptorScore(nodeText, parts, section.get("heading"), 80, 42, 42, 0.36);
        String preferredTag = preferredPlanAnchorTag(section);
        if ("table".equals(preferredTag) && nodeMatchesPreferredPlanAnchor(node, "table")) {
            score += 48;
        }
        if ("blockquote".equals(preferredTag) && nodeMatchesPreferredPlanAnchor(node, "blockquote")) {
            score += 44;
        }
        return score;
    }

    /**
     * 生成小节锚点匹配用的合成描述。
     *
     * @param section 规划小节
     * @return 合成描述文本
     */
    private String planSectionAnchorText(PayloadObject section) {
        if (section == null) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        for (String key : List.of("heading", "goal", "evidence_anchor", "slot_reason")) {
            String value = ContentPayloads.valueOrEmpty(section.get(key)).strip();
            if (!value.isBlank()) {
                parts.add(value);
            }
        }
        return clipText(String.join(" ", parts), 260);
    }

    /**
     * 计算 HTML 节点和规划组件的匹配分。
     *
     * @param node      HTML 节点
     * @param component 规划组件
     * @return 匹配分
     */
    private int htmlPlanComponentScore(HtmlTopLevelNode node, PayloadObject component) {
        String nodeText = anchorDescriptorKey(htmlText(node.html()));
        if (nodeText.isBlank() || component == null) {
            return 0;
        }
        List<Object> parts = new ArrayList<>();
        parts.add(component.get("title"));
        parts.add(component.get("content_goal"));
        parts.add(component.get("section_heading"));
        parts.add(component.get("section_anchor"));
        parts.add(component.get("component_match_reason"));
        return anchorDescriptorScore(nodeText, parts, null, 58, 58, 38, 0.34);
    }

    /**
     * 计算锚点描述匹配分。
     *
     * @param nodeText      节点压缩文本
     * @param parts         规划描述片段
     * @param primaryPart   主要片段
     * @param primaryScore  主要片段命中分
     * @param fallbackScore 普通片段命中分
     * @param fuzzyScore    模糊匹配分
     * @param minRatio      最小重合比例
     * @return 匹配分
     */
    private int anchorDescriptorScore(String nodeText, List<Object> parts, Object primaryPart, int primaryScore, int fallbackScore, int fuzzyScore, double minRatio) {
        int score = 0;
        LinkedHashSet<String> nodeBigrams = anchorDescriptorBigrams(nodeText);
        for (Object rawPart : parts) {
            String part = anchorDescriptorKey(rawPart);
            if (part.isBlank()) {
                continue;
            }
            if (nodeText.contains(part)) {
                score += rawPart == primaryPart || part.equals(anchorDescriptorKey(primaryPart)) ? primaryScore : fallbackScore;
                continue;
            }
            LinkedHashSet<String> partBigrams = anchorDescriptorBigrams(part);
            if (nodeBigrams.isEmpty() || partBigrams.isEmpty()) {
                continue;
            }
            int overlap = 0;
            for (String bigram : partBigrams) {
                if (nodeBigrams.contains(bigram)) {
                    overlap++;
                }
            }
            double ratio = overlap * 1.0 / Math.max(1, Math.min(nodeBigrams.size(), partBigrams.size()));
            if (overlap >= 4 && ratio >= minRatio) {
                score += (int) (fuzzyScore * ratio);
            }
        }
        return score;
    }

    /**
     * 生成锚点比较用的压缩文本。
     *
     * @param value 原始文本
     * @return 压缩文本
     */
    private String anchorDescriptorKey(Object value) {
        String text = TAG_PATTERN.matcher(ContentPayloads.valueOrEmpty(value)).replaceAll(" ");
        return text.replaceAll("[\\s，,。；;：:、！!？?（）()《》“”\"'·\\-—_]+", "")
                .strip()
                .toLowerCase();
    }

    /**
     * 生成文本相邻二字片段。
     *
     * @param value 压缩文本
     * @return 二字片段集合
     */
    private LinkedHashSet<String> anchorDescriptorBigrams(String value) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        String text = ContentPayloads.valueOrEmpty(value);
        for (int i = 0; i + 1 < text.length(); i++) {
            result.add(text.substring(i, i + 2));
        }
        return result;
    }

    /**
     * 读取小节首选语义锚点标签。
     *
     * @param section 规划小节
     * @return 首选标签；没有首选时返回空字符串
     */
    private String preferredPlanAnchorTag(PayloadObject section) {
        String sectionElement = ContentPayloads.valueOrEmpty(firstNotBlank(section == null ? "" : section.get("suggested_element"), section == null ? "" : section.get("element_type"))).toLowerCase();
        String componentType = ContentPayloads.valueOrEmpty(section == null ? "" : section.get("template_component_type")).toLowerCase();
        if ("table".equals(sectionElement) || componentType.contains("compare") || componentType.contains("comparison")) {
            return "table";
        }
        if ("blockquote".equals(sectionElement) || "quote".equals(sectionElement)) {
            return "blockquote";
        }
        return "";
    }

    /**
     * 判断节点是否匹配小节首选语义标签。
     *
     * @param node         HTML 节点
     * @param preferredTag 首选标签
     * @return 匹配时返回 true
     */
    private boolean nodeMatchesPreferredPlanAnchor(HtmlTopLevelNode node, String preferredTag) {
        return node.tagName().equals(preferredTag)
                || ("section".equals(node.tagName()) && List.of("table", "blockquote").contains(preferredTag)
                && Pattern.compile("(?is)<" + Pattern.quote(preferredTag) + "\\b").matcher(node.html()).find());
    }

    /**
     * 读取结构组件候选节点。
     *
     * @param html          HTML 正文
     * @param componentType 组件类型
     * @return 候选节点
     */
    private List<HtmlTopLevelNode> componentCandidateNodes(String html, String componentType) {
        List<HtmlTopLevelNode> nodes = new ArrayList<>();
        for (HtmlTopLevelNode node : htmlTopLevelContentNodes(html)) {
            if (isInlinePlanNode(node)) {
                continue;
            }
            if ("table".equals(componentType)) {
                if ("table".equals(node.tagName()) || Pattern.compile("(?is)<table\\b").matcher(node.html()).find()) {
                    nodes.add(node);
                }
            } else if ("cards".equals(componentType)) {
                if ("section".equals(node.tagName()) && Pattern.compile("(?is)<(?:article|ul|ol)\\b").matcher(node.html()).find()) {
                    nodes.add(node);
                }
            } else if ("blockquote".equals(node.tagName()) || Pattern.compile("(?is)<blockquote\\b").matcher(node.html()).find()) {
                nodes.add(node);
            }
        }
        return nodes;
    }

    /**
     * 构造正文小节锚点开始标签。
     *
     * @param openingTag    原开始标签
     * @param section       规划小节
     * @param fallbackIndex 默认序号
     * @return 新开始标签
     */
    private String htmlPlanSectionOpeningTag(String openingTag, PayloadObject section, int fallbackIndex) {
        String planSectionId = planSectionAnchorId(section);
        int planSectionIndex = intValue(section == null ? "" : section.get("plan_section_index"), fallbackIndex);
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put("data-plan-section-id", planSectionId);
        attrs.put("data-plan-section-index", String.valueOf(planSectionIndex));
        attrs.put("data-plan-anchor-role", "body");
        attrs.put("data-plan-anchor-id", "body-" + String.format("%02d", planSectionIndex) + "-" + planSectionId);
        return withHtmlAttributes(openingTag, attrs);
    }

    /**
     * 清理正文小节锚点属性。
     *
     * @param openingTag 原开始标签
     * @return 清理后的开始标签
     */
    private String clearHtmlPlanSectionOpeningTag(String openingTag) {
        return withoutHtmlAttributes(openingTag, List.of("data-plan-section-id", "data-plan-section-index", "data-plan-anchor-role", "data-plan-anchor-id"));
    }

    /**
     * 构造结构组件锚点开始标签。
     *
     * @param openingTag 原开始标签
     * @param component  组件规划
     * @param index      默认序号
     * @return 新开始标签
     */
    private String htmlPlanComponentOpeningTag(String openingTag, PayloadObject component, int index) {
        String componentId = safeComponentId(ContentPayloads.valueOrEmpty(component == null ? "" : component.get("component_id")), index);
        String planSectionId = safePlanAnchorId(component == null ? "" : component.get("plan_section_id"));
        int planSectionIndex = positiveInt(firstNotBlank(component == null ? "" : component.get("insert_after_section_index"), component == null ? "" : component.get("section_index"), component == null ? "" : component.get("plan_section_index")), 0);
        String componentType = normalizeComponentType(ContentPayloads.valueOrEmpty(component == null ? "" : component.get("component_type")));
        Map<String, String> attrs = new LinkedHashMap<>();
        if (!planSectionId.isBlank()) {
            attrs.put("data-plan-section-id", planSectionId);
        }
        if (planSectionIndex > 0) {
            attrs.put("data-plan-section-index", String.valueOf(planSectionIndex));
        }
        attrs.put("data-plan-anchor-role", "component");
        attrs.put("data-plan-component-id", componentId);
        attrs.put("data-plan-component-type", componentType);
        if (!planSectionId.isBlank() && planSectionIndex > 0) {
            attrs.put("data-plan-anchor-id", "component-" + String.format("%02d", planSectionIndex) + "-" + planSectionId + "-" + componentId);
        }
        return withHtmlAttributes(openingTag, attrs);
    }

    /**
     * 替换 HTML 开始标签属性。
     *
     * @param openingTag 原开始标签
     * @param attrs      属性映射
     * @return 新开始标签
     */
    private String withHtmlAttributes(String openingTag, Map<String, String> attrs) {
        String result = ContentPayloads.valueOrEmpty(openingTag);
        for (String attrName : attrs.keySet()) {
            result = withoutHtmlAttributes(result, List.of(attrName));
        }
        StringBuilder attrText = new StringBuilder();
        for (Map.Entry<String, String> entry : attrs.entrySet()) {
            if (!ContentPayloads.valueOrEmpty(entry.getValue()).isBlank()) {
                attrText.append(" ").append(entry.getKey()).append("=\"").append(htmlEscape(entry.getValue())).append("\"");
            }
        }
        int insertAt = result.endsWith("/>") ? result.length() - 2 : Math.max(0, result.length() - 1);
        return result.substring(0, insertAt) + attrText + result.substring(insertAt);
    }

    /**
     * 移除 HTML 开始标签属性。
     *
     * @param openingTag 原开始标签
     * @param attrNames  属性名列表
     * @return 清理后的开始标签
     */
    private String withoutHtmlAttributes(String openingTag, List<String> attrNames) {
        String result = ContentPayloads.valueOrEmpty(openingTag);
        for (String attrName : attrNames) {
            result = Pattern.compile("(?is)\\s+" + Pattern.quote(attrName) + "\\s*=\\s*([\"']).*?\\1").matcher(result).replaceAll("");
        }
        return result;
    }

    /**
     * 判断开始标签是否包含属性。
     *
     * @param openingTag HTML 开始标签
     * @param attrName   属性名
     * @return 包含属性时返回 true
     */
    private boolean htmlHasAttribute(String openingTag, String attrName) {
        return Pattern.compile("(?is)\\b" + Pattern.quote(attrName) + "\\s*=").matcher(ContentPayloads.valueOrEmpty(openingTag)).find();
    }

    /**
     * 构造 HTML 标签替换。
     *
     * @param node       HTML 节点
     * @param openingTag 新开始标签
     * @return 标签替换
     */
    private HtmlTagReplacement replaceHtmlNodeOpeningTag(HtmlTopLevelNode node, String openingTag) {
        return new HtmlTagReplacement(node.start(), node.openingEnd(), openingTag);
    }

    /**
     * 应用 HTML 标签替换。
     *
     * @param html         HTML 正文
     * @param replacements 替换列表
     * @return 替换后的 HTML 正文
     */
    private String applyHtmlTagReplacements(String html, List<HtmlTagReplacement> replacements) {
        if (replacements == null || replacements.isEmpty()) {
            return html;
        }
        List<HtmlTagReplacement> sorted = new ArrayList<>(replacements);
        sorted.sort((left, right) -> Integer.compare(right.start(), left.start()));
        StringBuilder result = new StringBuilder(ContentPayloads.valueOrEmpty(html));
        for (HtmlTagReplacement replacement : sorted) {
            if (replacement.start() < 0 || replacement.end() < replacement.start() || replacement.end() > result.length()) {
                continue;
            }
            result.replace(replacement.start(), replacement.end(), ContentPayloads.valueOrEmpty(replacement.openingTag()));
        }
        return result.toString();
    }

    /**
     * 构造正文模型系统提示词，保持首稿成稿、低 AI 味和输出格式边界。
     *
     * @param sourceType    来源类型
     * @param contentFormat 正文格式
     * @param titleLock     标题锁定要求
     * @return 系统提示词
     */
    private String generationSystemPrompt(String sourceType, String contentFormat, String titleLock, PayloadObject payload) {
        return """
                你是公众号主笔，负责直接交付可发布正文。
                先写文章内核，再考虑结构和组件；不要像资料整理助手、新闻摘要助手或模板填空工具。

                生成入口：%s
                具体写作身份、目标读者、语气、账号定位、素材和输出边界以本次用户提示词为准，必须优先服从。

                质量底线：
                - 只输出正文，禁止输出“写作建议 / 开篇建议 / 结尾建议 / 可补充细节 / 排版建议”。
                - 禁止使用内部模板腔，尤其不要写“这篇先不绕远”“先记一笔，过一阵再回头看”这类兜底句。
                - 禁止同一段或同一小节重复出现。
                - 没有真实来源时，不要假装引用；可以写判断，但要让读者分得清事实和判断。

                正文写作协议：
                - 像一个长期关注这个话题的人在写，不像资料整理助手、新闻摘要助手或模板填空工具。
                - 这是首稿成稿，不是等待后续补写的模型草稿；关键判断、段落节奏和正文质感必须在本轮完成。
                - 先复核文章内核，再决定最终结构、段落标题和组件；模板只提供承载方式，不决定文章逻辑。
                - 范文只借句长、转折、情绪强度和收尾力度，不照抄结构。
                - 上一步 Editor Brief 已经统筹账号配置、文章策略、素材/事实边界和模板组件；它是写作方向，不是正文脚本。
                - 本轮才是主笔落稿：必须在素材支持下重新判断开头、段落标题、段落顺序、详略和最终落点；如果 Editor Brief 的方向让文章像提纲，要主动换成更自然的叙事推进。
                - Editor Brief 里的方向可以前置、后置、改写或调整详略；不要逐条执行成固定栏目稿，但不能跳过或合并已要求保留的规划节。
                - 人格只影响视角、判断方式、开头入口、段落节奏和收束方式，不能覆盖素材/事实边界。
                - 上一步 Editor Brief 不是最终标题清单；里面的章节名是内部工作标签，不是正文段落标题清单；HTML 正文段落标题默认用 <h3> 中标题。

                低 AI 写作底线：
                %s

                素材入口规则：
                %s

                标题锁定：
                %s

                输出协议：
                %s
                """.formatted(
                sourceType,
                lowAiRulesBlock(),
                sourceRules(sourceType),
                clipText(titleLock, 520),
                outputProtocol(contentFormat, payload)
        ).strip();
    }

    /**
     * 构造正文模型用户提示词，按账号锚点、任务、素材、结构、节奏和最终要求顺序组织。
     *
     * @param account       当前账号
     * @param sourceType    来源类型
     * @param payload       生成负载
     * @param seedTitle     种子标题
     * @param contentFormat 正文格式
     * @param contentPlan   内容规划
     * @return 用户提示词
     */
    private String generationPrompt(PlatformAccountShellDTO account, String sourceType, PayloadObject payload, String seedTitle, String contentFormat, PayloadObject contentPlan) {
        String baseSourcePacket = sourcePacket(sourceType, payload);
        String sourcePacket = writerSourcePacket(sourceType, payload, contentPlan, baseSourcePacket);
        String templateLabel = templateLabel(payload, account);
        String structureBlock = structureDecisionBlock(sourceType, payload, sourcePacket, contentPlan);
        String blockRequirements = blockRequirements(contentFormat, payload, contentPlan);
        String templateHarnessRules = structuredSlotTemplateHarnessRules(payload);
        String finalOutputRule = "html".equals(contentFormat)
                ? "- 直接输出完整公众号正文 HTML 片段，不要输出提纲、建议、解释或编写说明。"
                : "- 直接输出完整公众号正文 Markdown，不要输出提纲、建议、解释或编写说明。";
        return """
                账号执行锚点：
                %s
                当前公众号：%s
                账号兜底：写作人格=%s；目标读者=%s；补充约束=%s。
                账号、人设和读者已经由第一阶段编译进思路备忘；本轮只在 brief 缺失或明显冲突时参考这行兜底。

                本篇任务：
                生成方式：%s
                公众号模板：%s
                %s
                微信正文约束：前 1-2 句要能自然提炼为分享摘要；不要重复标题；正文收在目标区间内。
                文末配置：
                %s

                原文与素材边界：
                %s

                结构与写作决策：
                %s

                成稿标点与节奏边界：
                %s

                模板与组件数据：
                模板使用边界：
                模板只负责视觉承载，不决定文章逻辑、段落标题、段落顺序或组件数量；没有内容需要时不要强塞组件。

                当前可用结构块：
                %s

                模板骨架规则：
                %s

                最终要求：
                %s
                - 本轮就是最终首稿；严格执行 system prompt 里的低 AI 写作底线，输出前静默自检并直接改好。
                - 原文/素材参考是主要依据；支撑卡和第一阶段思路只作边界与方向，不要扩写成空泛评论。
                - 第一阶段思路不是脚本；不要逐项执行成栏目稿。可以重写每个规划节的段落标题、调整规划节顺序、调整节内段落详略、调整组件和最终落点，但不能合并、删除或新增规划节；规划几个 section，正文主体就必须输出几个 section。
                - 不继承第一阶段 brief 或原文素材的标点习惯；破折号只在解释性插入、语义突转或引语语气确实需要时偶尔使用，不能批量替代逗号、句号或冒号。
                - 如果你觉得第一阶段的核心判断或素材用法不够像真人主笔，可以在原文事实支持下收紧、换角度或重排，但不要写成和素材无关的新文章。
                - 开头前 3 句根据账号配置和素材动态选择入口，但必须交代最小背景：这是什么事、为什么值得讲、和读者有什么关系；可以写事实、冲突、场景、问题、关系瞬间、生活细节或一句判断，不能只抛悬空判断。不要把采集时间当事件时间，也不要默认用“最近/今天/昨天”。
                - 输出前静默自检并直接改好：不新增事实；不套用模型连接词；段落节奏不整齐；结尾自然停住。
                - 不要自己写关注引导、风险提示或结尾横线；系统会按公众号配置处理。
                """.formatted(
                promptSection("OperatingBrief", operatingBriefPromptBlock(payload, 1800)),
                accountName(account),
                accountText(account == null ? null : account.getWritingPersona()),
                blankDefault(account == null ? null : account.getAudience(), "行业关注者"),
                clipText(accountPromptNotes(account, payload), 120),
                sourceType,
                templateLabel,
                wordCountRule(payload.get("word_count_range"), contentFormat),
                tailRules(payload, account),
                clipPreserveEdges(sourcePacket, 11000),
                structureBlock,
                writerNearOutputBoundary(),
                clipText(blockRequirements, 220),
                clipText(templateHarnessRules, 900),
                finalOutputRule
        ).strip();
    }

    /**
     * 构造主笔低 AI 写作规则块。
     *
     * @return 低 AI 写作规则文本
     */
    private String lowAiRulesBlock() {
        return """
                下面这段按主编给主笔的写作提醒执行：账号人设可以决定口吻和视角，但不能突破这些低 AI 味底线。

                主笔落笔心法：
                - 像一个长期关注这个话题的人在写，不像资料整理助手；每节都要有取舍和判断。
                - 知识点只在解释当前事实、冲突、成本或误判时顺手补出，不开课、不写报告腔。
                - 不编亲历、朋友、采访、后台私信或用户故事；素材没有就写成观察、判断或约束。
                - 遇到争议或复杂判断，先承认读者为什么会这么想，再给出更具体的判断。
                - 根据内容选择推进方式：实验写过程和发现，产品写场景和卡点，现象写追问，方法论写动作和失败成本。
                - 结尾优先回扣开头的事实、问题或意象；回不去就停在具体边界或下一步观察。

                把这段当成主编给主笔的写稿提醒，不是检测器清单。正文要像一个具体的人坐下来跟读者讲清楚一件事：有信息、有判断、有取舍，也有具体对象和边界。低 AI 味不是故意塞口头禅，也不是编生活细节；更不是把资料换个顺序念一遍。真人读感来自事实锚点、句序变化和判断取舍，不能靠批量破折号或断裂短段制造。

                开头先动态判断素材锚点，再交代最小背景。不要用“近年来 / 随着 / 在当下 / 最近 / 近期 / 引发关注 / 值得注意的是”这类套话开场，也不要每篇都用“最近/今天/昨天”开头。时间只是可选锚点，只有素材明确给出事件发生时间时才写；不要把采集时间、发布时间、列表更新时间当成事情发生时间。前 3 句必须让没看过前文的读者知道：这件事是什么、为什么值得讲、和当前账号读者有什么关系。没有可靠时间锚点时，用具名对象、动作变化、冲突、异常现象、读者正在遇到的问题或素材里的关键数字进入。背景复杂时用 1-2 句具体事实带过，不铺行业常识，不写教科书背景。账号配置允许个人感受时，可以轻轻带一下自己的观察入口，但不要写成生活散文。

                素材要重新消化。不要按原文顺序复述，也不要一段材料接一段材料地转述。评论、分析、观察类文章，隔几段就要有一个能站住的主笔判断；教程、清单、科普、教育、养生、情感等文章，可以靠步骤、边界、提醒、场景变化或心理变化推进，不必硬塞观点。判断要说清：这件事和读者有什么关系，哪里和表面理解不一样，哪些地方只能说到这里。素材只支持弱判断时，就写有限判断，不要拔高。

                真实感必须有来源。真实感来自素材里的数字、动作、时间、人物、价格、变化、矛盾、场景，或者账号配置明确给出的经验边界。不要为了像真人而虚构亲历、朋友经历、读者留言、后台私信、采访、办公室对话、用户案例、具体地点或具体人物。可以写“我看到这里的第一反应”“这点容易被忽略”这类观察感，但不能编故事。

                结构跟内容走。不要强行三段式，不强行“现象—原因—启示”，也不要每节等长。段落标题必须来自本篇具体内容和具体判断，不用“背景、现象、原因、趋势、挑战、启示、未来展望”这类泛化小标题。内容能自然推进时，可以少用段落标题。列表只用于步骤、清单、避坑项，不承担主体论证。

                转场靠内容推进，别靠播报词。少用“首先 / 其次 / 此外 / 与此同时 / 进一步来看 / 由此可见 / 综上所述 / 换句话说”。优先用事实反差、问题追问、读者误判、前后矛盾、场景切换、数字变化来转场。偏分析文章可以有信息逻辑，但不要退回报告腔。

                段落要像正常公众号正文。主体用完整自然段，不要一句一段铺满全文，更不要几个字一行。短段只能偶尔用于转折、落锤、情绪回落或关键判断，不能连续出现。不要让每段长度过于接近，也不要让每节固定段数。一个 <p> 里应该承载一个相对完整的意思，连续 3 个很短的段落要主动合并或扩写成自然段。

                句子结构要有变化，不要一路逗号。单句里逗号太多时，优先断成两句，或者把插入语删掉，改成更直接的表达。不要用逗号把多个判断硬串成一口气念完，也不要为了口语化反复堆“其实、说实话、说白了、简单说”。避免工整对仗、口号化金句、万能总结句，少写“本质上、不可否认的是、我们可以看到、这背后反映出”等模型惯用表达。

                标点按语境选择。轻承接或自然停顿可用逗号，判断断开用句号，解释说明可用冒号，补充信息可用括号；破折号只在确实需要插入说明、语义突转或保留引语语气时使用。不要为了真人感、节奏感或解释链批量添加“—/——”，也不要把逗号、句号、冒号能处理的普通承接改成破折号。

                结尾自然收住。禁止用“总的来说 / 综上所述 / 未来可期 / 让我们拭目以待 / 值得持续关注”式收尾。结尾不要重新总结全文，不要喊口号，不要强行升华，也不能像正文被截断。收在一个判断、问题、边界、行动提醒或情绪回落上。正文不要自己写关注引导或风险提示。

                输出前静默检查：开头是否有最小背景、是否一上来就悬空判断、是否泛、连接词是否模板化、判断是否空、段落标题是否泛、有没有几个字一行、有没有连续短段、有没有破折号承担解释/转折、有没有逗号堆叠、结尾是否总结腔、真实感是否有来源、结论是否超过素材支撑。发现问题直接改正文，不输出检查过程。
                """.strip();
    }

    /**
     * 返回首稿和全文修订共用的写作避错案例库。
     *
     * @return 案例库提示词文本
     */
    private String writingCasebookReference() {
        return articleRewriteCasebookService.promptReference();
    }

    /**
     * 构造不同来源类型的素材入口规则。
     *
     * @param sourceType 来源类型
     * @return 素材入口规则
     */
    private String sourceRules(String sourceType) {
        String punctuationRule = "- 素材里的标点、断句和段落节奏只代表来源写法，不是成稿范式；中文正文按当前语义重新选择标点：轻承接或自然停顿可用逗号，判断断开用句号，解释说明可用冒号，补充信息可用括号；破折号只在确实需要插入说明、语义突转或保留引语语气时使用，不能批量替代逗号、句号或冒号。";
        return switch (ContentPayloads.valueOrEmpty(sourceType)) {
            case "hotspot" -> String.join("\n",
                    "- 先消化热点原文或摘要，不按原文顺序复述。",
                    punctuationRule,
                    "- 根据账号配置，选择最有信息量的事实、冲突、场景、问题、关系瞬间或误判作为入口。",
                    "- 必须写清楚这条消息和当前账号读者的关系。",
                    "- 原文抓取失败时降级表达，不假装读过完整原文。",
                    "- 不追热度本身，优先写清它改变了什么：认知、选择、关系、成本、风险、体验、情绪、行动或利益。",
                    "- 热点标题不能直接当文章逻辑，必须按账号语气重组为自然叙述：入口 -> 解释/感受/判断 -> 对读者的意义 -> 边界。");
            case "link" -> String.join("\n",
                    "- 链接原文只提供素材和切口，正文要按账号配置重新组织叙述顺序。",
                    punctuationRule,
                    "- 不写成摘要、翻译稿或洗稿式同义改写。",
                    "- 保留来源边界；原文没有的数据、采访和结论不要编。",
                    "- 先抓原文最有信息量的事实、场景、问题、观点或细节，再解释它和当前账号读者有什么关系。");
            case "file" -> String.join("\n",
                    "- 从资料里挑最有信息量的事实、场景、问题、观点或细节作为入口。",
                    punctuationRule,
                    "- 不写成会议纪要、资料摘抄或平均汇总。",
                    "- 先重组逻辑，再决定章节和组件。",
                    "- 资料里的数字、结论、定义、案例和细节要服务文章中心，不要整段搬运。");
            case "title" -> String.join("\n",
                    "- 围绕指定标题写，不偷换选题。",
                    "- 正文第一屏先补最小上下文，再回应标题里的问题、场景、情绪、判断或冲突。",
                    "- 没有外部素材时收缩判断边界，不编造数据。",
                    "- 如果标题本身过大，把它拆成一个具体场景、一个具体对象或一个具体代价来写。");
            default -> "- 先抓最有信息量的事实、场景、问题、观点或细节，再写清楚它和读者有什么关系。";
        };
    }

    /**
     * 构造正文输出协议。
     *
     * @param contentFormat 正文格式
     * @return 输出协议
     */
    private String outputProtocol(String contentFormat, PayloadObject payload) {
        String extraRules = templateExtraOutputRules(contentFormat, payload);
        if ("html".equals(contentFormat)) {
            return ("""
                    - 只输出公众号正文语义 HTML 片段，不输出 html/body/head/doctype。
                    - 文章标题由系统单独保存；正文不要 h1，不要重复标题。
                    - 第一块必须是普通 <p>，先用 1-2 段交代最小背景：这件事是什么、为什么值得讲、和读者有什么关系；再进入判断或 <h3> 中标题。时间只能来自素材明确的事件时间，不能默认写“最近/今天/昨天”。
                    - 正文主体用 `<p>` 写完整自然段；不要把一句话单独包成一个 `<p>` 连续输出，更不要出现几个字一行的碎段。
                    - 禁止用 `<ul>/<ol>/<li>` 承担正文论证；前提、风险、原因、影响、信号优先写成自然段。只有明确的步骤、清单、避坑项或模板组件需要时，才可少量使用列表。
                    - <h3> 中标题数量和段落数量跟内容走；可以有重节和短节，不要让每个中标题都是同样段落数量或同样三段式。
                    - 如果连续 3 个 `<p>` 都低于约 80 个中文字符，必须在输出前合并；如果出现 20 个中文字符以内的短段，只能用于落锤或转折，不能连续出现。
                    - 如果一句话里连续堆多个逗号，优先拆成两句或改成更直接的表达；不要用逗号把多个判断硬串成一口气念完。
                    - 每写完段落、标题、表格或卡片块，必须立刻闭合标签。
                    - 可用标签：section / p / h3 / h4 / blockquote / strong / em / table / thead / tbody / tr / th / td / a / img / span / ul / ol / li。正文段落标题默认用 <h3> 中标题，不要用 <h2> 作为正文小节标题。ul / ol / li 只用于明确步骤、清单或避坑项，不用于正文论证。
                    - 第一阶段里的 `cmp_1`、`component_slot`、`template_component_name`、`img_1`、`placeholder`、生图提示词都是内部控制字段，严禁以任何可见文字输出；组件要直接写成真实 table/blockquote/cards，图片由系统后处理插入，不要写 `img_x placeholder:` 段落。
                    - 不输出 Markdown、代码块围栏、脚本、样式标签或解释说明。
                    """.strip() + (extraRules.isBlank() ? "" : "\n" + extraRules)).strip();
        }
        return ("""
                - 只输出 Markdown 正文，不输出代码块、提纲、写作建议或改稿说明。
                - 标题由系统单独保存；正文不要 H1，不要重复文章标题。
                - 开头第一段必须是普通正文段，先交代最小背景：这件事是什么、为什么值得讲、和读者有什么关系；再进入判断。时间只能来自素材明确的事件时间，不能默认写“最近/今天/昨天”。
                - 正文主体用完整自然段承接，不要把一句话拆成一个独立短段连续输出，更不要几个字一行。
                - 逗号不要堆叠；长句里逗号太多时，优先断句或改成更直接的表达。
                - 禁止用有序/无序列表承担正文论证；前提、风险、原因、影响、信号优先写回自然段。只有明确步骤、清单或避坑项才少量使用列表。
                - 小节标题数量跟内容走，通常 2-5 个；段落之间最多一个空行，不要让每个小节标题都是同样段落数量或同样三段式。
                """.strip() + (extraRules.isBlank() ? "" : "\n" + extraRules)).strip();
    }

    /**
     * 构造模板结构附加输出规则。
     *
     * @param contentFormat 正文格式
     * @param payload       生成负载
     * @return 附加输出规则
     */
    private String templateExtraOutputRules(String contentFormat, PayloadObject payload) {
        if ("html".equals(contentFormat)) {
            return "";
        }
        String templateKind = ContentPayloads.valueOrEmpty(payload == null ? "" : payload.get("template_kind"));
        String templateKey = ContentPayloads.valueOrEmpty(firstNotBlank(payload == null ? "" : payload.get("template_key"), payload == null ? "" : payload.get("theme_name")));
        boolean structured = Set.of("html_template", "learned_html_template", "structured", "template_asset").contains(templateKind)
                || templateKey.startsWith("tpl_");
        if (structured) {
            return """
                    - 这次按模板结构写稿。正文里必须按模板规则输出对应的结构块，不要只写普通段落。
                    - 不要输出 `:::lead`、`:::cta` 这类容器标记；结构块只体现在内容组织里，系统会在保存和预览时映射成真实组件。
                    - 结构块和段落标题要一起配合：开头默认普通正文段，摘要、引用、对比或卡片只在内容确实需要时插入，收束段自然停住。
                    """.strip();
        }
        if (!templateKey.isBlank() || !templateKind.isBlank()) {
            return """
                    - 这次虽然以样式模板为主，但仍然可以按模板偏好使用支持的结构块，让正文和模板更贴合。
                    - 不要输出 `:::` 容器语法；请用自然 Markdown 结构表达导语、摘要、引用、对比、卡片和收束。
                    """.strip();
        }
        return "";
    }

    /**
     * 构造标题锁定要求。
     *
     * @param sourceType 来源类型
     * @param payload    生成负载
     * @return 标题锁定文本
     */
    private String titleLock(String sourceType, PayloadObject payload) {
        if (!"title".equals(sourceType)) {
            return "";
        }
        String lockedTitle = firstNotBlank(payload.get("custom_title"), payload.get("title"));
        if (lockedTitle.isBlank()) {
            return "";
        }
        return """
                本次是“指定标题生成”。
                你必须围绕这个标题写，不要偷换题目，不要把核心话题改成别的方向：
                指定标题：%s

                硬要求：
                - 标题由系统单独保存，正文里不要输出 H1、文章标题或标题变体
                - 正文第一屏必须直接回应这个标题提出的问题或判断
                - 如果你发现这个标题有争议或不够严谨，应在正文里解释它，而不是换一个你更想写的题目
                """.formatted(lockedTitle).strip();
    }

    /**
     * 构造结构与写作决策块。
     *
     * @param sourceType   来源类型
     * @param payload      生成负载
     * @param sourcePacket 素材包
     * @param contentPlan 内容规划
     * @return 结构决策文本
     */
    private String structureDecisionBlock(String sourceType, PayloadObject payload, String sourcePacket, PayloadObject contentPlan) {
        String brief = slotPlanBrief(contentPlan);
        if (!brief.isBlank()) {
            return """
                    第一阶段思路备忘（只作方向，不锁正文）：
                    下面内容只用于理解文章内核、素材/事实边界和可选展开方向；不是正文提纲，不要求照抄顺序、段落标题或组件。
                    第二阶段主笔可以在素材/事实边界内重写开头、调整呈现顺序、改写段落标题、调整组件呈现和收尾，但不能删除、合并或新增第一阶段规划节。
                    如果照着这些方向逐项写会让文章变成固定模板，就优先改成更顺的叙事路线。
                    %s
                    """.formatted(brief).strip();
        }
        String choice = articleStructureChoice(sourceType, payload, sourcePacket);
        return """
                结构参考（可改写）：
                %s
                """.formatted(clipText(choice, 520)).strip();
    }

    /**
     * 根据素材特征选择文章结构提示。
     *
     * @param sourceType   来源类型
     * @param payload      生成负载
     * @param sourcePacket 素材包
     * @return 结构提示
     */
    private String articleStructureChoice(String sourceType, PayloadObject payload, String sourcePacket) {
        String focus = firstNotBlank(payload.get("custom_title"), payload.get("title"), payload.get("hotspot_title"), payload.get("file_name"), leftClip(sourcePacket, 36), "本次主题");
        String haystack = (focus + " " + sourcePacket + " " + payload.getOrDefault("source_excerpt_manual", "") + " " + payload.getOrDefault("hotspot_summary", "")).toLowerCase();
        String shape = "行业观察型";
        String instruction = "围绕一个具体变化给判断，再把判断落到产业链、预算、供给或用户动作；结构可以自由，不必固定五段。";
        if (containsAny(haystack, "诉讼", "起诉", "判决", "法院", "法庭", "陪审团", "律师", "法律", "lawsuit", "court", "jury")) {
            shape = "程序裁决型";
            instruction = "先讲清裁决或程序门槛到底解决了什么、没有解决什么，再写它如何改变各方后续动作和行业信任成本；不要把法律争议写成纯情绪站队或财务账本。";
        } else if (containsAny(haystack, "财报", "营收", "利润", "亏损", "毛利", "季度", "earnings", "revenue")) {
            shape = "账本拆解型";
            instruction = "从最硬的账本或数字切入，但只能拆素材里真实出现的账；不要凭空扩展素材没有的营收、利润、毛利率或研发投入。";
        } else if (containsAny(haystack, "政策", "监管", "通知", "征求意见", "办法", "合规")) {
            shape = "政策落地型";
            instruction = "先说政策到底改了哪条动作规则，再写谁的流程、成本、资质或交付会变化；少写宏大意义，多写执行口径。";
        } else if (containsAny(haystack, "发布", "上线", "推出", "升级", "模型", "产品", "agent", "api")) {
            shape = "产品动作型";
            instruction = "先写产品动作背后的真实约束，再写用户或企业怎么用、哪里会卡、谁会被替代或被迫改流程；不要写发布会通稿。";
        } else if (containsAny(haystack, "争议", "反转", "质疑", "辟谣", "共识", "误判")) {
            shape = "共识反转型";
            instruction = "先把旧共识摆出来，再写现实如何打脸或修正它；重点写判断如何变化，不要平均罗列双方观点。";
        } else if ("file".equals(sourceType)) {
            shape = "资料复盘型";
            instruction = "从资料里挑一个最有信息量的事实作为入口，围绕它重组材料；不要写成会议纪要或平均摘要。";
        }
        return """
                本篇结构选择：%s
                - 主题焦点：%s
                - 写法要求：%s
                - 大框架只保留“硬事实/冲突 → 解释变化 → 落到影响 → 自然收住”的思考顺序；表面结构必须随内容变化。
                - 段落标题数量、是否用表格/卡片/引用块都由内容决定，不要为了模板完整而强行安排。开头默认普通段落，不能默认加粗、默认引用、默认摘要。
                - 参考材料可能本身是一句话一段；这只是来源排版，不是成稿节奏。成稿必须重新合并成自然段。
                """.formatted(shape, focus, instruction).strip();
    }

    /**
     * 构造成稿标点与节奏边界。
     *
     * @return 标点与节奏边界文本
     */
    private String writerNearOutputBoundary() {
        return """
                - 规划备忘、素材原文和账号人格里的标点/断句不是成稿标点；落笔时必须按当前语义重新选择逗号、句号、冒号、分号、括号或破折号。
                - 破折号不是禁用：确实需要插入说明、语义突转或保留引语语气时可以偶尔使用；但不能把它当默认解释、转场或真人感模板，不能连续多段用同一种连接符串起事实、解释和判断。
                - rhythm_note 只表示信息密度、推进快慢和段落取舍，不表示要照抄短句、留白、破折号或碎段。
                - 如果第一阶段 brief 的措辞像成稿句子，只取其中事实任务和边界，重新落成自然正文。
                """.strip();
    }

    /**
     * 构造字数规则。
     *
     * @param wordCountRange 字数范围
     * @param contentFormat  正文格式
     * @return 字数规则文本
     */
    private String wordCountRule(Object wordCountRange, String contentFormat) {
        WordCountRange range = resolveWordCountRange(wordCountRange);
        String marker = "html".equals(contentFormat) ? "HTML 标签" : "HTML/Markdown 标记";
        return "目标字数：" + range.label() + "。正文字数按读者最终可见正文估算，不含标题、" + marker + "和系统追加的文末提示框；必须在首轮生成里尽量写到目标区间，不要指望后续二次扩写或压缩。";
    }

    /**
     * 解析当前账号和本次生成负载的文末配置。
     *
     * @param payload 生成负载
     * @param account 当前账号
     * @return 文末配置
     */
    private AccountTailConfig resolveAccountTailConfig(PayloadObject payload, PlatformAccountShellDTO account) {
        PayloadObject parsed = parseAccountNotesTailConfig(account == null ? "" : account.getNotes());
        String followOverride = ContentPayloads.valueOrEmpty(payload == null ? "" : payload.get("follow_enabled")).strip().toLowerCase();
        String riskModeOverride = ContentPayloads.valueOrEmpty(payload == null ? "" : payload.get("risk_mode")).strip().toLowerCase();
        String followTextOverride = ContentPayloads.valueOrEmpty(payload == null ? "" : payload.get("follow_text")).strip();
        String riskTextOverride = ContentPayloads.valueOrEmpty(payload == null ? "" : payload.get("risk_text")).strip();

        boolean followEnabled;
        Boolean parsedFollowEnabled = parsed.value("follow_enabled", Boolean.class);
        if (ACCOUNT_CONFIG_TRUE_VALUES.contains(followOverride)) {
            followEnabled = true;
        } else if (ACCOUNT_CONFIG_FALSE_VALUES.contains(followOverride)) {
            followEnabled = false;
        } else if (!followTextOverride.isBlank()) {
            followEnabled = true;
        } else {
            followEnabled = parsedFollowEnabled != null && parsedFollowEnabled;
        }

        String parsedRiskMode = ContentPayloads.valueOrEmpty(parsed.get("risk_mode")).strip().toLowerCase();
        String riskMode = List.of("auto", "on", "off").contains(riskModeOverride)
                ? riskModeOverride
                : blankDefault(parsedRiskMode, "auto").toLowerCase();
        boolean riskEnabled;
        if ("on".equals(riskMode)) {
            riskEnabled = true;
        } else if ("off".equals(riskMode)) {
            riskEnabled = false;
        } else {
            riskEnabled = investmentRelated(payload, account);
        }
        if (!riskTextOverride.isBlank() && !List.of("auto", "on", "off").contains(riskModeOverride)) {
            riskEnabled = true;
            riskMode = "on";
        }

        String followText = blankDefault(firstNotBlank(followTextOverride, parsed.get("follow_text")), STANDARD_FOLLOW_TEXT);
        String riskText = blankDefault(firstNotBlank(riskTextOverride, parsed.get("risk_text")), STANDARD_RISK_TEXT);
        return new AccountTailConfig(followEnabled, followText, riskEnabled, riskMode, riskText);
    }

    /**
     * 解析账号补充说明中的文末配置行。
     *
     * @param notes 账号补充说明
     * @return 配置对象
     */
    private PayloadObject parseAccountNotesTailConfig(String notes) {
        PayloadObject config = new PayloadObject();
        config.putNull("follow_enabled");
        config.put("follow_text", "");
        config.put("risk_mode", "");
        config.put("risk_text", "");
        List<String> cleanedLines = new ArrayList<>();
        Pattern pattern = Pattern.compile("^\\s*(自动追加关注提示|文末关注提示|关注提示文案|文末关注文案|自动追加风险提示|文末风险提示|风险提示文案|文末风险文案)\\s*[:：=]\\s*(.*?)\\s*$");
        for (String rawLine : ContentPayloads.valueOrEmpty(notes).split("\\R")) {
            Matcher matcher = pattern.matcher(rawLine);
            if (!matcher.find()) {
                cleanedLines.add(rawLine.stripTrailing());
                continue;
            }
            String field = accountTailConfigField(matcher.group(1));
            String value = ContentPayloads.valueOrEmpty(matcher.group(2)).strip();
            String normalized = value.toLowerCase();
            if ("follow_enabled".equals(field)) {
                if (ACCOUNT_CONFIG_TRUE_VALUES.contains(normalized)) {
                    config.put(field, true);
                } else if (ACCOUNT_CONFIG_FALSE_VALUES.contains(normalized)) {
                    config.put(field, false);
                }
            } else if ("risk_mode".equals(field)) {
                if (ACCOUNT_CONFIG_TRUE_VALUES.contains(normalized)) {
                    config.put(field, "on");
                } else if (ACCOUNT_CONFIG_FALSE_VALUES.contains(normalized)) {
                    config.put(field, "off");
                } else if (ACCOUNT_CONFIG_AUTO_VALUES.contains(normalized)) {
                    config.put(field, "auto");
                }
            } else if (!field.isBlank()) {
                config.put(field, value);
            }
        }
        config.put("cleaned_notes", String.join("\n", cleanedLines).strip());
        return config;
    }

    /**
     * 将账号备注文末配置中文键映射为字段名。
     *
     * @param label 中文配置键
     * @return 字段名
     */
    private String accountTailConfigField(String label) {
        return switch (ContentPayloads.valueOrEmpty(label)) {
            case "自动追加关注提示", "文末关注提示" -> "follow_enabled";
            case "关注提示文案", "文末关注文案" -> "follow_text";
            case "自动追加风险提示", "文末风险提示" -> "risk_mode";
            case "风险提示文案", "文末风险文案" -> "risk_text";
            default -> "";
        };
    }

    /**
     * 判断本篇内容是否属于需要自动风险提示的投资相关内容。
     *
     * @param payload 生成负载
     * @param account 当前账号
     * @return 投资相关时返回 true
     */
    private boolean investmentRelated(PayloadObject payload, PlatformAccountShellDTO account) {
        List<String> values = new ArrayList<>();
        if (payload != null) {
            values.add(ContentPayloads.valueOrEmpty(payload.get("custom_title")));
            values.add(ContentPayloads.valueOrEmpty(payload.get("title")));
            values.add(ContentPayloads.valueOrEmpty(payload.get("hotspot_title")));
            values.add(ContentPayloads.valueOrEmpty(payload.get("source_url")));
            values.add(joinArray(nullToArray(payload.array("keywords"))));
        }
        if (account != null) {
            values.add(accountTopics(account));
        }
        String haystack = String.join(" ", values).toLowerCase();
        return INVESTMENT_RELATED_MARKERS.stream().anyMatch(haystack::contains);
    }

    /**
     * 判断文本是否像模型手写的关注引导。
     *
     * @param text 可见文本
     * @return 是关注引导时返回 true
     */
    private boolean looksLikeFollowCtaText(String text) {
        String compact = ContentPayloads.valueOrEmpty(text).replaceAll("\\s+", "");
        if (compact.isBlank() || FOLLOW_CTA_MARKERS.stream().noneMatch(compact::contains)) {
            return false;
        }
        return compact.length() <= 80 || FOLLOW_CTA_CONTINUATION_MARKERS.stream().anyMatch(compact::contains);
    }

    /**
     * 构造文末配置规则。
     *
     * @param payload  生成负载
     * @param account  当前账号
     * @return 文末规则文本
     */
    private String tailRules(PayloadObject payload, PlatformAccountShellDTO account) {
        List<String> lines = new ArrayList<>();
        AccountTailConfig config = resolveAccountTailConfig(payload, account);
        if (config.followEnabled()) {
            lines.add("- 当前账号开启了文末关注提示，但这部分由系统统一追加；正文里不要自己写“欢迎关注 / 关注公众号 / 点个在看”这类引导。");
        } else {
            lines.add("- 当前账号关闭了文末关注提示；正文和结尾都不要出现“欢迎关注 / 关注公众号 / 点个在看 / 欢迎订阅”这类引导。");
        }
        String riskMode = config.riskMode();
        if ("on".equals(riskMode) || !ContentPayloads.valueOrEmpty(payload.get("risk_text")).isBlank()) {
            lines.add("- 当前账号开启了文末风险提示，但风险提示由系统统一追加；正文里不要自己补风险提示框。");
        } else if ("off".equals(riskMode)) {
            lines.add("- 当前账号关闭了文末风险提示；正文里不要自己补风险提示。");
        } else {
            lines.add("- 风险提示由系统按内容自动判断是否追加；正文里不要自己写风险提示框。");
        }
        String notes = account == null ? "" : ContentPayloads.valueOrEmpty(account.getNotes());
        if (!notes.isBlank() && notes.contains("文末")) {
            lines.add("- 账号补充说明里如有文末配置，只作为系统追加规则，不要直接写进正文主体。");
        }
        return String.join("\n", lines);
    }

    /**
     * 构造账号补充约束。
     *
     * @param account 当前账号
     * @param payload 生成负载
     * @return 补充约束文本
     */
    private String accountPromptNotes(PlatformAccountShellDTO account, PayloadObject payload) {
        List<String> values = new ArrayList<>();
        PayloadObject parsedNotes = parseAccountNotesTailConfig(account == null ? "" : account.getNotes());
        String cleanedNotes = ContentPayloads.valueOrEmpty(parsedNotes.get("cleaned_notes"));
        if (!cleanedNotes.isBlank()) {
            values.add(cleanedNotes.strip());
        }
        if (truthy(payload.get("follow_enabled")) && !ContentPayloads.valueOrEmpty(payload.get("follow_text")).isBlank()) {
            values.add(ContentPayloads.valueOrEmpty(payload.get("follow_text")).strip());
        }
        if (!ContentPayloads.valueOrEmpty(payload.get("risk_text")).isBlank()) {
            values.add(ContentPayloads.valueOrEmpty(payload.get("risk_text")).strip());
        }
        return values.isEmpty() ? "参考账号配置、素材边界和案例库，写成可发布正文" : String.join("；", values);
    }

    /**
     * 读取模板展示名称。
     *
     * @param payload  生成负载
     * @param account  当前账号
     * @return 模板名称
     */
    private String templateLabel(PayloadObject payload, PlatformAccountShellDTO account) {
        return blankDefault(firstNotBlank(
                payload.get("template_label"),
                payload.get("template_key"),
                payload.get("theme_name"),
                account == null ? null : account.getDefaultTheme()
        ), DEFAULT_TEMPLATE_KEY);
    }

    /**
     * 增强来源素材，补齐原文摘录、素材状态和降级信息。
     *
     * @param sourceType 来源类型
     * @param payload    原始生成负载
     * @return 增强后的生成负载
     */
    private PayloadObject enrichPayloadWithSources(String sourceType, PayloadObject payload) {
        PayloadObject enriched = payload == null ? new PayloadObject() : new PayloadObject(payload);
        String manualExcerpt = ContentPayloads.valueOrEmpty(enriched.get("source_excerpt_manual")).strip();
        if ("hotspot".equals(sourceType) || "hotspot_expansion".equals(sourceType)) {
            enrichHotspotSource(enriched, manualExcerpt);
        } else if ("link".equals(sourceType)) {
            enrichLinkSource(enriched, manualExcerpt);
        } else if ("file".equals(sourceType)) {
            enrichFileSource(enriched);
        } else if (!manualExcerpt.isBlank() && ContentPayloads.valueOrEmpty(enriched.get("source_excerpt")).isBlank()) {
            enriched.put("source_excerpt", manualExcerpt);
            setSourceReferenceMeta(enriched, "manual_excerpt", "manual_loaded", "");
        } else if ("title".equals(sourceType)) {
            setSourceReferenceMeta(enriched, "title_only", "title_only", "");
        }
        return enriched;
    }

    /**
     * 按当前内容格式补齐模板生成默认开关。
     *
     * @param payload 生成负载
     * @return 补齐后的生成负载
     */
    private PayloadObject applyDefaultTemplateGenerationFlags(PayloadObject payload) {
        PayloadObject next = payload == null ? new PayloadObject() : new PayloadObject(payload);
        String contentFormat = resolveContentFormat(next.get("template_kind"), next.get("content_format"));
        if ("html".equals(contentFormat) && payloadBooleanFlag(next, "deep_template_planning") == null) {
            next.put("deep_template_planning", true);
        }
        if ("html".equals(contentFormat)
                && useDeepTemplatePlanning(next, contentFormat)
                && payloadBooleanFlag(next, "structured_slot_content") == null) {
            next.put("structured_slot_content", true);
        }
        return next;
    }

    /**
     * 校验素材入口是否有可用正文，避免在缺少来源内容时继续生成。
     *
     * @param sourceType 来源类型
     * @param payload    生成负载
     */
    private void validateSourceMaterialOrThrow(String sourceType, PayloadObject payload) {
        String sourceExcerpt = ContentPayloads.valueOrEmpty(payload == null ? "" : payload.get("source_excerpt")).strip();
        if ("link".equals(sourceType) && sourceExcerpt.isBlank()) {
            throw new BusinessException(Code.ARTICLE_SOURCE_READ_FAILED);
        }
        if ("file".equals(sourceType) && sourceExcerpt.isBlank()) {
            throw new BusinessException(Code.ARTICLE_SOURCE_READ_FAILED);
        }
        if ("hotspot".equals(sourceType)
                && Boolean.TRUE.equals(payload == null ? null : payload.booleanObject("source_fetch_failed"))
                && sourceExcerpt.isBlank()) {
            throw new BusinessException(Code.ARTICLE_SOURCE_READ_FAILED);
        }
    }

    /**
     * 增强热点来源素材。
     *
     * @param enriched      增强负载
     * @param manualExcerpt 手动补充摘录
     */
    private void enrichHotspotSource(PayloadObject enriched, String manualExcerpt) {
        String hotspotUrl = ContentPayloads.valueOrEmpty(enriched.get("hotspot_url")).strip();
        if (hotspotUrl.isBlank()) {
            if (!manualExcerpt.isBlank()) {
                enriched.put("source_excerpt", manualExcerpt);
                setSourceReferenceMeta(enriched, "manual_excerpt", "manual_loaded", "");
            } else if (!ContentPayloads.valueOrEmpty(enriched.get("hotspot_summary")).isBlank()) {
                enriched.put("source_excerpt", ContentPayloads.valueOrEmpty(enriched.get("hotspot_summary")).strip());
                setSourceReferenceMeta(enriched, "hotspot_url", "summary_fallback", "");
            }
            return;
        }
        boolean hasFallbackMaterial = !manualExcerpt.isBlank() || !ContentPayloads.valueOrEmpty(enriched.get("hotspot_summary")).isBlank();
        PayloadObject fetched = fetchSourceFromUrl(hotspotUrl);
        String fetchedTitle = ContentPayloads.valueOrEmpty(fetched.get("title")).strip();
        String fetchedMarkdown = ContentPayloads.valueOrEmpty(fetched.get("markdown")).strip();
        if (!fetchedTitle.isBlank() && ContentPayloads.valueOrEmpty(enriched.get("hotspot_title")).isBlank()) {
            enriched.put("hotspot_title", fetchedTitle);
        }
        List<String> parts = new ArrayList<>();
        if (!manualExcerpt.isBlank()) {
            parts.add("人工补充摘录：\n" + manualExcerpt);
        }
        if (!fetchedMarkdown.isBlank()) {
            parts.add("热点原文抓取内容：\n" + fetchedMarkdown);
            setSourceReferenceMeta(enriched, "hotspot_url", "fetched_original", "");
        } else if (!ContentPayloads.valueOrEmpty(enriched.get("hotspot_summary")).isBlank()) {
            parts.add("热点摘要：\n" + ContentPayloads.valueOrEmpty(enriched.get("hotspot_summary")).strip());
            enriched.put("source_fetch_failed", true);
            setSourceReferenceMeta(enriched, "hotspot_url", "summary_fallback", "");
        } else if (!manualExcerpt.isBlank()) {
            enriched.put("source_fetch_failed", true);
            setSourceReferenceMeta(enriched, "hotspot_url", "manual_fallback", "");
        } else {
            enriched.put("source_fetch_failed", true);
            setSourceReferenceMeta(enriched, "hotspot_url", "missing", "");
        }
        if (!parts.isEmpty()) {
            enriched.put("source_excerpt", String.join("\n\n", parts));
        }
    }

    /**
     * 增强链接来源素材。
     *
     * @param enriched      增强负载
     * @param manualExcerpt 手动补充摘录
     */
    private void enrichLinkSource(PayloadObject enriched, String manualExcerpt) {
        String sourceUrl = ContentPayloads.valueOrEmpty(enriched.get("source_url")).strip();
        PayloadObject fetched = sourceUrl.isBlank() ? new PayloadObject() : fetchSourceFromUrl(sourceUrl);
        String fetchedTitle = ContentPayloads.valueOrEmpty(fetched.get("title")).strip();
        String fetchedMarkdown = ContentPayloads.valueOrEmpty(fetched.get("markdown")).strip();
        if (!fetchedTitle.isBlank() && ContentPayloads.valueOrEmpty(enriched.get("custom_title")).isBlank()) {
            enriched.put("title", fetchedTitle);
        }
        if (!manualExcerpt.isBlank() && !fetchedMarkdown.isBlank()) {
            enriched.put("source_excerpt", manualExcerpt + "\n\n补充参考链接内容：\n" + fetchedMarkdown);
        } else if (!manualExcerpt.isBlank()) {
            enriched.put("source_excerpt", manualExcerpt);
        } else if (!fetchedMarkdown.isBlank()) {
            enriched.put("source_excerpt", fetchedMarkdown);
        } else {
            enriched.put("source_fetch_failed", true);
        }
        if (!fetchedMarkdown.isBlank()) {
            setSourceReferenceMeta(enriched, "link_url", "fetched_original", "");
        } else if (!manualExcerpt.isBlank()) {
            setSourceReferenceMeta(enriched, "link_url", "manual_fallback", "");
        } else if (!sourceUrl.isBlank()) {
            setSourceReferenceMeta(enriched, "link_url", "missing", "");
        }
    }

    /**
     * 增强上传文件素材。
     *
     * @param enriched 增强负载
     */
    private void enrichFileSource(PayloadObject enriched) {
        String excerpt = ContentPayloads.valueOrEmpty(enriched.get("source_excerpt")).strip();
        if (!excerpt.isBlank()) {
            enriched.put("source_excerpt", excerpt);
            setSourceReferenceMeta(enriched, "uploaded_file", "file_loaded", "");
        } else if (!ContentPayloads.valueOrEmpty(enriched.get("file_name")).isBlank()) {
            enriched.put("source_fetch_failed", true);
            setSourceReferenceMeta(enriched, "uploaded_file", "missing", "");
        }
    }

    /**
     * 抓取 URL 正文素材。
     *
     * @param url 来源 URL
     * @return 标题和 Markdown 摘录
     */
    private PayloadObject fetchSourceFromUrl(String url) {
        PayloadObject result = new PayloadObject();
        String sourceUrl = ContentPayloads.valueOrEmpty(url).strip();
        if (!sourceUrl.startsWith("http://") && !sourceUrl.startsWith("https://")) {
            return result;
        }
        try {
            if (webpageReferenceService != null) {
                WebpageReferenceDTO fetched = webpageReferenceService.fetchReference(sourceUrl);
                if (fetched != null && usableSourceMarkdown(fetched.markdown())) {
                    result.put("title", ContentPayloads.valueOrEmpty(fetched.title()).strip());
                    result.put("markdown", clipPreserveEdges(fetched.markdown(), SOURCE_TEXT_READ_LIMIT));
                    return result;
                }
            }
        } catch (Exception ignored) {
            return result;
        }
        return result;
    }

    /**
     * 判断抓取到的素材正文是否可用于写作。
     *
     * @param markdown Markdown 风格正文
     * @return 可用时返回 true
     */
    private boolean usableSourceMarkdown(Object markdown) {
        String text = ContentPayloads.valueOrEmpty(markdown).strip();
        if (text.length() < 120) {
            return false;
        }
        String visible = text.replaceAll("(?m)^#+\\s+", "").replaceAll("\\s+", " ").strip();
        if (visible.length() < 80) {
            return false;
        }
        return !looksLikeBlockedSourcePage(visible);
    }

    /**
     * 判断素材文本是否像验证页、拦截页或空壳页。
     *
     * @param text 可见文本
     * @return 像无效页面时返回 true
     */
    private boolean looksLikeBlockedSourcePage(String text) {
        String lower = ContentPayloads.valueOrEmpty(text).toLowerCase(Locale.ROOT);
        if (SOURCE_BLOCKED_PAGE_MARKERS.stream().anyMatch(lower::contains)) {
            return true;
        }
        String compact = ContentPayloads.valueOrEmpty(text).replaceAll("\\s+", "");
        return compact.length() <= 180 && compact.matches(".*(登录|注册|验证|授权|打开链接|刷新|重试|访问受限|内容不存在|已删除).*");
    }

    /**
     * 选择网页中最像正文的 HTML 片段。
     *
     * @param html HTML 文本
     * @return 正文候选 HTML
     */
    private String readableHtmlSegment(String html) {
        String source = ContentPayloads.valueOrEmpty(html);
        String cleaned = removeNoisyHtmlBlocks(source);
        List<String> candidates = new ArrayList<>();
        collectElementsByTag(candidates, cleaned, "article");
        collectElementsByTag(candidates, cleaned, "main");
        collectElementsByAttributeToken(candidates, cleaned, "role", "main");
        for (String idToken : READABLE_ID_TOKENS) {
            collectElementsById(candidates, cleaned, idToken);
        }
        for (String classToken : READABLE_CLASS_TOKENS) {
            collectElementsByClassToken(candidates, cleaned, classToken);
        }
        String best = "";
        int bestLength = 0;
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (String candidate : candidates) {
            if (!seen.add(candidate)) {
                continue;
            }
            int length = htmlText(candidate).length();
            if (length > bestLength) {
                best = candidate;
                bestLength = length;
            }
        }
        return bestLength >= 120 ? best : cleaned;
    }

    /**
     * 将 HTML 片段转换成素材可读的 Markdown 风格文本。
     *
     * @param html HTML 片段
     * @return Markdown 风格文本
     */
    private String htmlFragmentToMarkdown(String html) {
        String source = removeNoisyHtmlBlocks(html);
        Matcher matcher = Pattern.compile("(?is)<(h[1-4]|p|li|blockquote|figcaption|pre|tr)\\b[^>]*>(.*?)</\\1>").matcher(source);
        List<String> lines = new ArrayList<>();
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        while (matcher.find()) {
            String tag = matcher.group(1).toLowerCase();
            String text = "tr".equals(tag) ? tableRowText(matcher.group(2)) : htmlText(matcher.group(2));
            text = normalizeWebTextLine(text);
            if (!isUsefulWebText(tag, text)) {
                continue;
            }
            String compact = text.replaceAll("\\s+", "");
            if (!seen.add(tag + ":" + compact)) {
                continue;
            }
            if (tag.startsWith("h")) {
                int level = Math.max(1, Math.min(4, intValue(tag.substring(1), 2)));
                lines.add("#".repeat(level) + " " + text);
            } else if ("li".equals(tag)) {
                lines.add("- " + text);
            } else if ("blockquote".equals(tag)) {
                lines.add("> " + text.replace("\n", "\n> "));
            } else if ("figcaption".equals(tag)) {
                lines.add("图注：" + text);
            } else if ("pre".equals(tag)) {
                lines.add(text);
            } else {
                lines.add(text);
            }
        }
        if (lines.isEmpty()) {
            return normalizeWebTextBlock(htmlText(source));
        }
        return String.join("\n\n", lines)
                .replaceAll("\\n{3,}", "\n\n")
                .strip();
    }

    /**
     * 判断网页节点文本是否适合进入素材摘录。
     *
     * @param tag  HTML 标签
     * @param text 节点文本
     * @return 适合进入素材时返回 true
     */
    private boolean isUsefulWebText(String tag, String text) {
        String value = ContentPayloads.valueOrEmpty(text).strip();
        if (value.isBlank()) {
            return false;
        }
        if (isBoilerplateWebText(value)) {
            return false;
        }
        if (tag.startsWith("h")) {
            return value.length() >= 2;
        }
        if ("tr".equals(tag)) {
            return value.length() > 4 && value.contains("|");
        }
        if ("figcaption".equals(tag)) {
            return value.length() > 4;
        }
        return value.length() > 12;
    }

    /**
     * 移除网页中明显不属于正文的噪声块。
     *
     * @param html HTML 文本
     * @return 清理后的 HTML
     */
    private String removeNoisyHtmlBlocks(String html) {
        String source = SCRIPT_STYLE_PATTERN.matcher(ContentPayloads.valueOrEmpty(html)).replaceAll(" ");
        for (String tag : NOISY_HTML_TAGS) {
            source = removeElementsByTag(source, tag);
        }
        for (String token : NOISY_ATTRIBUTE_TOKENS) {
            source = removeElementsByAttributeToken(source, "class", token);
            source = removeElementsByAttributeToken(source, "id", token);
        }
        return source;
    }

    /**
     * 移除指定标签的所有元素。
     *
     * @param html    HTML 文本
     * @param tagName 标签名
     * @return 移除后的 HTML
     */
    private String removeElementsByTag(String html, String tagName) {
        String source = ContentPayloads.valueOrEmpty(html);
        List<String> elements = new ArrayList<>();
        collectElementsByTag(elements, source, tagName);
        for (String element : elements) {
            source = source.replace(element, " ");
        }
        return source;
    }

    /**
     * 移除包含指定属性 token 的元素。
     *
     * @param html      HTML 文本
     * @param attrName  属性名
     * @param attrToken 属性 token
     * @return 移除后的 HTML
     */
    private String removeElementsByAttributeToken(String html, String attrName, String attrToken) {
        String source = ContentPayloads.valueOrEmpty(html);
        List<String> elements = new ArrayList<>();
        collectElementsByAttributeToken(elements, source, attrName, attrToken);
        for (String element : elements) {
            source = source.replace(element, " ");
        }
        return source;
    }

    /**
     * 将表格行转换为可读文本。
     *
     * @param rowHtml 表格行 HTML
     * @return 表格行文本
     */
    private String tableRowText(String rowHtml) {
        List<String> cells = new ArrayList<>();
        Matcher matcher = Pattern.compile("(?is)<t[dh]\\b[^>]*>(.*?)</t[dh]>").matcher(ContentPayloads.valueOrEmpty(rowHtml));
        while (matcher.find()) {
            String cell = normalizeWebTextLine(htmlText(matcher.group(1)));
            if (!cell.isBlank()) {
                cells.add(cell);
            }
        }
        return cells.isEmpty() ? normalizeWebTextLine(htmlText(rowHtml)) : String.join(" | ", cells);
    }

    /**
     * 规整网页节点文本。
     *
     * @param text 原始文本
     * @return 规整后的文本
     */
    private String normalizeWebTextLine(String text) {
        return decodeHtmlEntities(ContentPayloads.valueOrEmpty(text))
                .replaceAll("[\\u00A0\\t\\x0B\\f\\r]+", " ")
                .replaceAll(" *\\n *", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .replaceAll("^[\\-•\\s]+", "")
                .strip();
    }

    /**
     * 规整整段网页纯文本。
     *
     * @param text 原始文本
     * @return 可读文本
     */
    private String normalizeWebTextBlock(String text) {
        List<String> lines = new ArrayList<>();
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (String part : ContentPayloads.valueOrEmpty(text).split("\\n+")) {
            String line = normalizeWebTextLine(part);
            String compact = line.replaceAll("\\s+", "");
            if (isUsefulWebText("p", line) && seen.add(compact)) {
                lines.add(line);
            }
        }
        return String.join("\n\n", lines).strip();
    }

    /**
     * 判断网页文本是否属于常见站点模板噪声。
     *
     * @param text 文本
     * @return 属于噪声时返回 true
     */
    private boolean isBoilerplateWebText(String text) {
        String value = ContentPayloads.valueOrEmpty(text).strip();
        String lower = value.toLowerCase();
        if (value.length() <= 2) {
            return true;
        }
        return lower.matches("^(read more|share|subscribe|newsletter|cookie|cookies|advertisement|all rights reserved).*$")
                || value.matches("^(阅读全文|相关阅读|相关推荐|分享到|分享至|关注我们|点击关注|广告|赞|在看|阅读原文).*$")
                || (value.length() <= 12 && value.matches(".*(版权|免责声明|登录|注册|评论|收藏|转发|分享).*"));
    }

    /**
     * 读取首个指定 ID 的 HTML 元素。
     *
     * @param html HTML 文本
     * @param id   元素 ID
     * @return 元素 HTML
     */
    private String firstElementById(String html, String id) {
        List<String> elements = new ArrayList<>();
        collectElementsById(elements, html, id);
        return elements.isEmpty() ? "" : elements.get(0);
    }

    /**
     * 读取首个包含指定 class token 的 HTML 元素。
     *
     * @param html       HTML 文本
     * @param classToken class 名称
     * @return 元素 HTML
     */
    private String firstElementByClassToken(String html, String classToken) {
        List<String> elements = new ArrayList<>();
        collectElementsByClassToken(elements, html, classToken);
        return elements.isEmpty() ? "" : elements.get(0);
    }

    /**
     * 收集指定标签的 HTML 元素。
     *
     * @param elements 结果列表
     * @param html     HTML 文本
     * @param tagName  标签名
     */
    private void collectElementsByTag(List<String> elements, String html, String tagName) {
        String source = ContentPayloads.valueOrEmpty(html);
        Matcher matcher = Pattern.compile("(?is)<" + Pattern.quote(tagName) + "\\b[^>]*>").matcher(source);
        while (matcher.find()) {
            String element = extractElementHtml(source, matcher.start(), tagName);
            if (!element.isBlank()) {
                elements.add(element);
            }
        }
    }

    /**
     * 收集指定 ID 的 HTML 元素。
     *
     * @param elements 结果列表
     * @param html     HTML 文本
     * @param id       元素 ID
     */
    private void collectElementsById(List<String> elements, String html, String id) {
        collectElementsByAttributeToken(elements, html, "id", id);
    }

    /**
     * 收集包含指定 class token 的 HTML 元素。
     *
     * @param elements   结果列表
     * @param html       HTML 文本
     * @param classToken class 名称
     */
    private void collectElementsByClassToken(List<String> elements, String html, String classToken) {
        collectElementsByAttributeToken(elements, html, "class", classToken);
    }

    /**
     * 按属性 token 收集 HTML 元素。
     *
     * @param elements  结果列表
     * @param html      HTML 文本
     * @param attrName  属性名
     * @param attrToken 属性 token
     */
    private void collectElementsByAttributeToken(List<String> elements, String html, String attrName, String attrToken) {
        String source = ContentPayloads.valueOrEmpty(html);
        Matcher matcher = Pattern.compile("(?is)<([a-zA-Z][\\w:-]*)\\b[^>]*\\b" + Pattern.quote(attrName) + "\\s*=\\s*([\"'])(.*?)\\2[^>]*>").matcher(source);
        while (matcher.find()) {
            if (!attributeHasToken(matcher.group(3), attrToken)) {
                continue;
            }
            String element = extractElementHtml(source, matcher.start(), matcher.group(1));
            if (!element.isBlank()) {
                elements.add(element);
            }
        }
    }

    /**
     * 判断属性值是否包含指定 token。
     *
     * @param attrValue 属性值
     * @param token     token
     * @return 包含时返回 true
     */
    private boolean attributeHasToken(String attrValue, String token) {
        String expected = ContentPayloads.valueOrEmpty(token).strip();
        if (expected.isBlank()) {
            return false;
        }
        String[] tokens = ContentPayloads.valueOrEmpty(attrValue).split("\\s+");
        for (String item : tokens) {
            if (expected.equals(item.strip())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 根据起始标签位置提取完整元素 HTML。
     *
     * @param html       HTML 文本
     * @param startIndex 起始标签位置
     * @param tagName    标签名
     * @return 元素 HTML
     */
    private String extractElementHtml(String html, int startIndex, String tagName) {
        String source = ContentPayloads.valueOrEmpty(html);
        if (startIndex < 0 || startIndex >= source.length()) {
            return "";
        }
        String tag = ContentPayloads.valueOrEmpty(tagName);
        Matcher matcher = Pattern.compile("(?is)</?" + Pattern.quote(tag) + "\\b[^>]*>").matcher(source);
        matcher.region(startIndex, source.length());
        int depth = 0;
        while (matcher.find()) {
            String token = matcher.group();
            boolean closing = token.startsWith("</");
            boolean selfClosing = token.endsWith("/>");
            if (closing) {
                depth--;
                if (depth <= 0) {
                    return source.substring(startIndex, matcher.end());
                }
            } else if (!selfClosing) {
                depth++;
            }
        }
        return source.substring(startIndex);
    }

    /**
     * 读取 meta 标签内容。
     *
     * @param html      HTML 文本
     * @param attrName  属性名
     * @param attrValue 属性值
     * @return meta 内容
     */
    private String firstMetaContent(String html, String attrName, String attrValue) {
        String pattern = "(?is)<meta\\b(?=[^>]*\\b" + Pattern.quote(attrName) + "\\s*=\\s*([\"'])" + Pattern.quote(attrValue) + "\\1)(?=[^>]*\\bcontent\\s*=\\s*([\"'])(.*?)\\2)[^>]*>";
        return decodeHtmlEntities(firstRegexGroup(ContentPayloads.valueOrEmpty(html), pattern, 3));
    }

    /**
     * 读取正则首个分组。
     *
     * @param value   原始文本
     * @param pattern 正则表达式
     * @return 分组内容
     */
    private String firstRegexGroup(String value, String pattern) {
        return firstRegexGroup(value, pattern, 1);
    }

    /**
     * 读取正则指定分组。
     *
     * @param value      原始文本
     * @param pattern    正则表达式
     * @param groupIndex 分组序号
     * @return 分组内容
     */
    private String firstRegexGroup(String value, String pattern, int groupIndex) {
        Matcher matcher = Pattern.compile(pattern).matcher(ContentPayloads.valueOrEmpty(value));
        if (matcher.find() && groupIndex <= matcher.groupCount()) {
            return decodeHtmlEntities(matcher.group(groupIndex)).strip();
        }
        return "";
    }

    /**
     * 反解码 HTML 实体，保证网页标题和正文进入素材包时保持可读文本。
     *
     * @param value 原始文本
     * @return 反解码后的文本
     */
    private String decodeHtmlEntities(String value) {
        String text = ContentPayloads.valueOrEmpty(value);
        return text.isBlank() ? "" : HtmlUtils.htmlUnescape(text);
    }

    /**
     * 设置素材引用状态。
     *
     * @param payload 负载
     * @param mode    素材模式
     * @param status  素材状态
     * @param note    备注
     */
    private void setSourceReferenceMeta(PayloadObject payload, String mode, String status, String note) {
        payload.put("source_reference_mode", mode);
        payload.put("source_reference_status", status);
        if (!ContentPayloads.valueOrEmpty(note).isBlank()) {
            payload.put("source_reference_note", note);
        }
    }

    /**
     * 构造素材状态文案。
     *
     * @param payload 生成负载
     * @return 素材状态文案
     */
    private String sourceReferenceStatusLabel(PayloadObject payload) {
        String mode = ContentPayloads.valueOrEmpty(payload == null ? "" : payload.get("source_reference_mode"));
        String status = ContentPayloads.valueOrEmpty(payload == null ? "" : payload.get("source_reference_status"));
        String note = ContentPayloads.valueOrEmpty(payload == null ? "" : payload.get("source_reference_note"));
        if (mode.isBlank() && status.isBlank()) {
            return "";
        }
        String modeLabel = switch (mode) {
            case "hotspot_url" -> "热点原文";
            case "link_url" -> "参考链接";
            case "uploaded_file" -> "上传文件";
            case "manual_excerpt" -> "手动摘录";
            case "title_only" -> "纯标题";
            default -> mode.isBlank() ? "素材" : mode;
        };
        String statusLabel = switch (status) {
            case "fetched_original" -> "已抓取原文";
            case "file_loaded" -> "已读取文件内容";
            case "manual_loaded" -> "已读取手动摘录";
            case "summary_fallback" -> "原文抓取失败，使用热点摘要";
            case "manual_fallback" -> "链接抓取失败，使用手动摘录";
            case "title_only" -> "没有外部参考，需要基于标题和账号定位写";
            case "missing" -> "没有拿到可用正文素材";
            default -> status.isBlank() ? "状态未知" : status;
        };
        return modeLabel + "：" + statusLabel + (note.isBlank() ? "" : "（" + note + "）");
    }

    /**
     * 构造来源素材文本。
     *
     * @param sourceType 来源类型
     * @param payload    生成负载
     * @return 素材文本
     */
    private String sourcePacket(String sourceType, PayloadObject payload) {
        return generationSourcePacket(sourceType, payload, sourceBrief(sourceType, payload));
    }

    /**
     * 构造基础来源素材摘要。
     *
     * @param sourceType 来源类型
     * @param payload    生成负载
     * @return 基础素材摘要
     */
    private String sourceBrief(String sourceType, PayloadObject payload) {
        List<String> segments = new ArrayList<>();
        String referenceStatus = sourceReferenceStatusLabel(payload);
        if (!referenceStatus.isBlank()) {
            segments.add("素材状态：" + referenceStatus);
        }
        addLine(segments, "目标字数", payload.get("word_count_range"));
        if (!ContentPayloads.valueOrEmpty(payload.get("custom_title")).isBlank()) {
            addLine(segments, "指定标题", payload.get("custom_title"));
        } else if (!ContentPayloads.valueOrEmpty(payload.get("title")).isBlank() && List.of("title", "file", "link").contains(sourceType)) {
            addLine(segments, "标题", payload.get("title"));
        }
        addLine(segments, "热点标题", payload.get("hotspot_title"));
        addLine(segments, "热点来源", payload.get("hotspot_source"));
        addLine(segments, "热点原文链接", payload.get("hotspot_url"));
        addLine(segments, "发布时间", payload.get("hotspot_published_at"));
        if (!nullToArray(payload.array("hotspot_tags")).isEmpty()) {
            segments.add("热点标签：" + joinArray(limitArray(payload.array("hotspot_tags"), 6)));
        }
        addHotspotExpansionContext(segments, payload);
        addClippedSegment(segments, "热点摘要", payload.get("hotspot_summary"), 1200);
        addLine(segments, "参考链接", payload.get("source_url"));
        addFileSourceSegment(segments, payload);
        String sourceExcerpt = ContentPayloads.valueOrEmpty(payload.get("source_excerpt")).strip();
        if (!sourceExcerpt.isBlank()) {
            segments.add(("file".equals(sourceType) ? "上传文件摘录" : "参考内容摘录") + "：\n" + clipPreserveEdges(sourceExcerpt, 9000));
        } else if (!ContentPayloads.valueOrEmpty(payload.get("source_excerpt_manual")).isBlank()) {
            segments.add("参考内容摘录：\n" + clipPreserveEdges(ContentPayloads.valueOrEmpty(payload.get("source_excerpt_manual")), 9000));
        }
        if (!nullToArray(payload.array("keywords")).isEmpty()) {
            segments.add("关键词：" + joinArray(payload.array("keywords")));
        }
        return segments.isEmpty() ? "暂无外部素材。请围绕标题和账号定位收缩写作范围，并把中心落到读者可感知的场景、问题、动作或边界上。" : String.join("\n\n", segments);
    }

    /**
     * 添加热点拓展选题包上下文。
     *
     * @param lines   素材行
     * @param payload 生成负载
     */
    private void addHotspotExpansionContext(List<String> lines, PayloadObject payload) {
        if (payload == null) {
            return;
        }
        addLine(lines, "热点拓展ID", payload.get("expansion_id"));
        addLine(lines, "选题包ID", payload.get("expansion_item_id"));
        addLine(lines, "目标账号", payload.get("target_account_id"));
        addLine(lines, "目标平台", payload.get("target_platform_key"));
        addLine(lines, "内容形式", payload.get("content_form"));
        addLine(lines, "核心观点", clipText(ContentPayloads.valueOrEmpty(payload.get("core_viewpoint")), 700));
        addArraySegment(lines, "创作大纲", payload.array("outline"), 10, 180);
        addArraySegment(lines, "引用链接", payload.array("reference_links"), 8, 260);
        addArraySegment(lines, "风险提示", payload.array("risk_tips"), 8, 180);
    }

    /**
     * 添加数组型素材片段。
     *
     * @param lines 文本行列表
     * @param label 标签
     * @param items 条目数组
     * @param limit 条目数量上限
     * @param length 单条长度上限
     */
    private void addArraySegment(List<String> lines, String label, PayloadArray items, int limit, int length) {
        PayloadArray values = nullToArray(items);
        if (values.isEmpty()) {
            return;
        }
        lines.add(label + "：");
        appendBulletItems(lines, values, limit, length);
    }

    /**
     * 构造生成链路使用的来源素材包，加入硬事实和摘录边界。
     *
     * @param sourceType  来源类型
     * @param payload     生成负载
     * @param sourceBrief 基础素材摘要
     * @return 生成链路来源素材包
     */
    private String generationSourcePacket(String sourceType, PayloadObject payload, String sourceBrief) {
        String factPacket = factPacket(sourceType, payload);
        String brief = ContentPayloads.valueOrEmpty(sourceBrief).strip();
        if (factPacket.isBlank()) {
            return brief;
        }
        if (brief.isBlank()) {
            return factPacket;
        }
        String compactFact = factPacket.replaceAll("\\s+", "");
        String compactBrief = brief.replaceAll("\\s+", "");
        if (!compactFact.isBlank() && compactBrief.contains(compactFact)) {
            return brief;
        }
        return String.join("\n\n",
                factPacket,
                "原文摘录边界：下面内容只作为事实边界和语境参考，不要照搬它的段落节奏，也不要补写这里没有的数据、采访或结论。",
                clipPreserveEdges(brief, 8500)
        ).strip();
    }

    /**
     * 构造硬事实素材包。
     *
     * @param sourceType 来源类型
     * @param payload    生成负载
     * @return 硬事实素材包
     */
    private String factPacket(String sourceType, PayloadObject payload) {
        List<String> lines = new ArrayList<>();
        String referenceStatus = sourceReferenceStatusLabel(payload);
        if (!referenceStatus.isBlank()) {
            lines.add("素材状态：" + referenceStatus);
        }
        addLine(lines, "主题", firstNotBlank(payload.get("custom_title"), payload.get("title"), payload.get("hotspot_title")));
        addLine(lines, "来源", payload.get("hotspot_source"));
        addLine(lines, "时间", payload.get("hotspot_published_at"));
        PayloadArray keywords = nullToArray(payload.array("keywords"));
        if (!keywords.isEmpty()) {
            lines.add("关键词：" + joinArray(limitArray(keywords, 6)));
        }
        addHotspotExpansionContext(lines, payload);
        String sourceText = sourceReferenceText(sourceType, payload, SOURCE_TEXT_READ_LIMIT);
        PayloadArray factLines = extractFactLines(sourceText, 6, 150);
        if (!factLines.isEmpty()) {
            lines.add("硬事实：");
            appendBulletItems(lines, factLines, 6, 150);
        } else if (!sourceText.isBlank()) {
            lines.add("参考摘录：");
            appendBulletItems(lines, extractFactLines(leftClip(sourceText, 1200), 3, 150), 3, 150);
        }
        lines.add(factPacketPriority(sourceType));
        return String.join("\n", lines).strip();
    }

    /**
     * 构造硬事实素材包的写法优先级。
     *
     * @param sourceType 来源类型
     * @return 写法优先级
     */
    private String factPacketPriority(String sourceType) {
        if ("hotspot".equals(sourceType) || "hotspot_expansion".equals(sourceType)) {
            return "写法优先级：硬事实前置，账本和影响紧跟，判断要分散到正文里。";
        }
        if ("link".equals(sourceType) || "file".equals(sourceType)) {
            return "写法优先级：提炼原文最硬的信息后重组逻辑，不要写成摘要。";
        }
        return "写法优先级：核心判断前置，再用事实和数字把它撑住。";
    }

    /**
     * 向文本行中追加项目符号列表。
     *
     * @param lines  文本行列表
     * @param items  项目数组
     * @param limit  最大数量
     * @param length 单项最大长度
     */
    private void appendBulletItems(List<String> lines, PayloadArray items, int limit, int length) {
        for (int i = 0; i < Math.min(nullToArray(items).size(), limit); i++) {
            String item = clipText(ContentPayloads.valueOrEmpty(items.get(i)), length);
            if (!item.isBlank()) {
                lines.add("- " + item);
            }
        }
    }

    /**
     * 提取可作为正文参考的来源文本。
     *
     * @param sourceType 来源类型
     * @param payload    生成负载
     * @param limit      最大长度；小于 0 表示不限
     * @return 来源文本
     */
    private String sourceReferenceText(String sourceType, PayloadObject payload, int limit) {
        List<String> chunks = new ArrayList<>();
        String sourceExcerpt = ContentPayloads.valueOrEmpty(payload == null ? "" : payload.get("source_excerpt")).strip();
        if (!sourceExcerpt.isBlank()) {
            chunks.add(sourceExcerpt);
        } else if (!ContentPayloads.valueOrEmpty(payload == null ? "" : payload.get("hotspot_summary")).isBlank()) {
            chunks.add(ContentPayloads.valueOrEmpty(payload.get("hotspot_summary")).strip());
        }
        if ("hotspot_expansion".equals(sourceType) && payload != null) {
            String viewpoint = ContentPayloads.valueOrEmpty(payload.get("core_viewpoint")).strip();
            if (!viewpoint.isBlank()) {
                chunks.add("核心观点：" + viewpoint);
            }
            appendArrayChunks(chunks, "创作大纲", payload.array("outline"));
            appendArrayChunks(chunks, "引用链接", payload.array("reference_links"));
            appendArrayChunks(chunks, "风险提示", payload.array("risk_tips"));
        }
        String text = String.join("\n", chunks).strip();
        if (limit < 0) {
            return text;
        }
        return clipPreserveEdges(text, limit);
    }

    /**
     * 将数组素材追加为可抽取文本块。
     *
     * @param chunks 文本块列表
     * @param label  标签
     * @param items  条目数组
     */
    private void appendArrayChunks(List<String> chunks, String label, PayloadArray items) {
        PayloadArray values = nullToArray(items);
        if (values.isEmpty()) {
            return;
        }
        List<String> lines = new ArrayList<>();
        lines.add(label + "：");
        appendBulletItems(lines, values, values.size(), 260);
        chunks.add(String.join("\n", lines));
    }

    /**
     * 从来源文本中抽取事实行。
     *
     * @param text      来源文本
     * @param limit     最大数量
     * @param maxLength 单条最大长度
     * @return 事实行数组
     */
    private PayloadArray extractFactLines(String text, int limit, int maxLength) {
        PayloadArray result = new PayloadArray();
        String value = ContentPayloads.valueOrEmpty(text);
        if (value.isBlank() || limit == 0) {
            return result;
        }
        boolean unlimited = limit < 0;
        List<FactLine> scored = new ArrayList<>();
        String[] segments = value.split("(?<=[。！？!?])|\\R+");
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < segments.length; i++) {
            if (ContentPayloads.valueOrEmpty(segments[i]).strip().startsWith("#")) {
                continue;
            }
            String line = normalizeFactLine(segments[i], maxLength);
            if (line.length() < 14) {
                continue;
            }
            if (Pattern.compile("(?:没想到|认认真真|更魔幻|气得|没啥说|头疼)").matcher(line).find()) {
                continue;
            }
            String compact = line.replaceAll("\\s+", "");
            if (!seen.add(compact)) {
                continue;
            }
            int score = 0;
            if (FACT_PRIORITY_PATTERN.matcher(line).find()) {
                score += 5;
            }
            if (Pattern.compile("(?:按照|据|根据|去年|今年|现在|两年前|上个月|本周|发布后|数据显示)").matcher(line).find()) {
                score += 2;
            }
            if (line.length() >= 18 && line.length() <= 100) {
                score += 1;
            }
            if (line.contains("?") || line.contains("？")) {
                score -= 1;
            }
            scored.add(new FactLine(score, i, line));
        }
        if (scored.isEmpty()) {
            for (String segment : segments) {
                String fallback = normalizeFactLine(segment, maxLength);
                if (!fallback.isBlank() && (unlimited || result.size() < limit)) {
                    result.add(fallback);
                }
            }
            return result;
        }
        scored.sort((left, right) -> {
            int scoreCompare = Integer.compare(right.score(), left.score());
            return scoreCompare != 0 ? scoreCompare : Integer.compare(left.index(), right.index());
        });
        for (FactLine factLine : scored) {
            if (!unlimited && result.size() >= limit) {
                break;
            }
            if (factLine.score() > 0 || (!unlimited && result.size() < Math.min(3, limit))) {
                result.add(factLine.text());
            }
        }
        if (unlimited && result.isEmpty()) {
            for (FactLine factLine : scored) {
                result.add(factLine.text());
            }
        }
        return result;
    }

    /**
     * 规整事实行文本。
     *
     * @param text      原始文本
     * @param maxLength 最大长度
     * @return 事实行
     */
    private String normalizeFactLine(String text, int maxLength) {
        String value = ContentPayloads.valueOrEmpty(text)
                .replaceAll("\\s+", " ")
                .replaceAll("^#{1,6}\\s*", "")
                .strip();
        value = value.replaceAll("^[\\-•\\t ]+", "")
                .replaceAll("^(?:然而|其实|可能|不过|但|尽管如此)(?:[，,]\\s*)?", "")
                .replace("也不是吃干饭的，在", "在")
                .replace("不是吃干饭的，在", "在")
                .replaceAll("[，,、；;。.!? ]+$", "");
        if (maxLength > 0 && value.length() > maxLength) {
            value = value.substring(0, maxLength).replaceAll("[，,、；;。.!? ]+$", "");
        }
        return value;
    }

    /**
     * 提取来源文本中的短引用。
     *
     * @param text  来源文本
     * @param limit 最大数量
     * @return 引用数组
     */
    private PayloadArray extractQuoteBank(String text, int limit) {
        PayloadArray result = new PayloadArray();
        if (limit <= 0) {
            return result;
        }
        Matcher matcher = Pattern.compile("[“\"]([^“”\"]{2,48})[”\"]|[‘']([^‘’']{2,48})[’']").matcher(ContentPayloads.valueOrEmpty(text));
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        while (matcher.find() && result.size() < limit) {
            String quote = normalizeFactLine(firstNotBlank(matcher.group(1), matcher.group(2)), 60);
            if (!quote.isBlank() && seen.add(quote.replaceAll("\\s+", ""))) {
                result.add(quote);
            }
        }
        return result;
    }

    /**
     * 构造主笔写作用素材包，合并原始素材、事实卡和边界提醒。
     *
     * @param sourceType           来源类型
     * @param payload              生成负载
     * @param contentPlan          内容规划
     * @param fallbackSourcePacket 兜底素材文本
     * @return 主笔写作用素材包
     */
    private String writerSourcePacket(String sourceType, PayloadObject payload, PayloadObject contentPlan, String fallbackSourcePacket) {
        PayloadObject plan = contentPlan == null ? new PayloadObject() : contentPlan;
        List<String> lines = new ArrayList<>();
        String referenceStatus = sourceReferenceStatusLabel(payload);
        if (!referenceStatus.isBlank()) {
            lines.add("素材状态：" + referenceStatus);
        }
        addLine(lines, "主题", firstNotBlank(payload.get("custom_title"), payload.get("title"), payload.get("hotspot_title"), plan.get("title")));
        addLine(lines, "来源", payload.get("hotspot_source"));
        addLine(lines, "时间", payload.get("hotspot_published_at"));
        addLine(lines, "原文链接", firstNotBlank(payload.get("hotspot_url"), payload.get("source_url")));
        if (!nullToArray(payload.array("keywords")).isEmpty()) {
            lines.add("关键词：" + joinArray(payload.array("keywords")));
        }
        addHotspotExpansionContext(lines, payload);
        String sourceText = firstNotBlank(sourceReferenceText(sourceType, payload, SOURCE_TEXT_READ_LIMIT), fallbackSourcePacket).strip();
        if (!sourceText.isBlank()) {
            lines.add("原文参考（优先阅读这部分；事实卡只作定位，不替代原文语境）：");
            lines.add("可以重组逻辑，但不要照搬段落节奏，也不要补写这里没有的信息。");
            lines.add(clipPreserveEdges(sourceText, WRITER_SOURCE_LIMIT));
        }
        PayloadArray factCards = firstArray(plan.array("fact_card"), plan.array("evidence_card"));
        if (factCards.isEmpty()) {
            factCards = extractFactLines(firstNotBlank(sourceText, fallbackSourcePacket), 8, 150);
        }
        if (!factCards.isEmpty()) {
            lines.add("事实卡（仅作边界校验，不要扩写成空泛评论）：");
            for (int i = 0; i < Math.min(factCards.size(), 8); i++) {
                String item = clipText(ContentPayloads.valueOrEmpty(factCards.get(i)), 120);
                if (!item.isBlank()) {
                    lines.add("- " + item);
                }
            }
        }
        PayloadArray quoteBank = firstArray(plan.array("quote_bank"), extractQuoteBank(firstNotBlank(sourceText, fallbackSourcePacket), 4));
        if (!quoteBank.isEmpty()) {
            lines.add("可引用原话：");
            for (int i = 0; i < Math.min(quoteBank.size(), 5); i++) {
                String item = clipText(ContentPayloads.valueOrEmpty(quoteBank.get(i)), 80);
                if (!item.isBlank()) {
                    lines.add("- " + item);
                }
            }
        }
        PayloadArray doNotInfer = firstArray(plan.array("do_not_infer"), defaultDoNotInfer(sourceType));
        lines.add("禁止推断：");
        lines.add("- 边界理解：原文已出现的方向性表述可以引用；禁止的是补写原文没有的具体数值、采访、内部动机、因果链或确定性结论。");
        for (int i = 0; i < Math.min(doNotInfer.size(), 6); i++) {
            String item = clipText(ContentPayloads.valueOrEmpty(doNotInfer.get(i)), 140);
            if (!item.isBlank()) {
                lines.add("- " + item);
            }
        }
        lines.add(writePriority(sourceType));
        return String.join("\n", lines);
    }

    /**
     * 构造规划模型使用的素材包，保留完整事实边界和原始摘录。
     *
     * @param sourceType           来源类型
     * @param payload              生成负载
     * @param fallbackSourcePacket 兜底素材文本
     * @return 规划模型素材包
     */
    private String plannerSourcePacket(String sourceType, PayloadObject payload, String fallbackSourcePacket) {
        List<String> lines = new ArrayList<>();
        String referenceStatus = sourceReferenceStatusLabel(payload);
        if (!referenceStatus.isBlank()) {
            lines.add("素材状态：" + referenceStatus);
        }
        addLine(lines, "主题", firstNotBlank(payload.get("custom_title"), payload.get("title"), payload.get("hotspot_title")));
        addLine(lines, "来源", payload.get("hotspot_source"));
        addLine(lines, "时间", payload.get("hotspot_published_at"));
        addLine(lines, "原文链接", payload.get("hotspot_url"));
        addLine(lines, "参考链接", payload.get("source_url"));
        PayloadArray keywords = plannerKeywordArray(payload);
        if (!keywords.isEmpty()) {
            lines.add("关键词：" + joinArray(keywords));
        }
        addHotspotExpansionContext(lines, payload);
        String rawReference = firstNotBlank(sourceReferenceText(sourceType, payload, -1), fallbackSourcePacket).strip();
        PayloadArray factLines = extractFactLines(rawReference, -1, 0);
        if (!factLines.isEmpty()) {
            lines.add("事实边界：");
            appendBulletItems(lines, factLines, factLines.size(), 260);
        }
        if (!rawReference.isBlank()) {
            lines.add("素材摘录：");
            lines.add("用于判断结构方向、事实边界和文中插图规划。");
            lines.add(rawReference);
        }
        return String.join("\n", lines).strip();
    }

    /**
     * 读取规划阶段可用的关键词数组。
     *
     * @param payload 生成负载
     * @return 关键词数组
     */
    private PayloadArray plannerKeywordArray(PayloadObject payload) {
        PayloadArray keywords = firstArray(payload.array("keywords"), payload.array("hotspot_tags"));
        return limitArray(keywords, 12);
    }

    /**
     * 构造写作优先级说明。
     *
     * @param sourceType 来源类型
     * @return 写作优先级
     */
    private String writePriority(String sourceType) {
        if ("hotspot".equals(sourceType) || "hotspot_expansion".equals(sourceType)) {
            return "写作优先级：从最硬事实进入，把判断落到产业动作、成本、流程或读者下一步判断上。";
        }
        if ("link".equals(sourceType) || "file".equals(sourceType)) {
            return "写作优先级：吸收素材后重组逻辑，不按原文顺序摘要。";
        }
        return "写作优先级：围绕标题提出有边界的判断，用事实和场景撑住。";
    }

    /**
     * 构造第一阶段思路备忘。
     *
     * @param contentPlan 内容规划
     * @return 思路备忘
     */
    private String slotPlanBrief(PayloadObject contentPlan) {
        if (contentPlan == null || contentPlan.isEmpty()) {
            return "";
        }
        PayloadArray sections = contentPlan.array("sections");
        int sectionCount = sections == null ? 0 : sections.size();
        List<String> lines = new ArrayList<>();
        lines.add("- 第一阶段已经看过规划级素材，用来判断文章内核、素材/支撑边界和可用方向；落笔时必须覆盖每个 plan_section_id，导语不算 section。");
        if (sectionCount > 0) {
            lines.add("- 规划正文 section 数：" + sectionCount + "；成稿必须输出 " + sectionCount + " 个主体章节，每个规划节对应一个正文 <h3> 中标题。开头导语不算 section，不能吞掉任何规划节。");
        }
        lines.add("- 完整素材、事实卡和禁止推断以「原文与素材边界」为准；这里是主编备忘，不替代原文，也不要求照写。");
        lines.add("- 这里没列到的素材，不等于不能写；第二阶段可以在每个对应 section 内自行取舍和重写表达，但不能增删、合并或调换规划节；sections 顺序必须和规划顺序完全一致。");
        addBriefLine(lines, "账号/读者提醒", contentPlan.get("account_execution"), 260);
        addBriefLine(lines, "核心判断", contentPlan.get("core_thesis"), 220);
        addBriefLine(lines, "读者收获", contentPlan.get("reader_payoff"), 180);
        addBriefLine(lines, "素材用法", contentPlan.get("source_use"), 240);
        addBriefLine(lines, "内容冲突", contentPlan.get("content_tension"), 220);
        addBriefLine(lines, "主笔可自主处理范围", contentPlan.get("writer_decision_space"), 260);
        addBriefLine(lines, "避开套路", contentPlan.get("avoid_pattern"), 180);
        appendPlanItems(lines, "关键支撑提醒（完整事实仍看素材区）", firstArray(contentPlan.array("fact_card"), contentPlan.array("evidence_card")), 5, 120);
        appendPlanItems(lines, "禁止越界提醒", contentPlan.array("do_not_infer"), 4, 120);
        addBriefLine(lines, "可选开头方向", contentPlan.get("lead_angle"), 220);
        appendPlanItems(lines, "可选摘要区", contentPlan.array("summary_points"), 4, 120);
        appendComponentPlanBrief(lines, normalizeComponentPlan(contentPlan.get("component_plan"), nullToArray(sections), new PayloadObject()));
        appendVisualPlanBrief(lines, normalizeVisualPlan(contentPlan.get("visual_plan"), nullToArray(sections), new PayloadObject()));
        appendSectionBrief(lines, sections, contentPlan.object("word_count_budget"));
        addBriefLine(lines, "结尾收束", contentPlan.get("cta_goal"), 160);
        return String.join("\n", lines);
    }

    /**
     * 添加短备忘行。
     *
     * @param lines 文本行列表
     * @param label 标签
     * @param value 内容
     * @param limit 最大长度
     */
    private void addBriefLine(List<String> lines, String label, Object value, int limit) {
        String text = clipText(ContentPayloads.valueOrEmpty(value), limit);
        if (!text.isBlank()) {
            lines.add("- " + label + "：" + text);
        }
    }

    /**
     * 添加规划数组条目。
     *
     * @param lines 文本行列表
     * @param label 标签
     * @param items 条目数组
     * @param maxItems 最大条目数
     * @param limit 单条最大长度
     */
    private void appendPlanItems(List<String> lines, String label, PayloadArray items, int maxItems, int limit) {
        if (items == null || items.isEmpty()) {
            return;
        }
        lines.add("- " + label + "：");
        for (int i = 0; i < Math.min(items.size(), maxItems); i++) {
            String item = clipText(ContentPayloads.valueOrEmpty(items.get(i)), limit);
            if (!item.isBlank()) {
                lines.add("  - " + item);
            }
        }
    }

    /**
     * 添加结构组件规划摘要。
     *
     * @param lines 文本行列表
     * @param componentPlan 结构组件规划
     */
    private void appendComponentPlanBrief(List<String> lines, PayloadObject componentPlan) {
        if (componentPlan == null || componentPlan.isEmpty()) {
            return;
        }
        PayloadArray items = componentPlan.array("items");
        if (Boolean.TRUE.equals(componentPlan.booleanObject("enabled")) && items != null && !items.isEmpty()) {
            lines.add("- 结构组件计划（只用于决定是否渲染真实表格/引用/卡片；禁止把 cmp_x、component_slot、组件名称或匹配原因写成普通正文，也不能抢 body 锚点）：");
            for (int i = 0; i < items.size(); i++) {
                PayloadObject item = items.object(i);
                lines.add("  - %s：类型=%s，绑定 plan_section_id=%s，插在该节第 %s 段后；目标：%s".formatted(
                        ContentPayloads.valueOrEmpty(item.get("component_id")),
                        blankDefault(item.get("component_type"), "key_judgment"),
                        ContentPayloads.valueOrEmpty(item.get("plan_section_id")),
                        Math.max(1, intValue(item.get("insert_after_paragraph_index"), 1)),
                        clipText(firstNotBlank(item.get("content_goal"), item.get("title")), 160)
                ));
            }
        } else if (!ContentPayloads.valueOrEmpty(componentPlan.get("skip_reason")).isBlank()) {
            lines.add("- 结构组件计划：不加独立组件。原因：" + clipText(ContentPayloads.valueOrEmpty(componentPlan.get("skip_reason")), 160));
        }
    }

    /**
     * 添加正文插图规划摘要。
     *
     * @param lines 文本行列表
     * @param visualPlan 正文插图规划
     */
    private void appendVisualPlanBrief(List<String> lines, PayloadObject visualPlan) {
        if (visualPlan == null || visualPlan.isEmpty()) {
            return;
        }
        PayloadArray images = visualPlan.array("images");
        if (Boolean.TRUE.equals(visualPlan.booleanObject("enabled")) && images != null && !images.isEmpty()) {
            lines.add("- 正文插图计划（只供系统插入图片槽位和后台生图；禁止把 img_x、placeholder 或生图提示词写成普通正文，也不要生成图片 URL）：");
            for (int i = 0; i < images.size(); i++) {
                PayloadObject image = images.object(i);
                lines.add("  - %s：绑定 plan_section_id=%s，插在该节第 %s 段后；内部生图提示词（不可出现在正文）：%s".formatted(
                        ContentPayloads.valueOrEmpty(image.get("image_id")),
                        ContentPayloads.valueOrEmpty(image.get("plan_section_id")),
                        Math.max(1, intValue(image.get("insert_after_paragraph_index"), 1)),
                        clipText(ContentPayloads.valueOrEmpty(image.get("prompt")), 220)
                ));
            }
        } else if (!ContentPayloads.valueOrEmpty(visualPlan.get("skip_reason")).isBlank()) {
            lines.add("- 正文插图计划：不加图。原因：" + clipText(ContentPayloads.valueOrEmpty(visualPlan.get("skip_reason")), 160));
        }
    }

    /**
     * 添加内容规划小节摘要。
     *
     * @param lines 文本行列表
     * @param sections 小节数组
     * @param wordCountBudget 字数预算
     */
    private void appendSectionBrief(List<String> lines, PayloadArray sections, PayloadObject wordCountBudget) {
        if (sections == null || sections.isEmpty()) {
            return;
        }
        int fallbackTarget = wordCountBudget == null ? 300 : intValue(wordCountBudget.get("per_section"), 300);
        for (int i = 0; i < sections.size(); i++) {
            PayloadObject section = sections.object(i);
            if (section == null) {
                continue;
            }
            String heading = ContentPayloads.valueOrEmpty(section.get("heading"));
            String goal = clipText(ContentPayloads.valueOrEmpty(section.get("goal")), 160);
            if (heading.isBlank() || goal.isBlank()) {
                continue;
            }
            String planSectionId = blankDefault(section.get("plan_section_id"), "section_" + String.format("%02d", i + 1));
            int targetChars = intValue(section.get("target_chars"), fallbackTarget);
            String line = "- 可选思路方向 %d（plan_section_id=%s）：%s｜硬预算：本节约 %d 字｜可承担任务：%s".formatted(
                    i + 1,
                    planSectionId,
                    clipText(heading, 32),
                    targetChars,
                    goal
            );
            String evidenceAnchor = clipText(ContentPayloads.valueOrEmpty(section.get("evidence_anchor")), 140);
            if (!evidenceAnchor.isBlank() && !evidenceAnchor.equals(goal)) {
                line += "；支撑锚点：" + evidenceAnchor;
            }
            String rhythmNote = clipText(ContentPayloads.valueOrEmpty(section.get("rhythm_note")), 100);
            if (!rhythmNote.isBlank() && !rhythmNote.contains("不写成等长三段式")) {
                line += "；节奏提醒：" + rhythmNote;
            }
            lines.add(line);
        }
    }

    /**
     * 构造模板结构块要求。
     *
     * @param contentFormat 正文格式
     * @param payload 生成负载
     * @param contentPlan 内容规划
     * @return 结构块要求
     */
    private String blockRequirements(String contentFormat, PayloadObject payload, PayloadObject contentPlan) {
        if (!"html".equals(contentFormat)) {
            return """
                    非 HTML / YAML 主题也要按文章选择内容形态，但不要写成模板填词：
                    - paragraph：默认用自然段承接，适合观点、解释和场景。
                    - blockquote：只给关键判断或反常识提醒，Markdown 中用引用块。
                    - table / compare：只有前后变化、两类对象、成本/门槛/时间点能形成真实对照时才用 Markdown 表格。
                    - cards：只给并列的动作、信号、场景或对象；Markdown 中优先用 H3 小标题 + 短自然段承接，不要堆子弹点。
                    """.strip();
        }
        List<String> lines = new ArrayList<>();
        String templateKind = blankDefault(payload.get("template_kind"), DEFAULT_TEMPLATE_KIND);
        if ("html_template".equals(templateKind) || "learned_html_template".equals(templateKind)) {
            lines.add("当前 HTML 模板可承载普通开头段、sections、中标题、自然段、引用块、表格、卡片和系统标准文末框；是否使用仍以文章内容为准。");
        } else {
            lines.add("当前模板未提供结构块清单时，以自然段、必要的中标题、表格、引用或卡片承载内容；是否使用组件由内容需要决定。");
        }
        PayloadObject componentPlan = contentPlan == null ? null : normalizeComponentPlan(contentPlan.get("component_plan"), nullToArray(contentPlan.array("sections")), new PayloadObject());
        if (componentPlan != null && Boolean.TRUE.equals(componentPlan.booleanObject("enabled"))) {
            lines.add("模板组件只在内容需要时使用；优先服从 component_plan 里的 component_id、component_type 和插入位置，没有真实内容需求就不要额外新增结构组件。");
        }
        return String.join("\n", lines);
    }

    /**
     * 从上传文件中读取受控文本摘录。
     *
     * @param file  上传文件
     * @param limit 最大读取长度；小于 0 表示不限
     * @return 上传文件文本摘录
     */
    private String readUploadExcerpt(MultipartFile file, int limit) {
        if (file == null || file.isEmpty()) {
            return "";
        }
        try {
            String fileName = ContentPayloads.valueOrEmpty(file.getOriginalFilename()).toLowerCase();
            if (!fileName.endsWith(".md") && !fileName.endsWith(".markdown") && !fileName.endsWith(".txt") && !fileName.endsWith(".csv")) {
                return "";
            }
            String text = new String(file.getBytes(), StandardCharsets.UTF_8).strip();
            if (limit < 0) {
                return text;
            }
            return clipPreserveEdges(text, limit);
        } catch (Exception ignored) {
            return "";
        }
    }

    /**
     * 保存生成后的文章和版本快照。
     *
     * @param user          当前用户
     * @param account       当前账号
     * @param sourceType    来源类型
     * @param payload       生成负载
     * @param contentFormat 正文格式
     * @param generated     生成内容
     * @param contentPlan   内容规划
     * @param taskId        任务 ID
     * @param quality       质量评估结果
     * @param qualityChecked 是否已执行质量检查
     * @return 保存结果
     */
    private SavedArticle saveGeneratedArticle(UserRefDTO user, PlatformAccountShellDTO account, String sourceType, PayloadObject payload, String contentFormat, GeneratedContent generated, PayloadObject contentPlan, Long taskId, PayloadObject quality, boolean qualityChecked) {
        String generatedTitle = blankDefault(generated.title(), seedTitle(sourceType, payload));
        String displayTitle = editorDefaultArticleTitle(sourceType, payload, generatedTitle);
        String title = firstNotBlank(normalizeWechatArticleTitle(displayTitle), displayTitle, DEFAULT_TITLE);
        String body = ContentPayloads.valueOrEmpty(generated.body());
        PayloadObject sourcePayload = sourcePayload(payload, contentFormat, contentPlan, taskId);
        sourcePayload.put("generated_title", generatedTitle);
        sourcePayload.put("editor_default_title", title);

        TbArticle article = new TbArticle();
        fillArticleBase(article);
        article.setWorkspaceId(resolveWorkspaceId(user, account));
        article.setUserId(user.userId());
        article.setAccountId(account.getId());
        article.setTitle(title);
        article.setStatus("draft");
        article.setSourceType(sourceType);
        article.setSourcePayloadJson(ContentPayloads.toJsonString(sourcePayload));
        article.setThemeName(blankDefault(payload.get("theme_name"), DEFAULT_THEME_NAME));
        article.setStyleName(firstNotBlank(account.getStyleProfile(), account.getWritingPersona()));
        article.setMarkdownContent("html".equals(contentFormat) ? htmlText(body) : body);
        article.setHtmlContent("html".equals(contentFormat) ? body : "");
        article.setSummary("围绕 " + title + " 的 AI 初稿");
        article.setQualityJson(qualityChecked && quality != null && !quality.isEmpty() ? ContentPayloads.toJsonString(quality) : "{}");
        article.setCoverImagePath("");
        article.setPublishedMediaId("");
        article.setLastTaskId(taskId);
        articleMapper.insert(article);

        insertArticleVersion(article.getId(), "html".equals(contentFormat) ? body : article.getMarkdownContent());
        jobApplicationService.linkJobArticle(taskId, user.userId(), article.getId());
        TbContentItem contentItem = contentApplicationService.saveArticleContentVersion(user, account, article);
        recordHotspotTopicIdea(user, account, sourceType, payload, contentItem, article, taskId);
        return new SavedArticle(article.getId(), contentItem == null ? null : contentItem.getId());
    }

    private Long resolveWorkspaceId(UserRefDTO user, PlatformAccountShellDTO account) {
        if (account != null && account.getWorkspaceId() != null) {
            return account.getWorkspaceId();
        }
        WorkspaceShellDTO workspace = workspaceApplicationService.ensureDefaultWorkspaceShell(user.userId(), user.name());
        return workspace == null ? null : workspace.id();
    }

    private void recordHotspotTopicIdea(UserRefDTO user, PlatformAccountShellDTO account, String sourceType, PayloadObject payload, TbContentItem contentItem, TbArticle article, Long taskId) {
        if (!"hotspot".equals(sourceType) || contentItem == null || contentItem.getId() == null) {
            return;
        }
        Long hotspotId = longValue(firstNotBlank(payload.get("hotspotId"), payload.get("hotspot_id")));
        if (hotspotId == null) {
            return;
        }
        try {
            WorkspaceShellDTO workspace = workspaceApplicationService.ensureDefaultWorkspaceShell(user.userId(), user.name());
            JobRefDTO task = taskId == null ? null : jobApplicationService.findJobRef(taskId);
            WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                    .workspaceId(workspace == null ? null : workspace.id())
                    .operatorUserId(user.userId())
                    .requestSource("articleGeneration")
                    .activePlatformAccountId(account == null ? null : account.getId())
                    .activePlatformKey(account == null ? null : account.getPlatformKey())
                    .traceId(task == null ? UUID.randomUUID().toString() : blankDefault(task.getTraceId(), UUID.randomUUID().toString()))
                    .build();
            ObjectNode meta = OBJECT_MAPPER.createObjectNode();
            meta.put("source", "articleGeneration");
            meta.put("taskId", taskId);
            meta.put("articleId", article == null ? null : article.getId());
            meta.put("contentItemId", contentItem.getId());
            meta.put("hotspotTitle", ContentPayloads.valueOrEmpty(payload.get("hotspot_title")));
            meta.put("hotspotUrl", ContentPayloads.valueOrEmpty(payload.get("hotspot_url")));
            operationPlanningApplicationService.recordHotspotArticleTopicId(
                    context,
                    hotspotId,
                    article == null ? "" : article.getTitle(),
                    ContentPayloads.valueOrEmpty(payload.get("hotspot_summary")),
                    task == null ? null : task.getCommandId(),
                    contentItem.getId(),
                    meta
            );
        } catch (Exception ignored) {
            // 选题映射是平台骨架旁路事实，不能影响编辑器内核文章生成保存。
        }
    }

    private void recordArticleGenerationUsage(
            JobRefDTO task,
            UserRefDTO user,
            String sourceType,
            PayloadObject payload,
            String contentFormat,
            GeneratedContent generated,
            SavedArticle saved,
            PayloadObject quality,
            int humanizeAttempts,
            boolean qualityChecked
    ) {
        if (task == null || task.getWorkspaceId() == null || user == null) {
            return;
        }
        try {
            String body = ContentPayloads.valueOrEmpty(generated == null ? "" : generated.body());
            int bodyChars = body.length();
            ModelProfileSnapshot modelProfile = textModelRuntimeService.resolveProfile(user, TextModelRuntimeService.ROLE_EXECUTOR);
            ObjectNode usagePayload = OBJECT_MAPPER.createObjectNode();
            usagePayload.put("articleId", saved == null ? null : saved.articleId());
            usagePayload.put("contentItemId", saved == null ? null : saved.contentItemId());
            usagePayload.put("taskId", task.getId());
            usagePayload.put("sourceType", blankDefault(sourceType, ""));
            usagePayload.put("contentFormat", blankDefault(contentFormat, ""));
            usagePayload.put("bodyChars", bodyChars);
            usagePayload.put("titleChars", ContentPayloads.valueOrEmpty(generated == null ? "" : generated.title()).length());
            usagePayload.put("qualityChecked", qualityChecked);
            usagePayload.put("qualityAvailable", quality != null && !quality.isEmpty());
            usagePayload.put("humanizeAttempts", humanizeAttempts);
            usagePayload.put("templateKind", blankDefault(payload == null ? null : payload.get("template_kind"), ""));
            usagePayload.put("estimateBasis", "savedArticleCharacterCount");
            BigDecimal estimatedUnits = estimatedTextGenerationUnits(bodyChars);
            billingApplicationService.recordActualUsage(
                    WorkspaceRequestContext.builder()
                            .workspaceId(task.getWorkspaceId())
                            .operatorUserId(task.getUserId())
                            .requestSource("articleGeneration")
                            .traceId(task.getTraceId())
                            .build(),
                    task.getCommandId(),
                    task.getId(),
                    "model",
                    "articleGeneration",
                    modelProfile.provider(),
                    modelProfile.model(),
                    "character",
                    BigDecimal.valueOf(bodyChars),
                    estimatedUnits,
                    estimatedUnits,
                    "article.generate",
                    usagePayload,
                    task.getTraceId()
            );
        } catch (Exception ignored) {
            // 用量骨架记录不能影响编辑器内核文章生成成功收敛。
        }
    }

    private BigDecimal estimatedTextGenerationUnits(int bodyChars) {
        int safeChars = Math.max(bodyChars, 1);
        long units = Math.max(1L, (safeChars + 999L) / 1000L);
        return BigDecimal.valueOf(units).setScale(6, RoundingMode.HALF_UP);
    }

    /**
     * 按内容规划创建正文配图后台任务。
     *
     * @param user          当前用户
     * @param account       当前账号
     * @param articleId     文章 ID
     * @param contentFormat 正文格式
     * @param contentPlan   内容规划
     * @param parentTaskId  父任务 ID
     * @return 正文配图状态；Markdown 正文返回空
     */
    private PayloadObject scheduleInlineImagesIfNeeded(UserRefDTO user, PlatformAccountShellDTO account, Long articleId, String contentFormat, PayloadObject contentPlan, Long parentTaskId) {
        if (!"html".equals(contentFormat)) {
            return null;
        }
        InlineImageGenerationResult overview = articleMediaService.plannedInlineImagesOverview(articleContentPlanSnapshot(contentPlan));
        if ("skipped".equals(ContentPayloads.text(overview.status()))) {
            return inlineImageResultPayload(overview);
        }
        int planned = overview.planned();
        JobRefDTO parentTask = parentTaskId == null ? null : jobApplicationService.findJobRef(parentTaskId);
        WorkspaceShellDTO workspace = parentTask == null ? workspaceApplicationService.ensureDefaultWorkspaceShell(user.userId(), user.name()) : null;
        Long workspaceId = parentTask == null ? (workspace == null ? null : workspace.id()) : parentTask.getWorkspaceId();
        Long commandId = parentTask == null ? null : parentTask.getCommandId();
        PayloadObject input = new PayloadObject();
        input.put("kind", "article_inline_images");
        input.put("article_id", articleId);
        input.put("content_plan", contentPlan == null ? new PayloadObject() : contentPlan);
        input.put("parent_task_id", parentTaskId);
        if (commandId != null) {
            input.put("commandId", commandId);
        }
        JobCreateForm request = new JobCreateForm();
        request.setWorkspaceId(workspaceId);
        request.setCommandId(commandId);
        request.setParentJobId(parentTaskId);
        request.setAccountId(account == null ? null : account.getId());
        request.setArticleId(articleId);
        request.setJobType("article_inline_images");
        request.setInputJson(ContentPayloads.toJsonString(input));
        request.setMessage("正文配图已进入后台生成");
        request.setMaxAttempts(1);
        request.setTimeoutSeconds(Math.max(300, planned * 180 + 120));
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(workspaceId)
                .operatorUserId(user.userId())
                .requestSource("articleGeneration")
                .activePlatformAccountId(account == null ? null : account.getId())
                .activePlatformKey(account == null ? null : account.getPlatformKey())
                .traceId(parentTask == null ? UUID.randomUUID().toString() : blankDefault(parentTask.getTraceId(), UUID.randomUUID().toString()))
                .build();
        JobRefDTO task = jobApplicationService.createJobRef(context, request);
        PayloadObject payload = inlineImageResultPayload(overview);
        payload.put("task_id", task == null ? null : task.getId());
        payload.put("message", "草稿已生成，" + planned + " 张正文配图已在后台生成。");
        return payload;
    }

    /**
     * 将文章内容规划 JSON 事实转换为媒体模块消费的 typed 快照。
     *
     * @param contentPlan 内容规划 JSON
     * @return 内容规划快照
     */
    private ArticleContentPlanSnapshot articleContentPlanSnapshot(PayloadObject contentPlan) {
        if (contentPlan == null || contentPlan.isEmpty()) {
            return ArticleContentPlanSnapshot.empty();
        }
        List<ArticleContentPlanSnapshot.Section> sections = articleContentPlanSections(contentPlan.array("sections"));
        List<ArticleContentPlanSnapshot.InlineImage> images = articleContentPlanInlineImages(contentPlan, sections);
        return new ArticleContentPlanSnapshot(sections, images);
    }

    /**
     * 转换规划小节快照。
     *
     * @param rawSections 原始小节数组
     * @return typed 小节列表
     */
    private List<ArticleContentPlanSnapshot.Section> articleContentPlanSections(PayloadArray rawSections) {
        if (rawSections == null || rawSections.isEmpty()) {
            return List.of();
        }
        List<ArticleContentPlanSnapshot.Section> sections = new ArrayList<>();
        for (int i = 0; i < rawSections.size(); i++) {
            PayloadObject section = rawSections.object(i);
            if (section == null) {
                continue;
            }
            int index = positiveInt(firstNotBlank(section.get("plan_section_index"), section.get("section_index")), i + 1);
            sections.add(new ArticleContentPlanSnapshot.Section(
                    firstNotBlank(section.get("plan_section_id"), section.get("section_id"), section.get("id"), section.get("anchor_id"), "section_" + String.format("%02d", index)),
                    index,
                    firstNotBlank(section.get("heading"), section.get("title")),
                    firstNotBlank(section.get("title"), section.get("heading")),
                    firstNotBlank(section.get("evidence_anchor"), section.get("evidence"), section.get("anchor")),
                    firstNotBlank(section.get("goal"), section.get("content_need"), section.get("slot_reason"))
            ));
        }
        return sections;
    }

    /**
     * 转换正文配图规划快照。
     *
     * @param contentPlan 内容规划
     * @param sections    typed 小节列表
     * @return typed 配图列表
     */
    private List<ArticleContentPlanSnapshot.InlineImage> articleContentPlanInlineImages(PayloadObject contentPlan, List<ArticleContentPlanSnapshot.Section> sections) {
        PayloadObject visualPlan = contentPlan == null ? null : contentPlan.object("visual_plan");
        if (visualPlan == null || Boolean.FALSE.equals(payloadBoolValue(visualPlan.get("enabled")))) {
            return List.of();
        }
        PayloadArray rawImages = firstArray(visualPlan.array("images"), visualPlan.array("image_slots"));
        if (rawImages.isEmpty()) {
            return List.of();
        }
        List<ArticleContentPlanSnapshot.InlineImage> images = new ArrayList<>();
        int maxSection = Math.max(1, sections == null ? 0 : sections.size());
        for (int i = 0; i < rawImages.size(); i++) {
            PayloadObject rawImage = rawImages.object(i);
            if (rawImage == null) {
                continue;
            }
            String prompt = firstNotBlank(rawImage.get("prompt"), rawImage.get("image_prompt"), rawImage.get("generation_prompt"));
            if (prompt.isBlank()) {
                continue;
            }
            int fallbackIndex = images.size() + 1;
            int sectionIndex = positiveInt(firstNotBlank(rawImage.get("insert_after_section_index"), rawImage.get("section_index"), rawImage.get("after_section_index")), fallbackIndex);
            sectionIndex = Math.max(1, Math.min(sectionIndex, maxSection));
            ArticleContentPlanSnapshot.Section section = articleContentPlanSectionAt(sections, sectionIndex);
            String planSectionId = firstNotBlank(rawImage.get("plan_section_id"), rawImage.get("section_id"), rawImage.get("anchor_id"), section == null ? "" : section.planSectionId());
            images.add(new ArticleContentPlanSnapshot.InlineImage(
                    firstNotBlank(rawImage.get("image_id"), rawImage.get("id"), "img_" + fallbackIndex),
                    prompt,
                    sectionIndex,
                    positiveInt(firstNotBlank(rawImage.get("insert_after_paragraph_index"), rawImage.get("after_paragraph_index"), rawImage.get("paragraph_index")), 1),
                    planSectionId,
                    firstNotBlank(rawImage.get("caption"), rawImage.get("image_caption"), rawImage.get("figcaption")),
                    firstNotBlank(rawImage.get("alt"), rawImage.get("caption"), section == null ? "" : section.heading()),
                    firstNotBlank(rawImage.get("section_heading"), rawImage.get("heading"), section == null ? "" : section.heading()),
                    firstNotBlank(rawImage.get("section_anchor"), rawImage.get("anchor"), rawImage.get("evidence_anchor"), section == null ? "" : section.evidenceAnchor(), section == null ? "" : section.goal())
            ));
        }
        return images;
    }

    private ArticleContentPlanSnapshot.Section articleContentPlanSectionAt(List<ArticleContentPlanSnapshot.Section> sections, int index) {
        if (sections == null || sections.isEmpty() || index <= 0 || index > sections.size()) {
            return null;
        }
        return sections.get(index - 1);
    }

    /**
     * 将正文配图结果快照写入任务输出协议。
     *
     * @param result 正文配图结果
     * @return 任务输出协议 payload
     */
    private PayloadObject inlineImageResultPayload(InlineImageGenerationResult result) {
        PayloadObject payload = new PayloadObject();
        if (result == null) {
            return payload;
        }
        payload.put("status", ContentPayloads.valueOrEmpty(result.status()));
        payload.put("planned", result.planned());
        payload.put("generated", result.generated());
        payload.put("failed", result.failed());
        payload.put("items", inlineImageResultItemsPayload(result.items()));
        payload.put("message", ContentPayloads.valueOrEmpty(result.message()));
        if (!ContentPayloads.valueOrEmpty(result.htmlContent()).isBlank()) {
            payload.put("html_content", result.htmlContent());
        }
        return payload;
    }

    /**
     * 转换正文配图结果项为任务输出协议。
     *
     * @param items typed 配图结果项
     * @return 任务输出协议数组
     */
    private PayloadArray inlineImageResultItemsPayload(List<InlineImageGenerationItem> items) {
        PayloadArray payload = new PayloadArray();
        if (items == null || items.isEmpty()) {
            return payload;
        }
        for (InlineImageGenerationItem item : items) {
            if (item == null) {
                continue;
            }
            PayloadObject value = new PayloadObject();
            value.put("image_id", item.imageId());
            value.put("status", item.status());
            if (!item.url().isBlank()) {
                value.put("url", item.url());
            }
            if (!item.alt().isBlank()) {
                value.put("alt", item.alt());
            }
            if (!item.caption().isBlank()) {
                value.put("caption", item.caption());
            }
            if (!item.message().isBlank()) {
                value.put("message", item.message());
            }
            payload.add(value);
        }
        return payload;
    }

    /**
     * 解析文章生成完成消息。
     *
     * @param inlineImages 正文配图状态
     * @return 完成消息
     */
    private String completionMessage(PayloadObject inlineImages) {
        if (inlineImages == null || "skipped".equals(ContentPayloads.text(inlineImages.get("status")))) {
            return "草稿已生成";
        }
        return ContentPayloads.blankDefault(inlineImages.get("message"), "草稿已生成");
    }

    /**
     * 构造文章来源负载。
     *
     * @param payload       生成负载
     * @param contentFormat 正文格式
     * @param contentPlan   内容规划
     * @param taskId        任务 ID
     * @return 来源负载
     */
    private PayloadObject sourcePayload(PayloadObject payload, String contentFormat, PayloadObject contentPlan, Long taskId) {
        PayloadObject sourcePayload = new PayloadObject(payload);
        sourcePayload.put("theme_name", blankDefault(payload.get("theme_name"), DEFAULT_THEME_NAME));
        sourcePayload.put("template_scope", blankDefault(payload.get("template_scope"), DEFAULT_TEMPLATE_SCOPE));
        sourcePayload.put("template_kind", blankDefault(payload.get("template_kind"), DEFAULT_TEMPLATE_KIND));
        sourcePayload.put("template_key", blankDefault(payload.get("template_key"), DEFAULT_TEMPLATE_KEY));
        sourcePayload.put("template_label", ContentPayloads.valueOrEmpty(payload.get("template_label")));
        sourcePayload.put("content_format", contentFormat);
        sourcePayload.put("content_plan", contentPlan == null ? new PayloadObject() : contentPlan);
        sourcePayload.put("task_id", taskId);
        return sourcePayload;
    }

    /**
     * 计算编辑器默认展示标题，优先尊重用户输入标题。
     *
     * @param sourceType     来源类型
     * @param payload        生成负载
     * @param generatedTitle 模型生成标题
     * @return 编辑器展示标题
     */
    private String editorDefaultArticleTitle(String sourceType, PayloadObject payload, String generatedTitle) {
        String seeded = seedArticleDisplayTitle(sourceType, payload);
        if (!seeded.isBlank()) {
            return seeded;
        }
        return blankDefault(generatedTitle, DEFAULT_TITLE);
    }

    /**
     * 根据来源类型和生成负载计算展示标题种子。
     *
     * @param sourceType 来源类型
     * @param payload    生成负载
     * @return 展示标题种子
     */
    private String seedArticleDisplayTitle(String sourceType, PayloadObject payload) {
        PayloadObject data = payload == null ? new PayloadObject() : payload;
        if ("link".equals(sourceType) && !ContentPayloads.valueOrEmpty(data.get("source_url")).isBlank()) {
            return firstNotBlank(
                    data.get("custom_title"),
                    data.get("title"),
                    "从这条链接延展出来的一篇深度稿：" + data.string("source_url")
            );
        }
        if ("file".equals(sourceType) && !ContentPayloads.valueOrEmpty(data.get("file_name")).isBlank()) {
            return firstNotBlank(
                    data.get("custom_title"),
                    data.get("title"),
                    "基于《" + data.string("file_name") + "》整理出的公众号稿件"
            );
        }
        return firstNotBlank(data.get("custom_title"), data.get("title"), data.get("hotspot_title"), DEFAULT_TITLE);
    }

    /**
     * 归一化微信文章标题。
     *
     * @param title 原始标题
     * @return 归一化后的标题
     */
    private String normalizeWechatArticleTitle(String title) {
        String text = ContentPayloads.valueOrEmpty(title).replaceAll("\\s+", " ").strip();
        text = Pattern.compile("^[《“\"'「【]+").matcher(text).replaceFirst("");
        text = Pattern.compile("[》”\"'」】]+$").matcher(text).replaceFirst("");
        if (text.length() > WECHAT_TITLE_MAX_CHARS) {
            text = stripTrailingTitlePunctuation(text.substring(0, WECHAT_TITLE_MAX_CHARS));
        }
        return text;
    }

    /**
     * 移除标题截断后的尾部标点。
     *
     * @param value 标题文本
     * @return 清理后的标题文本
     */
    private String stripTrailingTitlePunctuation(String value) {
        String result = ContentPayloads.valueOrEmpty(value);
        String characters = "，,、；;。.!? ";
        while (!result.isEmpty() && characters.indexOf(result.charAt(result.length() - 1)) >= 0) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    /**
     * 插入文章版本快照。
     *
     * @param articleId 文章 ID
     * @param content   版本内容
     */
    private void insertArticleVersion(Long articleId, String content) {
        TbArticleVersion version = new TbArticleVersion();
        LocalDateTime now = LocalDateTime.now();
        version.setArticleId(articleId);
        version.setVersionNo(1);
        version.setMarkdownContent(ContentPayloads.valueOrEmpty(content));
        version.setRefreshTime(0L);
        version.setVersion(0L);
        version.setDeleted(0);
        version.setCreateTime(now);
        version.setUpdateTime(now);
        articleVersionMapper.insert(version);
    }

    /**
     * 分段写入最终正文。
     *
     * @param taskId        任务 ID
     * @param content       完整正文
     * @param contentFormat 正文格式
     * @param stage         当前阶段
     * @param message       任务消息
     * @param contentPlan   内容规划
     */
    private void emitFinalContent(Long taskId, String content, String contentFormat, String stage, String message, PayloadObject contentPlan) {
        String safeContent = ContentPayloads.valueOrEmpty(content);
        if (safeContent.isBlank()) {
            mergeJobOutput(taskId, "running", taskOutput(contentFormat, stage, "", contentPlan, null), message);
            return;
        }
        int cursor = 0;
        int step = "html".equals(contentFormat) ? 520 : 420;
        String emittedContent = "";
        String[] boundaries = {"</p>", "</section>", "</h3>", "</h2>", "\n\n", "\n"};
        while (cursor < safeContent.length()) {
            int nextCursor = Math.min(safeContent.length(), cursor + step);
            if (nextCursor < safeContent.length()) {
                int windowEnd = Math.min(safeContent.length(), nextCursor + 180);
                String window = safeContent.substring(nextCursor, windowEnd);
                int boundaryOffset = Integer.MAX_VALUE;
                for (String boundary : boundaries) {
                    int hit = window.indexOf(boundary);
                    if (hit >= 0) {
                        boundaryOffset = Math.min(boundaryOffset, hit + boundary.length());
                    }
                }
                if (boundaryOffset != Integer.MAX_VALUE) {
                    nextCursor = Math.min(safeContent.length(), nextCursor + boundaryOffset);
                }
            }
            if (nextCursor <= cursor) {
                nextCursor = Math.min(safeContent.length(), cursor + step);
            }
            String partial = safeContent.substring(0, nextCursor);
            mergeJobOutput(taskId, "running", taskOutput(contentFormat, stage, partial, contentPlan, null), message);
            emittedContent = partial;
            cursor = nextCursor;
            sleepQuietly(80L);
        }
        if (!safeContent.equals(emittedContent)) {
            mergeJobOutput(taskId, "running", taskOutput(contentFormat, stage, safeContent, contentPlan, null), message);
        }
    }

    /**
     * 将正文提示词追踪信息合并到任务输出。
     *
     * @param taskId  任务 ID
     * @param payload 生成负载
     */
    private void mergePromptPackTraceIfPresent(Long taskId, PayloadObject payload) {
        PayloadObject trace = payload == null ? null : payload.object("prompt_pack_trace");
        if (trace == null || trace.isEmpty()) {
            return;
        }
        PayloadObject patch = new PayloadObject();
        patch.put("prompt_pack_trace", trace);
        mergeJobOutput(taskId, "running", patch, "正在写正文");
    }

    /**
     * 执行生成正文质量检查，并把质量阶段状态写回任务输出。
     *
     * @param taskId          任务 ID
     * @param content         正文内容
     * @param contentFormat   正文格式
     * @param runQualityCheck 是否执行质量检查
     * @param maxHumanizeAttempts 最大诊断轮次数
     * @param draftReview         草稿审阅结果
     * @return 质量检查结果；跳过时返回空对象
     */
    private PayloadObject evaluateGeneratedQuality(Long taskId, String content, String contentFormat, boolean runQualityCheck, int maxHumanizeAttempts, PayloadObject draftReview, int humanizeAttempts) {
        PayloadObject stageOutput = new PayloadObject();
        stageOutput.put("stage", "evaluate_quality");
        stageOutput.put("content_format", contentFormat);
        stageOutput.put("partial_char_count", ContentPayloads.valueOrEmpty(content).length());
        mergeJobOutput(taskId, "running", stageOutput, runQualityCheck ? "正在检查 AI 痕迹和段落质量" : "已跳过质量检查，准备保存草稿");
        if (!runQualityCheck) {
            PayloadObject skippedOutput = new PayloadObject();
            applyQualityFields(skippedOutput, new PayloadObject(), true, maxHumanizeAttempts);
            skippedOutput.putAll(agentStepPatch(taskId, "evaluate_quality", "已按请求跳过质量检查。", humanizeAttempts, maxHumanizeAttempts, ""));
            mergeJobOutput(taskId, "running", skippedOutput, "已跳过质量检查，准备保存草稿");
            return new PayloadObject();
        }
        PayloadObject quality = toJsonObject(articleQualityService.evaluateQuality(content, contentFormat));
        PayloadObject qualityOutput = new PayloadObject();
        applyQualityFields(qualityOutput, quality, false, maxHumanizeAttempts, draftReview, humanizeAttempts);
        PayloadObject qualityLoop = qualityOutput.object("quality_loop");
        String retryReason = qualityLoop == null ? "" : ContentPayloads.valueOrEmpty(qualityLoop.get("retry_reason"));
        qualityOutput.putAll(agentStepPatch(taskId, "evaluate_quality", "在保存前评估 AI 味、段落结构和 Humanizer 信号。", humanizeAttempts, maxHumanizeAttempts, retryReason));
        mergeJobOutput(taskId, "running", qualityOutput, retryReason.isBlank() ? "正在保存草稿" : "质检发现 AI 痕迹偏重，记录诊断后保存当前草稿");
        return quality;
    }

    /**
     * 构造保存草稿阶段的 Agent 原因。
     *
     * @param retryReason      质量诊断原因
     * @param humanizeAttempts 已执行诊断轮次数
     * @return Agent 原因
     */
    private String saveArticleAgentReason(String retryReason, int humanizeAttempts) {
        String reason = ContentPayloads.valueOrEmpty(retryReason);
        if (reason.isBlank()) {
            return "写入草稿。";
        }
        if (humanizeAttempts > 0) {
            return "检测到剩余可改进点，已按回修预算处理后保存当前草稿：" + reason;
        }
        return "检测到可改进点但未触发自动回修，先保存当前草稿：" + reason;
    }

    /**
     * 构造任务输出对象。
     *
     * @param contentFormat  正文格式
     * @param stage          当前阶段
     * @param partialContent 当前正文
     * @param contentPlan    内容规划
     * @param articleId      文章 ID
     * @return 任务输出
     */
    private PayloadObject taskOutput(String contentFormat, String stage, String partialContent, PayloadObject contentPlan, Long articleId) {
        PayloadObject output = new PayloadObject();
        output.put("stage", stage);
        output.put("content_format", contentFormat);
        output.put("partial_content", ContentPayloads.valueOrEmpty(partialContent));
        output.put("partial_char_count", ContentPayloads.valueOrEmpty(partialContent).length());
        if (contentPlan != null) {
            output.put("content_plan", contentPlan);
        }
        if (articleId != null) {
            output.put("article_id", articleId);
        }
        return output;
    }

    /**
     * 构造文章生成 Agent 启动阶段输出。
     *
     * @param contentFormat        正文格式
     * @param maxHumanizeAttempts  最大诊断轮次数
     * @param qualityCheckEnabled  是否启用质量检查
     * @return Agent 启动输出
     */
    private PayloadObject agentBootOutput(String contentFormat, int maxHumanizeAttempts, boolean qualityCheckEnabled) {
        PayloadObject output = new PayloadObject();
        output.put("stage", "agent_boot");
        output.put("content_format", contentFormat);
        output.put("agent_trace", new PayloadArray());
        output.put("agent_runtime", agentRuntime("collect_source", new PayloadObject(), 0, maxHumanizeAttempts, ""));
        output.put("quality_loop", toJsonObject(articleQualityService.qualityLoop(qualityCheckEnabled, maxHumanizeAttempts)));
        return output;
    }

    /**
     * 构造文章生成 Agent 阶段事件补丁。
     *
     * @param taskId               任务 ID
     * @param action               当前动作
     * @param reason               动作原因
     * @param humanizeAttempts     已执行诊断轮次数
     * @param maxHumanizeAttempts  最大诊断轮次数
     * @param qualityRetryReason   质量诊断原因
     * @return Agent 输出补丁
     */
    private PayloadObject agentStepPatch(Long taskId, String action, String reason, int humanizeAttempts, int maxHumanizeAttempts, String qualityRetryReason) {
        PayloadObject current = currentOutput(taskId);
        PayloadArray trace = current.array("agent_trace");
        if (trace == null) {
            trace = new PayloadArray();
        } else {
            trace = new PayloadArray(trace);
        }
        PayloadArray events = agentEvents(action, reason);
        trace.addAll(events);
        PayloadObject patch = new PayloadObject();
        patch.put("agent_trace", trace);
        patch.put("agent_runtime", agentRuntime(action, trace.isEmpty() ? new PayloadObject() : trace.object(trace.size() - 1), humanizeAttempts, maxHumanizeAttempts, qualityRetryReason));
        return patch;
    }

    /**
     * 构造文章生成 Agent 完成阶段补丁。
     *
     * @param output               当前任务输出
     * @param humanizeAttempts     已执行诊断轮次数
     * @param maxHumanizeAttempts  最大诊断轮次数
     * @param qualityRetryReason   质量诊断原因
     * @return Agent 完成阶段补丁
     */
    private PayloadObject agentFinishPatch(PayloadObject output, int humanizeAttempts, int maxHumanizeAttempts, String qualityRetryReason) {
        PayloadArray trace = output == null ? null : output.array("agent_trace");
        if (trace == null) {
            trace = new PayloadArray();
        } else {
            trace = new PayloadArray(trace);
        }
        PayloadObject event = new PayloadObject();
        event.put("tool", "planner");
        event.put("status", "selected");
        event.put("at", agentTraceTime());
        event.put("detail", "文章 Agent 当前轮次已完成。");
        event.put("planner", ARTICLE_AGENT_PLANNER);
        event.put("next_action", "finish");
        trace.add(event);

        PayloadObject patch = new PayloadObject();
        patch.put("agent_trace", trace);
        patch.put("agent_runtime", agentRuntime("finish", event, humanizeAttempts, maxHumanizeAttempts, qualityRetryReason));
        return patch;
    }

    /**
     * 构造文章生成 Agent 单步事件组。
     *
     * @param action 当前动作
     * @param reason 动作原因
     * @return Agent 事件组
     */
    private PayloadArray agentEvents(String action, String reason) {
        String normalizedAction = ContentPayloads.valueOrEmpty(action);
        String normalizedReason = ContentPayloads.valueOrEmpty(reason);
        String at = agentTraceTime();
        PayloadArray events = new PayloadArray();

        PayloadObject plannerEvent = new PayloadObject();
        plannerEvent.put("tool", "planner");
        plannerEvent.put("status", "selected");
        plannerEvent.put("at", at);
        plannerEvent.put("detail", normalizedReason);
        plannerEvent.put("planner", ARTICLE_AGENT_PLANNER);
        plannerEvent.put("next_action", normalizedAction);
        events.add(plannerEvent);

        PayloadObject startedEvent = new PayloadObject();
        startedEvent.put("tool", normalizedAction);
        startedEvent.put("status", "started");
        startedEvent.put("at", at);
        startedEvent.put("detail", agentToolDescription(normalizedAction));
        events.add(startedEvent);

        PayloadObject completedEvent = new PayloadObject();
        completedEvent.put("tool", normalizedAction);
        completedEvent.put("status", "completed");
        completedEvent.put("at", at);
        completedEvent.put("detail", agentToolDescription(normalizedAction));
        completedEvent.put("output_keys", new PayloadArray(agentOutputKeys(normalizedAction)));
        events.add(completedEvent);
        return events;
    }

    /**
     * 构造 Agent 轨迹时间。
     *
     * @return UTC ISO 时间
     */
    private String agentTraceTime() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
    }

    /**
     * 获取 Agent 工具说明。
     *
     * @param action 工具动作
     * @return 工具说明
     */
    private String agentToolDescription(String action) {
        return ARTICLE_AGENT_TOOL_DESCRIPTIONS.getOrDefault(ContentPayloads.valueOrEmpty(action), ContentPayloads.valueOrEmpty(action));
    }

    /**
     * 获取 Agent 工具输出字段名。
     *
     * @param action 工具动作
     * @return 输出字段名
     */
    private List<String> agentOutputKeys(String action) {
        return switch (ContentPayloads.valueOrEmpty(action)) {
            case "collect_source" -> List.of("content_format", "stage");
            case "plan_outline" -> List.of("content_format", "content_plan", "stage");
            case "generate_draft" -> List.of("content_format", "draft_refined", "draft_review", "partial_char_count", "partial_content", "stage");
            case "evaluate_quality" -> List.of("composite_score", "quality_distribution", "quality_humanizer", "quality_label", "quality_loop");
            case "save_article" -> List.of("contentItemId", "content_format", "inline_images", "quality_loop", "stage");
            default -> List.of("stage");
        };
    }

    /**
     * 构造文章生成 Agent 运行时快照。
     *
     * @param nextAction           下一步动作
     * @param lastEvent            最近事件
     * @param humanizeAttempts     已执行诊断轮次数
     * @param maxHumanizeAttempts  最大诊断轮次数
     * @param qualityRetryReason   质量诊断原因
     * @return Agent 运行时快照
     */
    private PayloadObject agentRuntime(String nextAction, PayloadObject lastEvent, int humanizeAttempts, int maxHumanizeAttempts, String qualityRetryReason) {
        PayloadObject runtime = new PayloadObject();
        runtime.put("planner", ARTICLE_AGENT_PLANNER);
        runtime.put("available_tools", new PayloadArray(ARTICLE_AGENT_TOOLS));
        runtime.put("next_action", ContentPayloads.valueOrEmpty(nextAction));
        runtime.put("last_event", lastEvent == null ? new PayloadObject() : lastEvent);
        runtime.put("humanize_attempts", Math.max(0, humanizeAttempts));
        runtime.put("max_humanize_attempts", Math.max(1, Math.min(maxHumanizeAttempts, 3)));
        runtime.put("quality_retry_reason", ContentPayloads.valueOrEmpty(qualityRetryReason));
        return runtime;
    }

    /**
     * 从任务输出读取质量诊断原因。
     *
     * @param output 任务输出
     * @return 质量诊断原因
     */
    private String qualityRetryReasonFromOutput(PayloadObject output) {
        PayloadObject qualityLoop = output == null ? null : output.object("quality_loop");
        return qualityLoop == null ? "" : ContentPayloads.valueOrEmpty(qualityLoop.get("retry_reason"));
    }

    /**
     * 合并任务输出并更新状态。
     *
     * @param taskId  任务 ID
     * @param status  任务状态
     * @param patch   输出补丁
     * @param message 任务消息
     */
    private void mergeJobOutput(Long taskId, String status, PayloadObject patch, String message) {
        JobRefDTO task = jobApplicationService.findJobRef(taskId);
        if (task == null) {
            return;
        }
        boolean recordProgress = shouldRecordJobProgressEvent(task, status, message);
        JobRefDTO updated = jobApplicationService.mergeJobOutputRef(taskId, status, toJsonNode(patch), message);
        if (recordProgress) {
            recordGenerationJobEvent(updated == null ? task : updated, "job.progress", "文章生成进度", message, generationEventPayload(status, patch), "recorded");
        }
    }

    /**
     * 收敛任务终态。
     *
     * @param taskId  任务 ID
     * @param status  任务状态
     * @param output  任务输出
     * @param message 任务消息
     */
    private void finishJob(Long taskId, String status, PayloadObject output, String message) {
        JobRefDTO task = jobApplicationService.finishJobRef(taskId, status, toJsonNode(output == null ? new PayloadObject() : output), message);
        if (task == null) {
            return;
        }
        recordGenerationJobEvent(task, finalJobEventType(status), finalJobEventName("文章生成", status), message, generationEventPayload(status, output), status);
        recordGenerationJobArtifact(task, status, output, message);
    }

    private boolean shouldRecordJobProgressEvent(JobRefDTO task, String status, String message) {
        if (task.getWorkspaceId() == null || task.getUserId() == null) {
            return false;
        }
        String nextMessage = ContentPayloads.valueOrEmpty(message);
        if (nextMessage.isBlank()) {
            return false;
        }
        String nextStatus = ContentPayloads.valueOrEmpty(status);
        return !nextStatus.equals(ContentPayloads.valueOrEmpty(task.getStatus()))
                || !nextMessage.equals(ContentPayloads.valueOrEmpty(task.getMessage()));
    }

    private void recordGenerationJobEvent(JobRefDTO task, String eventType, String eventName, String message, PayloadObject payload, String status) {
        try {
            jobApplicationService.appendJobEventRef(task, eventType, eventName, message, toJsonNode(payload), "user", status);
        } catch (Exception ignored) {
            // Job 事件是平台骨架补充，不能影响编辑器内核文章生成任务收敛。
        }
    }

    private void recordGenerationJobArtifact(JobRefDTO task, String status, PayloadObject output, String message) {
        if (!"completed".equals(status)) {
            return;
        }
        Long articleId = task.getArticleId() == null ? longValue(firstNotBlank(
                valueFromJson(output, "articleId"),
                valueFromJson(output, "article_id")
        )) : task.getArticleId();
        if (articleId == null) {
            return;
        }
        Long contentItemId = longValue(firstNotBlank(
                valueFromJson(output, "contentItemId"),
                valueFromJson(output, "content_item_id")
        ));
        PayloadObject payload = new PayloadObject();
        payload.put("articleId", articleId);
        payload.put("contentItemId", contentItemId);
        payload.put("contentFormat", firstNotBlank(valueFromJson(output, "contentFormat"), valueFromJson(output, "content_format")));
        payload.put("stage", firstNotBlank(valueFromJson(output, "stage")));
        payload.put("taskStatus", status);
        PayloadObject summary = new PayloadObject();
        summary.put("message", ContentPayloads.valueOrEmpty(message));
        summary.put("articleId", articleId);
        summary.put("contentItemId", contentItemId);
        summary.put("artifactSource", "articleGeneration");
        try {
            jobApplicationService.addJobArtifactRef(task, "content.article", "公众号文章草稿", toJsonNode(payload), toJsonNode(summary), "active");
        } catch (Exception ignored) {
            // Job 产物是平台骨架补充，不能影响编辑器内核文章生成任务收敛。
        }
    }

    private PayloadObject generationEventPayload(String status, PayloadObject source) {
        PayloadObject payload = new PayloadObject();
        payload.put("jobType", "article_generate");
        payload.put("taskStatus", ContentPayloads.valueOrEmpty(status));
        copyJsonValue(source, payload, "stage", "stage");
        copyJsonValue(source, payload, "content_format", "contentFormat");
        copyJsonValue(source, payload, "contentFormat", "contentFormat");
        copyJsonValue(source, payload, "content_item_id", "contentItemId");
        copyJsonValue(source, payload, "contentItemId", "contentItemId");
        return payload;
    }

    private Long contentItemIdForGenerationEvent(JobRefDTO task, PayloadObject output) {
        Long contentItemId = longValue(firstNotBlank(
                valueFromJson(output, "contentItemId"),
                valueFromJson(output, "content_item_id")
        ));
        if (contentItemId != null) {
            return contentItemId;
        }
        if (task == null || task.getArticleId() == null || task.getUserId() == null) {
            return null;
        }
        return contentApplicationService.findArticleContentItemId(task.getArticleId(), task.getUserId());
    }

    private void copyJsonValue(PayloadObject source, PayloadObject target, String sourceKey, String targetKey) {
        Object value = valueFromJson(source, sourceKey);
        if (value != null && !target.containsKey(targetKey)) {
            target.put(targetKey, value);
        }
    }

    private Object valueFromJson(PayloadObject source, String key) {
        return source == null || key == null ? null : source.get(key);
    }

    private String finalJobEventType(String status) {
        return switch (ContentPayloads.valueOrEmpty(status)) {
            case "completed" -> "job.completed";
            case "failed" -> "job.failed";
            case "canceled" -> "job.canceled";
            default -> "job.finished";
        };
    }

    private String finalJobEventName(String prefix, String status) {
        return switch (ContentPayloads.valueOrEmpty(status)) {
            case "completed" -> prefix + "完成";
            case "failed" -> prefix + "失败";
            case "canceled" -> prefix + "取消";
            default -> prefix + "结束";
        };
    }

    /**
     * 读取当前任务输出。
     *
     * @param taskId 任务 ID
     * @return 当前输出
     */
    private PayloadObject currentOutput(Long taskId) {
        JobRefDTO task = jobApplicationService.findJobRef(taskId);
        return task == null ? new PayloadObject() : parsePayloadObject(task.getOutputJson());
    }

    /**
     * 取消请求存在时中断任务执行。
     *
     * @param taskId 任务 ID
     */
    private void ensureNotCanceled(Long taskId) {
        JobRefDTO task = jobApplicationService.findJobRef(taskId);
        if (task != null && Boolean.TRUE.equals(task.getCancelRequested())) {
            throw new TaskCanceledException();
        }
    }

    /**
     * 构造内容规划基础对象。
     *
     * @param user          当前用户
     * @param account       当前账号
     * @param sourceType    来源类型
     * @param payload       生成负载
     * @param contentFormat 正文格式
     * @return 内容规划
     */
    private PayloadObject buildContentPlan(UserRefDTO user, PlatformAccountShellDTO account, String sourceType, PayloadObject payload, String contentFormat) {
        PayloadObject providedPlan = payload == null ? null : payload.object("content_plan");
        if (providedPlan != null && !providedPlan.isEmpty()) {
            return providedPlan;
        }
        PayloadObject fallback = fallbackContentPlan(account, sourceType, payload);
        UserRefDTO userRef = user;
        if (!useDeepTemplatePlanning(payload, contentFormat) || !textModelRuntimeService.ready(userRef, TextModelRuntimeService.ROLE_STRATEGY)) {
            return fallback;
        }
        try {
            PayloadObject planned = planHtmlContentWithStrategyModel(user, account, sourceType, payload, fallback);
            if (planned != null && !planned.isEmpty() && planned.array("sections") != null && !planned.array("sections").isEmpty()) {
                return planned;
            }
        } catch (Exception ignored) {
            return fallback;
        }
        return fallback;
    }

    /**
     * 构造兜底内容规划。
     *
     * @param sourceType 来源类型
     * @param payload    生成负载
     * @return 兜底内容规划
     */
    private PayloadObject fallbackContentPlan(PlatformAccountShellDTO account, String sourceType, PayloadObject payload) {
        PayloadObject plan = new PayloadObject();
        PayloadArray allowedTemplateComponentTypes = allowedTemplateComponentTypes(payload, null);
        PayloadObject fallbackStrategy = fallbackWriterStrategy(sourceType, payload);
        plan.put("source_type", sourceType);
        plan.put("title", seedTitle(sourceType, payload));
        plan.put("operatingBriefSnapshotId", firstNotBlank(payload.get("operatingBriefSnapshotId"), payload.get("operating_brief_snapshot_id")));
        plan.put("word_count_range", blankDefault(payload.get("word_count_range"), DEFAULT_WORD_COUNT_RANGE));
        plan.put("writer_role", fallbackStrategy.get("writer_role"));
        plan.put("account_execution", accountExecutionPlanBrief(account, payload));
        plan.put("persona_execution", "");
        plan.put("core_thesis", fallbackStrategy.get("core_thesis"));
        plan.put("reader_payoff", fallbackStrategy.get("reader_payoff"));
        plan.put("source_use", fallbackStrategy.get("source_use"));
        plan.put("content_tension", fallbackStrategy.get("content_tension"));
        plan.put("writer_decision_space", fallbackStrategy.get("writer_decision_space"));
        plan.put("component_principle", fallbackStrategy.get("component_principle"));
        plan.put("avoid_pattern", fallbackStrategy.get("avoid_pattern"));
        plan.put("do_not_infer", defaultDoNotInfer(sourceType));
        plan.put("word_count_budget", wordCountBudget(payload.get("word_count_range")));
        plan.put("sections", plannedSections(sourceType, payload));
        plan.put("visual_plan", disabledVisualPlan("未调用规划模型，不自动加正文配图。"));
        plan.put("component_plan", disabledComponentPlan("没有规划独立结构组件。"));
        plan.put("allowed_template_component_types", allowedTemplateComponentTypes);
        plan.put("use_lead_block", false);
        plan.put("use_cta_block", false);
        return plan;
    }

    /**
     * 构造兜底主笔策略。
     *
     * @param sourceType 来源类型
     * @param payload    生成负载
     * @return 主笔策略对象
     */
    private PayloadObject fallbackWriterStrategy(String sourceType, PayloadObject payload) {
        String sourceText = sourceReferenceText(sourceType, payload, SOURCE_TEXT_READ_LIMIT);
        PayloadArray facts = extractFactLines(sourceText, 4, 90);
        String topic = seedTitle(sourceType, payload);
        String firstFact = facts.isEmpty() ? compactTopicLabel(topic, "这件事") : normalizeFactLine(facts.string(0), 90);
        String referenceStatus = sourceReferenceStatusLabel(payload);
        String compact = ContentPayloads.valueOrEmpty(sourceText).toLowerCase(Locale.ROOT);
        String sourceUse = ("hotspot".equals(sourceType) || "hotspot_expansion".equals(sourceType) || "link".equals(sourceType) || "file".equals(sourceType))
                ? "先消化原素材，再重组为主笔判断；不要写成摘要，也不要只复述原文顺序。"
                : "标题模式没有原文时，收缩判断边界，用账号定位和公开常识写，不编数据。";
        if (!referenceStatus.isBlank()) {
            sourceUse = referenceStatus + "。" + sourceUse;
        }

        PayloadObject strategy = new PayloadObject();
        if (containsAny(compact, "融资", "估值", "财报", "营收", "亏损", "利润", "成本", "价格")) {
            strategy.put("writer_role", "像一个给产业读者拆账的主笔，盯钱花到哪里、压力落到哪里。");
            strategy.put("core_thesis", "从“" + firstFact + "”往下看，重点转到这笔账会改变哪一环的动作。");
            strategy.put("reader_payoff", "读者看完要能多拿走一笔账：谁受益、谁承压、下一步该盯哪个数字。");
            strategy.put("content_tension", "表面数字和真实成本之间的落差。");
        } else if (containsAny(compact, "政策", "监管", "合规", "办法", "通知", "征求意见")) {
            strategy.put("writer_role", "像一个长期看政策落地的人，少讲态度，多讲执行口径和动作变化。");
            strategy.put("core_thesis", "围绕“" + firstFact + "”写清楚规则到底改了哪条动作边界。");
            strategy.put("reader_payoff", "读者看完要知道流程、资质、成本或交付周期会怎么变。");
            strategy.put("content_tension", "政策表述和企业真实执行之间的距离。");
        } else if (containsAny(compact, "发布", "上线", "推出", "模型", "agent", "api", "产品")) {
            strategy.put("writer_role", "像一个把产品动作拆给业务负责人看的人，先看能不能用，再看值不值得用。");
            strategy.put("core_thesis", "从“" + firstFact + "”切入，写产品动作背后的约束、代价和使用门槛。");
            strategy.put("reader_payoff", "读者看完要能判断它会改变哪类人的工作流，而不是只记住发布信息。");
            strategy.put("content_tension", "发布时说的能力和落地时暴露的成本。");
        } else if (containsAny(compact, "争议", "诉讼", "反转", "质疑", "败诉", "胜诉", "辟谣")) {
            strategy.put("writer_role", "像一个把争议拆回证据链的人，不站队喊话，先看事实怎么把叙事改掉。");
            strategy.put("core_thesis", "围绕“" + firstFact + "”写清楚旧叙事哪里站不住。");
            strategy.put("reader_payoff", "读者看完要能换一个判断问题，而不是只知道谁输谁赢。");
            strategy.put("content_tension", "舆论场叙事和材料证据之间的差。");
        } else {
            strategy.put("writer_role", "像一个长期在行业里看项目推进的人，抓住材料里最硬的变化，不写通用评论。");
            strategy.put("core_thesis", "从“" + firstFact + "”里拆出真正影响读者判断的那条线。");
            strategy.put("reader_payoff", "读者看完要能多一个判断角度，知道这件事下一步该看什么。");
            strategy.put("content_tension", "表面消息和真实产业动作之间的差。");
        }
        strategy.put("source_use", sourceUse);
        strategy.put("component_principle", "组件只在内容需要时出现：先看本节信息形态，再从当前模板可用组件里选择；没有合适组件就用普通正文承载。");
        strategy.put("avoid_pattern", "不要套固定五段，不要平均分配篇幅，不要把素材按原文顺序摘要一遍。");
        strategy.put("writer_decision_space", "第二阶段可以自行重写开头、调整叙事路线、改写段落标题、调整 section 内自然段组织和收尾落点；但不得删除、合并第一阶段规划节。");
        return strategy;
    }

    /**
     * 压缩主题文本为短标签。
     *
     * @param text     原始主题
     * @param fallback 兜底标签
     * @return 短主题标签
     */
    private String compactTopicLabel(String text, String fallback) {
        String value = ContentPayloads.valueOrEmpty(text)
                .replaceAll("\\s+", " ")
                .replaceAll("[丨｜|].*$", "")
                .replaceAll("[:：].*$", "")
                .strip()
                .replaceAll("^[《》「」“”\"'\\s]+|[《》「」“”\"'\\s]+$", "");
        if (value.isBlank()) {
            return fallback;
        }
        if (value.length() > 16) {
            value = value.substring(0, 16).replaceAll("[，,、；;。.!?\\s]+$", "");
        }
        return value.isBlank() ? fallback : value;
    }

    /**
     * 构造账号执行提醒。
     *
     * @param account 当前账号
     * @param payload 生成负载
     * @return 账号执行提醒文本
     */
    private String accountExecutionPlanBrief(PlatformAccountShellDTO account, PayloadObject payload) {
        List<String> lines = new ArrayList<>();
        String persona = blankDefault(account == null ? null : account.getWritingPersona(), "行业观察者");
        String audience = blankDefault(account == null ? null : account.getAudience(), "行业关注者");
        String topics = blankDefault(accountTopics(account), "未配置");
        String tone = blankDefault(account == null ? null : account.getTone(), "直接、克制、有判断");
        String style = blankDefault(account == null ? null : account.getStyleProfile(), "观点明确、信息密度高、少套话");
        lines.add("写作身份：" + persona + "；读者取舍：面向" + audience + "，优先解释他们关心的判断、动作和边界。");
        lines.add("主题和语气：长期主题为" + topics + "；语气/风格为" + tone + "；" + style + "。");
        String notes = accountPromptNotes(account, payload);
        if (!notes.isBlank()) {
            lines.add("额外约束：" + clipText(notes, 140) + "。");
        }
        String tail = tailRules(payload, account);
        if (!tail.isBlank()) {
            lines.add("文末边界：" + clipText(tail, 180));
        }
        return String.join("\n", lines).strip();
    }

    /**
     * 从策略模型账号合同中生成执行提醒。
     *
     * @param accountContract 账号合同
     * @return 执行提醒文本
     */
    private String accountExecutionFromContract(PayloadObject accountContract) {
        if (accountContract == null || accountContract.isEmpty()) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        addNonBlankPart(parts, accountContract.get("audience_lens"));
        addNonBlankPart(parts, accountContract.get("voice_rules"));
        addNonBlankPart(parts, accountContract.get("topic_boundary"));
        addPrefixedArrayPart(parts, "必须做：", accountContract.get("must_do"));
        addPrefixedArrayPart(parts, "必须避免：", accountContract.get("must_not_do"));
        addNonBlankPart(parts, accountContract.get("tail_policy"));
        return String.join("\n", parts).strip();
    }

    /**
     * 从人格动作规划中生成执行提醒。
     *
     * @param personaMoves 人格动作规划
     * @return 执行提醒文本
     */
    private String personaExecutionFromMoves(PayloadObject personaMoves) {
        if (personaMoves == null || personaMoves.isEmpty()) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        addNonBlankPart(parts, personaMoves.get("opening"));
        addNonBlankPart(parts, personaMoves.get("evidence_order"));
        addNonBlankPart(parts, personaMoves.get("rhythm"));
        addNonBlankPart(parts, personaMoves.get("ending"));
        return String.join("\n", parts).strip();
    }

    /**
     * 添加非空执行片段。
     *
     * @param parts 执行片段列表
     * @param value 原始片段
     */
    private void addNonBlankPart(List<String> parts, Object value) {
        String text = ContentPayloads.valueOrEmpty(value).strip();
        if (!text.isBlank()) {
            parts.add(text);
        }
    }

    /**
     * 添加带前缀的数组执行片段。
     *
     * @param parts  执行片段列表
     * @param prefix 片段前缀
     * @param value  原始数组值
     */
    private void addPrefixedArrayPart(List<String> parts, String prefix, Object value) {
        PayloadArray items = toArray(value);
        List<String> texts = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            String item = ContentPayloads.valueOrEmpty(items.get(i)).strip();
            if (!item.isBlank()) {
                texts.add(item);
            }
        }
        if (!texts.isEmpty()) {
            parts.add(prefix + String.join("；", texts));
        }
    }

    /**
     * 构造规划归档对象。
     *
     * @param plan           归一化规划
     * @param visualContract 视觉规划合同
     * @param coverageCheck  覆盖检查结果
     * @return 规划归档对象
     */
    private PayloadObject editorBriefFromPlan(PayloadObject plan, PayloadObject visualContract, PayloadObject coverageCheck) {
        PayloadObject brief = new PayloadObject();
        brief.put("account_contract", plan == null ? new PayloadObject() : objectValue(plan, "account_contract"));
        brief.put("article_brief", plan == null ? new PayloadObject() : objectValue(plan, "article_brief"));
        brief.put("evidence_contract", plan == null ? new PayloadObject() : objectValue(plan, "evidence_contract"));
        brief.put("fact_contract", plan == null ? new PayloadObject() : objectValue(plan, "evidence_contract"));
        brief.put("visual_contract", visualContract == null ? new PayloadObject() : visualContract);
        brief.put("visual_plan", plan == null ? new PayloadObject() : plan.object("visual_plan"));
        brief.put("component_plan", plan == null ? new PayloadObject() : plan.object("component_plan"));
        brief.put("coverage_check", coverageCheck == null ? new PayloadObject() : coverageCheck);
        return brief;
    }

    /**
     * 调用策略模型规划 HTML 正文结构、组件和正文配图。
     *
     * @param user       当前用户
     * @param account    当前账号
     * @param sourceType 来源类型
     * @param payload    生成负载
     * @param fallback   兜底规划
     * @return 模型规划结果
     */
    private PayloadObject planHtmlContentWithStrategyModel(UserRefDTO user, PlatformAccountShellDTO account, String sourceType, PayloadObject payload, PayloadObject fallback) {
        String systemPrompt = htmlSlotPlanSystemPrompt(payload, fallback);
        String userPrompt = htmlSlotPlanPrompt(account, sourceType, payload, fallback);
        String plannerSourceBlock = clipPreserveEdges(plannerSourcePacket(sourceType, payload, sourcePacket(sourceType, payload)), 9800);
        String raw = textModelRuntimeService.invokeText(
                user,
                TextModelRuntimeService.ROLE_STRATEGY,
                systemPrompt,
                userPrompt,
                0.25,
                8192,
                180
        );
        PayloadObject parsed = parseModelJsonObject(raw);
        PayloadObject plan = normalizeHtmlSlotPlan(parsed, account, sourceType, payload, fallback);
        if (plan != null && !plan.isEmpty()) {
            plan.put("_prompt_pack_trace", promptPackTrace("html", sourceType, payload, systemPrompt, userPrompt, plannerSourceBlock, "slot_plan"));
        }
        return plan;
    }

    /**
     * 构造 HTML 正文规划提示词。
     *
     * @param account    当前账号
     * @param sourceType 来源类型
     * @param payload    生成负载
     * @param fallback   兜底规划
     * @return 规划提示词
     */
    private String htmlSlotPlanPrompt(PlatformAccountShellDTO account, String sourceType, PayloadObject payload, PayloadObject fallback) {
        String sourcePacket = plannerSourcePacket(sourceType, payload, sourcePacket(sourceType, payload));
        int expectedSections = fallback == null || fallback.array("sections") == null ? 2 : Math.max(2, fallback.array("sections").size());
        String sourceFallback = "暂无外部素材。请基于标题和账号定位规划，收缩判断边界，不编造数据。";
        String sourceBlock = sourcePacket.isBlank() ? sourceFallback : sourcePacket;
        return joinPromptSections(List.of(
                promptSection("账号设定", htmlSlotPlanAccountBlock(account, payload)),
                promptSection("本篇任务", htmlSlotPlanTaskBlock(account, sourceType, payload, expectedSections)),
                promptSection("素材边界", clipPreserveEdges(sourceBlock, 9800)),
                promptSection("结构判断", promptSection("结构类型建议", articleStructureChoice(sourceType, payload, sourcePacket))),
                promptSection("模板与组件数据", htmlSlotPlanTemplateBlock(payload, fallback))
        ));
    }

    /**
     * 构造 HTML 槽位规划阶段的系统提示词。
     *
     * @param payload  生成负载
     * @param fallback 兜底规划
     * @return 系统提示词
     */
    private String htmlSlotPlanSystemPrompt(PayloadObject payload, PayloadObject fallback) {
        int expectedSections = fallback == null || fallback.array("sections") == null ? 2 : Math.max(2, fallback.array("sections").size());
        return joinPromptSections(List.of(
                "你是通用写作规划器。只返回 JSON。",
                promptSection("通用写作规划协议", htmlSlotPlannerSystemContract()),
                promptSection("组件选择规则", htmlSlotPlanComponentRules()),
                promptSection("输出 JSON 结构", htmlSlotPlanOutputSchema()),
                promptSection("规划执行规则", htmlSlotPlanRules(payload, fallback, expectedSections))
        ));
    }

    /**
     * 构造 HTML 槽位规划阶段的通用规划协议。
     *
     * @return 通用规划协议文本
     */
    private String htmlSlotPlannerSystemContract() {
        return """
                - 只输出给写作生成阶段使用的写作备忘 JSON；不写成稿、不拟最终段落标题、不模仿文风。
                - 规划只解决：账号配置如何落到本篇、文章内核、素材/事实边界、可选展开方向、组件边界和文中插图计划。
                - 规划字段只写内容任务和事实边界，不写可直接放进正文的句子；opening_move、content_tension、goal、rhythm_note 都不能写成带文风示范的成稿表达。
                - 规划里的标点、断句和节奏词会影响第二阶段落笔，所以不要在规划字段里示范用同一种连接符串起事实、解释和判断的句式；需要说明关系时，用短语、冒号或拆句表达。
                - 所有自然语言字段必须使用中文；英文只保留必要的公司名、产品名、模型名、英文缩写和单位。
                - 只能使用素材和账号配置支持的事实；不要补写素材没有的数据、采访、内部动机、因果链或确定性结论。
                - 模板只提供视觉承载方式，不决定文章逻辑；不要规划封面图、标题占位、作者栏、模板示例文案或渲染层标签/样式。
                - 只返回一个合法 JSON 对象，不输出 Markdown、代码块、解释、检查过程或成稿内容。
                """.strip();
    }

    /**
     * 构造 HTML 槽位规划阶段的账号设定块。
     *
     * @param account 当前账号
     * @param payload 生成负载
     * @return 账号设定文本
     */
    private String htmlSlotPlanAccountBlock(PlatformAccountShellDTO account, PayloadObject payload) {
        return String.join("\n",
                promptSection("OperatingBrief", operatingBriefPromptBlock(payload, 1600)),
                "当前账号/项目：" + accountName(account),
                "写作人格：" + accountText(account == null ? null : account.getWritingPersona()),
                promptSection("人格相关规划边界", structuredSlotPersonaRules(account == null ? null : account.getWritingPersona())),
                "目标读者：" + blankDefault(account == null ? null : account.getAudience(), "行业关注者"),
                "主题方向：" + blankDefault(accountTopics(account), "未配置"),
                "账号语气：" + blankDefault(account == null ? null : account.getTone(), "直接、克制、有判断")
                        + "；" + blankDefault(account == null ? null : account.getStyleProfile(), "观点明确、信息密度高、少套话、像真人写"),
                "额外约束：" + accountPromptNotes(account, payload)
        ).strip();
    }

    /**
     * 构造 HTML 槽位规划阶段的本篇任务块。
     *
     * @param account          当前账号
     * @param sourceType       来源类型
     * @param payload          生成负载
     * @param expectedSections 预计小节数量
     * @return 本篇任务文本
     */
    private String htmlSlotPlanTaskBlock(PlatformAccountShellDTO account, String sourceType, PayloadObject payload, int expectedSections) {
        return String.join("\n",
                "生成方式：" + sourceType,
                "写作模板：" + templateLabel(payload, account),
                slotPlanWordCountRule(payload),
                "字数与微信约束：",
                clipText(structuredSlotLengthRules(payload, titleLock(sourceType, payload), expectedSections), 700),
                "文末配置边界（只影响结尾规划，不写正文文案）：",
                clipText(tailRules(payload, account), 260)
        ).strip();
    }

    /**
     * 构造 HTML 槽位规划阶段的模板与组件数据块。
     *
     * @param payload  生成负载
     * @param fallback 兜底规划
     * @return 模板与组件数据文本
     */
    private String htmlSlotPlanTemplateBlock(PayloadObject payload, PayloadObject fallback) {
        return joinPromptSections(List.of(
                promptSection("模板规则", clipText(structuredSlotTemplateRules(), 700)),
                promptSection("模板骨架规则", clipText(structuredSlotTemplateHarnessRules(payload), 900)),
                promptSection("当前可用模板组件", templateComponentChoiceRule(payload, fallback))
        ));
    }

    /**
     * 构造 HTML 槽位规划阶段的字数规则。
     *
     * @param payload 生成负载
     * @return 字数规则文本
     */
    private String slotPlanWordCountRule(PayloadObject payload) {
        WordCountRange range = resolveWordCountRange(payload == null ? null : payload.get("word_count_range"));
        return "目标字数：" + range.label() + "。正文字数按读者最终可见正文估算，不含标题、HTML 标签和系统追加的文末提示框；规划时就要让正文容量接近目标区间，不要留给后续二次扩写或压缩。";
    }

    /**
     * 构造 HTML 槽位规划阶段要求模型返回的 JSON 结构。
     *
     * @return JSON 结构说明
     */
    private String htmlSlotPlanOutputSchema() {
        return """
                {
                  "account_contract": {
                    "audience_lens": "本篇具体读者和关注点",
                    "persona_moves": {
                      "opening": "开头取向",
                      "evidence_order": "事实/数据展开顺序",
                      "rhythm": "段落节奏取向",
                      "ending": "收尾取向"
                    },
                    "voice_rules": "本篇语气落点",
                    "topic_boundary": "主题和判断边界",
                    "must_do": ["本篇必须做到的动作"],
                    "must_not_do": ["本篇必须避免的写法"],
                    "tail_policy": "文末开关对结尾的影响"
                  },
                  "article_brief": {
                    "writer_role": "主笔说话位置",
                    "core_thesis": "有边界的核心判断",
                    "reader_payoff": "读者读完多拿走什么",
                    "opening_move": "开头入口，不写成稿句子",
                    "source_use": "素材重组方式",
                    "content_tension": "最值得展开的冲突/错位",
                    "avoid_pattern": "要避开的写法",
                    "writer_decision_space": "第二阶段可重排、改写、调整 section 内自然段组织的空间；不得删除或合并规划节",
                    "section_plan": [
                      {
                        "heading": "内部标签，不是最终成稿标题",
                        "goal": "这个方向承担的信息/判断/场景任务",
                        "content_need": "这一节的信息形态和读者理解需求",
                        "slot_reason": "为什么这一节应该作为正文大纲独立展开",
                        "evidence_anchor": "可用事实、案例、场景或步骤",
                        "rhythm_note": "节奏提醒",
                        "target_chars": 180
                      }
                    ],
                    "ending_move": "结尾停在哪里"
                  },
                  "evidence_contract": {
                    "evidence_card": ["可用支撑"],
                    "quote_bank": ["可短引用原话或关键词"],
                    "do_not_infer": ["不能补写或暗示的内容"]
                  },
                  "visual_contract": {
                    "component_principle": "组件选择原则",
                    "template_fit": "模板承载方式",
                    "use_lead_block": false,
                    "summary_points": [],
                    "cta_goal": "",
                    "component_plan": {
                      "enabled": false,
                      "count": 0,
                      "decision_reason": "为什么需要或不需要独立结构组件",
                      "items": [
                        {
                          "component_id": "cmp_1",
                          "component_type": "key_judgment|table|cards",
                          "title": "组件标题或短标签",
                          "content_goal": "这个组件承接什么判断、对比或要点",
                          "insert_after_section_index": 1,
                          "insert_after_paragraph_index": 1,
                          "template_component_type": "从当前模板可用正文组件中选择的 component_type；没有合适组件则为空",
                          "template_component_name": "从当前模板可用正文组件中选择的 component_name；没有合适组件则为空",
                          "component_match_reason": "为什么这个模板组件适合这个插入点"
                        }
                      ],
                      "skip_reason": "不加结构组件理由"
                    },
                    "visual_plan": {
                      "enabled": false,
                      "count": 0,
                      "decision_reason": "为什么需要或不需要文中插图",
                      "images": [
                        {
                          "image_id": "img_1",
                          "insert_after_section_index": 1,
                          "insert_after_paragraph_index": 1,
                          "caption": "图注是什么",
                          "prompt": "生图提示词"
                        }
                      ],
                      "skip_reason": "不加图理由"
                    }
                  }
                }
                """.strip();
    }

    /**
     * 构造 HTML 槽位规划阶段的组件选择规则。
     *
     * @return 组件选择规则
     */
    private String htmlSlotPlanComponentRules() {
        return """
                - 模板组件是动态的：只能从本次“模板与组件数据”列出的当前模板可用正文组件里选择，不得发明组件类型，也不得跨模板借组件。
                - 文章内核先行，组件后置；section_plan 只负责正文大纲，表格、核心判断、引用、卡片这类结构组件必须放进 component_plan.items。
                - component_plan.items 里的每个组件都要绑定 plan_section_id 或 insert_after_section_index，并写清 insert_after_paragraph_index；落笔时组件跟随对应正文规划节，不得抢正文锚点。
                - template_component_type/template_component_name 只放在 component_plan.items 里；没有合适模板组件就留空，不要把普通正文段也包装成结构组件。
                - 开头默认先用正文完成最小背景，不因为模板有导语、摘要、引用或大色块就硬塞。
                - 数字、比例、门槛、时间点只有形成真实对照、排序或结构关系时才组件化；如果只是论据，留在自然段里。
                - 组件不能破坏自然段完整度。如果一节会被组件切成多个短句，退回普通正文承载。
                - 同一篇里组件节奏可以错开，但“错开”不是硬凑组件；没有合适内容就以正文组件为主。
                - 不要输出结尾横线；文末提示和风险提示由系统统一追加。
                """.strip();
    }

    /**
     * 构造 HTML 槽位规划阶段的执行规则。
     *
     * @param payload          生成负载
     * @param fallback         兜底规划
     * @param expectedSections 预计小节数量
     * @return 执行规则
     */
    private String htmlSlotPlanRules(PayloadObject payload, PayloadObject fallback, int expectedSections) {
        String templateComponentChoiceRule = templateComponentChoiceRule(payload, fallback);
        return """
                - section_plan 必须 2-5 个；数量只由素材复杂度、判断层次、事实/场景簇和读者理解路径决定，模板组件数量、模板容器数量、视觉结构不参与章节数决策。
                - 本次根据内容复杂度预估为 %d 节；如果你判断素材明显更简单或更复杂，可以在 2-5 节内调整，但必须说明在 section_plan 里形成清晰的信息簇，不能为了模板或凑字数增删。
                - 规划编号规则：开篇导语不占编号；section_plan 是主体段落，从 01 开始编号。
                - opening_move 专门负责开篇导语；section_plan[0] 不得再承担“交代背景、开头引入、最小背景、硬事实切入”这类开篇职责，第一节必须是正文的第一个分析/判断/拆解方向。
                - section_plan 的数量和 target_chars 是落笔阶段硬标准；标题、goal、evidence_anchor 是内容参考，不能拿它们覆盖硬标准。
                - target_chars 必须按目标字数拆分，所有 section 的 target_chars 加上导语和结尾预算后不得超过目标上限；section 内自然段数量由内容复杂度决定，不作为硬性段数约束。
                %s
                - heading 必须是中文短语，短、具体、像便签；禁止英文句子、拼音、snake_case 或 phenomenon_high_wage 这类下划线标签。
                - account_contract 要把账号配置转成本篇执行合同；persona_moves 写结构取舍，不复述人格标签。
                - 规划文本本身也要遵守标点边界：account_contract、article_brief、section_plan、rhythm_note、visual_contract 里不要把“—/——”当默认解释、转场或停顿模板；普通解释关系优先用冒号、逗号、句号或直接拆句。正文不是禁用破折号，只有确实需要插入说明、语义突转或保留引语语气时才偶尔使用。
                - rhythm_note 只能描述信息密度、段落长短、推进快慢和句序取舍；不要写“破折号”“句尾 dash”“落锤”“短促转折”“留白式停顿”这类会被第二阶段模仿成标点和碎段的口令。
                - evidence_contract 只写素材和账号配置能支撑的内容；do_not_infer 写清不能补写的具体数字、采访、动机、因果链和确定性结论。
                - core_thesis 要有边界，避免“值得关注”“影响深远”这类空判断；goal 落到信息任务、判断、动作或场景，不写成稿句子。
                - writer_decision_space 必须说明第二阶段可以重写开头、调整呈现顺序、改写段落标题、调整 section 内自然段组织和收尾落点；不得删除、合并规划节，硬性数量和字数预算要保留。
                - section_plan 只写正文大纲，不能把表格、关键判断、引用、卡片当作一个正文 section；这些结构组件统一放进 visual_contract.component_plan.items。
                - component_plan 只规划真正需要独立呈现的结构组件，component_type 只能是 key_judgment / table / cards；compare 对照内容用 table 表示。没有真实结构需求就 enabled=false，不要为了模板而硬加。
                - component_plan.items 的 insert_after_section_index 使用主体段落编号，开篇导语不编号，主体段落从 01 开始；insert_after_paragraph_index 是该 section 内自然段之后的位置。
                - %s
                - template_component_name 要和 template_component_type 对应；component_match_reason 必须说明这个结构组件为什么适合该插入点，而不是复述组件名字。
                - 文中插图计划只做三件事：放在哪里、图注是什么、怎么生成。visual_plan.images 只包含 image_id、insert_after_section_index、insert_after_paragraph_index、caption、prompt；insert_after_section_index 使用主体段落编号，开篇导语不编号，主体段落从 01 开始。
                - caption 写最终显示在图片下方的一句中文短图注，概括这张图和附近段落的关系，不写“正文配图”“配图”“图片”等占位词。
                - 如果用户或账号约束要求“插图/配图/图片/N 张图/1-3 张图”，由你在规划阶段判断数量：固定数量优先满足但不能凑空图，范围数量只选真正有必要的张数；不适合就 enabled=false 并写 skip_reason。
                - 图片必须帮助理解插入位置附近的段落：把段落总结、关键点、数据对比、排序、流程或结构关系图示化。只有氛围、光影、科技感、概念海报、近景实物但没有信息增量的图不要规划。
                - prompt 必须使用中文，并先写清“这张图帮助读者理解什么段落关键点”，再写对象、事实、数字、排序/对比、画面形式、画幅和禁忌；涉及“仅次于/超过/排名/金额/比例”时必须写清谁高谁低、谁排第几、哪些对象不能画反。
                """.formatted(
                expectedSections,
                htmlSlotPlanShortBudgetRule(payload, expectedSections),
                templateComponentChoiceRule
        ).strip();
    }

    /**
     * 构造 HTML 槽位规划阶段的短稿预算规则。
     *
     * @param payload          生成负载
     * @param expectedSections 预计小节数量
     * @return 短稿预算规则；非短稿返回空字符串
     */
    private String htmlSlotPlanShortBudgetRule(PayloadObject payload, int expectedSections) {
        WordCountRange range = resolveWordCountRange(payload == null ? null : payload.get("word_count_range"));
        if (range.maximum() == null || range.maximum() > 1000) {
            return "";
        }
        int sectionCount = Math.max(1, expectedSections);
        int targetTotal = (range.minimum() + range.maximum()) / 2;
        int leadChars = Math.max(80, Math.min(160, targetTotal / 8));
        int ctaChars = Math.max(60, Math.min(140, targetTotal / 10));
        int perSection = Math.max(120, (targetTotal - leadChars - ctaChars) / sectionCount);
        return "- 短稿硬预算：目标总量约 " + targetTotal + " 字，上限 " + range.maximum()
                + " 字；导语约 " + leadChars + " 字，结尾最多 " + ctaChars
                + " 字；section_plan 每节 target_chars 默认约 " + perSection + " 字。";
    }

    /**
     * 构造当前模板组件选择规则。
     *
     * @param payload  生成负载
     * @param fallback 兜底规划
     * @return 提示词规则
     */
    private String templateComponentChoiceRule(PayloadObject payload, PayloadObject fallback) {
        PayloadArray choices = templateAssetComponentChoices(payload);
        if (!choices.isEmpty()) {
            return "当前模板可用正文组件只有：" + templateComponentChoiceBrief(choices)
                    + "。component_plan.items.template_component_type 必须从这个清单中选择；没有合适组件就留空，template_component_name 必须和所选类型对应。";
        }
        PayloadArray allowedTypes = allowedTemplateComponentTypes(payload, fallback);
        if (allowedTypes.isEmpty()) {
            return "当前模板没有提供可用正文组件清单，template_component_type、template_component_name 和 component_match_reason 可以留空，不要编造模板组件。";
        }
        return "当前模板可用正文组件类型只有：" + joinArray(allowedTypes)
                + "。component_plan.items.template_component_type 必须从这个清单中选择；没有合适组件就留空，template_component_name 必须和所选类型对应。";
    }

    /**
     * 读取可信来源提供的模板组件类型白名单。
     *
     * @param payload  生成负载
     * @param fallback 兜底规划
     * @return 去重后的组件类型
     */
    private PayloadArray allowedTemplateComponentTypes(PayloadObject payload, PayloadObject fallback) {
        LinkedHashSet<String> values = new LinkedHashSet<>();
        PayloadObject contentPlan = payload == null ? null : payload.object("content_plan");
        collectTemplateComponentTypes(values, fallback == null ? null : fallback.get("allowed_template_component_types"));
        collectTemplateComponentTypes(values, contentPlan == null ? null : contentPlan.get("allowed_template_component_types"));
        collectTemplateComponentTypes(values, payload == null ? null : payload.get("allowed_template_component_types"));
        collectTemplateComponentTypes(values, contentPlan == null ? null : contentPlan.get("template_component_types"));
        collectTemplateComponentTypes(values, payload == null ? null : payload.get("template_component_types"));
        collectTemplateComponentTypes(values, contentPlan == null ? null : contentPlan.get("available_template_component_types"));
        collectTemplateComponentTypes(values, payload == null ? null : payload.get("available_template_component_types"));
        collectTemplateComponentTypes(values, contentPlan == null ? null : contentPlan.get("template_component_choices"));
        collectTemplateComponentTypes(values, payload == null ? null : payload.get("template_component_choices"));
        collectTemplateComponentTypes(values, contentPlan == null ? null : contentPlan.get("available_template_components"));
        collectTemplateComponentTypes(values, payload == null ? null : payload.get("available_template_components"));
        collectTemplateComponentTypes(values, contentPlan == null ? null : contentPlan.get("template_components"));
        collectTemplateComponentTypes(values, payload == null ? null : payload.get("template_components"));
        collectTemplateComponentTypes(values, templateAssetComponentChoices(payload));
        PayloadArray result = new PayloadArray();
        result.addValues(values);
        return result;
    }

    /**
     * 从模板组件包读取可供正文规划选择的组件。
     *
     * @param payload 生成负载
     * @return 组件清单
     */
    private PayloadArray templateAssetComponentChoices(PayloadObject payload) {
        PayloadArray result = new PayloadArray();
        if (templateService == null || payload == null) {
            return result;
        }
        String templateKind = ContentPayloads.valueOrEmpty(payload.get("template_kind"));
        if (!List.of("html_template", "markdown_template", "learned_html_template").contains(templateKind)) {
            return result;
        }
        String templateKey = ContentPayloads.valueOrEmpty(payload.get("template_key"));
        if (templateKey.isBlank()) {
            return result;
        }
        try {
            PayloadObject pack = templateAssetPackPayload(templateService.templateAssetPackSnapshot(workspaceIdFromPayload(payload), templateKey));
            return templateAssetComponentChoicesFromPack(pack);
        } catch (RuntimeException ignored) {
            return result;
        }
    }

    /**
     * 从组件包结构中抽取正文规划组件。
     *
     * @param pack 模板组件包
     * @return 组件清单
     */
    private PayloadArray templateAssetComponentChoicesFromPack(PayloadObject pack) {
        PayloadArray result = new PayloadArray();
        if (pack == null || pack.isEmpty()) {
            return result;
        }
        PayloadArray components = firstArray(
                pack.object("assembly_index") == null ? null : pack.object("assembly_index").array("components"),
                pack.array("components")
        );
        LinkedHashSet<String> seenSignatures = new LinkedHashSet<>();
        for (int i = 0; i < components.size(); i++) {
            PayloadObject component = components.object(i);
            if (component == null) {
                continue;
            }
            PayloadObject aiSchema = component.object("ai_schema");
            String type = ContentPayloads.valueOrEmpty(firstNotBlank(
                    aiSchema == null ? null : aiSchema.get("component_type"),
                    component.get("component_type"),
                    component.get("template_component_type")
            ));
            if (type.isBlank() || PLANNING_EXCLUDED_TEMPLATE_COMPONENT_TYPES.contains(type)) {
                continue;
            }
            String signature = templateComponentChoiceSignature(component, aiSchema, type);
            if (!seenSignatures.add(signature)) {
                continue;
            }
            PayloadObject item = new PayloadObject();
            item.put("component_type", type);
            item.put("component_name", clipText(firstNotBlank(
                    aiSchema == null ? null : aiSchema.get("component_name"),
                    component.get("component_name"),
                    component.get("display_name"),
                    type
            ), 80));
            item.put("component_id", clipText(firstNotBlank(
                    aiSchema == null ? null : aiSchema.get("component_id"),
                    component.get("component_id")
            ), 120));
            item.put("semantic_element", templateComponentSemanticElement(type));
            item.put("content_shape", clipText(firstNotBlank(aiSchema == null ? null : aiSchema.get("content_shape"), component.get("content_shape")), 120));
            item.put("use_when", clipText(firstNotBlank(aiSchema == null ? null : aiSchema.get("use_when"), component.get("use_when"), component.get("component_role")), 160));
            item.put("avoid_when", clipText(firstNotBlank(aiSchema == null ? null : aiSchema.get("avoid_when"), component.get("avoid_when")), 160));
            Object allowedPositions = aiSchema != null && aiSchema.get("allowed_positions") != null
                    ? aiSchema.get("allowed_positions")
                    : component.get("allowed_positions");
            item.put("allowed_positions", templateComponentStringArray(allowedPositions, 5));
            item.put("repeatable", boolValue(firstNotBlank(
                    aiSchema == null ? null : aiSchema.get("repeatable"),
                    component.get("repeatable")
            ), false));
            item.put("visual_weight", clipText(firstNotBlank(aiSchema == null ? null : aiSchema.get("visual_weight"), component.get("visual_weight")), 40));
            item.put("slot_keys", templateComponentSlotKeys(component, aiSchema));
            result.add(item);
        }
        return result;
    }

    /**
     * 构造模板组件规划去重签名。
     *
     * @param component 组件元数据
     * @param aiSchema  AI 组件语义
     * @param type      组件类型
     * @return 去重签名
     */
    private String templateComponentChoiceSignature(PayloadObject component, PayloadObject aiSchema, String type) {
        String normalizedHtml = ContentPayloads.valueOrEmpty(firstNotBlank(
                component == null ? null : component.get("normalized_html"),
                component == null ? null : component.get("raw_html")
        )).replaceAll("\\{\\{[^{}]+}}", "{{slot}}")
                .replaceAll(">\\s+<", "><")
                .replaceAll("\\s+", " ")
                .strip()
                .toLowerCase(Locale.ROOT);
        if (!normalizedHtml.isBlank()) {
            return type + "|" + clipText(normalizedHtml, 1200);
        }
        return String.join("|",
                ContentPayloads.valueOrEmpty(type),
                ContentPayloads.valueOrEmpty(firstNotBlank(aiSchema == null ? null : aiSchema.get("content_shape"), component == null ? null : component.get("content_shape"))),
                ContentPayloads.valueOrEmpty(firstNotBlank(aiSchema == null ? null : aiSchema.get("use_when"), component == null ? null : component.get("use_when"))),
                joinArray(templateComponentSlotKeys(component, aiSchema))
        );
    }

    /**
     * 读取模板组件对应的语义元素。
     *
     * @param componentType 模板组件类型
     * @return 语义元素
     */
    private String templateComponentSemanticElement(String componentType) {
        return TEMPLATE_COMPONENT_SEMANTIC_ELEMENT.getOrDefault(ContentPayloads.valueOrEmpty(componentType), "paragraph");
    }

    /**
     * 读取模板组件插槽 key。
     *
     * @param component 组件元数据
     * @param aiSchema  AI 组件语义
     * @return 插槽 key 数组
     */
    private PayloadArray templateComponentSlotKeys(PayloadObject component, PayloadObject aiSchema) {
        PayloadArray result = new PayloadArray();
        Object source = aiSchema == null ? null : aiSchema.get("slot_schema");
        if (source == null && component != null) {
            source = component.get("slot_schema");
        }
        if (source instanceof PayloadArray array) {
            for (int i = 0; i < array.size() && result.size() < 8; i++) {
                Object value = array.get(i);
                String slotKey = "";
                if (value instanceof PayloadObject object) {
                    slotKey = firstNotBlank(object.get("slot_key"), object.get("key"), object.get("name"), object.get("kind"), object.get("type"));
                } else {
                    slotKey = ContentPayloads.valueOrEmpty(value);
                }
                if (!slotKey.isBlank() && !result.contains(slotKey)) {
                    result.add(slotKey);
                }
            }
        }
        if (result.isEmpty() && component != null && component.object("slots") != null) {
            for (String key : component.object("slots").keySet()) {
                if (!ContentPayloads.valueOrEmpty(key).isBlank() && result.size() < 8) {
                    result.add(key);
                }
            }
        }
        return result;
    }

    /**
     * 将字符串、数组或对象归一化为字符串数组。
     *
     * @param source 原始值
     * @param limit  最大数量
     * @return 字符串数组
     */
    private PayloadArray templateComponentStringArray(Object source, int limit) {
        PayloadArray result = new PayloadArray();
        if (source instanceof PayloadArray array) {
            for (int i = 0; i < array.size() && result.size() < Math.max(1, limit); i++) {
                String text = ContentPayloads.valueOrEmpty(array.get(i));
                if (!text.isBlank() && !result.contains(text)) {
                    result.add(text);
                }
            }
            return result;
        }
        String text = ContentPayloads.valueOrEmpty(source);
        if (text.isBlank()) {
            return result;
        }
        for (String item : text.split("[,，、/\\s]+")) {
            String normalized = ContentPayloads.valueOrEmpty(item);
            if (!normalized.isBlank() && !result.contains(normalized)) {
                result.add(normalized);
            }
            if (result.size() >= Math.max(1, limit)) {
                break;
            }
        }
        return result;
    }

    /**
     * 构造模板组件清单提示文本。
     *
     * @param choices 模板组件清单
     * @return 提示文本
     */
    private String templateComponentChoiceBrief(PayloadArray choices) {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < choices.size(); i++) {
            PayloadObject choice = choices.object(i);
            String type = ContentPayloads.valueOrEmpty(choice == null ? "" : choice.get("component_type"));
            String name = ContentPayloads.valueOrEmpty(choice == null ? "" : choice.get("component_name"));
            if (type.isBlank()) {
                continue;
            }
            List<String> parts = new ArrayList<>();
            parts.add("component_type=" + type);
            parts.add("component_name=" + (name.isBlank() ? type : name));
            parts.add("semantic_element=" + ContentPayloads.valueOrEmpty(firstNotBlank(choice.get("semantic_element"), templateComponentSemanticElement(type))));
            parts.add("repeatable=" + (boolValue(choice.get("repeatable"), false) ? "true" : "false"));
            String positions = joinArray(choice.array("allowed_positions"));
            if (!positions.isBlank()) {
                parts.add("allowed_positions=" + positions);
            }
            String contentShape = ContentPayloads.valueOrEmpty(choice.get("content_shape"));
            if (!contentShape.isBlank()) {
                parts.add("content_shape=" + contentShape);
            }
            String useWhen = ContentPayloads.valueOrEmpty(choice.get("use_when"));
            if (!useWhen.isBlank()) {
                parts.add("use_when=" + useWhen);
            }
            String avoidWhen = ContentPayloads.valueOrEmpty(choice.get("avoid_when"));
            if (!avoidWhen.isBlank()) {
                parts.add("avoid_when=" + avoidWhen);
            }
            String slotKeys = joinArray(choice.array("slot_keys"));
            if (!slotKeys.isBlank()) {
                parts.add("slots=" + slotKeys);
            }
            lines.add("- " + String.join("；", parts));
        }
        lines.add("选择规则：先看文章这一节的信息形态和读者理解成本，再选择最贴合的模板组件；没有合适组件时，如果清单里有默认正文组件就选默认正文组件，否则 template_component_type 留空，不为了用组件而拆内容。");
        return String.join("\n", lines);
    }

    /**
     * 从字符串、数组或对象中收集模板组件类型。
     *
     * @param values 组件类型集合
     * @param source 原始来源
     */
    private void collectTemplateComponentTypes(LinkedHashSet<String> values, Object source) {
        if (source == null) {
            return;
        }
        if (source instanceof PayloadArray array) {
            for (int i = 0; i < array.size(); i++) {
                collectTemplateComponentTypes(values, array.get(i));
            }
            return;
        }
        if (source instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                collectTemplateComponentTypes(values, item);
            }
            return;
        }
        if (source instanceof PayloadObject object) {
            addTemplateComponentType(values, object.get("component_type"));
            addTemplateComponentType(values, object.get("template_component_type"));
            collectTemplateComponentTypes(values, object.get("items"));
            collectTemplateComponentTypes(values, object.get("components"));
            collectTemplateComponentTypes(values, object.get("choices"));
            collectTemplateComponentTypes(values, object.get("types"));
            return;
        }
        String text = ContentPayloads.valueOrEmpty(source);
        if (text.contains(",") || text.contains("，") || text.contains("、")) {
            for (String item : text.split("[,，、]")) {
                addTemplateComponentType(values, item);
            }
        } else {
            addTemplateComponentType(values, text);
        }
    }

    /**
     * 添加单个模板组件类型。
     *
     * @param values 组件类型集合
     * @param value  原始类型
     */
    private void addTemplateComponentType(LinkedHashSet<String> values, Object value) {
        String text = ContentPayloads.valueOrEmpty(value);
        if (!text.isBlank()) {
            values.add(text);
        }
    }

    /**
     * 解析布尔值。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return 布尔值
     */
    private boolean boolValue(Object value, boolean defaultValue) {
        if (value instanceof Boolean bool) {
            return bool;
        }
        String text = ContentPayloads.valueOrEmpty(value).toLowerCase(Locale.ROOT);
        if (text.isBlank()) {
            return defaultValue;
        }
        if (List.of("1", "true", "yes", "on", "启用", "可重复", "是").contains(text)) {
            return true;
        }
        if (List.of("0", "false", "no", "off", "禁用", "不可重复", "否").contains(text)) {
            return false;
        }
        return defaultValue;
    }

    /**
     * 构造结构化槽位正文生成提示词。
     *
     * @param account     当前账号
     * @param sourceType  来源类型
     * @param payload     生成负载
     * @param contentPlan 内容规划
     * @param seedTitle   默认标题
     * @return 提示词
     */
    private String structuredSlotContentPrompt(PlatformAccountShellDTO account, String sourceType, PayloadObject payload, PayloadObject contentPlan, String seedTitle) {
        String sourcePacket = writerSourcePacket(sourceType, payload, contentPlan, sourcePacket(sourceType, payload));
        int expectedSections = contentPlan == null || contentPlan.array("sections") == null ? 2 : Math.max(2, contentPlan.array("sections").size());
        String blockLabels = "普通开头段、sections、summary、quote、table、cards、系统标准文末框";
        String sourceFallback = "暂无外部素材。请围绕标题和账号定位直接写，收缩判断边界，不编造数据。";
        String sourceBlock = sourcePacket.isBlank() ? sourceFallback : sourcePacket;
        return joinPromptSections(List.of(
                promptSection("填槽任务", "先写文章内容，再把内容放进 JSON 槽位。模板只能承接内容，不能反过来决定内容。"),
                promptSection("账号设定", structuredSlotAccountBlock(account, sourceType, payload)),
                promptSection("本篇任务", structuredSlotTaskBlock(account, sourceType, payload, expectedSections)),
                promptSection("素材支撑包", clipPreserveEdges(sourceBlock, 9800)),
                promptSection("结构与槽位规划", structureDecisionBlock(sourceType, payload, sourcePacket, contentPlan)),
                promptSection("成稿标点与节奏边界", writerNearOutputBoundary()),
                promptSection("模板与组件数据", structuredSlotTemplateAndComponentBlock(payload, contentPlan)),
                promptSection("只返回 JSON 格式", clipText(structuredSlotOutputSchema(), 1800)),
                promptSection("写作和填槽要求", clipText(structuredSlotContentRules(account, payload, contentPlan, blockLabels, expectedSections), 2200))
        ));
    }

    /**
     * 按提示词章节规则包裹标题和正文。
     *
     * @param title 章节标题
     * @param body  章节正文
     * @return 章节文本；正文为空时返回空字符串
     */
    private String promptSection(String title, String body) {
        String value = ContentPayloads.valueOrEmpty(body).strip();
        if (value.isBlank()) {
            return "";
        }
        return title + "：\n" + value;
    }

    private String operatingBriefPromptBlock(PayloadObject payload, int maxChars) {
        String value = ContentPayloads.valueOrEmpty(payload == null ? "" : payload.get("operating_brief_prompt")).strip();
        if (value.isBlank()) {
            return "未生成运营上下文快照；只能按当前请求和账号兜底配置生成。";
        }
        return clipText(value, maxChars);
    }

    /**
     * 按双换行拼接提示词章节，并自动跳过空章节。
     *
     * @param sections 章节列表
     * @return 完整提示词
     */
    private String joinPromptSections(List<String> sections) {
        List<String> values = new ArrayList<>();
        for (String section : sections) {
            String value = ContentPayloads.valueOrEmpty(section).strip();
            if (!value.isBlank()) {
                values.add(value);
            }
        }
        return String.join("\n\n", values).strip();
    }

    /**
     * 构造提示词包追踪信息。
     *
     * @param contentFormat 正文格式
     * @param sourceType    来源类型
     * @param payload       生成负载
     * @param systemPrompt  系统提示词
     * @param userPrompt    用户提示词
     * @param sourceBlock   素材提示词块
     * @param purpose       提示词用途
     * @return 提示词包追踪信息
     */
    private PayloadObject promptPackTrace(String contentFormat, String sourceType, PayloadObject payload, String systemPrompt, String userPrompt, String sourceBlock, String purpose) {
        PayloadObject trace = new PayloadObject();
        trace.put("selected_prompt_packs", new PayloadArray());
        trace.put("prompt_pack_sources", new PayloadObject());
        trace.put("prompt_pack_count", 0);
        trace.put("prompt_blocks", new PayloadArray(List.of("system_contract", "user_task_data")));
        PayloadObject budget = new PayloadObject();
        budget.put("system", ContentPayloads.valueOrEmpty(systemPrompt).strip().length());
        budget.put("user", ContentPayloads.valueOrEmpty(userPrompt).length());
        budget.put("source_packet", ContentPayloads.valueOrEmpty(sourceBlock).length());
        trace.put("prompt_budget_chars", budget);
        trace.put("content_format", ContentPayloads.valueOrEmpty(contentFormat));
        trace.put("source_type", ContentPayloads.valueOrEmpty(sourceType));
        trace.put("template_key", ContentPayloads.valueOrEmpty(firstNotBlank(payload == null ? "" : payload.get("template_key"), payload == null ? "" : payload.get("theme_name"))));
        String operatingBriefSnapshotId = firstNotBlank(
                payload == null ? "" : payload.get("operatingBriefSnapshotId"),
                payload == null ? "" : payload.get("operating_brief_snapshot_id")
        );
        if (!operatingBriefSnapshotId.isBlank()) {
            trace.put("operatingBriefSnapshotId", operatingBriefSnapshotId);
        }
        PayloadObject operatingBrief = payload == null ? null : payload.object("operatingBrief");
        if (operatingBrief != null && !operatingBrief.isEmpty()) {
            trace.put("operatingBriefAccountName", blankDefault(operatingBrief.get("accountName"), ""));
            trace.put("operatingBriefSource", blankDefault(operatingBrief.get("source"), ""));
        }
        if (!ContentPayloads.valueOrEmpty(purpose).isBlank()) {
            trace.put("purpose", ContentPayloads.valueOrEmpty(purpose));
        }
        return trace;
    }

    /**
     * 构造结构化槽位阶段的账号设定块。
     *
     * @param account    当前账号
     * @param sourceType 来源类型
     * @param payload    生成负载
     * @return 账号设定文本
     */
    private String structuredSlotAccountBlock(PlatformAccountShellDTO account, String sourceType, PayloadObject payload) {
        return String.join("\n",
                promptSection("OperatingBrief", operatingBriefPromptBlock(payload, 1600)),
                "当前公众号：" + accountName(account),
                "目标读者：" + blankDefault(account == null ? null : account.getAudience(), "行业关注者"),
                "主题方向：" + blankDefault(accountTopics(account), "未配置"),
                "写作人格：" + accountText(account == null ? null : account.getWritingPersona()),
                "语气：" + blankDefault(account == null ? null : account.getTone(), "直接、克制、有判断"),
                "风格说明：" + blankDefault(account == null ? null : account.getStyleProfile(), "观点明确、信息密度高、少套话、像真人写"),
                promptSection("人格细则", clipText(structuredSlotPersonaRules(account == null ? null : account.getWritingPersona()), 520)),
                "补充约束：" + accountPromptNotes(account, payload),
                "",
                "账号写作任务书：",
                clipText(structuredSlotAuthoringBrief(account, sourceType, payload), 700)
        ).strip();
    }

    /**
     * 构造结构化槽位阶段的本篇任务块。
     *
     * @param account          当前账号
     * @param sourceType       来源类型
     * @param payload          生成负载
     * @param expectedSections 预计正文小节数
     * @return 本篇任务文本
     */
    private String structuredSlotTaskBlock(PlatformAccountShellDTO account, String sourceType, PayloadObject payload, int expectedSections) {
        return String.join("\n",
                "生成方式：" + sourceType,
                "公众号模板：" + templateLabel(payload, account),
                structuredSlotWordCountRule(payload),
                "字数与微信约束：",
                clipText(structuredSlotLengthRules(payload, titleLock(sourceType, payload), expectedSections), 700),
                "文末配置：",
                clipText(tailRules(payload, account), 260)
        ).strip();
    }

    /**
     * 构造结构化槽位阶段的模板和组件数据块。
     *
     * @param payload     生成负载
     * @param contentPlan 内容规划
     * @return 模板和组件数据文本
     */
    private String structuredSlotTemplateAndComponentBlock(PayloadObject payload, PayloadObject contentPlan) {
        return joinPromptSections(List.of(
                promptSection("模板规则", clipText(structuredSlotTemplateRules(), 700)),
                promptSection("模板骨架规则", clipText(structuredSlotTemplateHarnessRules(payload), 700)),
                promptSection("结构块要求", clipText(blockRequirements("html", payload, contentPlan), 360)),
                promptSection("组件细则", clipText(structuredSlotTemplateComponentRules(payload, contentPlan) + "\n" + structuredSlotComponentDetailRules(), 760))
        ));
    }

    /**
     * 构造结构化槽位阶段要求模型返回的 JSON 结构。
     *
     * @return JSON 结构说明
     */
    private String structuredSlotOutputSchema() {
        return """
                {
                  "title": "公众号标题",
                  "lead_paragraphs": ["导语段 1", "导语段 2"],
                  "summary_points": ["摘要点 1", "摘要点 2", "摘要点 3"],
                  "sections": [
                    {
                      "plan_section_id": "必须原样带回第一阶段对应规划节的 plan_section_id",
                      "heading": "段落标题",
                      "goal": "这一节要解决什么",
                      "target_chars": 180,
                      "paragraphs": ["自然段 1", "自然段 2"],
                      "component_slots": [
                        {
                          "component_id": "必须沿用第一阶段 component_plan 里的 component_id",
                          "component_type": "key_judgment|table|cards",
                          "after_paragraph_index": 1,
                          "quote": "key_judgment 时填写一句核心判断",
                          "table": {
                            "headers": ["列 1", "列 2"],
                            "rows": [["值 1", "值 2"]]
                          },
                          "cards": [{"title": "卡片标题", "body": "卡片内容"}]
                        }
                      ],
                      "image_slots": [
                        {
                          "image_id": "img_1",
                          "after_paragraph_index": 1
                        }
                      ]
                    }
                  ],
                  "cta_paragraphs": ["结尾收束段"]
                }
                """.strip();
    }

    /**
     * 构造结构化槽位阶段的写作和填槽规则。
     *
     * @param account          当前账号
     * @param payload          生成负载
     * @param contentPlan      内容规划
     * @param blockLabels      可渲染结构块说明
     * @param expectedSections 预计正文小节数
     * @return 写作和填槽规则
     */
    private String structuredSlotContentRules(PlatformAccountShellDTO account, PayloadObject payload, PayloadObject contentPlan, String blockLabels, int expectedSections) {
        return """
                - 只返回 JSON，不要输出 HTML、Markdown、代码块围栏或解释。
                - 系统稍后会把 JSON 渲染成这些结构块：%s。模板标题框只是样式参考，正文槽位不要重复标题。
                - title 是文章标题元信息；不要把标题内容再写进 lead_paragraphs 或 sections 第一段。
                - lead_paragraphs 优先填 1-2 段真实开场正文，必须先交代最小背景：这是什么事、为什么值得讲、和当前读者有什么关系；不要让文章一开头就是小标题、加粗导语、引用块或悬空判断。时间只能来自素材里的事件发生时间，不要默认写“最近/今天/昨天”。
                - summary_points 默认留空；只有信息密度高、读者确实需要先看结论时才填。
                %s
                %s
                - section.heading 是正文里的中标题/段落标题，不是文章大标题；不能机械照抄规划里的内部标签。如果规划标签有研报味，必须换成人话短锚点，也可以不用原来的标签。
                - 第一阶段的 component_plan 是独立结构组件计划；落笔时只在对应 plan_section_id 的 section.component_slots 里填充，不要把结构组件拆成新的 section，也不要把它写进普通 paragraphs。
                - 第一阶段的 sections 数量、plan_section_id 和 target_chars 是硬标准：每个 section 必须带回对应规划节的 plan_section_id，并按对应预算写；section 内自然段数量由内容复杂度决定，但不能为了凑字数拆碎或扩写。
                - sections 数组顺序必须和第一阶段规划顺序完全一致；不能为了叙事顺手把第 2 节提前或把第 1 节并入导语。标题和正文表达可以自由发挥，但 section 边界、数量和顺序不能变。
                - paragraphs 里不要空字符串、空白段、连续换行或“这一节将讨论”；不要把一句话拆成一个段落连续输出。
                - paragraphs 要写成完整自然段；不要几个字一段，不要连续短段。连续 3 个很短的段落必须合并或扩写。
                - 每个主体 paragraph 通常承载 2-4 句和一个完整逻辑；返回 JSON 前把相邻短段合并，不要把同一条推导拆成多个 paragraph 项。
                - 不要用“—”或“——”当解释、转折、停顿或真人感工具；普通 paragraph 默认 0 个破折号，只有直接引语、固定表达或必要插入说明最多 1 个。
                - 单句逗号太多时要断句或删掉插入语；不要用一串逗号把多个判断硬连成播报腔。
                - 槽位顺序不等于八股结构，每节写法要按内容差异变化。
                - lead_paragraphs + sections + cta_paragraphs 的合计文本量必须满足目标字数，返回 JSON 前先自检。
                - 如果第一阶段「结构组件计划」要求某个 component_id 插在某个 plan_section_id，必须在同一个 plan_section_id 的 section.component_slots 里保留 component_id、component_type 和 after_paragraph_index；key_judgment 填 quote，table 填 table，cards 填 cards。
                - 如果第一阶段「正文插图计划」要求某张图插在某个 plan_section_id，必须在同一个 plan_section_id 的 section.image_slots 里保留 image_id 和 after_paragraph_index；不要输出图片 URL，不要写 Markdown 图片语法，也不要输出 img/figure 标签。
                - 不要因为模板有引用、卡片、导语样式就硬塞；只有内容本身需要才使用。
                - 如果有“前提、风险、影响、信号”等并列内容，不要写成列表，必须消化进 1-2 个完整自然段。
                - 不要继承参考原文的一句话一段排版；JSON 里的 paragraphs 要已经是成稿自然段。
                - 热点稿必须解释“这条消息对%s读者的具体影响”。
                - 没有真实来源时，不要编造数据、采访或引语。
                - 不要自己写关注引导、风险提示或结尾横线；系统会按公众号配置追加。
                - 按单次成稿模式处理：这份 JSON 里的正文槽位默认就是最终成稿，不要把关键问题留给后续改写。
                - 结构规划里的章节名只是工作标签，不是最终正文段落标题；除非非常自然，否则不要原样照搬。
                - 严格执行 system prompt 里的低 AI 写作底线；返回前静默修掉模板化、空泛、总结腔和结构过整齐的问题。
                - 不要用“本质上 / 这意味着 / 关键在于 / 值得关注的是 / 从这个角度看 / 换句话说 / 总的来说”承担转场。
                - 返回前做一次静默自检并直接修好，不要输出检查过程：前 3 句是否交代最小背景、有没有悬空判断、有没有机械使用“最近/今天/昨天”、有没有钩子、每个 section 是否至少带 1 个具体锚点、是否出现连续相近长度段落、是否有连续短段、是否把破折号当停顿/解释工具、是否命中禁用词/模型连接词、cta_paragraphs 是否还在总结升华。
                - 核心事实、数字、场景和判断要分散进 lead_paragraphs 和不同 sections，不要只把硬信息堆在一个 section。
                """.formatted(
                blockLabels,
                structuredSlotSectionCountRule(contentPlan, expectedSections),
                structuredSlotShortFormRules(payload),
                accountName(account)
        ).strip();
    }

    /**
     * 构造结构化槽位阶段的小节数量硬规则。
     *
     * @param contentPlan      内容规划
     * @param expectedSections 预计小节数量
     * @return 小节数量规则
     */
    private String structuredSlotSectionCountRule(PayloadObject contentPlan, int expectedSections) {
        int sectionCount = expectedSections;
        PayloadArray sections = contentPlan == null ? null : contentPlan.array("sections");
        if (sections != null && !sections.isEmpty()) {
            sectionCount = sections.size();
        }
        return "- sections 必须输出 " + Math.max(1, sectionCount) + " 节，并覆盖第一阶段每一个 plan_section_id；"
                + "lead_paragraphs 是导语，不计入 sections，也不占正文段落编号。section.heading 可以改写得更自然，"
                + "但每一节都必须带回对应规划节的 plan_section_id，并参考对应规划节的 goal、evidence_anchor 和 rhythm_note 的信息任务来落笔；"
                + "规划字段只约束内容边界，不要求继承其中的标点、句式或节奏口令，尤其不能把“—/——”写成正文连接符，"
                + "不能随意增加、删除、合并或调换规划节；sections 数组顺序必须和第一阶段规划顺序完全一致。";
    }

    /**
     * 构造结构化槽位阶段的组件填充细则。
     *
     * @return 组件填充细则
     */
    private String structuredSlotComponentDetailRules() {
        return """
                - 模板组件是动态的：只能从当前模板组件边界里选择，不得发明组件类型，也不得跨模板借组件。
                - 文章内核先行，组件后置；表格、核心判断、引用、卡片这类结构组件必须放进 component_slots，不要写进普通 paragraphs。
                - 每个 component_slots 条目都要跟随对应 plan_section_id，并写清 component_id、component_type 和 after_paragraph_index；组件不得抢正文锚点。
                - template_component_type/template_component_name 只作为组件匹配元数据使用；没有合适模板组件就留空，不要把普通正文段包装成结构组件。
                - 开头默认先用正文完成最小背景，不因为模板有导语、摘要、引用或大色块就硬塞。
                - 数字、比例、门槛、时间点只有形成真实对照、排序或结构关系时才组件化；如果只是论据，留在自然段里。
                - 同一篇里组件节奏可以错开，但“错开”不是硬凑组件；没有合适内容就以自然段承载。
                """.strip();
    }

    /**
     * 构造结构化槽位阶段的模板使用规则。
     *
     * @return 模板使用规则
     */
    private String structuredSlotTemplateRules() {
        return """
                - 模板只提供视觉承载方式，不决定文章逻辑、段落标题、段落顺序或组件数量。
                - 标题区、封面区、作者信息、页脚和模板示例文案都不是正文内容，不要写进 JSON 槽位。
                - 正文只输出语义槽位：导语、自然段、小节、引用判断、表格、卡片和图片占位，不要输出视觉样式。
                - 不要写 inline style、class、HTML 标签、Markdown 容器语法或模板示例文案。
                - 只有内容确实需要结构块时才使用组件；能用自然段讲清楚时，不要为了套模板强行拆成卡片、表格或引用。
                """.strip();
    }

    /**
     * 构造结构化槽位阶段的模板组件边界。
     *
     * @param payload     生成负载
     * @param contentPlan 内容规划
     * @return 模板组件边界说明
     */
    private String structuredSlotTemplateComponentRules(PayloadObject payload, PayloadObject contentPlan) {
        PayloadArray choices = templateAssetComponentChoices(payload);
        if (!choices.isEmpty()) {
            return "当前模板可用正文组件只有：\n" + templateComponentChoiceBrief(choices)
                    + "\n落笔时组件内容仍放在 section.component_slots；如果返回 template_component_type/template_component_name，必须来自同一条当前模板组件清单。";
        }
        PayloadArray allowedTypes = allowedTemplateComponentTypes(payload, contentPlan);
        if (!allowedTypes.isEmpty()) {
            return "当前模板可用正文组件类型只有：" + joinArray(allowedTypes)
                    + "。落笔时不要发明模板组件；没有合适类型时 template_component_type、template_component_name 和 component_match_reason 留空。";
        }
        return "当前模板没有提供可信正文组件清单；落笔时只按 component_type 填充 key_judgment/table/cards 内容，template_component_type、template_component_name 和 component_match_reason 留空，不要编造模板组件。";
    }

    /**
     * 构造结构化槽位阶段的模板骨架规则。
     *
     * @param payload 生成负载
     * @return 模板骨架规则
     */
    private String structuredSlotTemplateHarnessRules(PayloadObject payload) {
        String previewHarness = templatePreviewHarnessRules(payload);
        if (!previewHarness.isBlank()) {
            return previewHarness;
        }
        PayloadArray choices = templateAssetComponentChoices(payload);
        int bodyComponentCount = choices == null ? 0 : choices.size();
        List<String> lines = new ArrayList<>();
        lines.add("模板骨架提示：最终视觉不用你现写样式，系统会把你输出的语义槽位装配进真实模板骨架。");
        lines.add("注意：模板里的 hero/标题区只用于理解视觉节奏。公众号标题由系统单独保存，正文和预览都不输出 h1、“公众号文章”或标题占位文字。");
        lines.add("当前模板可用的正文 section 变体数：" + Math.max(1, bodyComponentCount) + "。");
        if (bodyComponentCount > 0) {
            for (int i = 0; i < Math.min(3, bodyComponentCount); i++) {
                PayloadObject choice = choices.object(i);
                if (choice == null) {
                    continue;
                }
                String type = ContentPayloads.valueOrEmpty(choice.get("component_type"));
                String name = ContentPayloads.valueOrEmpty(choice.get("component_name"));
                String shape = ContentPayloads.valueOrEmpty(choice.get("content_shape"));
                String useWhen = ContentPayloads.valueOrEmpty(choice.get("use_when"));
                String brief = firstNotBlank(shape, useWhen, templateComponentSemanticElement(type), "常规正文容器");
                lines.add("正文段落容器 " + (i + 1) + "：" + blankDefault(firstNotBlank(name, type), "正文组件") + "，" + clipText(brief, 80));
            }
        }
        lines.add("写作时要利用这些容器节奏去组织内容层次，但不要复制模板里的原示例文案，也不要自己硬写视觉样式。");
        return String.join("\n", lines);
    }

    /**
     * 从模板预览 HTML 构造骨架提示词。
     *
     * @param payload 生成负载
     * @return 模板骨架提示；没有可用预览时返回空字符串
     */
    private String templatePreviewHarnessRules(PayloadObject payload) {
        if (templateService == null || payload == null) {
            return "";
        }
        String previewKind = templatePreviewKind(payload);
        String previewKey = templatePreviewKey(payload);
        if (previewKind.isBlank() || previewKey.isBlank()) {
            return "";
        }
        try {
            return templateHarnessBriefFromHtml(templateService.templatePreviewDoc(previewKind, previewKey));
        } catch (Exception ignored) {
            return "";
        }
    }

    /**
     * 解析模板预览类型。
     *
     * @param payload 生成负载
     * @return 模板预览类型
     */
    private String templatePreviewKind(PayloadObject payload) {
        String templateKind = ContentPayloads.valueOrEmpty(payload == null ? "" : payload.get("template_kind"));
        if (List.of("html_template", "markdown_template", "learned_html_template").contains(templateKind)) {
            return templateKind;
        }
        return "";
    }

    /**
     * 解析模板预览 key。
     *
     * @param payload 生成负载
     * @return 模板预览 key
     */
    private String templatePreviewKey(PayloadObject payload) {
        return ContentPayloads.valueOrEmpty(payload == null ? "" : payload.get("template_key")).strip();
    }

    /**
     * 从模板 HTML 提取 hero、导语、正文和收尾骨架摘要。
     *
     * @param html 模板 HTML
     * @return 骨架提示词
     */
    private String templateHarnessBriefFromHtml(String html) {
        String value = ContentPayloads.valueOrEmpty(html).strip();
        if (value.isBlank()) {
            return "";
        }
        Document document = Jsoup.parse(value);
        TemplateHarnessShells shells = extractTemplateHarnessShells(document);
        List<Element> sectionShells = shells.sectionBlocks() == null ? List.of() : shells.sectionBlocks();
        if (shells.heroBlock() == null && shells.introBlock() == null && shells.ctaBlock() == null && sectionShells.isEmpty()) {
            return "";
        }
        List<String> lines = new ArrayList<>();
        lines.add("模板骨架提示：最终视觉不用你现写样式，系统会把你输出的语义槽位装配进真实模板骨架。");
        lines.add("注意：模板里的 hero/标题区只用于理解视觉节奏。公众号标题由系统单独保存，正文和预览都不输出 h1、'公众号文章' 或标题占位文字。");
        lines.add("当前模板可用的正文 section 变体数：" + Math.max(1, sectionShells.size()) + "。");
        if (shells.heroBlock() != null) {
            lines.add(templateShellPromptBrief(shells.heroBlock(), "开场 hero"));
        }
        if (shells.introBlock() != null) {
            lines.add(templateShellPromptBrief(shells.introBlock(), "导语容器"));
        }
        for (int i = 0; i < Math.min(3, sectionShells.size()); i++) {
            lines.add(templateShellPromptBrief(sectionShells.get(i), "正文段落容器 " + (i + 1)));
        }
        if (shells.ctaBlock() != null) {
            lines.add(templateShellPromptBrief(shells.ctaBlock(), "收尾容器"));
        }
        lines.add("写作时要利用这些容器节奏去组织内容层次，但不要复制模板里的原示例文案，也不要自己硬写视觉样式。");
        return String.join("\n", lines);
    }

    /**
     * 提取模板骨架角色节点。
     *
     * @param document 模板文档
     * @return 骨架角色节点集合
     */
    private TemplateHarnessShells extractTemplateHarnessShells(Document document) {
        List<Element> blocks = templateLayoutBlocks(document);
        Element heroBlock = null;
        Element introBlock = null;
        Element ctaBlock = null;
        List<Element> sectionBlocks = new ArrayList<>();
        for (Element block : blocks) {
            String role = ContentPayloads.valueOrEmpty(block.attr("data-template-role")).strip().toLowerCase(Locale.ROOT);
            if ("hero".equals(role) && heroBlock == null) {
                heroBlock = block;
            } else if ("intro".equals(role) && introBlock == null) {
                introBlock = block;
            } else if ("cta".equals(role) && ctaBlock == null) {
                ctaBlock = block;
            } else if ("section".equals(role)) {
                sectionBlocks.add(block);
            }
        }
        if (heroBlock == null && introBlock == null && ctaBlock == null && sectionBlocks.isEmpty()) {
            return inferTemplateHarnessShells(blocks);
        }
        if (sectionBlocks.isEmpty()) {
            TemplateHarnessShells inferred = inferTemplateHarnessShells(blocks);
            heroBlock = heroBlock == null ? inferred.heroBlock() : heroBlock;
            introBlock = introBlock == null ? inferred.introBlock() : introBlock;
            ctaBlock = ctaBlock == null ? inferred.ctaBlock() : ctaBlock;
            for (Element block : inferred.sectionBlocks()) {
                if (block != heroBlock && block != introBlock && block != ctaBlock) {
                    sectionBlocks.add(block);
                }
            }
            if (sectionBlocks.isEmpty()) {
                sectionBlocks.addAll(inferred.sectionBlocks());
            }
        }
        return new TemplateHarnessShells(heroBlock, introBlock, sectionBlocks, ctaBlock);
    }

    /**
     * 从模板文档中提取可作为骨架判断的顶层块。
     *
     * @param document 模板文档
     * @return 顶层块列表
     */
    private List<Element> templateLayoutBlocks(Document document) {
        Element root = document == null ? null : document.body();
        if (root == null) {
            return List.of();
        }
        List<Element> roleBlocks = root.select("[data-template-role]");
        if (!roleBlocks.isEmpty()) {
            return roleBlocks;
        }
        List<Element> blocks = topLevelTemplateElements(root);
        if (blocks.size() == 1) {
            List<Element> nested = topLevelTemplateElements(blocks.get(0));
            if (nested.size() > 1) {
                blocks = nested;
            }
        }
        List<Element> filtered = new ArrayList<>();
        for (Element block : blocks) {
            if (templateCompactTextLength(block) >= 4 || hasAnyTag(block, "img", "svg", "table", "blockquote", "ul", "ol")) {
                filtered.add(block);
            }
        }
        return filtered.isEmpty() ? blocks : filtered;
    }

    /**
     * 读取当前节点下的模板顶层元素。
     *
     * @param root 根节点
     * @return 顶层元素
     */
    private List<Element> topLevelTemplateElements(Element root) {
        if (root == null) {
            return List.of();
        }
        List<Element> elements = new ArrayList<>();
        for (Element child : root.children()) {
            String tagName = child.tagName().toLowerCase(Locale.ROOT);
            if (List.of("section", "article", "div", "figure", "blockquote", "ul", "ol", "table", "h1", "h2", "h3", "h4", "p").contains(tagName)) {
                elements.add(child);
            }
        }
        if (!elements.isEmpty()) {
            return elements;
        }
        Elements fallback = root.select("section, article, div, figure, blockquote, ul, ol, table, h1, h2, h3, h4, p");
        return new ArrayList<>(fallback);
    }

    /**
     * 推断模板 hero、导语、正文和收尾骨架节点。
     *
     * @param blocks 候选模板块
     * @return 骨架角色节点集合
     */
    private TemplateHarnessShells inferTemplateHarnessShells(List<Element> blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return new TemplateHarnessShells(null, null, List.of(), null);
        }
        int heroIndex = 0;
        for (int i = 0; i < blocks.size(); i++) {
            if (hasAnyTag(blocks.get(i), "h1")) {
                heroIndex = i;
                break;
            }
        }
        Element heroBlock = blocks.get(heroIndex);
        Integer ctaIndex = null;
        for (int i = blocks.size() - 1; i >= 0; i--) {
            if (i == heroIndex) {
                continue;
            }
            Element block = blocks.get(i);
            String text = block.text();
            if (shellLooksLikeOutro(block) || containsAny(text, "关注", "留言", "互动", "风险提示", "写在最后")) {
                ctaIndex = i;
                break;
            }
        }
        Element ctaBlock = ctaIndex == null ? null : blocks.get(ctaIndex);
        Integer introIndex = null;
        for (int i = 0; i < blocks.size(); i++) {
            if (i == heroIndex || (ctaIndex != null && i == ctaIndex)) {
                continue;
            }
            boolean hasHeading = hasAnyTag(blocks.get(i), "h2", "h3");
            if (!hasHeading && templateCompactTextLength(blocks.get(i)) >= 20) {
                introIndex = i;
                break;
            }
        }
        if (introIndex == null) {
            for (int i = 0; i < blocks.size(); i++) {
                if (i == heroIndex || (ctaIndex != null && i == ctaIndex)) {
                    continue;
                }
                if (templateCompactTextLength(blocks.get(i)) >= 20) {
                    introIndex = i;
                    break;
                }
            }
        }
        Element introBlock = introIndex == null ? null : blocks.get(introIndex);
        List<Element> sectionBlocks = new ArrayList<>();
        for (int i = 0; i < blocks.size(); i++) {
            if (i == heroIndex || (ctaIndex != null && i == ctaIndex) || (introIndex != null && i == introIndex)) {
                continue;
            }
            Element block = blocks.get(i);
            if (templateCompactTextLength(block) >= 12 || hasAnyTag(block, "img", "svg", "table", "pre", "hr")) {
                sectionBlocks.add(block);
            }
        }
        if (sectionBlocks.isEmpty()) {
            for (int i = 0; i < blocks.size(); i++) {
                if (i != heroIndex) {
                    sectionBlocks.add(blocks.get(i));
                }
            }
        }
        if (sectionBlocks.isEmpty()) {
            sectionBlocks.add(heroBlock);
        }
        return new TemplateHarnessShells(heroBlock, introBlock, sectionBlocks, ctaBlock);
    }

    /**
     * 判断模板块是否像结尾收束块。
     *
     * @param block 模板块
     * @return 是结尾块时返回 true
     */
    private boolean shellLooksLikeOutro(Element block) {
        String text = block == null ? "" : block.text();
        String style = block == null ? "" : block.attr("style").toLowerCase(Locale.ROOT);
        return containsAny(text, "结论", "最后", "展望", "未来", "总结", "收尾")
                || (style.contains("linear-gradient") && style.contains("color: white"));
    }

    /**
     * 构造单个模板骨架节点的提示词摘要。
     *
     * @param block 模板块
     * @param label 块标签
     * @return 模板骨架摘要
     */
    private String templateShellPromptBrief(Element block, String label) {
        String traitsText = String.join("、", templateShellTraits(block));
        if (traitsText.isBlank()) {
            traitsText = "常规正文容器";
        }
        String text = block == null ? "" : block.text().replaceAll("\\s+", " ").strip();
        String excerpt = clipText(text, 36);
        if (text.length() > 36) {
            excerpt = excerpt.replaceAll("[，,、；;。.!?\\s]+$", "") + "...";
        }
        if (!excerpt.isBlank()) {
            return label + "：" + traitsText + "。模板示例气质参考：" + excerpt;
        }
        return label + "：" + traitsText + "。";
    }

    /**
     * 提取模板块视觉和内容承载特征。
     *
     * @param block 模板块
     * @return 特征列表
     */
    private List<String> templateShellTraits(Element block) {
        if (block == null) {
            return List.of();
        }
        String style = block.attr("style").toLowerCase(Locale.ROOT);
        List<String> traits = new ArrayList<>();
        if (hasAnyTag(block, "h1")) {
            traits.add("大标题英雄区");
        } else if (hasAnyTag(block, "h2")) {
            traits.add("带大标题");
        }
        if (hasAnyTag(block, "img")) {
            traits.add("含图片位");
        }
        if (hasAnyTag(block, "svg")) {
            traits.add("含图形装饰");
        }
        if (hasAnyTag(block, "table")) {
            traits.add("适合表格/数据对照");
        }
        if (hasAnyTag(block, "ul", "ol")) {
            traits.add("适合要点整理");
        }
        if (hasAnyTag(block, "blockquote") || style.contains("border-left")) {
            traits.add("含重点引用/提示样式");
        }
        if (hasAnyTag(block, "strong", "b") || hasFontWeightElement(block)) {
            traits.add("含重点文字样式");
        }
        if (cardLikeChildCount(block) >= 2) {
            traits.add("适合卡片/要点组");
        }
        if (style.contains("display: flex")) {
            traits.add("有横向布局");
        }
        if (style.contains("linear-gradient")) {
            traits.add("渐变背景");
        } else if (style.contains("background-color")) {
            traits.add("有色块容器");
        }
        if (style.contains("box-shadow") || style.contains("border-radius")) {
            traits.add("卡片感");
        }
        if (style.contains("color: white")) {
            traits.add("深底浅字");
        }
        return traits;
    }

    /**
     * 判断模板块是否包含指定标签。
     *
     * @param block 模板块
     * @param tags  标签集合
     * @return 包含任意标签时返回 true
     */
    private boolean hasAnyTag(Element block, String... tags) {
        if (block == null || tags == null) {
            return false;
        }
        for (String tag : tags) {
            String normalized = ContentPayloads.valueOrEmpty(tag).toLowerCase(Locale.ROOT);
            if (normalized.isBlank()) {
                continue;
            }
            if (normalized.equals(block.tagName().toLowerCase(Locale.ROOT)) || block.selectFirst(normalized) != null) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断模板块内是否有加粗样式元素。
     *
     * @param block 模板块
     * @return 存在加粗样式时返回 true
     */
    private boolean hasFontWeightElement(Element block) {
        if (block == null) {
            return false;
        }
        for (Element element : block.select("span, section")) {
            if (element.attr("style").toLowerCase(Locale.ROOT).contains("font-weight")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 统计类似卡片或要点组的顶层子块数量。
     *
     * @param block 模板块
     * @return 卡片式子块数量
     */
    private int cardLikeChildCount(Element block) {
        int count = 0;
        for (Element child : topLevelTemplateElements(block)) {
            if (hasAnyTag(child, "h3", "h4") && hasAnyTag(child, "p", "section")) {
                count++;
            }
        }
        return count;
    }

    /**
     * 计算模板块可见文本长度。
     *
     * @param block 模板块
     * @return 压缩后的文本长度
     */
    private int templateCompactTextLength(Element block) {
        return block == null ? 0 : block.text().replaceAll("\\s+", "").length();
    }

    /**
     * 构造结构化槽位专用字数规则。
     *
     * @param payload 生成负载
     * @return 字数规则
     */
    private String structuredSlotWordCountRule(PayloadObject payload) {
        WordCountRange range = resolveWordCountRange(payload == null ? null : payload.get("word_count_range"));
        return "目标字数：" + range.label() + "。正文字数按读者最终可见正文估算，不含标题、HTML 标签和系统追加的文末提示框；必须在这份 JSON 的正文槽位里一次写够，不要留给后续二次扩写。";
    }

    /**
     * 构造结构化槽位阶段的长度和微信约束。
     *
     * @param payload          生成负载
     * @param lockedTitleRule  标题锁定规则
     * @param expectedSections 预计正文小节数
     * @return 长度约束
     */
    private String structuredSlotLengthRules(PayloadObject payload, String lockedTitleRule, int expectedSections) {
        WordCountRange range = resolveWordCountRange(payload == null ? null : payload.get("word_count_range"));
        List<String> lines = new ArrayList<>();
        lines.add("- 标题硬约束：控制在 " + ARTICLE_TITLE_MIN_CHARS + "-" + ARTICLE_TITLE_MAX_CHARS + " 个中文字，总长度不要超过 " + WECHAT_TITLE_MAX_CHARS + " 个字符。");
        String bodyRule = "- 正文字数按读者最终可见的正文中文字符估算，不含 HTML 标签、样式、文章标题和系统追加的文末提示框。";
        if (!ContentPayloads.valueOrEmpty(lockedTitleRule).isBlank()) {
            bodyRule += " 如果当前是锁定标题，只能做同题微调，把长度压回这个区间，不能换题。";
        }
        lines.add(bodyRule);
        lines.add("- 摘要/分享描述按微信限制理解：前 1-2 句要能自然提炼出 " + DIGEST_MAX_BYTES + " UTF-8 字节以内的摘要，约 " + WECHAT_DIGEST_APPROX_CJK_CHARS + " 个中文字，不要重复标题。");
        if (range.maximum() == null) {
            int targetFloor = range.minimum() + 300;
            int targetCeiling = range.minimum() + 900;
            lines.add("- 正文硬约束：最终不少于 " + range.minimum() + " 字，输出前先自检，不到 " + range.minimum() + " 字不要停。");
            lines.add("- 正文建议落点：优先写到 " + targetFloor + "-" + targetCeiling + " 字，再自然收束。");
        } else {
            int targetTotal = (range.minimum() + range.maximum()) / 2;
            lines.add("- 正文硬约束：最终控制在 " + range.minimum() + "-" + range.maximum() + " 字。");
            lines.add("- 正文建议落点：优先收在约 " + targetTotal + " 字，宁可略短，也不要超过 " + range.maximum() + " 字。");
            if (range.maximum() <= 1000) {
                lines.add("- 短稿模式：导语最多 1 段，主体每节只保留最关键的一段推导，结尾最多 1 个短自然段；不要铺垫、不要扩展背景、不要把摘要点写成正文。");
            }
        }
        lines.add("- 开头两段要自然出现核心关键词，并且能被截成摘要来看；不要空话起手，也不要为了塞关键词破坏语气。");
        if (expectedSections > 0) {
            lines.add("- 结构提醒：预计会有约 " + expectedSections + " 个主章节，但不要平均分配字数；素材最硬、最有判断的一节可以更长，过渡节可以短一点。");
        }
        return String.join("\n", lines);
    }

    /**
     * 构造结构化槽位短稿约束。
     *
     * @param payload 生成负载
     * @return 短稿约束；非短稿返回空字符串
     */
    private String structuredSlotShortFormRules(PayloadObject payload) {
        WordCountRange range = resolveWordCountRange(payload == null ? null : payload.get("word_count_range"));
        if (range.maximum() == null || range.maximum() > 1000) {
            return "";
        }
        return """
                - 短稿模式：lead_paragraphs 尽量 1 段；summary_points 留空；每个 section 按自己的 target_chars 控制长度；cta_paragraphs 最多 1 段，能自然停住就留空。
                - 短稿模式下 section 内可以有多个自然段，但必须围绕本节任务收束，整篇靠每节预算控制长度，不靠删掉规划 section 控制长度。
                """.strip();
    }

    /**
     * 构造结构化槽位阶段的账号写作任务书。
     *
     * @param account    当前账号
     * @param sourceType 来源类型
     * @param payload    生成负载
     * @return 账号写作任务书
     */
    private String structuredSlotAuthoringBrief(PlatformAccountShellDTO account, String sourceType, PayloadObject payload) {
        String accountName = accountName(account);
        String audience = blankDefault(account == null ? null : account.getAudience(), "行业关注者");
        String persona = blankDefault(account == null ? null : account.getWritingPersona(), "行业观察者");
        String tone = blankDefault(account == null ? null : account.getTone(), "直接、克制、有判断");
        String styleProfile = blankDefault(account == null ? null : account.getStyleProfile(), "信息密度高、少空话、像真人写");
        return """
                你是「%s」的主笔，不是资料整理助手。
                本次写给：%s。他们要看到这件事和自己的判断、选择、处境、行动或下一步取舍有什么关系。
                写作身份：%s。%s
                语气：%s。%s
                风格：%s。%s
                写作任务：%s
                正文动作：
                - 先找本篇最值得写的事实、矛盾、数字、冲突、处境或误判点，再动笔。
                - 不追求面面俱到，重点写透 1-2 个判断，其余信息带过。
                - 抽象概念或专业词出现后，要落到具体处境、动作、代价、选择和边界，不停在概念层。
                - 文章结构跟内容走，不固定五段式，不默认引用块，不默认摘要块。
                - 组件靠后决定：先完成事实、判断和推导，再按当前模板组件的适用场景选择承载方式；普通推导就用自然段。
                - 结尾停在现实问题、下一步观察点或一个带边界的判断上，不做口号式总结。
                """.formatted(
                accountName,
                audience,
                persona,
                accountPersonaFocus(persona),
                tone,
                accountToneFocus(tone),
                styleProfile,
                accountStyleFocus(styleProfile),
                sourceTypeAuthoringTask(sourceType)
        ).strip();
    }

    /**
     * 构造结构化槽位写作人格细则。
     *
     * @param personaName 写作人格名称或标识
     * @return 人格细则文本
     */
    private String structuredSlotPersonaRules(String personaName) {
        List<String> lines = structuredPersonaProfilePromptLines(personaName);
        if (lines.isEmpty()) {
            return "- 按写作人格和账号写作任务书执行，不把人格当成标签。";
        }
        List<String> formatted = new ArrayList<>();
        for (String line : lines) {
            if (!line.isBlank()) {
                formatted.add("- " + line);
            }
        }
        return clipText(String.join("\n", formatted), 520);
    }

    /**
     * 读取写作人格预设并生成结构化槽位阶段的模型规则。
     *
     * @param personaName 写作人格名称或标识
     * @return 人格规则行
     */
    private List<String> structuredPersonaProfilePromptLines(String personaName) {
        PayloadObject profile = loadPersonaProfile(personaName);
        if (profile.isEmpty()) {
            return List.of();
        }
        List<String> lines = new ArrayList<>();
        String description = ContentPayloads.valueOrEmpty(profile.get("description"));
        if (!description.isBlank()) {
            lines.add("人格基调贴近“" + description + "”，不要只把这个人格当标签。");
        }
        double voiceDensity = doubleValue(profile.get("voice_density"), 0D);
        if (voiceDensity >= 0.85D) {
            lines.add("第一人称和即时反应可以明显出现，但要像真人自然冒出来，不能每段机械刷存在感。");
        } else if (voiceDensity >= 0.65D) {
            lines.add("保留明显但克制的个人在场感，每隔几段露一次判断或体感。");
        } else if (voiceDensity > 0D) {
            lines.add("个人声音点到为止，主体仍然靠事实、判断和外部对象推进。");
        }
        appendStructuredPersonaBoundaryLines(profile, lines);
        appendStructuredPersonaRhythmLines(profile, lines);
        appendStructuredPersonaStyleLines(profile, lines);
        return lines;
    }

    /**
     * 加载启用中的写作人格预设。
     *
     * @param personaName 写作人格名称或标识
     * @return 人格配置
     */
    private PayloadObject loadPersonaProfile(String personaName) {
        PersonaPresetProfileDTO preset = personaPresetReferenceService.findEnabledProfile(personaName);
        if (preset == null) {
            return new PayloadObject();
        }
        PayloadObject profile = parsePayloadObject(preset.profileJson());
        profile.putIfAbsent("name", ContentPayloads.valueOrEmpty(preset.name()));
        profile.putIfAbsent("description", ContentPayloads.valueOrEmpty(preset.description()));
        return profile;
    }

    /**
     * 补充人格边界感规则。
     *
     * @param profile 人格配置
     * @param lines   规则行
     */
    private void appendStructuredPersonaBoundaryLines(PayloadObject profile, List<String> lines) {
        double uncertaintyRate = doubleValue(profile.get("uncertainty_rate"), 0D);
        PayloadArray expressions = jsonArrayValue(profile.get("uncertainty_expressions"));
        if (uncertaintyRate >= 0.12D) {
            lines.add("可以更频繁保留迟疑、自我修正和边界意识，别把结论说满。");
        } else if (uncertaintyRate >= 0.06D) {
            lines.add("需要保留适度边界感，关键判断不要写成百分之百确定。");
        } else if (uncertaintyRate > 0D) {
            lines.add("整体判断可以更利落，但在大结论处仍要给事实边界。");
        }
        if (!expressions.isEmpty()) {
            List<String> samples = new ArrayList<>();
            for (int i = 0; i < expressions.size() && i < 2; i++) {
                samples.add("“" + ContentPayloads.valueOrEmpty(expressions.get(i)) + "”");
            }
            if (!samples.isEmpty()) {
                lines.add("表达不确定性时可偶尔借用类似 " + String.join(" / ", samples) + " 的句式，但不要整篇重复同一句。");
            }
        }
    }

    /**
     * 补充人格段落节奏规则。
     *
     * @param profile 人格配置
     * @param lines   规则行
     */
    private void appendStructuredPersonaRhythmLines(PayloadObject profile, List<String> lines) {
        int paragraphMaxLength = intValue(profile.get("paragraph_max_length"), 0);
        if (paragraphMaxLength > 0 && paragraphMaxLength <= 70) {
            lines.add("段落整体偏短，主段尽量控制在 " + paragraphMaxLength + " 字左右，允许更明显的停顿和换气。");
        } else if (paragraphMaxLength > 0 && paragraphMaxLength <= 95) {
            lines.add("段落保持中等长度，主段尽量控制在 " + paragraphMaxLength + " 字左右，不要拖成大段说明书。");
        } else if (paragraphMaxLength > 0) {
            lines.add("允许更完整的分析段，但单段也尽量控制在 " + paragraphMaxLength + " 字左右，别失控变成长墙。");
        }
        double singleSentenceRate = doubleValue(profile.get("single_sentence_paragraph_rate"), 0D);
        if (singleSentenceRate >= 0.2D) {
            lines.add("可以较多使用短段承载关键判断或自我修正，但不要连续刷屏，也不要靠破折号制造停顿。");
        } else if (singleSentenceRate >= 0.1D) {
            lines.add("偶尔用短段形成节奏变化，只放在关键判断或自然转场处。");
        }
    }

    /**
     * 补充人格写法和规避项规则。
     *
     * @param profile 人格配置
     * @param lines   规则行
     */
    private void appendStructuredPersonaStyleLines(PayloadObject profile, List<String> lines) {
        String dataIntroPattern = ContentPayloads.valueOrEmpty(profile.get("data_intro_pattern"));
        if (!dataIntroPattern.isBlank()) {
            lines.add("涉及关键数据时，论证顺序尽量贴近“" + dataIntroPattern + "”，别把数字孤零零扔出来。");
        }
        String openingStyle = ContentPayloads.valueOrEmpty(profile.get("opening_style"));
        if (!openingStyle.isBlank()) {
            lines.add("开头进入方式要贴近“" + openingStyle + "”，不要写成通用背景介绍。");
        }
        String closingTendency = ContentPayloads.valueOrEmpty(profile.get("closing_tendency"));
        if (!closingTendency.isBlank()) {
            lines.add("结尾倾向贴近“" + closingTendency + "”，停在具体判断、问题或边界上。");
        }
        PayloadArray avoid = jsonArrayValue(profile.get("avoid"));
        if (!avoid.isEmpty()) {
            List<String> rows = new ArrayList<>();
            for (int i = 0; i < avoid.size() && i < 4; i++) {
                String item = ContentPayloads.valueOrEmpty(avoid.get(i));
                if (!item.isBlank()) {
                    rows.add(item);
                }
            }
            if (!rows.isEmpty()) {
                lines.add("明确避免：" + String.join("；", rows) + "。");
            }
        }
    }

    /**
     * 构造写作人格的执行重点。
     *
     * @param persona 写作人格
     * @return 执行重点
     */
    private String accountPersonaFocus(String persona) {
        String value = ContentPayloads.valueOrEmpty(persona).toLowerCase(Locale.ROOT);
        if (value.contains("analyst") || value.contains("分析") || value.contains("研究")) {
            return "先看事实、数据和边界，再给出克制判断。";
        }
        if (value.contains("friend") || value.contains("朋友") || value.contains("深夜")) {
            return "可以更贴近读者处境，但不能编造亲历和私密故事。";
        }
        if (value.contains("operator") || value.contains("操盘") || value.contains("实战")) {
            return "多落到动作、流程、代价和复盘，不停在抽象观点。";
        }
        if (value.contains("explainer") || value.contains("讲解") || value.contains("老师")) {
            return "把复杂问题拆清楚，但不要写成课堂提纲。";
        }
        if (value.contains("journalist") || value.contains("记者") || value.contains("锐评")) {
            return "入口要抓硬事实和冲突，判断可以锋利但必须有依据。";
        }
        return "像长期关注这个话题的人在写，每节都要有取舍和判断。";
    }

    /**
     * 构造语气执行重点。
     *
     * @param tone 语气配置
     * @return 执行重点
     */
    private String accountToneFocus(String tone) {
        String value = ContentPayloads.valueOrEmpty(tone);
        if (value.isBlank()) {
            return "表达直接、克制、有判断，不写报告腔。";
        }
        if (value.contains("克制") || value.contains("专业")) {
            return "少情绪化，多交代判断边界和依据。";
        }
        if (value.contains("口语") || value.contains("朋友") || value.contains("轻松")) {
            return "可以更自然，但不能靠口头禅和碎段制造人味。";
        }
        if (value.contains("犀利") || value.contains("锐利")) {
            return "观点可以明确，但不要越过素材支撑。";
        }
        return "按这个语气取舍句子长短、转场和收束方式。";
    }

    /**
     * 构造风格落地重点。
     *
     * @param styleProfile 风格说明
     * @return 落地重点
     */
    private String accountStyleFocus(String styleProfile) {
        String value = ContentPayloads.valueOrEmpty(styleProfile);
        if (value.isBlank()) {
            return "信息密度高、少空话、像真人写。";
        }
        if (value.contains("信息密度") || value.contains("专业")) {
            return "优先保留事实锚点、数字、对象和边界，少写泛泛判断。";
        }
        if (value.contains("故事") || value.contains("温暖") || value.contains("共情")) {
            return "可以写处境和感受，但不能虚构人物经历。";
        }
        if (value.contains("观点") || value.contains("判断")) {
            return "判断要分散进正文，不要只堆到结尾。";
        }
        return "开头入口、术语解释深度、例子选择和结尾停点都要贴合这个风格。";
    }

    /**
     * 构造来源类型对应的写作任务。
     *
     * @param sourceType 来源类型
     * @return 写作任务
     */
    private String sourceTypeAuthoringTask(String sourceType) {
        return switch (ContentPayloads.valueOrEmpty(sourceType)) {
            case "hotspot" -> "围绕这个热点写一篇公众号正文。先找出消息里最值得写的冲突点或误判点，再把它讲成一篇完整文章；不要按热点原文顺序摘要。";
            case "link" -> "基于参考链接重新组织一篇公众号正文。参考原文只提供事实和切口，正文要有新的判断顺序，不能写成摘要或改写稿。";
            case "file" -> "基于上传资料写一篇公众号正文。先挑出最有信息量的事实，再围绕它重组逻辑；不要写成会议纪要、资料摘抄或平均汇总。";
            case "title" -> "围绕指定标题写一篇公众号正文。正文第一屏要直接回应标题里的问题或判断，不能偷换选题。";
            default -> "写一篇可直接发布的公众号正文。先抓最硬的事实或判断，再讲清楚它和读者有什么关系。";
        };
    }

    /**
     * 解析模型返回的 JSON 对象。
     *
     * @param text 模型回复文本
     * @return JSON 对象；解析失败时返回 null
     */
    private PayloadObject parseModelJsonObject(String text) {
        String cleaned = ContentPayloads.valueOrEmpty(text).strip();
        if (cleaned.isBlank()) {
            return null;
        }
        cleaned = cleaned.replaceFirst("^```(?:json)?\\s*", "");
        cleaned = cleaned.replaceFirst("\\s*```$", "");
        List<String> candidates = new ArrayList<>();
        candidates.add(cleaned);
        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');
        if (start >= 0 && end >= 0 && start < end) {
            String clipped = cleaned.substring(start, end + 1);
            if (!candidates.contains(clipped)) {
                candidates.add(clipped);
            }
        }
        for (String candidate : candidates) {
            try {
                return PayloadObject.parse(candidate);
            } catch (Exception ignored) {
                // 继续尝试下一个候选 JSON 文本。
            }
        }
        return null;
    }

    /**
     * 解析小节回修模型响应，允许顶层直接返回小节数组。
     *
     * @param text 模型回复文本
     * @return 小节回修 JSON 对象
     */
    private PayloadObject parseSectionRepairJsonObject(String text) {
        PayloadObject parsed = parseModelJsonObject(text);
        if (parsed != null) {
            return parsed;
        }
        PayloadArray sections = parseModelJsonArray(text);
        if (sections.isEmpty()) {
            return null;
        }
        PayloadObject result = new PayloadObject();
        result.put("sections", sections);
        return result;
    }

    /**
     * 解析模型返回的 JSON 数组。
     *
     * @param text 模型回复文本
     * @return JSON 数组；解析失败时返回空数组
     */
    private PayloadArray parseModelJsonArray(String text) {
        String cleaned = ContentPayloads.valueOrEmpty(text).strip();
        if (cleaned.isBlank()) {
            return new PayloadArray();
        }
        cleaned = cleaned.replaceFirst("^```(?:json)?\\s*", "");
        cleaned = cleaned.replaceFirst("\\s*```$", "");
        List<String> candidates = new ArrayList<>();
        candidates.add(cleaned);
        int start = cleaned.indexOf('[');
        int end = cleaned.lastIndexOf(']');
        if (start >= 0 && end >= 0 && start < end) {
            String clipped = cleaned.substring(start, end + 1);
            if (!candidates.contains(clipped)) {
                candidates.add(clipped);
            }
        }
        for (String candidate : candidates) {
            try {
                return PayloadArray.parse(candidate);
            } catch (Exception ignored) {
                // 继续尝试下一个候选 JSON 数组文本。
            }
        }
        return new PayloadArray();
    }

    /**
     * 归一化结构化槽位正文。
     *
     * @param parsed        模型返回对象
     * @param contentPlan   内容规划
     * @param fallbackTitle 默认标题
     * @return 规范槽位内容；不满足规划约束时返回 null
     */
    private PayloadObject normalizeStructuredSlotContent(PayloadObject parsed, PayloadObject contentPlan, String fallbackTitle) {
        if (parsed == null || parsed.isEmpty()) {
            return null;
        }
        PayloadArray planSections = contentPlan == null ? new PayloadArray() : nullToArray(contentPlan.array("sections"));
        PayloadArray rawSections = nullToArray(parsed.array("sections"));
        if (!planSections.isEmpty() && rawSections.size() != planSections.size()) {
            return null;
        }
        PayloadArray sections = new PayloadArray();
        if (!planSections.isEmpty()) {
            for (int i = 0; i < planSections.size(); i++) {
                PayloadObject planSection = planSections.object(i);
                PayloadObject rawSection = rawSections.object(i);
                if (rawSection == null || planSection == null) {
                    return null;
                }
                String expectedPlanId = planSectionAnchorId(planSection);
                String returnedPlanId = rawSectionPlanSectionId(rawSection);
                if (expectedPlanId.isBlank() || returnedPlanId.isBlank() || !expectedPlanId.equals(returnedPlanId)) {
                    return null;
                }
                PayloadObject normalized = normalizeStructuredSection(rawSection, planSection, contentPlan, i + 1);
                if (normalized == null) {
                    return null;
                }
                sections.add(normalized);
            }
        } else {
            for (int i = 0; i < rawSections.size() && sections.size() < 5; i++) {
                PayloadObject normalized = normalizeStructuredSection(rawSections.object(i), new PayloadObject(), contentPlan, i + 1);
                if (normalized != null) {
                    sections.add(normalized);
                }
            }
        }
        if (sections.size() < 2) {
            return null;
        }
        if (!plannedComponentIds(contentPlan).isEmpty() && !renderedComponentIds(sections).containsAll(plannedComponentIds(contentPlan))) {
            return null;
        }
        PayloadArray leadParagraphs = normalizeTextArray(toArray(parsed.get("lead_paragraphs"), parsed.get("lead")), new PayloadArray(), 2, 360);
        if (leadParagraphs.isEmpty()) {
            leadParagraphs = extractLeadParagraphsFromFirstSection(sections);
        }
        PayloadObject result = new PayloadObject();
        result.put("title", clipText(blankDefault(firstNotBlank(parsed.get("title"), fallbackTitle), DEFAULT_TITLE), 36));
        result.put("lead_paragraphs", leadParagraphs);
        result.put("summary_points", normalizeTextArray(toArray(parsed.get("summary_points"), parsed.get("summary")), contentPlan == null ? new PayloadArray() : contentPlan.array("summary_points"), 4, 120));
        result.put("visual_plan", normalizeVisualPlan(contentPlan == null ? null : contentPlan.get("visual_plan"), sections, new PayloadObject()));
        result.put("component_plan", normalizeComponentPlan(contentPlan == null ? null : contentPlan.get("component_plan"), sections, new PayloadObject()));
        result.put("sections", sections);
        result.put("cta_paragraphs", normalizeTextArray(toArray(parsed.get("cta_paragraphs"), parsed.get("cta")), ctaFallback(contentPlan), 2, 300));
        result.put("use_lead_block", contentPlan != null && truthy(contentPlan.get("use_lead_block")));
        result.put("use_cta_block", contentPlan != null && truthy(contentPlan.get("use_cta_block")));
        return result;
    }

    /**
     * 从第一节首段抽取导语。
     *
     * @param sections 归一化后的小节数组
     * @return 导语段落
     */
    private PayloadArray extractLeadParagraphsFromFirstSection(PayloadArray sections) {
        PayloadArray leadParagraphs = new PayloadArray();
        if (sections == null || sections.isEmpty()) {
            return leadParagraphs;
        }
        PayloadObject firstSection = sections.object(0);
        PayloadArray paragraphs = firstSection == null ? null : firstSection.array("paragraphs");
        if (paragraphs == null || paragraphs.size() < 2) {
            return leadParagraphs;
        }
        String lead = clipText(ContentPayloads.valueOrEmpty(paragraphs.remove(0)), 360);
        if (!lead.isBlank()) {
            leadParagraphs.add(lead);
        }
        return leadParagraphs;
    }

    /**
     * 归一化结构化正文小节。
     *
     * @param rawSection  原始小节
     * @param planSection 规划小节
     * @param contentPlan 内容规划
     * @param index       小节序号
     * @return 规范小节
     */
    private PayloadObject normalizeStructuredSection(PayloadObject rawSection, PayloadObject planSection, PayloadObject contentPlan, int index) {
        if (rawSection == null) {
            return null;
        }
        String heading = clipText(firstNotBlank(rawSection.get("heading"), rawSection.get("title"), planSection.get("heading"), "第 " + index + " 节"), 36);
        PayloadArray paragraphs = normalizeTextArray(toArray(rawSection.get("paragraphs"), rawSection.get("body"), rawSection.get("content")), new PayloadArray(), 4, 900);
        boolean paragraphsFromGoal = false;
        if (paragraphs.isEmpty()) {
            String goalText = clipText(firstNotBlank(rawSection.get("goal"), planSection.get("goal")), 360);
            if (!goalText.isBlank()) {
                paragraphs.add(goalText);
                paragraphsFromGoal = true;
            }
        }
        PayloadArray componentSlots = normalizeStructuredComponentSlots(rawSection, planSection, contentPlan, index);
        appendTopLevelStructuredListParagraph(paragraphs, rawSection);
        if (paragraphsFromGoal && !componentSlots.isEmpty()) {
            paragraphs.clear();
        }
        if (paragraphs.isEmpty() && componentSlots.isEmpty()) {
            return null;
        }
        PayloadObject section = new PayloadObject();
        section.put("plan_section_id", safePlanSectionId(firstNotBlank(planSection.get("plan_section_id"), rawSectionPlanSectionId(rawSection)), index));
        section.put("plan_section_index", index);
        section.put("heading", heading);
        section.put("goal", clipText(firstNotBlank(rawSection.get("goal"), planSection.get("goal")), 180));
        section.put("element_type", "paragraph");
        section.put("target_chars", Math.max(180, intValue(firstNotBlank(rawSection.get("target_chars"), planSection.get("target_chars")), 300)));
        section.put("paragraphs", paragraphs);
        section.put("quote", "");
        section.put("list_items", new PayloadArray());
        section.putNull("table");
        section.put("cards", new PayloadArray());
        section.put("component_slots", componentSlots);
        section.put("image_slots", normalizeStructuredImageSlots(rawSection, planSection, contentPlan, index));
        return section;
    }

    /**
     * 归一化结构化组件槽位。
     *
     * @param rawSection  原始小节
     * @param planSection 规划小节
     * @param contentPlan 内容规划
     * @param sectionIndex 小节序号
     * @return 组件槽位
     */
    private PayloadArray normalizeStructuredComponentSlots(PayloadObject rawSection, PayloadObject planSection, PayloadObject contentPlan, int sectionIndex) {
        PayloadArray plannedSlots = plannedComponentSlotsForSection(contentPlan, planSection, sectionIndex);
        PayloadArray rawSlots = firstArray(rawSection.array("component_slots"), rawSection.array("components"), rawSection.array("structure_components"));
        PayloadArray slots = new PayloadArray();
        List<String> usedIds = new ArrayList<>();
        List<String> plannedIds = plannedComponentIds(contentPlan);
        List<String> sectionPlannedIds = plannedComponentIdsFromSlots(plannedSlots);
        for (int i = 0; i < rawSlots.size(); i++) {
            PayloadObject rawSlot = rawSlots.object(i);
            String requestedId = requestedComponentId(rawSlot);
            if (!requestedId.isBlank() && plannedIds.contains(requestedId) && !sectionPlannedIds.contains(requestedId)) {
                continue;
            }
            PayloadObject planned = matchPlannedComponentSlot(rawSlot, plannedSlots, usedIds, i);
            PayloadObject normalized = normalizeStructuredComponentSlot(rawSlot, planned, i + 1, planSection, sectionIndex);
            if (normalized != null) {
                slots.add(normalized);
                usedIds.add(safePlanAnchorId(normalized.get("component_id")));
            }
        }
        appendTopLevelStructuredComponentSlots(slots, usedIds, rawSection, plannedSlots, planSection, sectionIndex);
        return slots;
    }

    /**
     * 把模型放在小节顶层的清单字段合并为正文自然段。
     *
     * @param paragraphs 当前小节段落数组
     * @param rawSection 模型返回小节
     */
    private void appendTopLevelStructuredListParagraph(PayloadArray paragraphs, PayloadObject rawSection) {
        PayloadArray listItems = normalizeTextArray(
                toArray(
                        rawSection == null ? null : rawSection.get("list_items"),
                        rawSection == null ? null : rawSection.get("bullets"),
                        rawSection == null ? null : rawSection.get("points")
                ),
                new PayloadArray(),
                5,
                120
        );
        List<String> items = new ArrayList<>();
        for (int i = 0; i < listItems.size(); i++) {
            String item = ContentPayloads.valueOrEmpty(listItems.get(i)).replaceAll("[。；;\\s]+$", "");
            if (!item.isBlank()) {
                items.add(item);
            }
        }
        if (!items.isEmpty()) {
            paragraphs.add(String.join("；", items) + "。");
        }
    }

    /**
     * 处理模型把结构组件内容放在小节顶层的返回形式。
     *
     * @param slots        已归一化组件槽位
     * @param usedIds      已使用组件 ID
     * @param rawSection   原始小节
     * @param plannedSlots 当前小节规划组件
     * @param planSection  当前规划小节
     * @param sectionIndex 当前小节序号
     */
    private void appendTopLevelStructuredComponentSlots(PayloadArray slots, List<String> usedIds, PayloadObject rawSection, PayloadArray plannedSlots, PayloadObject planSection, int sectionIndex) {
        PayloadArray topLevelSlots = topLevelStructuredComponentSlots(rawSection);
        for (int i = 0; i < topLevelSlots.size(); i++) {
            PayloadObject rawSlot = topLevelSlots.object(i);
            PayloadObject planned = matchPlannedComponentSlot(rawSlot, plannedSlots, usedIds, slots.size());
            PayloadObject normalized = normalizeStructuredComponentSlot(rawSlot, planned, slots.size() + 1, planSection, sectionIndex);
            if (normalized != null) {
                slots.add(normalized);
                usedIds.add(safePlanAnchorId(normalized.get("component_id")));
            }
        }
    }

    /**
     * 从小节顶层字段抽取结构组件声明。
     *
     * @param rawSection 原始小节
     * @return 组件声明数组
     */
    private PayloadArray topLevelStructuredComponentSlots(PayloadObject rawSection) {
        PayloadArray result = new PayloadArray();
        PayloadObject source = rawSection == null ? new PayloadObject() : rawSection;
        String quote = clipText(firstNotBlank(source.get("quote"), source.get("key_quote"), source.get("highlight"), source.get("judgment"), source.get("key_judgment")), 280);
        if (!quote.isBlank()) {
            PayloadObject slot = new PayloadObject();
            slot.put("component_type", "key_judgment");
            slot.put("quote", quote);
            result.add(slot);
        }
        PayloadObject table = firstObject(source.object("table"), source.object("compare"));
        if (table != null && !table.isEmpty()) {
            PayloadObject slot = new PayloadObject();
            slot.put("component_type", "table");
            slot.put("table", table);
            result.add(slot);
        }
        PayloadArray cards = source.array("cards");
        if (cards != null && !cards.isEmpty()) {
            PayloadObject slot = new PayloadObject();
            slot.put("component_type", "cards");
            slot.put("cards", cards);
            result.add(slot);
        }
        return result;
    }

    /**
     * 归一化单个结构化组件槽位。
     *
     * @param rawSlot      原始槽位
     * @param planned      规划槽位
     * @param index        槽位序号
     * @param planSection  规划小节
     * @param sectionIndex 小节序号
     * @return 规范槽位
     */
    private PayloadObject normalizeStructuredComponentSlot(PayloadObject rawSlot, PayloadObject planned, int index, PayloadObject planSection, int sectionIndex) {
        PayloadObject source = rawSlot == null ? new PayloadObject() : rawSlot;
        PayloadObject plan = planned == null ? new PayloadObject() : planned;
        String plannedType = normalizeComponentType(ContentPayloads.valueOrEmpty(plan.get("component_type")), "key_judgment");
        String componentType = normalizeComponentType(firstNotBlank(source.get("component_type"), source.get("semantic_type"), source.get("element_type"), source.get("type")), plannedType);
        if (componentType.isBlank()) {
            return null;
        }
        PayloadObject result = new PayloadObject();
        result.put("component_id", safeComponentId(firstNotBlank(source.get("component_id"), source.get("id"), source.get("slot_id"), plan.get("component_id")), index));
        result.put("component_type", componentType);
        result.put("title", clipText(firstNotBlank(source.get("title"), source.get("heading"), source.get("name"), plan.get("title"), plan.get("component_name")), 60));
        result.put("after_paragraph_index", positiveInt(firstNotBlank(source.get("after_paragraph_index"), source.get("insert_after_paragraph_index"), plan.get("after_paragraph_index"), plan.get("insert_after_paragraph_index")), 1));
        result.put("plan_section_id", safePlanSectionId(firstNotBlank(plan.get("plan_section_id"), planSection.get("plan_section_id")), sectionIndex));
        result.put("plan_section_index", sectionIndex);
        result.put("template_component_type", clipText(firstNotBlank(source.get("template_component_type"), source.get("template_type"), plan.get("template_component_type")), 80));
        result.put("template_component_name", clipText(firstNotBlank(source.get("template_component_name"), source.get("template_name"), source.get("component_name"), plan.get("template_component_name")), 80));
        result.put("component_match_reason", clipText(firstNotBlank(source.get("component_match_reason"), source.get("template_component_reason"), plan.get("component_match_reason")), 180));
        if ("table".equals(componentType)) {
            PayloadObject table = normalizeStructuredTable(firstObject(source.object("table"), source.object("compare")));
            if (table == null) {
                return null;
            }
            result.put("table", table);
        } else if ("cards".equals(componentType)) {
            PayloadArray cards = normalizeStructuredCards(toArray(source.get("cards"), source.get("list_items"), source.get("points"), source.get("bullets")));
            if (cards.isEmpty()) {
                return null;
            }
            result.put("cards", cards);
        } else {
            String quote = normalizeStructuredComponentQuote(source);
            if (quote.isBlank()) {
                return null;
            }
            result.put("quote", quote);
        }
        return result;
    }

    /**
     * 归一化引用类结构组件正文。
     *
     * @param source 原始组件槽位
     * @return 引用正文
     */
    private String normalizeStructuredComponentQuote(PayloadObject source) {
        String quote = clipText(firstNotBlank(
                source.get("quote"),
                source.get("key_quote"),
                source.get("highlight"),
                source.get("judgment"),
                source.get("key_judgment"),
                source.get("body"),
                source.get("content"),
                source.get("text")
        ), 280);
        if (!quote.isBlank()) {
            return quote;
        }
        PayloadArray paragraphs = normalizeTextArray(toArray(source.get("paragraphs")), new PayloadArray(), 1, 280);
        return paragraphs.isEmpty() ? "" : ContentPayloads.valueOrEmpty(paragraphs.get(0));
    }

    /**
     * 归一化结构化图片槽位。
     *
     * @param rawSection  原始小节
     * @param planSection 规划小节
     * @param contentPlan 内容规划
     * @param sectionIndex 小节序号
     * @return 图片槽位
     */
    private PayloadArray normalizeStructuredImageSlots(PayloadObject rawSection, PayloadObject planSection, PayloadObject contentPlan, int sectionIndex) {
        PayloadArray planned = plannedImageSlotsForSection(contentPlan, planSection, sectionIndex);
        if (planned.isEmpty()) {
            return new PayloadArray();
        }
        PayloadArray rawSlots = firstArray(rawSection.array("image_slots"), rawSection.array("images"));
        PayloadArray result = new PayloadArray();
        for (int i = 0; i < planned.size(); i++) {
            PayloadObject plannedImage = planned.object(i);
            String plannedId = ContentPayloads.valueOrEmpty(plannedImage.get("image_id"));
            PayloadObject rawMatch = findRawImageSlot(rawSlots, plannedId, i);
            PayloadObject slot = new PayloadObject();
            slot.put("image_id", plannedId);
            slot.put("plan_section_id", safePlanSectionId(firstNotBlank(plannedImage.get("plan_section_id"), planSection.get("plan_section_id")), sectionIndex));
            slot.put("plan_section_index", sectionIndex);
            slot.put("after_paragraph_index", positiveInt(firstNotBlank(rawMatch.get("after_paragraph_index"), rawMatch.get("insert_after_paragraph_index"), plannedImage.get("after_paragraph_index"), plannedImage.get("insert_after_paragraph_index")), 1));
            String prompt = clipText(firstNotBlank(rawMatch.get("prompt"), rawMatch.get("image_prompt"), rawMatch.get("generation_prompt"), plannedImage.get("prompt"), plannedImage.get("image_prompt"), plannedImage.get("generation_prompt")), 520);
            PayloadObject captionSource = new PayloadObject(plannedImage);
            captionSource.putAll(rawMatch);
            String caption = normalizeVisualCaption(captionSource, prompt, planSection);
            slot.put("caption", caption);
            slot.put("alt", clipText(firstNotBlank(rawMatch.get("alt"), plannedImage.get("alt"), caption, plannedImage.get("section_heading")), 80));
            slot.put("prompt", prompt);
            result.add(slot);
        }
        return result;
    }

    /**
     * 构造结构化槽位语义 HTML。
     *
     * @param slotContent 槽位内容
     * @return 生成结果
     */
    private GeneratedContent buildSemanticHtmlFromSlotContent(PayloadObject slotContent, PayloadObject payload) {
        String title = blankDefault(slotContent.get("title"), DEFAULT_TITLE);
        List<String> parts = new ArrayList<>();
        TemplateComponentRenderContext templateContext = templateComponentRenderContext(payload);
        appendLeadParagraphs(parts, slotContent);
        PayloadArray summaryPoints = slotContent.array("summary_points");
        if (summaryPoints != null && !summaryPoints.isEmpty()) {
            List<String> items = new ArrayList<>();
            for (int i = 0; i < summaryPoints.size(); i++) {
                String point = ContentPayloads.valueOrEmpty(summaryPoints.get(i));
                if (!point.isBlank()) {
                    items.add("<li>" + htmlEscape(point) + "</li>");
                }
            }
            if (!items.isEmpty()) {
                parts.add("<section data-template-block=\"summary\"><ul>" + String.join("", items) + "</ul></section>");
            }
        }
        PayloadArray sections = slotContent.array("sections");
        if (sections != null) {
            for (int i = 0; i < sections.size(); i++) {
                appendStructuredSectionHtml(parts, sections.object(i), templateContext);
            }
        }
        appendCtaParagraphs(parts, slotContent);
        return new GeneratedContent(title, String.join("\n", parts));
    }

    /**
     * 构造结构化槽位语义 HTML。
     *
     * @param slotContent 槽位内容
     * @return 生成结果
     */
    private GeneratedContent buildSemanticHtmlFromSlotContent(PayloadObject slotContent) {
        return buildSemanticHtmlFromSlotContent(slotContent, null);
    }

    /**
     * 追加结构化导语段落。
     *
     * @param parts       HTML 片段集合
     * @param slotContent 结构化槽位内容
     */
    private void appendLeadParagraphs(List<String> parts, PayloadObject slotContent) {
        List<String> leadParts = new ArrayList<>();
        String leadAttrs = "data-plan-anchor-role=\"lead\" data-plan-anchor-id=\"lead-00\"";
        appendParagraphs(leadParts, slotContent.array("lead_paragraphs"), leadAttrs);
        if (leadParts.isEmpty()) {
            return;
        }
        if (Boolean.TRUE.equals(slotContent.booleanObject("use_lead_block"))) {
            parts.add("<section data-template-block=\"lead\" " + leadAttrs + ">" + String.join("", leadParts) + "</section>");
        } else {
            parts.addAll(leadParts);
        }
    }

    /**
     * 追加结构化结尾段落。
     *
     * @param parts       HTML 片段集合
     * @param slotContent 结构化槽位内容
     */
    private void appendCtaParagraphs(List<String> parts, PayloadObject slotContent) {
        List<String> ctaParts = new ArrayList<>();
        appendParagraphs(ctaParts, slotContent.array("cta_paragraphs"), "");
        if (ctaParts.isEmpty()) {
            return;
        }
        if (Boolean.TRUE.equals(slotContent.booleanObject("use_cta_block"))) {
            parts.add("<section data-template-block=\"cta\">" + String.join("", ctaParts) + "</section>");
        } else {
            parts.addAll(ctaParts);
        }
    }

    /**
     * 校验结构化槽位渲染后的 HTML 是否保留规划锚点。
     *
     * @param body        清理后的 HTML 正文
     * @param slotContent 规范槽位内容
     */
    private void validateStructuredHtmlAnchors(String body, PayloadObject slotContent) {
        String html = ContentPayloads.valueOrEmpty(body);
        for (String sectionId : structuredSectionAnchorIds(slotContent)) {
            if (!containsHtmlTagWithAttributes(html, "data-plan-section-id", sectionId, "data-plan-anchor-role", "body")) {
                throw new BusinessException(Code.ARTICLE_MODEL_OUTPUT_INVALID);
            }
        }
        for (PayloadObject component : structuredComponentAnchors(slotContent)) {
            String componentId = ContentPayloads.valueOrEmpty(component.get("component_id"));
            String componentType = ContentPayloads.valueOrEmpty(component.get("component_type"));
            String componentElement = findHtmlElementWithAttributes(
                    html,
                    componentTagForComponentType(componentType),
                    structuredComponentAttributes(component, componentId, componentType)
            );
            if (componentElement.isBlank() || !containsStructuredComponentContent(componentElement, component, componentType)) {
                throw new BusinessException(Code.ARTICLE_MODEL_OUTPUT_INVALID);
            }
        }
        for (PayloadObject image : structuredImageAnchors(slotContent)) {
            if (!containsHtmlTagWithAttributes(
                    html,
                    structuredImageAttributes(image)
            )) {
                throw new BusinessException(Code.ARTICLE_MODEL_OUTPUT_INVALID);
            }
        }
    }

    /**
     * 收集结构化正文小节锚点 ID。
     *
     * @param slotContent 规范槽位内容
     * @return 小节锚点 ID 列表
     */
    private List<String> structuredSectionAnchorIds(PayloadObject slotContent) {
        List<String> ids = new ArrayList<>();
        PayloadArray sections = nullToArray(slotContent == null ? null : slotContent.array("sections"));
        for (int i = 0; i < sections.size(); i++) {
            PayloadObject section = sections.object(i);
            addUniqueStructuredAnchorId(ids, section == null ? "" : section.get("plan_section_id"));
        }
        return ids;
    }

    /**
     * 收集结构化组件锚点。
     *
     * @param slotContent 规范槽位内容
     * @return 组件锚点列表
     */
    private List<PayloadObject> structuredComponentAnchors(PayloadObject slotContent) {
        List<PayloadObject> anchors = new ArrayList<>();
        PayloadArray sections = nullToArray(slotContent == null ? null : slotContent.array("sections"));
        for (int i = 0; i < sections.size(); i++) {
            PayloadObject section = sections.object(i);
            PayloadArray components = nullToArray(section == null ? null : section.array("component_slots"));
            for (int j = 0; j < components.size(); j++) {
                PayloadObject component = components.object(j);
                String componentId = safePlanAnchorId(component == null ? "" : component.get("component_id"));
                if (componentId.isBlank() || hasStructuredComponentAnchor(anchors, componentId)) {
                    continue;
                }
                PayloadObject anchor = new PayloadObject();
                if (component != null) {
                    anchor.putAll(component);
                }
                anchor.put("component_id", componentId);
                anchor.put("component_type", normalizeComponentType(component == null ? "" : ContentPayloads.valueOrEmpty(component.get("component_type"))));
                anchors.add(anchor);
            }
        }
        return anchors;
    }

    /**
     * 判断组件锚点是否已收集。
     *
     * @param anchors     已收集锚点
     * @param componentId 组件 ID
     * @return 已存在时返回 true
     */
    private boolean hasStructuredComponentAnchor(List<PayloadObject> anchors, String componentId) {
        for (PayloadObject anchor : anchors) {
            if (componentId.equals(ContentPayloads.valueOrEmpty(anchor.get("component_id")))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 根据组件类型获取语义块类型。
     *
     * @param componentType 组件类型
     * @return 语义块类型
     */
    private String templateBlockForComponentType(String componentType) {
        return switch (normalizeComponentType(componentType)) {
            case "table" -> "table";
            case "cards" -> "cards";
            default -> "quote";
        };
    }

    /**
     * 根据组件类型获取承载标签。
     *
     * @param componentType 组件类型
     * @return HTML 标签名
     */
    private String componentTagForComponentType(String componentType) {
        return switch (normalizeComponentType(componentType)) {
            case "table" -> "table";
            case "cards" -> "section";
            default -> "blockquote";
        };
    }

    /**
     * 构造结构化组件必须保留的属性。
     *
     * @param component     组件规划内容
     * @param componentId   组件 ID
     * @param componentType 组件类型
     * @return 属性名和值
     */
    private String[][] structuredComponentAttributes(PayloadObject component, String componentId, String componentType) {
        List<String[]> attributes = new ArrayList<>();
        attributes.add(new String[]{"data-plan-component-id", componentId});
        attributes.add(new String[]{"data-plan-component-type", componentType});
        attributes.add(new String[]{"data-template-block", templateBlockForComponentType(componentType)});
        String planSectionId = ContentPayloads.valueOrEmpty(component == null ? "" : component.get("plan_section_id"));
        int planSectionIndex = intValue(component == null ? "" : component.get("plan_section_index"), 0);
        if (!planSectionId.isBlank()) {
            attributes.add(new String[]{"data-plan-section-id", planSectionId});
        }
        if (planSectionIndex > 0) {
            attributes.add(new String[]{"data-plan-section-index", String.valueOf(planSectionIndex)});
        }
        return attributes.toArray(String[][]::new);
    }

    /**
     * 构造结构化图片槽位必须保留的属性。
     *
     * @param image 图片槽位规划内容
     * @return 属性名和值
     */
    private String[][] structuredImageAttributes(PayloadObject image) {
        List<String[]> attributes = new ArrayList<>();
        attributes.add(new String[]{"data-image-id", ContentPayloads.valueOrEmpty(image == null ? "" : image.get("image_id"))});
        attributes.add(new String[]{"data-ai-inline-image-slot", "1"});
        attributes.add(new String[]{"data-image-status", "generating"});
        attributes.add(new String[]{"data-template-block", "image"});
        attributes.add(new String[]{"data-ww-source", "template-asset"});
        attributes.add(new String[]{"data-plan-anchor-role", "image"});
        String planSectionId = ContentPayloads.valueOrEmpty(image == null ? "" : image.get("plan_section_id"));
        int planSectionIndex = intValue(image == null ? "" : image.get("plan_section_index"), 0);
        if (!planSectionId.isBlank()) {
            attributes.add(new String[]{"data-plan-section-id", planSectionId});
        }
        if (planSectionIndex > 0) {
            attributes.add(new String[]{"data-plan-section-index", String.valueOf(planSectionIndex)});
        }
        if (!ContentPayloads.valueOrEmpty(image == null ? "" : image.get("image_id")).isBlank()) {
            attributes.add(new String[]{"data-plan-anchor-id", inlineImagePlanAnchorId(image, planSectionId, planSectionIndex)});
        }
        return attributes.toArray(String[][]::new);
    }

    /**
     * 校验结构化组件正文内容是否仍保留。
     *
     * @param element       组件 HTML 元素
     * @param component     组件规划内容
     * @param componentType 组件类型
     * @return 内容有效时返回 true
     */
    private boolean containsStructuredComponentContent(String element, PayloadObject component, String componentType) {
        return switch (normalizeComponentType(componentType)) {
            case "table" -> containsStructuredTableContent(element, component == null ? null : component.object("table"));
            case "cards" -> containsStructuredCardsContent(element, component == null ? null : component.array("cards"));
            default -> containsStructuredQuoteContent(element, component);
        };
    }

    /**
     * 校验表格组件内容。
     *
     * @param element 表格 HTML
     * @param table   表格规划内容
     * @return 表格内容有效时返回 true
     */
    private boolean containsStructuredTableContent(String element, PayloadObject table) {
        PayloadArray headers = nullToArray(table == null ? null : table.array("headers"));
        PayloadArray rows = nullToArray(table == null ? null : table.array("rows"));
        if (headers.isEmpty() || rows.isEmpty() || countHtmlOpeningTags(element, "th") < headers.size() || countHtmlOpeningTags(element, "tr") < rows.size() + 1) {
            return false;
        }
        for (int i = 0; i < headers.size(); i++) {
            if (!htmlElementContainsText(element, headers.get(i))) {
                return false;
            }
        }
        int expectedCells = 0;
        for (int i = 0; i < rows.size(); i++) {
            PayloadArray row = rows.array(i);
            if (row == null) {
                continue;
            }
            expectedCells += headers.size();
            for (int j = 0; j < headers.size() && j < row.size(); j++) {
                Object cell = row.get(j);
                if (!ContentPayloads.valueOrEmpty(cell).isBlank() && !htmlElementContainsText(element, cell)) {
                    return false;
                }
            }
        }
        return expectedCells > 0 && countHtmlOpeningTags(element, "td") >= expectedCells;
    }

    /**
     * 校验卡片组件内容。
     *
     * @param element 卡片组 HTML
     * @param cards   卡片规划内容
     * @return 卡片内容有效时返回 true
     */
    private boolean containsStructuredCardsContent(String element, PayloadArray cards) {
        PayloadArray safeCards = nullToArray(cards);
        if (safeCards.isEmpty() || countHtmlOpeningTags(element, "article") < safeCards.size()) {
            return false;
        }
        for (int i = 0; i < safeCards.size(); i++) {
            PayloadObject card = safeCards.object(i);
            if (card == null) {
                return false;
            }
            String title = ContentPayloads.valueOrEmpty(card.get("title"));
            String body = ContentPayloads.valueOrEmpty(card.get("body"));
            if (title.isBlank() && body.isBlank()) {
                return false;
            }
            if (!title.isBlank() && !htmlElementContainsText(element, title)) {
                return false;
            }
            if (!body.isBlank() && !htmlElementContainsText(element, body)) {
                return false;
            }
        }
        return true;
    }

    /**
     * 校验引用组件内容。
     *
     * @param element   引用 HTML
     * @param component 组件规划内容
     * @return 引用内容有效时返回 true
     */
    private boolean containsStructuredQuoteContent(String element, PayloadObject component) {
        String quote = structuredQuoteText(component);
        String title = ContentPayloads.valueOrEmpty(component == null ? "" : component.get("title"));
        if (quote.isBlank() || countHtmlOpeningTags(element, "p") < 1 || !htmlElementContainsText(element, quote)) {
            return false;
        }
        return title.isBlank() || htmlElementContainsText(element, title);
    }

    /**
     * 收集结构化图片槽位锚点。
     *
     * @param slotContent 规范槽位内容
     * @return 图片槽位锚点列表
     */
    private List<PayloadObject> structuredImageAnchors(PayloadObject slotContent) {
        List<PayloadObject> anchors = new ArrayList<>();
        PayloadArray sections = nullToArray(slotContent == null ? null : slotContent.array("sections"));
        for (int i = 0; i < sections.size(); i++) {
            PayloadObject section = sections.object(i);
            PayloadArray imageSlots = nullToArray(section == null ? null : section.array("image_slots"));
            for (int j = 0; j < imageSlots.size(); j++) {
                PayloadObject image = imageSlots.object(j);
                String imageId = safePlanAnchorId(image == null ? "" : image.get("image_id"));
                if (imageId.isBlank() || hasStructuredImageAnchor(anchors, imageId)) {
                    continue;
                }
                PayloadObject anchor = new PayloadObject();
                if (image != null) {
                    anchor.putAll(image);
                }
                anchor.put("image_id", imageId);
                anchors.add(anchor);
            }
        }
        return anchors;
    }

    /**
     * 判断图片槽位锚点是否已收集。
     *
     * @param anchors 已收集锚点
     * @param imageId 图片槽位 ID
     * @return 已存在时返回 true
     */
    private boolean hasStructuredImageAnchor(List<PayloadObject> anchors, String imageId) {
        for (PayloadObject anchor : anchors) {
            if (imageId.equals(ContentPayloads.valueOrEmpty(anchor.get("image_id")))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 添加非空且未重复的结构化锚点 ID。
     *
     * @param ids   目标列表
     * @param value 原始 ID
     */
    private void addUniqueStructuredAnchorId(List<String> ids, Object value) {
        String id = ContentPayloads.valueOrEmpty(value);
        if (!id.isBlank() && !ids.contains(id)) {
            ids.add(id);
        }
    }

    /**
     * 判断 HTML 中是否存在同时包含两个属性的标签。
     *
     * @param html           HTML 正文
     * @param attrName       主属性名
     * @param attrValue      主属性值
     * @param extraAttrName  附加属性名
     * @param extraAttrValue 附加属性值
     * @return 存在匹配标签时返回 true
     */
    private boolean containsHtmlTagWithAttributes(String html, String attrName, String attrValue, String extraAttrName, String extraAttrValue) {
        return containsHtmlTagWithAttributes(
                html,
                new String[][]{
                        {attrName, attrValue},
                        {extraAttrName, extraAttrValue}
                }
        );
    }

    /**
     * 判断 HTML 中是否存在同时包含全部属性的标签。
     *
     * @param html       HTML 正文
     * @param attributes 属性名和值
     * @return 存在匹配标签时返回 true
     */
    private boolean containsHtmlTagWithAttributes(String html, String[][] attributes) {
        Matcher matcher = Pattern.compile("(?is)<[^>]+>").matcher(ContentPayloads.valueOrEmpty(html));
        while (matcher.find()) {
            String tag = matcher.group();
            if (containsAllHtmlAttributes(tag, attributes)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 查找包含全部指定属性的 HTML 元素。
     *
     * @param html       HTML 正文
     * @param tagName    标签名
     * @param attributes 属性名和值
     * @return 匹配到的完整元素；不存在时返回空字符串
     */
    private String findHtmlElementWithAttributes(String html, String tagName, String[][] attributes) {
        String source = ContentPayloads.valueOrEmpty(html);
        String tag = ContentPayloads.valueOrEmpty(tagName);
        if (source.isBlank() || tag.isBlank()) {
            return "";
        }
        Matcher matcher = Pattern.compile("(?is)<" + Pattern.quote(tag) + "\\b[^>]*>").matcher(source);
        while (matcher.find()) {
            String openingTag = matcher.group();
            if (containsAllHtmlAttributes(openingTag, attributes)) {
                boolean selfClosing = openingTag.endsWith("/>") || List.of("br", "hr", "img", "input", "meta", "link").contains(tag.toLowerCase(Locale.ROOT));
                return selfClosing ? openingTag : extractElementHtml(source, matcher.start(), tag);
            }
        }
        return "";
    }

    /**
     * 按多个标签查找包含全部指定属性的 HTML 元素。
     *
     * @param html       HTML 正文
     * @param tagNames   可匹配标签名
     * @param attributes 属性名和值
     * @return 匹配到的完整元素；不存在时返回空字符串
     */
    private String findHtmlElementWithAnyTagAndAttributes(String html, List<String> tagNames, String[][] attributes) {
        String source = ContentPayloads.valueOrEmpty(html);
        if (source.isBlank() || tagNames == null || tagNames.isEmpty()) {
            return "";
        }
        List<String> expected = new ArrayList<>();
        for (String tagName : tagNames) {
            String tag = ContentPayloads.valueOrEmpty(tagName).toLowerCase(Locale.ROOT);
            if (!tag.isBlank() && !expected.contains(tag)) {
                expected.add(tag);
            }
        }
        if (expected.isEmpty()) {
            return "";
        }
        Matcher matcher = Pattern.compile("(?is)<([a-z][a-z0-9:-]*)\\b[^>]*>").matcher(source);
        while (matcher.find()) {
            String tagName = matcher.group(1).toLowerCase(Locale.ROOT);
            if (!expected.contains(tagName)) {
                continue;
            }
            String openingTag = matcher.group();
            if (!containsAllHtmlAttributes(openingTag, attributes)) {
                continue;
            }
            boolean selfClosing = openingTag.endsWith("/>") || List.of("br", "hr", "img", "input", "meta", "link").contains(tagName);
            if (selfClosing) {
                return openingTag;
            }
            return extractElementHtml(source, matcher.start(), tagName);
        }
        return "";
    }

    /**
     * 获取 HTML 元素的开始标签。
     *
     * @param element HTML 元素
     * @return 开始标签
     */
    private String openingHtmlTag(String element) {
        Matcher matcher = Pattern.compile("(?is)^\\s*<[^>]+>").matcher(ContentPayloads.valueOrEmpty(element));
        return matcher.find() ? matcher.group() : "";
    }

    /**
     * 判断 HTML 标签是否包含全部指定属性。
     *
     * @param tag        HTML 标签
     * @param attributes 属性名和值
     * @return 全部匹配时返回 true
     */
    private boolean containsAllHtmlAttributes(String tag, String[][] attributes) {
        if (attributes == null || attributes.length == 0) {
            return false;
        }
        for (String[] attribute : attributes) {
            if (attribute == null || attribute.length < 2 || !containsHtmlAttribute(tag, attribute[0], attribute[1])) {
                return false;
            }
        }
        return true;
    }

    /**
     * 统计 HTML 片段中的指定开始标签数量。
     *
     * @param html    HTML 片段
     * @param tagName 标签名
     * @return 开始标签数量
     */
    private int countHtmlOpeningTags(String html, String tagName) {
        String tag = ContentPayloads.valueOrEmpty(tagName);
        if (tag.isBlank()) {
            return 0;
        }
        Matcher matcher = Pattern.compile("(?is)<" + Pattern.quote(tag) + "\\b[^>]*>").matcher(ContentPayloads.valueOrEmpty(html));
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    /**
     * 判断 HTML 元素可见文本是否包含目标文本。
     *
     * @param element HTML 元素
     * @param value   目标文本
     * @return 包含目标文本时返回 true
     */
    private boolean htmlElementContainsText(String element, Object value) {
        String expected = compactComparableText(ContentPayloads.valueOrEmpty(value));
        if (expected.isBlank()) {
            return true;
        }
        String visibleText = TAG_PATTERN.matcher(ContentPayloads.valueOrEmpty(element)).replaceAll(" ");
        String actual = compactComparableText(decodeHtmlEntities(visibleText));
        return actual.contains(expected);
    }

    /**
     * 压缩文本用于 HTML 可见内容比较。
     *
     * @param value 原始文本
     * @return 压缩后的文本
     */
    private String compactComparableText(String value) {
        return ContentPayloads.valueOrEmpty(value)
                .replace('\u00A0', ' ')
                .replaceAll("\\s+", "")
                .strip();
    }

    /**
     * 判断 HTML 片段中是否包含指定属性值。
     *
     * @param html      HTML 片段
     * @param attrName  属性名
     * @param attrValue 属性值
     * @return 存在匹配属性时返回 true
     */
    private boolean containsHtmlAttribute(String html, String attrName, String attrValue) {
        String expected = ContentPayloads.valueOrEmpty(attrValue);
        if (expected.isBlank()) {
            return false;
        }
        String escaped = htmlEscape(expected);
        return containsHtmlAttributeValue(html, attrName, escaped)
                || (!escaped.equals(expected) && containsHtmlAttributeValue(html, attrName, expected));
    }

    /**
     * 使用精确属性值匹配 HTML 片段。
     *
     * @param html      HTML 片段
     * @param attrName  属性名
     * @param attrValue 已转义或原始属性值
     * @return 存在匹配属性时返回 true
     */
    private boolean containsHtmlAttributeValue(String html, String attrName, String attrValue) {
        String source = ContentPayloads.valueOrEmpty(html);
        String name = ContentPayloads.valueOrEmpty(attrName);
        String value = ContentPayloads.valueOrEmpty(attrValue);
        if (source.isBlank() || name.isBlank() || value.isBlank()) {
            return false;
        }
        String regex = "(?is)\\b" + Pattern.quote(name) + "\\s*=\\s*([\"'])" + Pattern.quote(value) + "\\1";
        return Pattern.compile(regex).matcher(source).find();
    }

    /**
     * 追加结构化小节 HTML。
     *
     * @param parts   HTML 片段列表
     * @param section 小节对象
     */
    private void appendStructuredSectionHtml(List<String> parts, PayloadObject section) {
        appendStructuredSectionHtml(parts, section, null);
    }

    /**
     * 追加结构化小节 HTML。
     *
     * @param parts           HTML 片段列表
     * @param section         小节对象
     * @param templateContext 模板组件渲染上下文
     */
    private void appendStructuredSectionHtml(List<String> parts, PayloadObject section, TemplateComponentRenderContext templateContext) {
        if (section == null) {
            return;
        }
        String heading = ContentPayloads.valueOrEmpty(section.get("heading"));
        String planSectionId = ContentPayloads.valueOrEmpty(section.get("plan_section_id"));
        int planSectionIndex = intValue(section.get("plan_section_index"), 0);
        if (!heading.isBlank()) {
            String attrs = "";
            if (!planSectionId.isBlank()) {
                attrs += " data-plan-section-id=\"" + htmlEscape(planSectionId) + "\" data-plan-anchor-role=\"body\"";
            }
            if (planSectionIndex > 0) {
                attrs += " data-plan-section-index=\"" + planSectionIndex + "\" data-plan-anchor-id=\"body-" + String.format("%02d", planSectionIndex) + "-" + htmlEscape(planSectionId) + "\"";
            }
            parts.add("<h3" + attrs + ">" + htmlEscape(heading) + "</h3>");
        }
        PayloadArray paragraphs = nullToArray(section.array("paragraphs"));
        PayloadArray components = nullToArray(section.array("component_slots"));
        PayloadArray imageSlots = nullToArray(section.array("image_slots"));
        List<String> insertedComponentIds = new ArrayList<>();
        List<String> insertedImageIds = new ArrayList<>();
        for (int i = 0; i < paragraphs.size(); i++) {
            String paragraph = ContentPayloads.valueOrEmpty(paragraphs.get(i));
            if (!paragraph.isBlank()) {
                parts.add("<p>" + htmlEscape(paragraph) + "</p>");
            }
            int paragraphIndex = i + 1;
            appendDueComponents(parts, components, section, insertedComponentIds, paragraphIndex, templateContext);
            appendDueImageSlots(parts, imageSlots, section, insertedImageIds, paragraphIndex);
        }
        appendDueComponents(parts, components, section, insertedComponentIds, Integer.MAX_VALUE, templateContext);
        appendDueImageSlots(parts, imageSlots, section, insertedImageIds, Integer.MAX_VALUE);
    }

    /**
     * 追加到达插入位置的组件 HTML。
     *
     * @param parts       HTML 片段列表
     * @param components  组件数组
     * @param section     所属小节
     * @param insertedIds 已插入 ID
     * @param paragraphIndex 当前段落序号
     */
    private void appendDueComponents(List<String> parts, PayloadArray components, PayloadObject section, List<String> insertedIds, int paragraphIndex) {
        appendDueComponents(parts, components, section, insertedIds, paragraphIndex, null);
    }

    /**
     * 追加到达插入位置的组件 HTML。
     *
     * @param parts           HTML 片段列表
     * @param components      组件数组
     * @param section         所属小节
     * @param insertedIds     已插入 ID
     * @param paragraphIndex  当前段落序号
     * @param templateContext 模板组件渲染上下文
     */
    private void appendDueComponents(List<String> parts, PayloadArray components, PayloadObject section, List<String> insertedIds, int paragraphIndex, TemplateComponentRenderContext templateContext) {
        for (int i = 0; i < components.size(); i++) {
            PayloadObject component = components.object(i);
            String componentId = ContentPayloads.valueOrEmpty(component == null ? "" : component.get("component_id"));
            if (componentId.isBlank() || insertedIds.contains(componentId)) {
                continue;
            }
            int after = positiveInt(component.get("after_paragraph_index"), 1);
            if (paragraphIndex == Integer.MAX_VALUE || after == paragraphIndex) {
                String html = renderStructuredComponent(component, section, templateContext);
                if (!html.isBlank()) {
                    parts.add(html);
                }
                insertedIds.add(componentId);
            }
        }
    }

    /**
     * 追加到达插入位置的正文配图占位。
     *
     * @param parts          HTML 片段列表
     * @param imageSlots     图片槽位数组
     * @param section        所属小节
     * @param insertedIds    已插入 ID
     * @param paragraphIndex 当前段落序号
     */
    private void appendDueImageSlots(List<String> parts, PayloadArray imageSlots, PayloadObject section, List<String> insertedIds, int paragraphIndex) {
        for (int i = 0; i < imageSlots.size(); i++) {
            PayloadObject image = imageSlots.object(i);
            String imageId = ContentPayloads.valueOrEmpty(image == null ? "" : image.get("image_id"));
            if (imageId.isBlank() || insertedIds.contains(imageId)) {
                continue;
            }
            int after = positiveInt(image.get("after_paragraph_index"), 1);
            if (paragraphIndex == Integer.MAX_VALUE || after == paragraphIndex) {
                parts.add(renderInlineImageSlot(image, section));
                insertedIds.add(imageId);
            }
        }
    }

    /**
     * 渲染结构化组件。
     *
     * @param component 组件对象
     * @param section   所属小节
     * @return HTML 片段
     */
    private String renderStructuredComponent(PayloadObject component, PayloadObject section) {
        return renderStructuredComponent(component, section, null);
    }

    /**
     * 渲染结构化组件。
     *
     * @param component       组件对象
     * @param section         所属小节
     * @param templateContext 模板组件渲染上下文
     * @return HTML 片段
     */
    private String renderStructuredComponent(PayloadObject component, PayloadObject section, TemplateComponentRenderContext templateContext) {
        if (component == null) {
            return "";
        }
        String templateHtml = renderTemplateStructuredComponent(component, section, templateContext);
        if (!templateHtml.isBlank()) {
            return templateHtml;
        }
        String type = normalizeComponentType(ContentPayloads.valueOrEmpty(component.get("component_type")));
        String attrs = componentAnchorAttrs(component, section);
        if ("table".equals(type)) {
            return renderStructuredTable(component.object("table"), attrs);
        }
        if ("cards".equals(type)) {
            return renderStructuredCards(component.array("cards"), attrs);
        }
        String quote = structuredQuoteText(component);
        if (quote.isBlank()) {
            return "";
        }
        String title = ContentPayloads.valueOrEmpty(component.get("title"));
        String titleHtml = title.isBlank() ? "" : "<strong>" + htmlEscape(title) + "</strong>";
        return "<blockquote data-template-block=\"quote\" " + attrs + ">" + titleHtml + "<p>" + htmlEscape(quote) + "</p></blockquote>";
    }

    /**
     * 使用模板组件包渲染结构化组件。
     *
     * @param component       组件对象
     * @param section         所属小节
     * @param templateContext 模板组件渲染上下文
     * @return 命中模板组件时返回 HTML，否则返回空文本
     */
    private String renderTemplateStructuredComponent(PayloadObject component, PayloadObject section, TemplateComponentRenderContext templateContext) {
        if (templateContext == null || component == null) {
            return "";
        }
        String templateType = normalizeTemplateComponentType(firstNotBlank(component.get("template_component_type"), component.get("template_type")));
        if (templateType.isBlank()) {
            return "";
        }
        PayloadObject templateComponent = selectTemplateComponent(templateContext, templateType, component.get("template_component_name"));
        if (templateComponent == null) {
            return "";
        }
        Map<String, List<String>> valuesByKind = templateComponentSlotValues(component, section);
        String hydrated = hydrateTemplateComponentHtml(templateComponent, valuesByKind);
        if (hydrated.isBlank()) {
            return "";
        }
        return markTemplateComponentRoot(hydrated, component, section, templateComponent);
    }

    /**
     * 构造模板组件渲染上下文。
     *
     * @param payload 生成负载
     * @return 模板组件渲染上下文；不可用时返回 null
     */
    private TemplateComponentRenderContext templateComponentRenderContext(PayloadObject payload) {
        if (templateService == null || payload == null) {
            return null;
        }
        String templateKind = ContentPayloads.valueOrEmpty(payload.get("template_kind"));
        if (!List.of("html_template", "markdown_template", "learned_html_template").contains(templateKind)) {
            return null;
        }
        String templateKey = ContentPayloads.valueOrEmpty(payload.get("template_key"));
        if (templateKey.isBlank()) {
            return null;
        }
        try {
            PayloadObject pack = templateAssetPackPayload(templateService.templateAssetPackSnapshot(workspaceIdFromPayload(payload), templateKey));
            PayloadArray components = pack == null ? new PayloadArray() : nullToArray(pack.array("components"));
            ObjectNode byType = OBJECT_MAPPER.createObjectNode();
            for (int i = 0; i < components.size(); i++) {
                PayloadObject component = components.object(i);
                String type = normalizeTemplateComponentType(component == null ? "" : component.get("component_type"));
                if (type.isBlank() || "page_container".equals(type) || templateComponentHtml(component).isBlank()) {
                    continue;
                }
                JsonNode current = byType.get(type);
                ArrayNode candidates = current != null && current.isArray() ? (ArrayNode) current : OBJECT_MAPPER.createArrayNode();
                candidates.add(toJsonNode(component));
                byType.set(type, candidates);
            }
            return byType.isEmpty() ? null : new TemplateComponentRenderContext(templateKey, byType);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /**
     * 选择当前结构组件对应的模板组件。
     *
     * @param context       模板组件渲染上下文
     * @param componentType 模板组件类型
     * @param componentName 模板组件名称
     * @return 命中的模板组件
     */
    private PayloadObject selectTemplateComponent(TemplateComponentRenderContext context, String componentType, Object componentName) {
        if (context == null) {
            return null;
        }
        JsonNode candidates = context.byType().get(normalizeTemplateComponentType(componentType));
        if (candidates == null || !candidates.isArray() || candidates.isEmpty()) {
            return null;
        }
        String requestedName = normalizeTemplateComponentName(componentName);
        if (!requestedName.isBlank()) {
            for (JsonNode candidateNode : candidates) {
                PayloadObject candidate = toJsonObject(candidateNode);
                if (templateComponentNameMatches(requestedName, candidate)) {
                    return candidate;
                }
            }
        }
        return toJsonObject(candidates.get(0));
    }

    /**
     * 判断候选模板组件名称是否匹配。
     *
     * @param requestedName 请求名称
     * @param component     候选组件
     * @return 匹配时返回 true
     */
    private boolean templateComponentNameMatches(String requestedName, PayloadObject component) {
        if (requestedName.isBlank() || component == null) {
            return false;
        }
        PayloadObject aiSchema = component.object("ai_schema");
        List<String> names = List.of(
                normalizeTemplateComponentName(component.get("component_name")),
                normalizeTemplateComponentName(component.get("display_name")),
                normalizeTemplateComponentName(component.get("component_id")),
                normalizeTemplateComponentName(aiSchema == null ? "" : aiSchema.get("component_name")),
                normalizeTemplateComponentName(aiSchema == null ? "" : aiSchema.get("component_id"))
        );
        for (String candidate : names) {
            if (candidate.isBlank()) {
                continue;
            }
            if (requestedName.equals(candidate)
                    || (requestedName.length() >= 2 && candidate.contains(requestedName))
                    || (candidate.length() >= 2 && requestedName.contains(candidate))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 读取模板组件可渲染 HTML。
     *
     * @param component 模板组件
     * @return HTML 片段
     */
    private String templateComponentHtml(PayloadObject component) {
        if (component == null) {
            return "";
        }
        return firstNotBlank(component.get("wechat_safe_html"), component.get("normalized_html"), component.get("raw_html"), component.get("html")).strip();
    }

    /**
     * 按模板组件 slots 填充正文内容。
     *
     * @param templateComponent 模板组件
     * @param valuesByKind      按槽位类型整理的正文值
     * @return 填充后的 HTML
     */
    private String hydrateTemplateComponentHtml(PayloadObject templateComponent, Map<String, List<String>> valuesByKind) {
        String html = templateComponentHtml(templateComponent);
        if (html.isBlank()) {
            return "";
        }
        PayloadObject slots = templateComponent.object("slots");
        PayloadObject mockData = templateComponent.object("mock_data");
        Map<String, Integer> counters = new LinkedHashMap<>();
        Map<String, String> replacements = new LinkedHashMap<>();
        if (slots != null) {
            for (String slotKey : slots.keySet()) {
                String key = ContentPayloads.valueOrEmpty(slotKey).strip();
                if (key.isBlank()) {
                    continue;
                }
                PayloadObject slot = slots.object(slotKey);
                String kind = normalizeTemplateSlotKind(firstNotBlank(slot == null ? "" : slot.get("kind"), key, slot == null ? "" : slot.get("type")));
                List<String> values = templateSlotValuesForKind(valuesByKind, key);
                if (values.isEmpty()) {
                    values = templateSlotValuesForKind(valuesByKind, kind);
                }
                int index = counters.getOrDefault(kind, 0);
                counters.put(kind, index + 1);
                String value = "";
                if (!values.isEmpty()) {
                    value = index < values.size() ? values.get(index) : values.get(values.size() - 1);
                }
                if (value.isBlank()) {
                    value = firstNotBlank(slot == null ? "" : slot.get("original"), mockData == null ? "" : mockData.get(key));
                }
                replacements.put(key, htmlSlotTextEscape(value));
            }
        }
        Matcher matcher = TEMPLATE_SLOT_PATTERN.matcher(html);
        StringBuffer rendered = new StringBuffer();
        while (matcher.find()) {
            String key = ContentPayloads.valueOrEmpty(matcher.group(1)).strip();
            String replacement = replacements.get(key);
            if (replacement == null) {
                replacement = htmlSlotTextEscape(templateFallbackSlotValue(valuesByKind, key));
            }
            matcher.appendReplacement(rendered, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(rendered);
        return rendered.toString().strip();
    }

    /**
     * 为模板组件根节点补齐编辑器和规划定位属性。
     *
     * @param html              已填充 HTML
     * @param component         结构组件
     * @param section           所属小节
     * @param templateComponent 模板组件
     * @return 带模板资产标记的 HTML
     */
    private String markTemplateComponentRoot(String html, PayloadObject component, PayloadObject section, PayloadObject templateComponent) {
        String source = ContentPayloads.valueOrEmpty(html).strip();
        if (source.isBlank()) {
            return "";
        }
        Map<String, String> attrs = componentAnchorAttributeMap(component, section);
        attrs.put("data-template-block", templateBlockForStructuredComponent(component));
        attrs.put("data-ww-source", "template-asset");
        attrs.put("data-template-component-origin", "template");
        attrs.put("data-template-component-root", "1");
        attrs.put("data-template-asset-id", templateAssetId(component, templateComponent));
        attrs.put("data-template-component-type", normalizeTemplateComponentType(templateComponent.get("component_type")));
        String templateName = firstNotBlank(templateComponent.get("component_name"), templateComponent.get("display_name"));
        if (!templateName.isBlank()) {
            attrs.put("data-template-component-name", templateName);
        }
        Matcher matcher = HTML_OPENING_TAG_PATTERN.matcher(source);
        if (!matcher.find()) {
            return wrapTemplateComponentHtml(source, attrs);
        }
        String tagName = matcher.group(1);
        String elementHtml = extractElementHtml(source, matcher.start(), tagName);
        String before = source.substring(0, matcher.start()).strip();
        String after = source.substring(Math.min(source.length(), matcher.start() + elementHtml.length())).strip();
        if (!before.isBlank() || !after.isBlank()) {
            return wrapTemplateComponentHtml(source, attrs);
        }
        String openingTag = matcher.group();
        String updatedOpeningTag = withHtmlAttributes(openingTag, attrs);
        return source.substring(0, matcher.start()) + updatedOpeningTag + source.substring(matcher.end());
    }

    /**
     * 包装多个顶层节点的模板组件 HTML。
     *
     * @param html  原 HTML
     * @param attrs 根节点属性
     * @return 包装后的 HTML
     */
    private String wrapTemplateComponentHtml(String html, Map<String, String> attrs) {
        Map<String, String> wrapperAttrs = new LinkedHashMap<>(attrs);
        wrapperAttrs.put("data-template-component-wrapper", "1");
        wrapperAttrs.put("style", "display:block;margin:0;padding:0;border:0;background:transparent;");
        String openingTag = withHtmlAttributes("<section>", wrapperAttrs);
        return openingTag + html + "</section>";
    }

    /**
     * 构造模板资产 ID。
     *
     * @param component         结构组件
     * @param templateComponent 模板组件
     * @return 模板资产 ID
     */
    private String templateAssetId(PayloadObject component, PayloadObject templateComponent) {
        String componentId = safePlanAnchorId(component == null ? "" : component.get("component_id"));
        String templateId = safePlanAnchorId(firstNotBlank(templateComponent == null ? "" : templateComponent.get("component_id"), templateComponent == null ? "" : templateComponent.get("component_name")));
        if (!componentId.isBlank() && !templateId.isBlank()) {
            return templateId + ":" + componentId;
        }
        return firstNotBlank(templateId, componentId, "template_component");
    }

    /**
     * 构造模板组件填槽值。
     *
     * @param component 结构组件
     * @param section   所属小节
     * @return 按槽位类型聚合的填充值
     */
    private Map<String, List<String>> templateComponentSlotValues(PayloadObject component, PayloadObject section) {
        Map<String, List<String>> values = new LinkedHashMap<>();
        String title = firstNotBlank(component == null ? "" : component.get("title"), section == null ? "" : section.get("heading"));
        String quote = structuredQuoteText(component);
        addTemplateSlotValue(values, "title", title);
        addTemplateSlotValue(values, "section_title", title);
        addTemplateSlotValue(values, "label", title);
        addTemplateSlotValue(values, "quote", quote);
        addTemplateSlotValue(values, "key_point", quote);
        addTemplateSlotValue(values, "paragraph", quote);
        addTemplateSlotValue(values, "text", quote);
        addTemplateTableSlotValues(values, component == null ? null : component.object("table"));
        addTemplateCardSlotValues(values, component == null ? null : component.array("cards"));
        if (quote.isBlank() && title.isBlank()) {
            addTemplateSlotValue(values, "paragraph", section == null ? "" : section.get("goal"));
        }
        return values;
    }

    /**
     * 追加表格类模板槽位值。
     *
     * @param values 聚合值
     * @param table  表格对象
     */
    private void addTemplateTableSlotValues(Map<String, List<String>> values, PayloadObject table) {
        if (table == null) {
            return;
        }
        PayloadArray headers = nullToArray(table.array("headers"));
        PayloadArray rows = nullToArray(table.array("rows"));
        for (int i = 0; i < headers.size(); i++) {
            String header = ContentPayloads.valueOrEmpty(headers.get(i));
            addTemplateSlotValue(values, "label", header);
            addTemplateSlotValue(values, "item_title", header);
        }
        for (int i = 0; i < rows.size(); i++) {
            PayloadArray row = rows.array(i);
            if (row == null) {
                continue;
            }
            List<String> cells = new ArrayList<>();
            for (int j = 0; j < row.size(); j++) {
                String cell = ContentPayloads.valueOrEmpty(row.get(j));
                if (!cell.isBlank()) {
                    cells.add(cell);
                    addTemplateSlotValue(values, "value", cell);
                }
            }
            if (!cells.isEmpty()) {
                String line = String.join(" / ", cells);
                addTemplateSlotValue(values, "paragraph", line);
                addTemplateSlotValue(values, "list_item", line);
            }
        }
    }

    /**
     * 追加卡片类模板槽位值。
     *
     * @param values 聚合值
     * @param cards  卡片数组
     */
    private void addTemplateCardSlotValues(Map<String, List<String>> values, PayloadArray cards) {
        if (cards == null) {
            return;
        }
        for (int i = 0; i < cards.size(); i++) {
            PayloadObject card = cards.object(i);
            if (card == null) {
                continue;
            }
            String title = ContentPayloads.valueOrEmpty(card.get("title"));
            String body = ContentPayloads.valueOrEmpty(card.get("body"));
            addTemplateSlotValue(values, "title", title);
            addTemplateSlotValue(values, "item_title", title);
            addTemplateSlotValue(values, "label", title);
            addTemplateSlotValue(values, "paragraph", body);
            addTemplateSlotValue(values, "item_desc", body);
            addTemplateSlotValue(values, "list_item", firstNotBlank(title, body));
        }
    }

    /**
     * 追加模板槽位值。
     *
     * @param values 聚合值
     * @param kind   槽位类型
     * @param value  槽位值
     */
    private void addTemplateSlotValue(Map<String, List<String>> values, String kind, Object value) {
        String key = normalizeTemplateSlotKind(kind);
        String text = ContentPayloads.valueOrEmpty(value).strip();
        if (key.isBlank() || text.isBlank()) {
            return;
        }
        values.computeIfAbsent(key, ignored -> new ArrayList<>()).add(text);
    }

    /**
     * 按槽位类型读取填充值。
     *
     * @param valuesByKind 聚合值
     * @param kind         槽位类型
     * @return 填充值列表
     */
    private List<String> templateSlotValuesForKind(Map<String, List<String>> valuesByKind, String kind) {
        if (valuesByKind == null) {
            return List.of();
        }
        List<String> values = valuesByKind.get(normalizeTemplateSlotKind(kind));
        return values == null ? List.of() : values;
    }

    /**
     * 根据槽位 key 推断兜底填充值。
     *
     * @param valuesByKind 聚合值
     * @param slotKey      槽位 key
     * @return 兜底填充值
     */
    private String templateFallbackSlotValue(Map<String, List<String>> valuesByKind, String slotKey) {
        String key = normalizeTemplateSlotKind(slotKey);
        List<String> values = templateSlotValuesForKind(valuesByKind, key);
        if (!values.isEmpty()) {
            return values.get(0);
        }
        for (String candidate : List.of("paragraph", "quote", "key_point", "text", "title", "label", "value", "list_item")) {
            values = templateSlotValuesForKind(valuesByKind, candidate);
            if (!values.isEmpty()) {
                return values.get(0);
            }
        }
        return "";
    }

    /**
     * 归一化模板组件类型。
     *
     * @param value 原始类型
     * @return 组件类型
     */
    private String normalizeTemplateComponentType(Object value) {
        return ContentPayloads.valueOrEmpty(value).strip().toLowerCase(Locale.ROOT).replace("-", "_");
    }

    /**
     * 归一化模板组件名称。
     *
     * @param value 原始名称
     * @return 组件名称
     */
    private String normalizeTemplateComponentName(Object value) {
        return ContentPayloads.valueOrEmpty(value).strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    /**
     * 归一化模板槽位类型。
     *
     * @param value 原始槽位类型
     * @return 槽位类型
     */
    private String normalizeTemplateSlotKind(Object value) {
        String text = ContentPayloads.valueOrEmpty(value).strip().toLowerCase(Locale.ROOT).replace("-", "_");
        if (text.contains("section_title")) {
            return "section_title";
        }
        if (text.contains("item_title")) {
            return "item_title";
        }
        if (text.contains("item_desc") || text.contains("description")) {
            return "item_desc";
        }
        if (text.contains("key_point") || text.contains("highlight")) {
            return "key_point";
        }
        if (text.contains("list_item") || text.contains("bullet")) {
            return "list_item";
        }
        if (text.contains("paragraph") || text.contains("content") || text.contains("body") || text.contains("text")) {
            return "paragraph";
        }
        if (text.contains("quote")) {
            return "quote";
        }
        if (text.contains("title") || text.contains("heading")) {
            return "title";
        }
        if (text.contains("label") || text.contains("tag")) {
            return "label";
        }
        if (text.contains("caption")) {
            return "caption";
        }
        if (text.contains("value") || text.contains("data")) {
            return "value";
        }
        return text;
    }

    /**
     * 根据结构组件类型生成语义块标记。
     *
     * @param component 结构组件
     * @return data-template-block 值
     */
    private String templateBlockForStructuredComponent(PayloadObject component) {
        String type = normalizeComponentType(ContentPayloads.valueOrEmpty(component == null ? "" : component.get("component_type")));
        if ("table".equals(type)) {
            return "table";
        }
        if ("cards".equals(type)) {
            return "cards";
        }
        return "quote";
    }

    /**
     * 转义模板槽位文本。
     *
     * @param value 原始值
     * @return HTML 文本安全值
     */
    private String htmlSlotTextEscape(Object value) {
        return ContentPayloads.valueOrEmpty(value)
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    /**
     * 读取结构化引用组件正文。
     *
     * @param component 组件对象
     * @return 引用正文
     */
    private String structuredQuoteText(PayloadObject component) {
        return ContentPayloads.valueOrEmpty(component == null ? "" : firstNotBlank(component.get("quote"), component.get("body"), component.get("content")));
    }

    /**
     * 渲染结构化表格。
     *
     * @param table 表格对象
     * @param attrs 附加属性
     * @return HTML 表格
     */
    private String renderStructuredTable(PayloadObject table, String attrs) {
        if (table == null) {
            return "";
        }
        PayloadArray headers = nullToArray(table.array("headers"));
        PayloadArray rows = nullToArray(table.array("rows"));
        if (headers.isEmpty() || rows.isEmpty()) {
            return "";
        }
        List<String> headerHtml = new ArrayList<>();
        for (int i = 0; i < headers.size(); i++) {
            headerHtml.add("<th>" + htmlEscape(headers.get(i)) + "</th>");
        }
        List<String> rowHtml = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            PayloadArray row = rows.array(i);
            if (row == null) {
                continue;
            }
            List<String> cells = new ArrayList<>();
            for (int j = 0; j < headers.size(); j++) {
                cells.add("<td>" + htmlEscape(j < row.size() ? row.get(j) : "") + "</td>");
            }
            rowHtml.add("<tr>" + String.join("", cells) + "</tr>");
        }
        return "<table data-template-block=\"table\" " + attrs + "><thead><tr>" + String.join("", headerHtml) + "</tr></thead><tbody>" + String.join("", rowHtml) + "</tbody></table>";
    }

    /**
     * 渲染结构化卡片组。
     *
     * @param cards 卡片数组
     * @param attrs 附加属性
     * @return HTML 卡片组
     */
    private String renderStructuredCards(PayloadArray cards, String attrs) {
        if (cards == null || cards.isEmpty()) {
            return "";
        }
        List<String> items = new ArrayList<>();
        for (int i = 0; i < cards.size(); i++) {
            PayloadObject card = cards.object(i);
            if (card == null) {
                continue;
            }
            String title = ContentPayloads.valueOrEmpty(card.get("title"));
            String body = ContentPayloads.valueOrEmpty(card.get("body"));
            String titleHtml = title.isBlank() ? "" : "<h3>" + htmlEscape(title) + "</h3>";
            String bodyHtml = body.isBlank() ? "" : "<p>" + htmlEscape(body) + "</p>";
            if (!titleHtml.isBlank() || !bodyHtml.isBlank()) {
                items.add("<article>" + titleHtml + bodyHtml + "</article>");
            }
        }
        return items.isEmpty() ? "" : "<section data-template-block=\"cards\" " + attrs + ">" + String.join("", items) + "</section>";
    }

    /**
     * 渲染正文配图待生成占位。
     *
     * @param image   图片槽位
     * @param section 所属小节
     * @return HTML 占位块
     */
    private String renderInlineImageSlot(PayloadObject image, PayloadObject section) {
        String imageId = htmlEscape(image.get("image_id"));
        String planSectionId = ContentPayloads.valueOrEmpty(firstNotBlank(image.get("plan_section_id"), section == null ? "" : section.get("plan_section_id")));
        int planSectionIndex = intValue(firstNotBlank(image.get("plan_section_index"), section == null ? "" : section.get("plan_section_index")), 0);
        String alt = htmlEscape(firstNotBlank(image.get("alt"), image.get("caption"), "正文配图"));
        String caption = htmlEscape(image.get("caption"));
        String prompt = htmlEscape(image.get("prompt"));
        String promptBrief = clipText(ContentPayloads.valueOrEmpty(image.get("prompt")), 80);
        String subline = htmlEscape("正在生成：" + firstNotBlank(image.get("caption"), image.get("role"), image.get("alt"), promptBrief, "正文配图"));
        List<String> attrs = new ArrayList<>();
        attrs.add("data-template-block=\"image\"");
        attrs.add("data-ww-source=\"template-asset\"");
        attrs.add("data-ai-inline-image-slot=\"1\"");
        attrs.add("data-image-status=\"generating\"");
        attrs.add("data-image-id=\"" + imageId + "\"");
        if (!planSectionId.isBlank()) {
            attrs.add("data-plan-section-id=\"" + htmlEscape(planSectionId) + "\"");
        }
        if (planSectionIndex > 0) {
            attrs.add("data-plan-section-index=\"" + planSectionIndex + "\"");
        }
        attrs.add("data-plan-anchor-role=\"image\"");
        attrs.add("data-plan-anchor-id=\"" + htmlEscape(inlineImagePlanAnchorId(image, planSectionId, planSectionIndex)) + "\"");
        attrs.add("data-image-alt=\"" + alt + "\"");
        attrs.add("data-image-caption=\"" + caption + "\"");
        attrs.add("data-image-prompt=\"" + prompt + "\"");
        return "<p " + String.join(" ", attrs)
                + " style=\"margin:18px 0;padding:18px;border:1px dashed #d7e4ff;border-radius:12px;background:#f7faff;text-align:center;color:#334155;line-height:1.7;\">"
                + "<span class=\"ai-inline-image-spinner\" aria-hidden=\"true\" style=\"display:block;width:28px;height:28px;margin:0 auto 8px;border:3px solid rgba(37,99,235,.18);border-top-color:#2563eb;border-radius:999px;animation:pipInlineImageSpin .9s linear infinite;\"></span>"
                + "<strong style=\"display:block;color:#2563eb;font-size:15px;\">配图生成中</strong>"
                + "<span style=\"display:block;margin-top:4px;font-size:13px;color:#64748b;\">" + subline + "</span>"
                + "</p>";
    }

    /**
     * 构造正文配图规划锚点 ID。
     *
     * @param image            图片槽位
     * @param planSectionId    小节锚点 ID
     * @param planSectionIndex 小节序号
     * @return 图片锚点 ID
     */
    private String inlineImagePlanAnchorId(PayloadObject image, String planSectionId, int planSectionIndex) {
        String imageId = safeImageId(ContentPayloads.valueOrEmpty(image == null ? "" : image.get("image_id")), 1);
        String sectionId = ContentPayloads.blankDefault(planSectionId, "section");
        if (planSectionIndex > 0) {
            return "image-" + String.format("%02d", planSectionIndex) + "-" + sectionId + "-" + imageId;
        }
        return "image-" + sectionId + "-" + imageId;
    }

    /**
     * 追加普通段落。
     *
     * @param parts      HTML 片段列表
     * @param paragraphs 段落数组
     * @param firstAttrs 第一段附加属性
     */
    private void appendParagraphs(List<String> parts, PayloadArray paragraphs, String firstAttrs) {
        if (paragraphs == null) {
            return;
        }
        for (int i = 0; i < paragraphs.size(); i++) {
            String paragraph = ContentPayloads.valueOrEmpty(paragraphs.get(i));
            if (!paragraph.isBlank()) {
                String attrs = i == 0 && !ContentPayloads.valueOrEmpty(firstAttrs).isBlank() ? " " + firstAttrs : "";
                parts.add("<p" + attrs + ">" + htmlEscape(paragraph) + "</p>");
            }
        }
    }

    /**
     * 读取候选值为 JSON 数组。
     *
     * @param primary  首选值
     * @param fallbacks 兜底候选值
     * @return JSON 数组
     */
    private PayloadArray toArray(Object primary, Object... fallbacks) {
        Object value = hasArrayCandidateValue(primary) ? primary : null;
        if (value == null && fallbacks != null) {
            for (Object fallback : fallbacks) {
                if (hasArrayCandidateValue(fallback)) {
                    value = fallback;
                    break;
                }
            }
        }
        PayloadArray result = new PayloadArray();
        if (value instanceof PayloadArray array) {
            return array;
        }
        if (value instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                result.add(item);
            }
            return result;
        }
        String text = ContentPayloads.valueOrEmpty(value);
        if (!text.isBlank()) {
            for (String line : text.split("\\R+")) {
                String item = line.strip();
                if (!item.isBlank()) {
                    result.add(item);
                }
            }
        }
        return result;
    }

    /**
     * 判断对象是否适合作为数组归一化来源。
     *
     * @param value 候选值
     * @return 存在有效内容时返回 true
     */
    private boolean hasArrayCandidateValue(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof PayloadArray array) {
            return !array.isEmpty();
        }
        if (value instanceof Iterable<?> iterable) {
            return iterable.iterator().hasNext();
        }
        return !ContentPayloads.valueOrEmpty(value).isBlank();
    }

    /**
     * 构造结尾段落兜底数组。
     *
     * @param contentPlan 内容规划
     * @return 结尾段落数组
     */
    private PayloadArray ctaFallback(PayloadObject contentPlan) {
        PayloadArray fallback = new PayloadArray();
        String ctaGoal = contentPlan == null ? "" : ContentPayloads.valueOrEmpty(contentPlan.get("cta_goal"));
        if (!ctaGoal.isBlank()) {
            fallback.add(ctaGoal);
        }
        return fallback;
    }

    /**
     * 收集已规划的结构组件 ID。
     *
     * @param contentPlan 内容规划
     * @return 组件 ID 列表
     */
    private List<String> plannedComponentIds(PayloadObject contentPlan) {
        List<String> ids = new ArrayList<>();
        PayloadObject componentPlan = normalizedComponentPlanForSlotLookup(contentPlan);
        if (componentPlan == null || !Boolean.TRUE.equals(componentPlan.booleanObject("enabled"))) {
            return ids;
        }
        PayloadArray items = nullToArray(componentPlan.array("items"));
        for (int i = 0; i < items.size(); i++) {
            PayloadObject item = items.object(i);
            String id = safePlanAnchorId(item == null ? "" : item.get("component_id"));
            if (!id.isBlank()) {
                ids.add(id);
            }
        }
        return ids;
    }

    /**
     * 收集指定规划槽位中的结构组件 ID。
     *
     * @param plannedSlots 规划槽位数组
     * @return 组件 ID 列表
     */
    private List<String> plannedComponentIdsFromSlots(PayloadArray plannedSlots) {
        List<String> ids = new ArrayList<>();
        PayloadArray slots = nullToArray(plannedSlots);
        for (int i = 0; i < slots.size(); i++) {
            PayloadObject item = slots.object(i);
            String id = safePlanAnchorId(item == null ? "" : item.get("component_id"));
            if (!id.isBlank()) {
                ids.add(id);
            }
        }
        return ids;
    }

    /**
     * 收集结构化正文已经填充的组件 ID。
     *
     * @param sections 小节数组
     * @return 组件 ID 列表
     */
    private List<String> renderedComponentIds(PayloadArray sections) {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < sections.size(); i++) {
            PayloadObject section = sections.object(i);
            PayloadArray components = section == null ? new PayloadArray() : nullToArray(section.array("component_slots"));
            for (int j = 0; j < components.size(); j++) {
                PayloadObject component = components.object(j);
                String id = safePlanAnchorId(component == null ? "" : component.get("component_id"));
                if (!id.isBlank()) {
                    ids.add(id);
                }
            }
        }
        return ids;
    }

    /**
     * 读取指定小节的规划组件槽位。
     *
     * @param contentPlan  内容规划
     * @param planSection  规划小节
     * @param sectionIndex 小节序号
     * @return 组件槽位
     */
    private PayloadArray plannedComponentSlotsForSection(PayloadObject contentPlan, PayloadObject planSection, int sectionIndex) {
        PayloadArray result = new PayloadArray();
        PayloadObject componentPlan = normalizedComponentPlanForSlotLookup(contentPlan);
        if (componentPlan == null || !Boolean.TRUE.equals(componentPlan.booleanObject("enabled"))) {
            return result;
        }
        PayloadArray items = nullToArray(componentPlan.array("items"));
        String planSectionId = planSectionAnchorId(planSection);
        for (int i = 0; i < items.size(); i++) {
            PayloadObject item = items.object(i);
            if (item == null) {
                continue;
            }
            String itemSectionId = planSectionAnchorId(item);
            int itemSectionIndex = intValue(item.get("insert_after_section_index"), 0);
            boolean matchesId = !planSectionId.isBlank() && !itemSectionId.isBlank() && planSectionId.equals(itemSectionId);
            boolean matchesIndex = itemSectionId.isBlank() && itemSectionIndex == sectionIndex;
            if (matchesId || matchesIndex) {
                PayloadObject normalized = new PayloadObject(item);
                normalized.put("plan_section_id", blankDefault(firstNotBlank(planSectionId, itemSectionId), "section_" + String.format("%02d", sectionIndex)));
                normalized.put("after_paragraph_index", positiveInt(firstNotBlank(normalized.get("after_paragraph_index"), normalized.get("insert_after_paragraph_index")), 1));
                result.add(normalized);
            }
        }
        return result;
    }

    /**
     * 读取槽位前归一化结构组件规划，兼容模型返回的字段别名和布尔写法。
     *
     * @param contentPlan 内容规划
     * @return 规范结构组件规划
     */
    private PayloadObject normalizedComponentPlanForSlotLookup(PayloadObject contentPlan) {
        PayloadArray sections = nullToArray(contentPlan == null ? null : contentPlan.array("sections"));
        return normalizeComponentPlan(contentPlan == null ? null : contentPlan.get("component_plan"), sections, new PayloadObject());
    }

    /**
     * 匹配结构化模型返回的组件和规划组件。
     *
     * @param rawSlot       原始组件
     * @param plannedSlots  规划组件
     * @param usedIds       已使用组件 ID
     * @param fallbackIndex 默认序号
     * @return 匹配的规划组件
     */
    private PayloadObject matchPlannedComponentSlot(PayloadObject rawSlot, PayloadArray plannedSlots, List<String> usedIds, int fallbackIndex) {
        String requestedId = requestedComponentId(rawSlot);
        if (!requestedId.isBlank()) {
            for (int i = 0; i < plannedSlots.size(); i++) {
                PayloadObject planned = plannedSlots.object(i);
                String planId = safePlanAnchorId(planned == null ? "" : planned.get("component_id"));
                if (requestedId.equals(planId) && !usedIds.contains(planId)) {
                    return planned;
                }
            }
        }
        String requestedTypeText = ContentPayloads.valueOrEmpty(rawSlot == null ? "" : firstNotBlank(rawSlot.get("component_type"), rawSlot.get("semantic_type"), rawSlot.get("element_type"), rawSlot.get("type")));
        String requestedType = requestedTypeText.isBlank() ? "" : normalizeComponentType(requestedTypeText);
        if (!requestedType.isBlank()) {
            for (int i = 0; i < plannedSlots.size(); i++) {
                PayloadObject planned = plannedSlots.object(i);
                String planId = safePlanAnchorId(planned == null ? "" : planned.get("component_id"));
                String planType = normalizeComponentType(planned == null ? "" : ContentPayloads.valueOrEmpty(planned.get("component_type")));
                if (!usedIds.contains(planId) && requestedType.equals(planType)) {
                    return planned;
                }
            }
        }
        if (fallbackIndex >= 0 && fallbackIndex < plannedSlots.size()) {
            PayloadObject planned = plannedSlots.object(fallbackIndex);
            String planId = safePlanAnchorId(planned == null ? "" : planned.get("component_id"));
            if (!usedIds.contains(planId)) {
                return planned;
            }
        }
        for (int i = 0; i < plannedSlots.size(); i++) {
            PayloadObject planned = plannedSlots.object(i);
            String planId = safePlanAnchorId(planned == null ? "" : planned.get("component_id"));
            if (!usedIds.contains(planId)) {
                return planned;
            }
        }
        return new PayloadObject();
    }

    /**
     * 读取模型返回组件声明的组件 ID。
     *
     * @param rawSlot 原始组件槽位
     * @return 组件 ID
     */
    private String requestedComponentId(PayloadObject rawSlot) {
        return safePlanAnchorId(rawSlot == null ? "" : firstNotBlank(rawSlot.get("component_id"), rawSlot.get("id"), rawSlot.get("slot_id")));
    }

    /**
     * 归一化结构化表格。
     *
     * @param table 表格对象
     * @return 表格对象；缺失必要数据时返回 null
     */
    private PayloadObject normalizeStructuredTable(PayloadObject table) {
        if (table == null || table.isEmpty()) {
            return null;
        }
        PayloadArray rawRows = nullToArray(table.array("rows"));
        if (isStructuredCompareTable(table, rawRows)) {
            return normalizeStructuredCompareTable(table, rawRows);
        }
        PayloadArray headers = normalizeTextArray(toArray(table.get("headers")), new PayloadArray(), 4, 40);
        PayloadArray rows = new PayloadArray();
        for (int i = 0; i < rawRows.size() && rows.size() < 6; i++) {
            Object rawItem = rawRows.get(i);
            PayloadArray row = new PayloadArray();
            if (rawItem instanceof PayloadArray rawRow) {
                for (int j = 0; j < headers.size(); j++) {
                    row.add(clipText(j < rawRow.size() ? ContentPayloads.valueOrEmpty(rawRow.get(j)) : "", 120));
                }
            } else if (rawItem instanceof PayloadObject rawRow) {
                for (int j = 0; j < headers.size(); j++) {
                    String header = ContentPayloads.valueOrEmpty(headers.get(j));
                    row.add(clipText(firstNotBlank(rawRow.get(header), rawRow.get("col" + (j + 1)), rawRow.get("column" + (j + 1))), 120));
                }
            }
            if (structuredRowHasText(row)) {
                rows.add(row);
            }
        }
        if (headers.isEmpty() || rows.isEmpty()) {
            return null;
        }
        PayloadObject result = new PayloadObject();
        result.put("headers", headers);
        result.put("rows", rows);
        return result;
    }

    /**
     * 判断结构化表格是否为左右对比表格。
     *
     * @param table   表格对象
     * @param rawRows 原始行数组
     * @return 属于左右对比表格时返回 true
     */
    private boolean isStructuredCompareTable(PayloadObject table, PayloadArray rawRows) {
        if (!ContentPayloads.valueOrEmpty(table.get("left_title")).isBlank() || !ContentPayloads.valueOrEmpty(table.get("right_title")).isBlank()) {
            return true;
        }
        for (int i = 0; i < rawRows.size(); i++) {
            Object rawItem = rawRows.get(i);
            if (rawItem instanceof PayloadObject row && (
                    row.containsKey("left") || row.containsKey("right")
                            || row.containsKey("before") || row.containsKey("after")
                            || row.containsKey("old") || row.containsKey("new"))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 归一化左右对比结构化表格。
     *
     * @param table   表格对象
     * @param rawRows 原始行数组
     * @return 表格对象；缺失有效对比行时返回 null
     */
    private PayloadObject normalizeStructuredCompareTable(PayloadObject table, PayloadArray rawRows) {
        PayloadArray headers = PayloadArray.of(
                clipText(blankDefault(table.get("left_title"), "左侧"), 20),
                clipText(blankDefault(table.get("right_title"), "右侧"), 20)
        );
        PayloadArray rows = new PayloadArray();
        for (int i = 0; i < rawRows.size() && rows.size() < 6; i++) {
            Object rawItem = rawRows.get(i);
            PayloadArray row = new PayloadArray();
            if (rawItem instanceof PayloadObject rawRow) {
                row.add(clipText(firstNotBlank(rawRow.get("left"), rawRow.get("before"), rawRow.get("old"), rawRow.get("from")), 120));
                row.add(clipText(firstNotBlank(rawRow.get("right"), rawRow.get("after"), rawRow.get("new"), rawRow.get("to")), 120));
            } else if (rawItem instanceof PayloadArray rawRow) {
                row.add(clipText(rawRow.isEmpty() ? "" : ContentPayloads.valueOrEmpty(rawRow.get(0)), 120));
                row.add(clipText(rawRow.size() < 2 ? "" : ContentPayloads.valueOrEmpty(rawRow.get(1)), 120));
            }
            if (structuredRowHasText(row)) {
                rows.add(row);
            }
        }
        if (rows.isEmpty()) {
            return null;
        }
        PayloadObject result = new PayloadObject();
        result.put("headers", headers);
        result.put("rows", rows);
        return result;
    }

    /**
     * 判断结构化表格行是否包含有效文本。
     *
     * @param row 表格行
     * @return 存在有效单元格文本时返回 true
     */
    private boolean structuredRowHasText(PayloadArray row) {
        for (int i = 0; i < row.size(); i++) {
            if (!ContentPayloads.valueOrEmpty(row.get(i)).isBlank()) {
                return true;
            }
        }
        return false;
    }

    /**
     * 归一化结构化卡片。
     *
     * @param rawCards 原始卡片数组
     * @return 卡片数组
     */
    private PayloadArray normalizeStructuredCards(PayloadArray rawCards) {
        PayloadArray cards = new PayloadArray();
        for (int i = 0; i < rawCards.size() && cards.size() < 4; i++) {
            Object item = rawCards.get(i);
            PayloadObject card = new PayloadObject();
            if (item instanceof PayloadObject object) {
                card.put("title", clipText(firstNotBlank(object.get("title"), object.get("heading")), 36));
                card.put("body", clipText(firstNotBlank(object.get("body"), object.get("content"), object.get("text")), 220));
            } else {
                card.put("title", "");
                card.put("body", clipText(ContentPayloads.valueOrEmpty(item), 220));
            }
            if (!ContentPayloads.valueOrEmpty(card.get("title")).isBlank() || !ContentPayloads.valueOrEmpty(card.get("body")).isBlank()) {
                cards.add(card);
            }
        }
        return cards;
    }

    /**
     * 读取指定小节的规划图片槽位。
     *
     * @param contentPlan  内容规划
     * @param planSection  规划小节
     * @param sectionIndex 小节序号
     * @return 图片槽位
     */
    private PayloadArray plannedImageSlotsForSection(PayloadObject contentPlan, PayloadObject planSection, int sectionIndex) {
        PayloadArray result = new PayloadArray();
        PayloadObject visualPlan = normalizedVisualPlanForSlotLookup(contentPlan);
        if (visualPlan == null || !Boolean.TRUE.equals(visualPlan.booleanObject("enabled"))) {
            return result;
        }
        PayloadArray images = nullToArray(visualPlan.array("images"));
        String planSectionId = planSectionAnchorId(planSection);
        for (int i = 0; i < images.size(); i++) {
            PayloadObject image = images.object(i);
            if (image == null) {
                continue;
            }
            String imageSectionId = planSectionAnchorId(image);
            int imageSectionIndex = intValue(image.get("insert_after_section_index"), 0);
            boolean matchesId = !planSectionId.isBlank() && !imageSectionId.isBlank() && planSectionId.equals(imageSectionId);
            boolean matchesIndex = imageSectionId.isBlank() && imageSectionIndex == sectionIndex;
            if (matchesId || matchesIndex) {
                PayloadObject normalized = new PayloadObject(image);
                normalized.put("plan_section_id", blankDefault(firstNotBlank(planSectionId, imageSectionId), "section_" + String.format("%02d", sectionIndex)));
                normalized.put("after_paragraph_index", positiveInt(firstNotBlank(normalized.get("after_paragraph_index"), normalized.get("insert_after_paragraph_index")), 1));
                result.add(normalized);
            }
        }
        return result;
    }

    /**
     * 读取槽位前归一化正文配图规划，兼容模型返回的字段别名和布尔写法。
     *
     * @param contentPlan 内容规划
     * @return 规范正文配图规划
     */
    private PayloadObject normalizedVisualPlanForSlotLookup(PayloadObject contentPlan) {
        PayloadArray sections = nullToArray(contentPlan == null ? null : contentPlan.array("sections"));
        return normalizeVisualPlan(contentPlan == null ? null : contentPlan.get("visual_plan"), sections, new PayloadObject());
    }

    /**
     * 查找模型返回的图片槽位。
     *
     * @param rawSlots 原始图片槽位
     * @param imageId  图片 ID
     * @param index    默认序号
     * @return 图片槽位
     */
    private PayloadObject findRawImageSlot(PayloadArray rawSlots, String imageId, int index) {
        for (int i = 0; i < rawSlots.size(); i++) {
            PayloadObject raw = rawSlots.object(i);
            if (raw != null && imageId.equals(ContentPayloads.valueOrEmpty(firstNotBlank(raw.get("image_id"), raw.get("id"), raw.get("slot_id"))))) {
                return raw;
            }
        }
        return index >= 0 && index < rawSlots.size() && rawSlots.object(index) != null ? rawSlots.object(index) : new PayloadObject();
    }

    /**
     * 构造组件定位属性。
     *
     * @param component 组件对象
     * @param section   所属小节
     * @return HTML 属性文本
     */
    private String componentAnchorAttrs(PayloadObject component, PayloadObject section) {
        Map<String, String> attrs = componentAnchorAttributeMap(component, section);
        List<String> fragments = new ArrayList<>();
        for (Map.Entry<String, String> entry : attrs.entrySet()) {
            if (!ContentPayloads.valueOrEmpty(entry.getValue()).isBlank()) {
                fragments.add(entry.getKey() + "=\"" + htmlEscape(entry.getValue()) + "\"");
            }
        }
        return String.join(" ", fragments);
    }

    /**
     * 构造组件定位属性映射。
     *
     * @param component 组件对象
     * @param section   所属小节
     * @return HTML 属性映射
     */
    private Map<String, String> componentAnchorAttributeMap(PayloadObject component, PayloadObject section) {
        PayloadObject safeComponent = component == null ? new PayloadObject() : component;
        PayloadObject safeSection = section == null ? new PayloadObject() : section;
        String planSectionId = safePlanAnchorId(firstNotBlank(safeComponent.get("plan_section_id"), safeSection.get("plan_section_id")));
        int planSectionIndex = intValue(firstNotBlank(safeComponent.get("plan_section_index"), safeSection.get("plan_section_index")), 0);
        String componentId = safePlanAnchorId(safeComponent.get("component_id"));
        String componentType = normalizeComponentType(ContentPayloads.valueOrEmpty(safeComponent.get("component_type")));
        Map<String, String> result = new LinkedHashMap<>();
        if (!planSectionId.isBlank()) {
            result.put("data-plan-section-id", planSectionId);
        }
        if (planSectionIndex > 0) {
            result.put("data-plan-section-index", String.valueOf(planSectionIndex));
        }
        result.put("data-plan-anchor-role", "component");
        if (!componentId.isBlank()) {
            result.put("data-plan-component-id", componentId);
        }
        result.put("data-plan-component-type", componentType);
        if (!planSectionId.isBlank() && planSectionIndex > 0 && !componentId.isBlank()) {
            result.put("data-plan-anchor-id", "component-" + String.format("%02d", planSectionIndex) + "-" + planSectionId + "-" + componentId);
        }
        return result;
    }

    /**
     * 转义 HTML 文本。
     *
     * @param value 原始值
     * @return 转义后的文本
     */
    private String htmlEscape(Object value) {
        return HtmlUtils.htmlEscape(ContentPayloads.valueOrEmpty(value));
    }

    /**
     * 判断是否启用深度模板规划。
     *
     * @param payload       生成负载
     * @param contentFormat 正文格式
     * @return 启用时返回 true
     */
    private boolean useDeepTemplatePlanning(PayloadObject payload, String contentFormat) {
        Boolean explicit = payloadBooleanFlag(payload, "deep_template_planning");
        if (explicit != null) {
            return explicit;
        }
        return "html".equals(contentFormat);
    }

    /**
     * 判断是否启用结构化槽位正文。
     *
     * @param payload       生成负载
     * @param contentFormat 正文格式
     * @return 启用时返回 true
     */
    private boolean useStructuredSlotContent(PayloadObject payload, String contentFormat) {
        Boolean explicit = payloadBooleanFlag(payload, "structured_slot_content");
        if (explicit != null) {
            return explicit;
        }
        return "html".equals(contentFormat) && useDeepTemplatePlanning(payload, contentFormat);
    }

    /**
     * 解析请求布尔开关。
     *
     * @param payload 生成负载
     * @param key     字段名
     * @return 布尔值；未传或无法识别时返回 null
     */
    private Boolean payloadBooleanFlag(PayloadObject payload, String key) {
        if (payload == null || !payload.containsKey(key)) {
            return null;
        }
        String text = ContentPayloads.text(payload.get(key)).toLowerCase();
        if (text.isBlank()) {
            return null;
        }
        if (List.of("1", "true", "yes", "on").contains(text)) {
            return true;
        }
        if (List.of("0", "false", "no", "off").contains(text)) {
            return false;
        }
        return null;
    }

    /**
     * 归一化 HTML 正文规划，确保写作阶段读取到稳定字段。
     *
     * @param parsed     模型规划结果
     * @param sourceType 来源类型
     * @param payload    生成负载
     * @param fallback   兜底规划
     * @return 归一化后的内容规划
     */
    private PayloadObject normalizeHtmlSlotPlan(PayloadObject parsed, PlatformAccountShellDTO account, String sourceType, PayloadObject payload, PayloadObject fallback) {
        if (parsed == null || parsed.isEmpty()) {
            return fallback;
        }
        PayloadObject normalizedParsed = moveOpeningLikeFirstSectionToLead(parsed);
        PayloadObject base = fallback == null ? fallbackContentPlan(account, sourceType, payload) : new PayloadObject(fallback);
        PayloadObject fallbackStrategy = fallbackWriterStrategy(sourceType, payload);
        PayloadObject accountContract = objectValue(normalizedParsed, "account_contract");
        PayloadObject articleBrief = objectValue(normalizedParsed, "article_brief");
        PayloadObject evidenceContract = objectValue(normalizedParsed, "evidence_contract");
        PayloadObject visualContract = objectValue(normalizedParsed, "visual_contract");
        PayloadObject coverageCheck = objectValue(normalizedParsed, "coverage_check");
        PayloadObject personaMoves = objectValue(accountContract, "persona_moves");
        PayloadArray rawSections = firstArray(normalizedParsed.array("sections"), normalizedParsed.array("section_plan"), articleBrief.array("section_plan"));
        PayloadArray sections = normalizePlanSections(
                rawSections,
                base.array("sections"),
                wordCountBudget(payload.get("word_count_range"), estimatedPlanSectionCount(rawSections, base.array("sections")))
        );
        PayloadObject wordCountBudget = wordCountBudget(payload.get("word_count_range"), sections.size());
        sections = normalizePlanSections(rawSections, base.array("sections"), wordCountBudget);

        base.put("source_type", sourceType);
        base.put("title", blankDefault(firstNotBlank(normalizedParsed.get("title"), articleBrief.get("title"), base.get("title")), seedTitle(sourceType, payload)));
        base.put("word_count_range", blankDefault(firstNotBlank(normalizedParsed.get("word_count_range"), base.get("word_count_range")), DEFAULT_WORD_COUNT_RANGE));
        base.put("account_contract", accountContract);
        base.put("article_brief", articleBrief);
        base.put("evidence_contract", evidenceContract);
        base.put("fact_contract", evidenceContract);
        base.put("writer_role", blankDefault(firstNotBlank(articleBrief.get("writer_role"), normalizedParsed.get("writer_role"), base.get("writer_role")), ContentPayloads.valueOrEmpty(fallbackStrategy.get("writer_role"))));
        base.put("account_execution", blankDefault(accountExecutionFromContract(accountContract), firstNotBlank(normalizedParsed.get("account_execution"), base.get("account_execution"), accountExecutionPlanBrief(account, payload))));
        base.put("persona_execution", blankDefault(personaExecutionFromMoves(personaMoves), firstNotBlank(normalizedParsed.get("persona_execution"), base.get("persona_execution"))));
        base.put("core_thesis", blankDefault(firstNotBlank(normalizedParsed.get("core_thesis"), articleBrief.get("core_thesis"), base.get("core_thesis")), seedTitle(sourceType, payload)));
        base.put("reader_payoff", blankDefault(firstNotBlank(normalizedParsed.get("reader_payoff"), articleBrief.get("reader_payoff"), base.get("reader_payoff")), readerPayoff(sourceType)));
        base.put("source_use", blankDefault(firstNotBlank(normalizedParsed.get("source_use"), articleBrief.get("source_use"), base.get("source_use")), sourceUseRule(sourceType)));
        base.put("content_tension", blankDefault(firstNotBlank(normalizedParsed.get("content_tension"), articleBrief.get("content_tension"), base.get("content_tension")), ContentPayloads.valueOrEmpty(fallbackStrategy.get("content_tension"))));
        base.put("writer_decision_space", blankDefault(firstNotBlank(normalizedParsed.get("writer_decision_space"), articleBrief.get("writer_decision_space"), base.get("writer_decision_space")), "可以在素材边界内重写开头、调整段落标题和详略，但不能新增素材没有的事实。"));
        base.put("component_principle", blankDefault(firstNotBlank(visualContract.get("component_principle"), normalizedParsed.get("component_principle"), base.get("component_principle")), ContentPayloads.valueOrEmpty(fallbackStrategy.get("component_principle"))));
        base.put("avoid_pattern", blankDefault(firstNotBlank(normalizedParsed.get("avoid_pattern"), articleBrief.get("avoid_pattern"), base.get("avoid_pattern")), "避免写成资料摘要、平均罗列或模板化总结。"));
        base.put("lead_angle", firstNotBlank(normalizedParsed.get("lead_angle"), articleBrief.get("opening_move"), base.get("lead_angle")));
        base.put("cta_goal", firstNotBlank(normalizedParsed.get("cta_goal"), articleBrief.get("ending_move"), visualContract.get("cta_goal"), base.get("cta_goal")));
        base.put("use_lead_block", truthy(firstNotBlank(visualContract.get("use_lead_block"), normalizedParsed.get("use_lead_block"), base.get("use_lead_block"))));
        base.put("use_cta_block", false);
        base.put("word_count_budget", wordCountBudget);
        base.put("sections", sections);
        base.put("section_count", sections.size());
        base.put("evidence_card", normalizeTextArray(firstArray(normalizedParsed.array("evidence_card"), normalizedParsed.array("fact_card"), evidenceContract.array("evidence_card")), base.array("evidence_card"), 8, 160));
        base.put("fact_card", base.array("evidence_card"));
        base.put("quote_bank", normalizeTextArray(firstArray(normalizedParsed.array("quote_bank"), evidenceContract.array("quote_bank")), new PayloadArray(), 6, 120));
        base.put("do_not_infer", normalizeTextArray(firstArray(normalizedParsed.array("do_not_infer"), evidenceContract.array("do_not_infer")), base.array("do_not_infer"), 8, 160));
        base.put("summary_points", normalizeTextArray(firstArray(visualContract.array("summary_points"), normalizedParsed.array("summary_points")), base.array("summary_points"), 4, 120));
        PayloadArray templateComponentChoices = templateAssetComponentChoices(payload);
        PayloadArray allowedTemplateComponentTypes = allowedTemplateComponentTypes(payload, base);
        base.put("allowed_template_component_types", allowedTemplateComponentTypes);
        base.put("template_component_choices", templateComponentChoices);
        PayloadObject componentPlan = normalizeComponentPlan(firstPlanValue(normalizedParsed.get("component_plan"), visualContract.get("component_plan")), sections, base.object("component_plan"));
        PayloadArray sectionSuggestedComponents = sectionSuggestedComponentItems(rawSections, sections, allowedTemplateComponentTypes);
        if (!Boolean.TRUE.equals(componentPlan.booleanObject("enabled")) && !sectionSuggestedComponents.isEmpty()) {
            PayloadObject suggestedComponentPlan = new PayloadObject();
            suggestedComponentPlan.put("enabled", true);
            suggestedComponentPlan.put("decision_reason", "从正文小节的信息形态建议生成独立结构组件计划。");
            suggestedComponentPlan.put("items", sectionSuggestedComponents);
            componentPlan = normalizeComponentPlan(suggestedComponentPlan, sections, base.object("component_plan"));
        }
        base.put("component_plan", sanitizeTemplateComponentMatches(componentPlan, allowedTemplateComponentTypes, templateComponentChoices));
        base.put("visual_plan", normalizeVisualPlan(firstPlanValue(normalizedParsed.get("visual_plan"), visualContract.get("visual_plan")), sections, base.object("visual_plan")));
        base.put("editor_brief", editorBriefFromPlan(base, visualContract, coverageCheck));
        return base;
    }

    /**
     * 从正文小节的信息形态建议中提取独立结构组件。
     *
     * @param rawSections                   原始小节规划
     * @param sections                      规范小节规划
     * @param allowedTemplateComponentTypes 当前模板允许的组件类型
     * @return 结构组件规划项
     */
    private PayloadArray sectionSuggestedComponentItems(PayloadArray rawSections, PayloadArray sections, PayloadArray allowedTemplateComponentTypes) {
        PayloadArray result = new PayloadArray();
        if (rawSections == null || rawSections.isEmpty() || sections == null || sections.isEmpty()) {
            return result;
        }
        int bodySectionIndex = 0;
        for (int i = 0; i < rawSections.size() && bodySectionIndex < sections.size(); i++) {
            PayloadObject rawSection = rawSections.object(i);
            if (rawSection == null) {
                continue;
            }
            String heading = clipText(firstNotBlank(rawSection.get("heading"), rawSection.get("title"), rawSection.get("label"), rawSection.get("name")), 40);
            String goal = clipText(firstNotBlank(rawSection.get("goal"), rawSection.get("content_need"), rawSection.get("slot_reason"), rawSection.get("summary")), 180);
            if (heading.isBlank() || goal.isBlank()) {
                continue;
            }
            bodySectionIndex++;
            PayloadObject component = sectionSuggestedComponentItem(rawSection, bodySectionIndex, result.size() + 1, allowedTemplateComponentTypes);
            if (component != null) {
                result.add(component);
            }
        }
        return result;
    }

    /**
     * 把单个小节的信息形态建议转成结构组件规划项。
     *
     * @param rawSection                    原始小节规划
     * @param bodySectionIndex              正文小节序号
     * @param componentIndex                组件序号
     * @param allowedTemplateComponentTypes 当前模板允许的组件类型
     * @return 结构组件规划项
     */
    private PayloadObject sectionSuggestedComponentItem(PayloadObject rawSection, int bodySectionIndex, int componentIndex, PayloadArray allowedTemplateComponentTypes) {
        String suggestedElement = normalizeSectionSuggestedElement(firstNotBlank(rawSection.get("suggested_element"), rawSection.get("element"), rawSection.get("block_type")));
        String templateComponentType = ContentPayloads.valueOrEmpty(firstNotBlank(rawSection.get("template_component_type"), rawSection.get("component_type"))).strip();
        String templateComponentName = ContentPayloads.valueOrEmpty(firstNotBlank(rawSection.get("template_component_name"), rawSection.get("component_name"))).strip();
        String componentMatchReason = ContentPayloads.valueOrEmpty(firstNotBlank(rawSection.get("component_match_reason"), rawSection.get("template_component_reason"))).strip();
        if (allowedTemplateComponentTypes != null && !allowedTemplateComponentTypes.isEmpty() && !templateComponentType.isBlank() && !templateComponentTypeAllowed(templateComponentType, allowedTemplateComponentTypes)) {
            templateComponentType = "";
            templateComponentName = "";
            componentMatchReason = "";
        }
        if ("paragraph".equals(suggestedElement) && templateComponentType.isBlank()) {
            return null;
        }
        PayloadObject item = new PayloadObject();
        item.put("component_id", "cmp_" + componentIndex);
        item.put("component_type", normalizeComponentType(suggestedElement));
        item.put("title", clipText(firstNotBlank(rawSection.get("heading"), rawSection.get("title"), rawSection.get("label"), rawSection.get("name")), 60));
        item.put("content_goal", clipText(firstNotBlank(rawSection.get("content_need"), rawSection.get("goal"), rawSection.get("slot_reason")), 180));
        item.put("insert_after_section_index", bodySectionIndex);
        item.put("insert_after_paragraph_index", 1);
        item.put("template_component_type", clipText(templateComponentType, 80));
        item.put("template_component_name", clipText(templateComponentName, 80));
        item.put("component_match_reason", clipText(firstNotBlank(componentMatchReason, rawSection.get("slot_reason")), 180));
        return item;
    }

    /**
     * 归一化小节建议的承载形态。
     *
     * @param value 原始承载形态
     * @return 承载形态
     */
    private String normalizeSectionSuggestedElement(Object value) {
        String element = ContentPayloads.valueOrEmpty(value).strip().toLowerCase(Locale.ROOT).replace("-", "_");
        if ("compare".equals(element) || "comparison".equals(element)) {
            return "table";
        }
        if (List.of("paragraph", "blockquote", "table", "cards").contains(element)) {
            return element;
        }
        return "paragraph";
    }

    /**
     * 将模型误放进正文小节的导语规划前移到开头规划。
     *
     * @param parsed 模型规划结果
     * @return 归一后的规划结果
     */
    private PayloadObject moveOpeningLikeFirstSectionToLead(PayloadObject parsed) {
        if (parsed == null || parsed.isEmpty()) {
            return parsed;
        }
        PayloadObject articleBrief = objectValue(parsed, "article_brief");
        PayloadArray parsedSections = parsed.array("sections");
        PayloadArray parsedSectionPlan = parsed.array("section_plan");
        PayloadArray briefSectionPlan = articleBrief.array("section_plan");
        PayloadArray rawSections = firstArray(parsedSections, parsedSectionPlan, briefSectionPlan);
        if (rawSections.size() < 4) {
            return parsed;
        }
        PayloadObject openingSection = rawSections.object(0);
        if (!looksLikeOpeningPlanSection(openingSection)) {
            return parsed;
        }

        PayloadObject next = new PayloadObject(parsed);
        PayloadArray shiftedSections = shiftedOpeningSections(rawSections);
        if (parsedSections != null && !parsedSections.isEmpty()) {
            next.put("sections", shiftedSections);
        } else if (parsedSectionPlan != null && !parsedSectionPlan.isEmpty()) {
            next.put("section_plan", shiftedSections);
        } else if (briefSectionPlan != null && !briefSectionPlan.isEmpty()) {
            PayloadObject nextArticleBrief = new PayloadObject(articleBrief);
            nextArticleBrief.put("section_plan", shiftedSections);
            next.put("article_brief", nextArticleBrief);
        }
        if (!articleBrief.isEmpty() && briefSectionPlan != null && !briefSectionPlan.isEmpty()) {
            PayloadObject nextArticleBrief = new PayloadObject(articleBrief);
            nextArticleBrief.put("section_plan", shiftedSections);
            next.put("article_brief", nextArticleBrief);
        }

        next.put("lead_angle", mergedOpeningLeadAngle(next, articleBrief, openingSection));
        next.put("opening_section", openingSectionSummary(openingSection));
        next.put("visual_plan", shiftVisualPlanSectionIndexes(parsed.get("visual_plan")));
        next.put("component_plan", shiftComponentPlanSectionIndexes(parsed.get("component_plan")));
        PayloadObject visualContract = parsed.object("visual_contract");
        if (visualContract != null && !visualContract.isEmpty()) {
            PayloadObject nextVisualContract = new PayloadObject(visualContract);
            nextVisualContract.put("visual_plan", shiftVisualPlanSectionIndexes(visualContract.get("visual_plan")));
            nextVisualContract.put("component_plan", shiftComponentPlanSectionIndexes(visualContract.get("component_plan")));
            next.put("visual_contract", nextVisualContract);
        }
        return next;
    }

    /**
     * 判断规划小节是否更像开头导语而不是正文主体。
     *
     * @param section 规划小节
     * @return 属于导语小节时返回 true
     */
    private boolean looksLikeOpeningPlanSection(PayloadObject section) {
        if (section == null || section.isEmpty()) {
            return false;
        }
        String directiveText = (ContentPayloads.valueOrEmpty(section.get("slot_reason")) + " "
                + ContentPayloads.valueOrEmpty(section.get("rhythm_note"))).toLowerCase(Locale.ROOT);
        String bodyText = String.join(" ",
                ContentPayloads.valueOrEmpty(section.get("heading")),
                ContentPayloads.valueOrEmpty(section.get("goal")),
                ContentPayloads.valueOrEmpty(section.get("slot_reason")),
                ContentPayloads.valueOrEmpty(section.get("rhythm_note")),
                ContentPayloads.valueOrEmpty(section.get("evidence_anchor"))).toLowerCase(Locale.ROOT);
        return containsAny(directiveText, "开篇", "开头", "导语", "背景引入", "最小背景", "文章开篇", "作为文章开篇", "直接切入主题")
                && containsAny(bodyText, "交代", "引出", "切入", "背景", "新闻", "事实", "主题");
    }

    /**
     * 移除第一个导语型小节，保留剩余小节顺序。
     *
     * @param rawSections 原始小节
     * @return 移除导语后的数组
     */
    private PayloadArray shiftedOpeningSections(PayloadArray rawSections) {
        PayloadArray result = new PayloadArray();
        if (rawSections == null) {
            return result;
        }
        for (int i = 1; i < rawSections.size(); i++) {
            PayloadObject section = rawSections.object(i);
            if (section != null) {
                result.add(new PayloadObject(section));
            }
        }
        return result;
    }

    /**
     * 合并原有开头取向和被前移的小节目标。
     *
     * @param parsed         当前规划对象
     * @param articleBrief   文章概要
     * @param openingSection 被前移的小节
     * @return 开头取向文本
     */
    private String mergedOpeningLeadAngle(PayloadObject parsed, PayloadObject articleBrief, PayloadObject openingSection) {
        String existingLead = clipText(firstNotBlank(parsed.get("lead_angle"), articleBrief.get("opening_move")), 180);
        String openingGoal = clipText(firstNotBlank(openingSection.get("goal")), 180);
        String openingAnchor = clipText(firstNotBlank(openingSection.get("evidence_anchor")), 180);
        if (!existingLead.isBlank() && !openingGoal.isBlank() && !existingLead.contains(openingGoal)) {
            return clipText(existingLead.replaceAll("[，,。；;\\s]+$", "") + "；开篇覆盖：" + openingGoal, 220);
        }
        if (!existingLead.isBlank()) {
            return existingLead;
        }
        return firstNotBlank(openingGoal, openingAnchor);
    }

    /**
     * 保存被前移导语小节的关键规划信息。
     *
     * @param openingSection 被前移的小节
     * @return 小节摘要
     */
    private PayloadObject openingSectionSummary(PayloadObject openingSection) {
        PayloadObject summary = new PayloadObject();
        if (openingSection == null) {
            return summary;
        }
        for (String key : List.of("heading", "goal", "slot_reason", "evidence_anchor", "rhythm_note", "suggested_element", "template_component_type", "template_component_name", "component_match_reason")) {
            Object value = openingSection.get(key);
            if (value != null) {
                summary.put(key, value);
            }
        }
        return summary;
    }

    /**
     * 前移导语后同步调整正文配图绑定的小节序号。
     *
     * @param rawPlan 原始配图规划
     * @return 调整后的配图规划
     */
    private PayloadObject shiftVisualPlanSectionIndexes(Object rawPlan) {
        return shiftPlanItemSectionIndexes(rawPlan, List.of("images", "image_slots"));
    }

    /**
     * 前移导语后同步调整结构组件绑定的小节序号。
     *
     * @param rawPlan 原始组件规划
     * @return 调整后的组件规划
     */
    private PayloadObject shiftComponentPlanSectionIndexes(Object rawPlan) {
        return shiftPlanItemSectionIndexes(rawPlan, List.of("items", "components", "component_slots", "slots"));
    }

    /**
     * 调整规划项列表中的正文小节序号。
     *
     * @param rawPlan  原始规划
     * @param itemKeys 规划项字段名
     * @return 调整后的规划
     */
    private PayloadObject shiftPlanItemSectionIndexes(Object rawPlan, List<String> itemKeys) {
        if (rawPlan instanceof PayloadArray rawItems) {
            PayloadObject next = new PayloadObject();
            next.put(itemKeys == null || itemKeys.isEmpty() ? "items" : itemKeys.get(0), shiftPlanItemArray(rawItems));
            return next;
        }
        if (!(rawPlan instanceof PayloadObject rawObject) || rawObject.isEmpty()) {
            return rawPlan instanceof PayloadObject object ? object : new PayloadObject();
        }
        PayloadObject next = new PayloadObject(rawObject);
        for (String itemKey : itemKeys) {
            PayloadArray rawItems = rawObject.array(itemKey);
            if (rawItems != null && !rawItems.isEmpty()) {
                next.put(itemKey, shiftPlanItemArray(rawItems));
            }
        }
        return next;
    }

    /**
     * 调整规划项数组中的正文小节序号。
     *
     * @param rawItems 原始规划项
     * @return 调整后的规划项
     */
    private PayloadArray shiftPlanItemArray(PayloadArray rawItems) {
        PayloadArray result = new PayloadArray();
        for (int i = 0; i < rawItems.size(); i++) {
            Object item = rawItems.get(i);
            if (item instanceof PayloadObject object) {
                PayloadObject next = new PayloadObject(object);
                int sectionIndex = positiveInt(firstNotBlank(next.get("insert_after_section_index"), next.get("section_index"), next.get("after_section_index")), 1);
                next.put("insert_after_section_index", Math.max(1, sectionIndex - 1));
                result.add(next);
            } else {
                result.add(item);
            }
        }
        return result;
    }

    /**
     * 估算规划小节数量。
     *
     * @param rawSections      模型小节
     * @param fallbackSections 兜底小节
     * @return 小节数量
     */
    private int estimatedPlanSectionCount(PayloadArray rawSections, PayloadArray fallbackSections) {
        PayloadArray source = rawSections == null || rawSections.isEmpty() ? fallbackSections : rawSections;
        if (source == null || source.isEmpty()) {
            return 1;
        }
        return Math.max(1, Math.min(5, source.size()));
    }

    /**
     * 归一化内容规划小节。
     *
     * @param rawSections      原始小节数组
     * @param fallbackSections 兜底小节数组
     * @param wordCountBudget  字数预算
     * @return 规范小节数组
     */
    private PayloadArray normalizePlanSections(PayloadArray rawSections, PayloadArray fallbackSections, PayloadObject wordCountBudget) {
        PayloadArray source = rawSections == null || rawSections.isEmpty() ? fallbackSections : rawSections;
        PayloadArray result = new PayloadArray();
        int fallbackTarget = wordCountBudget == null ? 300 : intValue(wordCountBudget.get("per_section"), 300);
        if (source != null) {
            for (int i = 0; i < source.size() && result.size() < 5; i++) {
                PayloadObject section = source.object(i);
                if (section == null) {
                    continue;
                }
                PayloadObject normalized = normalizePlanSection(section, result.size() + 1, fallbackTarget);
                if (normalized != null) {
                    result.add(normalized);
                }
            }
        }
        if (result.size() >= 2) {
            return result;
        }
        return fallbackSections == null ? result : fallbackSections;
    }

    /**
     * 归一化单个内容规划小节。
     *
     * @param section        原始小节
     * @param index          小节序号
     * @param fallbackTarget 默认字数
     * @return 规范小节；关键字段缺失时返回 null
     */
    private PayloadObject normalizePlanSection(PayloadObject section, int index, int fallbackTarget) {
        String heading = clipText(firstNotBlank(section.get("heading"), section.get("title"), section.get("label"), section.get("name")), 40);
        String goal = clipText(firstNotBlank(section.get("goal"), section.get("content_need"), section.get("slot_reason"), section.get("summary")), 180);
        if (heading.isBlank() || goal.isBlank()) {
            return null;
        }
        PayloadObject normalized = new PayloadObject();
        normalized.put("plan_section_id", safePlanSectionId(firstNotBlank(section.get("plan_section_id"), section.get("section_id"), section.get("id"), section.get("anchor_id")), index));
        normalized.put("plan_section_index", index);
        normalized.put("heading", heading);
        normalized.put("goal", goal);
        normalized.put("content_need", clipText(firstNotBlank(section.get("content_need"), goal), 180));
        normalized.put("slot_reason", clipText(firstNotBlank(section.get("slot_reason"), goal), 180));
        normalized.put("evidence_anchor", clipText(firstNotBlank(section.get("evidence_anchor"), section.get("evidence"), section.get("anchor"), goal), 180));
        normalized.put("rhythm_note", clipText(firstNotBlank(section.get("rhythm_note"), "按内容复杂度决定段落数量，不写成等长三段式。"), 140));
        normalized.put("suggested_element", blankDefault(firstNotBlank(section.get("suggested_element"), section.get("element"), section.get("block_type")), "paragraph"));
        normalized.put("target_chars", Math.max(180, intValue(section.get("target_chars"), fallbackTarget)));
        return normalized;
    }

    /**
     * 归一化结构组件规划。
     *
     * @param rawPlan      原始结构组件规划
     * @param sections     规划小节
     * @param fallbackPlan 兜底结构组件规划
     * @return 规范结构组件规划
     */
    private PayloadObject normalizeComponentPlan(Object rawValue, PayloadArray sections, PayloadObject fallbackPlan) {
        PayloadObject rawPlan = rawValue instanceof PayloadObject object ? object : new PayloadObject();
        PayloadArray rawItems = rawValue instanceof PayloadArray array
                ? array
                : firstArray(rawPlan.array("items"), rawPlan.array("components"), rawPlan.array("component_slots"), rawPlan.array("slots"));
        if ((rawValue == null || rawPlan.isEmpty()) && rawItems.isEmpty()) {
            return fallbackPlan == null || fallbackPlan.isEmpty() ? disabledComponentPlan("没有规划独立结构组件。") : fallbackPlan;
        }
        PayloadArray items = new PayloadArray();
        boolean explicitlyDisabled = Boolean.FALSE.equals(payloadBoolValue(rawPlan.get("enabled")));
        if (!explicitlyDisabled) {
            for (int i = 0; i < rawItems.size(); i++) {
                PayloadObject item = normalizeComponentItem(rawItems.object(i), items.size() + 1, sections);
                if (item != null) {
                    items.add(item);
                }
            }
        }
        PayloadObject result = new PayloadObject();
        result.put("enabled", !items.isEmpty());
        result.put("count", items.size());
        result.put("decision_reason", clipText(firstNotBlank(rawPlan.get("decision_reason"), rawPlan.get("reason")), 180));
        result.put("items", items);
        result.put("skip_reason", items.isEmpty() ? blankDefault(firstNotBlank(rawPlan.get("skip_reason"), rawPlan.get("decision_reason")), "没有规划独立结构组件。") : "");
        return result;
    }

    /**
     * 清理不属于当前模板的组件匹配元数据。
     *
     * @param componentPlan 组件规划
     * @param allowedTypes  当前模板允许的组件类型
     * @param choices       当前模板可用组件清单
     * @return 清理后的组件规划
     */
    private PayloadObject sanitizeTemplateComponentMatches(PayloadObject componentPlan, PayloadArray allowedTypes, PayloadArray choices) {
        if (componentPlan == null || componentPlan.isEmpty()) {
            return componentPlan;
        }
        PayloadArray sourceItems = nullToArray(componentPlan.array("items"));
        PayloadArray items = new PayloadArray();
        PayloadArray safeAllowedTypes = allowedTypes == null ? new PayloadArray() : allowedTypes;
        PayloadArray safeChoices = choices == null ? new PayloadArray() : choices;
        for (int i = 0; i < sourceItems.size(); i++) {
            PayloadObject item = sourceItems.object(i);
            if (item == null) {
                continue;
            }
            PayloadObject next = new PayloadObject(item);
            String templateComponentType = ContentPayloads.valueOrEmpty(next.get("template_component_type"));
            String templateComponentName = ContentPayloads.valueOrEmpty(next.get("template_component_name"));
            normalizeTemplateComponentMatch(next, templateComponentType, templateComponentName, safeAllowedTypes, safeChoices);
            items.add(next);
        }
        PayloadObject result = new PayloadObject(componentPlan);
        result.put("items", items);
        result.put("count", items.size());
        result.put("enabled", !items.isEmpty());
        if (items.isEmpty()) {
            result.put("skip_reason", blankDefault(result.get("skip_reason"), "没有规划独立结构组件。"));
        }
        return result;
    }

    /**
     * 归一化单个模板组件匹配元数据。
     *
     * @param item                  组件项
     * @param templateComponentType 模板组件类型
     * @param templateComponentName 模板组件名称
     * @param allowedTypes          当前模板允许的组件类型
     * @param choices               当前模板可用组件清单
     */
    private void normalizeTemplateComponentMatch(PayloadObject item, String templateComponentType, String templateComponentName, PayloadArray allowedTypes, PayloadArray choices) {
        boolean hasAllowedTypes = allowedTypes != null && !allowedTypes.isEmpty();
        boolean hasChoices = choices != null && !choices.isEmpty();
        if (templateComponentType.isBlank()) {
            clearTemplateComponentMatch(item);
            return;
        }
        if (hasAllowedTypes && !templateComponentTypeAllowed(templateComponentType, allowedTypes)) {
            clearTemplateComponentMatch(item);
            return;
        }
        if (!hasChoices) {
            if (!hasAllowedTypes) {
                clearTemplateComponentMatch(item);
            }
            return;
        }
        PayloadArray allowedNames = templateComponentNamesForType(templateComponentType, choices);
        if (allowedNames.isEmpty()) {
            clearTemplateComponentMatch(item);
            return;
        }
        if (templateComponentName.isBlank()) {
            if (allowedNames.size() == 1) {
                item.put("template_component_name", allowedNames.string(0));
            }
            return;
        }
        if (!templateComponentNameAllowed(templateComponentName, allowedNames)) {
            clearTemplateComponentMatch(item);
        }
    }

    /**
     * 清空模板组件匹配元数据。
     *
     * @param item 组件项
     */
    private void clearTemplateComponentMatch(PayloadObject item) {
        item.put("template_component_type", "");
        item.put("template_component_name", "");
        item.put("component_match_reason", "");
    }

    /**
     * 读取指定组件类型对应的当前模板组件名称。
     *
     * @param templateComponentType 模板组件类型
     * @param choices               当前模板可用组件清单
     * @return 组件名称列表
     */
    private PayloadArray templateComponentNamesForType(String templateComponentType, PayloadArray choices) {
        PayloadArray result = new PayloadArray();
        String expected = normalizedTemplateComponentMatchText(templateComponentType);
        for (int i = 0; choices != null && i < choices.size(); i++) {
            PayloadObject choice = choices.object(i);
            String type = normalizedTemplateComponentMatchText(choice == null ? "" : choice.get("component_type"));
            if (!expected.equals(type)) {
                continue;
            }
            String name = ContentPayloads.valueOrEmpty(choice.get("component_name"));
            if (name.isBlank()) {
                name = ContentPayloads.valueOrEmpty(choice.get("component_type"));
            }
            if (!name.isBlank() && !result.contains(name)) {
                result.add(name);
            }
        }
        return result;
    }

    /**
     * 判断模板组件名称是否属于当前组件类型。
     *
     * @param templateComponentName 模板组件名称
     * @param allowedNames          当前类型允许名称
     * @return 名称合法时返回 true
     */
    private boolean templateComponentNameAllowed(String templateComponentName, PayloadArray allowedNames) {
        String expected = normalizedTemplateComponentMatchText(templateComponentName);
        for (int i = 0; allowedNames != null && i < allowedNames.size(); i++) {
            if (expected.equals(normalizedTemplateComponentMatchText(allowedNames.get(i)))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 归一化模板组件匹配文本用于比较。
     *
     * @param value 原始值
     * @return 归一化文本
     */
    private String normalizedTemplateComponentMatchText(Object value) {
        return ContentPayloads.valueOrEmpty(value)
                .replaceAll("\\s+", " ")
                .strip()
                .toLowerCase(Locale.ROOT);
    }

    /**
     * 判断模板组件类型是否在白名单内。
     *
     * @param templateComponentType 模板组件类型
     * @param allowedTypes          允许类型
     * @return 在白名单内时返回 true
     */
    private boolean templateComponentTypeAllowed(String templateComponentType, PayloadArray allowedTypes) {
        String expected = ContentPayloads.valueOrEmpty(templateComponentType);
        for (int i = 0; i < allowedTypes.size(); i++) {
            if (expected.equals(ContentPayloads.valueOrEmpty(allowedTypes.get(i)))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 归一化单个结构组件规划项。
     *
     * @param rawItem  原始组件项
     * @param index    默认序号
     * @param sections 规划小节
     * @return 规范组件项
     */
    private PayloadObject normalizeComponentItem(PayloadObject rawItem, int index, PayloadArray sections) {
        if (rawItem == null) {
            return null;
        }
        String contentGoal = clipText(firstNotBlank(rawItem.get("content_goal"), rawItem.get("goal"), rawItem.get("reason")), 180);
        int sectionIndex = boundedPlanSectionIndex(firstNotBlank(rawItem.get("insert_after_section_index"), rawItem.get("section_index"), rawItem.get("after_section_index")), sections, index);
        PayloadObject section = sectionAt(sections, sectionIndex);
        PayloadObject explicitSection = planSectionByAnchorId(sections, planSectionAnchorId(rawItem));
        if (explicitSection != null) {
            section = explicitSection;
            sectionIndex = positiveInt(section.get("plan_section_index"), sectionIndex);
        }
        String componentType = normalizeComponentType(firstNotBlank(rawItem.get("component_type"), rawItem.get("semantic_type"), rawItem.get("element_type"), rawItem.get("suggested_element"), rawItem.get("type")), "key_judgment");
        if (componentType.isBlank()) {
            return null;
        }
        PayloadObject item = new PayloadObject();
        item.put("component_id", safeComponentId(firstNotBlank(rawItem.get("component_id"), rawItem.get("id"), rawItem.get("slot_id")), index));
        item.put("component_type", componentType);
        item.put("title", clipText(firstNotBlank(rawItem.get("title"), section.get("heading"), "结构组件"), 60));
        item.put("content_goal", contentGoal);
        item.put("insert_after_section_index", sectionIndex);
        item.put("insert_after_paragraph_index", positiveInt(firstNotBlank(rawItem.get("insert_after_paragraph_index"), rawItem.get("after_paragraph_index"), rawItem.get("paragraph_index")), 1));
        item.put("plan_section_id", safePlanSectionId(firstNotBlank(section.get("plan_section_id"), rawItem.get("plan_section_id"), rawItem.get("section_id"), rawItem.get("anchor_id")), sectionIndex));
        item.put("section_heading", clipText(firstNotBlank(rawItem.get("section_heading"), rawItem.get("heading"), section.get("heading")), 80));
        item.put("section_anchor", clipText(firstNotBlank(rawItem.get("section_anchor"), rawItem.get("anchor"), rawItem.get("evidence_anchor"), section.get("evidence_anchor"), section.get("goal")), 260));
        item.put("template_component_type", clipText(firstNotBlank(rawItem.get("template_component_type"), rawItem.get("template_type")), 80));
        item.put("template_component_name", clipText(firstNotBlank(rawItem.get("template_component_name"), rawItem.get("template_name"), rawItem.get("component_name")), 80));
        item.put("component_match_reason", clipText(firstNotBlank(rawItem.get("component_match_reason"), rawItem.get("template_component_reason"), rawItem.get("slot_reason")), 180));
        return item;
    }

    /**
     * 归一化正文插图规划。
     *
     * @param rawPlan      原始插图规划
     * @param sections     规划小节
     * @param fallbackPlan 兜底插图规划
     * @return 规范插图规划
     */
    private PayloadObject normalizeVisualPlan(Object rawValue, PayloadArray sections, PayloadObject fallbackPlan) {
        PayloadObject rawPlan = rawValue instanceof PayloadObject object ? object : new PayloadObject();
        if (rawPlan.isEmpty()) {
            return fallbackPlan == null || fallbackPlan.isEmpty() ? disabledVisualPlan("未规划正文配图。") : fallbackPlan;
        }
        PayloadArray rawImages = firstArray(rawPlan.array("images"), rawPlan.array("image_slots"));
        PayloadArray images = new PayloadArray();
        boolean explicitlyDisabled = Boolean.FALSE.equals(payloadBoolValue(rawPlan.get("enabled")));
        if (!explicitlyDisabled) {
            for (int i = 0; i < rawImages.size(); i++) {
                PayloadObject image = normalizeVisualImage(rawImages.object(i), images.size() + 1, sections);
                if (image != null) {
                    images.add(image);
                }
            }
        }
        PayloadObject result = new PayloadObject();
        result.put("enabled", !images.isEmpty());
        result.put("count", images.size());
        result.put("decision_reason", clipText(firstNotBlank(rawPlan.get("decision_reason"), rawPlan.get("reason")), 180));
        result.put("images", images);
        result.put("skip_reason", images.isEmpty() ? blankDefault(firstNotBlank(rawPlan.get("skip_reason"), rawPlan.get("decision_reason")), "未规划正文配图。") : "");
        return result;
    }

    /**
     * 归一化单张正文插图规划。
     *
     * @param rawImage 原始图片规划
     * @param index    默认序号
     * @param sections 规划小节
     * @return 规范图片规划
     */
    private PayloadObject normalizeVisualImage(PayloadObject rawImage, int index, PayloadArray sections) {
        if (rawImage == null) {
            return null;
        }
        String prompt = clipText(firstNotBlank(rawImage.get("prompt"), rawImage.get("image_prompt"), rawImage.get("generation_prompt")), 520);
        if (prompt.isBlank()) {
            return null;
        }
        int sectionIndex = boundedPlanSectionIndex(firstNotBlank(rawImage.get("insert_after_section_index"), rawImage.get("section_index"), rawImage.get("after_section_index")), sections, index);
        PayloadObject section = sectionAt(sections, sectionIndex);
        PayloadObject explicitSection = planSectionByAnchorId(sections, planSectionAnchorId(rawImage));
        if (explicitSection != null) {
            section = explicitSection;
            sectionIndex = positiveInt(section.get("plan_section_index"), sectionIndex);
        }
        String caption = normalizeVisualCaption(rawImage, prompt, section);
        PayloadObject image = new PayloadObject();
        image.put("image_id", safeImageId(firstNotBlank(rawImage.get("image_id"), rawImage.get("id")), index));
        image.put("insert_after_section_index", sectionIndex);
        image.put("insert_after_paragraph_index", positiveInt(firstNotBlank(rawImage.get("insert_after_paragraph_index"), rawImage.get("after_paragraph_index"), rawImage.get("paragraph_index")), 1));
        image.put("plan_section_id", safePlanSectionId(firstNotBlank(section.get("plan_section_id"), rawImage.get("plan_section_id"), rawImage.get("section_id"), rawImage.get("anchor_id")), sectionIndex));
        image.put("section_heading", clipText(firstNotBlank(rawImage.get("section_heading"), rawImage.get("heading"), section.get("heading")), 80));
        image.put("section_anchor", clipText(firstNotBlank(rawImage.get("section_anchor"), rawImage.get("anchor"), rawImage.get("evidence_anchor"), section.get("evidence_anchor"), section.get("goal")), 220));
        image.put("caption", caption);
        image.put("alt", clipText(firstNotBlank(rawImage.get("alt"), caption, section.get("heading")), 80));
        image.put("prompt", prompt);
        return image;
    }

    /**
     * 归一化正文插图图注。
     *
     * @param rawImage 原始图片规划
     * @param prompt   生图提示词
     * @param section  规划小节
     * @return 图注文案
     */
    private String normalizeVisualCaption(PayloadObject rawImage, String prompt, PayloadObject section) {
        String explicit = cleanVisualCaption(firstNotBlank(rawImage.get("caption"), rawImage.get("image_caption"), rawImage.get("figcaption")), 60);
        if (!explicit.isBlank()) {
            return explicit;
        }
        String derived = deriveVisualCaptionFromPrompt(prompt, 60);
        if (!derived.isBlank()) {
            return derived;
        }
        String label = cleanVisualCaption(firstNotBlank(rawImage.get("title"), rawImage.get("role"), rawImage.get("alt")), 60);
        if (!label.isBlank()) {
            return label;
        }
        return clipText(firstNotBlank(section.get("heading")), 80);
    }

    /**
     * 从生图提示词里抽取可读图注。
     *
     * @param prompt    生图提示词
     * @param maxLength 最大长度
     * @return 图注文案
     */
    private String deriveVisualCaptionFromPrompt(String prompt, int maxLength) {
        String text = clipText(prompt, 220);
        if (text.isBlank()) {
            return "";
        }
        for (String regex : List.of(
                "(?:这张图|图片|插图)?\\s*(?:帮助读者理解|用于说明|用于展示|展示|说明|呈现)\\s*([^，,。；;：:\\n]{4,60})",
                "段落关键点[：:]\\s*([^，,。；;\\n]{4,60})"
        )) {
            Matcher matcher = Pattern.compile(regex).matcher(text);
            if (matcher.find()) {
                String caption = cleanVisualCaption(matcher.group(1), maxLength);
                if (!caption.isBlank()) {
                    return caption;
                }
            }
        }
        for (String chunk : text.split("[，,。；;\\n]")) {
            String part = ContentPayloads.valueOrEmpty(chunk);
            if (part.isBlank() || IMAGE_CAPTION_PROMPT_DETAIL_PATTERN.matcher(part).find()) {
                continue;
            }
            String caption = cleanVisualCaption(part, maxLength);
            if (!caption.isBlank()) {
                return caption;
            }
        }
        return "";
    }

    /**
     * 清理插图图注里的占位和提示词细节。
     *
     * @param value     原始图注
     * @param maxLength 最大长度
     * @return 清理后的图注
     */
    private String cleanVisualCaption(Object value, int maxLength) {
        String text = clipText(ContentPayloads.valueOrEmpty(value), maxLength);
        if (text.isBlank() || isVisualCaptionPlaceholder(text)) {
            return "";
        }
        text = text.replaceFirst("^[\\[【]?\\s*(?:正文\\s*)?(?:插图|配图|图片)\\s*\\d*\\s*[：:]\\s*", "").strip();
        if (text.isBlank() || isVisualCaptionPlaceholder(text)) {
            return "";
        }
        List<String> kept = new ArrayList<>();
        for (String chunk : text.split("[，,；;。]\\s*")) {
            String part = ContentPayloads.valueOrEmpty(chunk);
            if (!part.isBlank() && !IMAGE_CAPTION_PROMPT_DETAIL_PATTERN.matcher(part).find()) {
                kept.add(part);
            }
        }
        if (!kept.isEmpty()) {
            text = String.join("，", kept);
        }
        text = text.replaceFirst("^(?:用于|用来|主要)?(?:展示|说明|呈现|解释|表达)(?:这张图|本文|本段)?[：:，,]?\\s*", "").strip();
        text = text.replaceAll("^[ ，,；;。]+|[ ，,；;。]+$", "");
        return isVisualCaptionPlaceholder(text) ? "" : clipText(text, maxLength);
    }

    /**
     * 判断图注是否只是占位词。
     *
     * @param value 图注文案
     * @return 是占位词时返回 true
     */
    private boolean isVisualCaptionPlaceholder(String value) {
        String key = ContentPayloads.valueOrEmpty(value)
                .replaceAll("[\\s，,。；;：:、！!？?（）()《》“”\"'·\\-—_]+", "")
                .toLowerCase();
        return List.of("图", "图片", "配图", "插图", "图注", "正文配图", "正文插图", "图片说明").contains(key);
    }

    /**
     * 构造禁用状态的正文插图规划。
     *
     * @param reason 禁用原因
     * @return 插图规划
     */
    private PayloadObject disabledVisualPlan(String reason) {
        PayloadObject plan = new PayloadObject();
        plan.put("enabled", false);
        plan.put("count", 0);
        plan.put("decision_reason", "");
        plan.put("images", new PayloadArray());
        plan.put("skip_reason", reason);
        return plan;
    }

    /**
     * 构造禁用状态的结构组件规划。
     *
     * @param reason 禁用原因
     * @return 结构组件规划
     */
    private PayloadObject disabledComponentPlan(String reason) {
        PayloadObject plan = new PayloadObject();
        plan.put("enabled", false);
        plan.put("count", 0);
        plan.put("decision_reason", "");
        plan.put("items", new PayloadArray());
        plan.put("skip_reason", reason);
        return plan;
    }

    /**
     * 归一化文本数组。
     *
     * @param rawArray      原始数组
     * @param fallbackArray 兜底数组
     * @param maxItems      最大条目数
     * @param limit         单条最大长度
     * @return 文本数组
     */
    private PayloadArray normalizeTextArray(PayloadArray rawArray, PayloadArray fallbackArray, int maxItems, int limit) {
        PayloadArray source = rawArray == null || rawArray.isEmpty() ? fallbackArray : rawArray;
        PayloadArray result = new PayloadArray();
        if (source == null) {
            return result;
        }
        for (int i = 0; i < source.size() && result.size() < maxItems; i++) {
            String text = clipText(ContentPayloads.valueOrEmpty(source.get(i)), limit);
            if (!text.isBlank()) {
                result.add(text);
            }
        }
        return result;
    }

    /**
     * 读取对象字段，字段不存在时返回空对象。
     *
     * @param owner 所属对象
     * @param key   字段名
     * @return JSON 对象
     */
    private PayloadObject objectValue(PayloadObject owner, String key) {
        PayloadObject value = owner == null ? null : owner.object(key);
        return value == null ? new PayloadObject() : value;
    }

    /**
     * 返回第一个非空 JSON 对象。
     *
     * @param objects 候选对象
     * @return JSON 对象
     */
    private PayloadObject firstObject(PayloadObject... objects) {
        if (objects == null) {
            return new PayloadObject();
        }
        for (PayloadObject object : objects) {
            if (object != null && !object.isEmpty()) {
                return object;
            }
        }
        return new PayloadObject();
    }

    /**
     * 返回第一个非空规划值，支持对象和数组两种模型返回形态。
     *
     * @param values 候选规划值
     * @return 非空规划对象、数组或 null
     */
    private Object firstPlanValue(Object... values) {
        if (values == null) {
            return null;
        }
        for (Object value : values) {
            if (value instanceof PayloadObject object && !object.isEmpty()) {
                return object;
            }
            if (value instanceof PayloadArray array && !array.isEmpty()) {
                return array;
            }
        }
        return null;
    }

    /**
     * 读取指定序号的小节对象。
     *
     * @param sections     小节数组
     * @param sectionIndex 一基序号
     * @return 小节对象
     */
    private PayloadObject sectionAt(PayloadArray sections, int sectionIndex) {
        if (sections == null || sections.isEmpty()) {
            return new PayloadObject();
        }
        int index = Math.max(1, Math.min(sectionIndex, sections.size())) - 1;
        PayloadObject section = sections.object(index);
        return section == null ? new PayloadObject() : section;
    }

    /**
     * 按小节锚点 ID 查找规划小节。
     *
     * @param sections      规划小节数组
     * @param planSectionId 小节锚点 ID
     * @return 命中的规划小节；没有命中时返回 null
     */
    private PayloadObject planSectionByAnchorId(PayloadArray sections, String planSectionId) {
        String targetId = safePlanAnchorId(planSectionId);
        if (targetId.isBlank() || sections == null) {
            return null;
        }
        for (int i = 0; i < sections.size(); i++) {
            PayloadObject section = sections.object(i);
            if (section != null && targetId.equals(planSectionAnchorId(section))) {
                return section;
            }
        }
        return null;
    }

    /**
     * 读取组件或图片规划上的小节绑定 ID。
     *
     * @param source 组件、图片或规划小节对象
     * @return 安全小节绑定 ID
     */
    private String planSectionAnchorId(PayloadObject source) {
        if (source == null) {
            return "";
        }
        return safePlanAnchorId(firstNotBlank(source.get("plan_section_id"), source.get("section_id"), source.get("anchor_id")));
    }

    /**
     * 读取返修指令上的目标小节 ID。
     *
     * @param directive 返修指令
     * @return 安全目标小节 ID
     */
    private String directivePlanSectionId(PayloadObject directive) {
        if (directive == null) {
            return "";
        }
        return safePlanAnchorId(firstNotBlank(directive.get("plan_section_id"), directive.get("section_id"), directive.get("id"), directive.get("anchor_id")));
    }

    /**
     * 读取模型返回小节上的小节 ID，允许 id 作为小节别名。
     *
     * @param source 模型返回小节
     * @return 安全小节 ID
     */
    private String rawSectionPlanSectionId(PayloadObject source) {
        if (source == null) {
            return "";
        }
        return safePlanAnchorId(firstNotBlank(source.get("plan_section_id"), source.get("section_id"), source.get("id"), source.get("anchor_id")));
    }

    /**
     * 清洗规划锚点 ID。
     *
     * @param value 原始锚点 ID
     * @return 安全锚点 ID
     */
    private String safePlanAnchorId(Object value) {
        String cleaned = ContentPayloads.valueOrEmpty(value)
                .replaceAll("[^A-Za-z0-9_-]+", "_")
                .replaceAll("^_+", "")
                .replaceAll("_+$", "");
        return cleaned.length() > 64 ? cleaned.substring(0, 64) : cleaned;
    }

    /**
     * 把小节序号限制在有效范围内。
     *
     * @param value        原始序号
     * @param sections     小节数组
     * @param defaultIndex 默认序号
     * @return 有效一基序号
     */
    private int boundedPlanSectionIndex(Object value, PayloadArray sections, int defaultIndex) {
        int max = sections == null || sections.isEmpty() ? 1 : sections.size();
        int parsed = intValue(value, Math.max(1, Math.min(defaultIndex, max)));
        return Math.max(1, Math.min(parsed, max));
    }

    /**
     * 转换为正整数。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return 正整数
     */
    private int positiveInt(Object value, int defaultValue) {
        int parsed = intValue(value, defaultValue);
        return parsed > 0 ? parsed : defaultValue;
    }

    /**
     * 生成安全小节 ID。
     *
     * @param value 原始 ID
     * @param index 默认序号
     * @return 小节 ID
     */
    private String safePlanSectionId(String value, int index) {
        String normalized = ContentPayloads.blankDefault(value, "section_" + String.format("%02d", index))
                .replaceAll("[^A-Za-z0-9_-]+", "_")
                .replaceAll("^_+", "")
                .replaceAll("_+$", "");
        if (normalized.isBlank()) {
            return "section_" + String.format("%02d", index);
        }
        return normalized.length() > 64 ? normalized.substring(0, 64) : normalized;
    }

    /**
     * 生成安全组件 ID。
     *
     * @param value 原始 ID
     * @param index 默认序号
     * @return 组件 ID
     */
    private String safeComponentId(String value, int index) {
        String normalized = ContentPayloads.blankDefault(value, "cmp_" + index)
                .replaceAll("[^A-Za-z0-9_-]+", "_")
                .replaceAll("^_+", "")
                .replaceAll("_+$", "");
        if (normalized.isBlank()) {
            return "cmp_" + index;
        }
        return normalized.length() > 64 ? normalized.substring(0, 64) : normalized;
    }

    /**
     * 生成安全图片 ID。
     *
     * @param value 原始 ID
     * @param index 默认序号
     * @return 图片 ID
     */
    private String safeImageId(String value, int index) {
        String normalized = ContentPayloads.blankDefault(value, "img_" + index)
                .replaceAll("[^A-Za-z0-9_-]+", "_")
                .replaceAll("^_+", "")
                .replaceAll("_+$", "");
        if (normalized.isBlank()) {
            return "img_" + index;
        }
        return normalized.length() > 64 ? normalized.substring(0, 64) : normalized;
    }

    /**
     * 归一化结构组件类型。
     *
     * @param value 原始类型
     * @return 组件类型
     */
    private String normalizeComponentType(String value) {
        String type = ContentPayloads.text(value).toLowerCase().replace("-", "_");
        if (type.isBlank()) {
            return "";
        }
        return normalizeComponentType(value, "key_judgment");
    }

    /**
     * 按兜底类型归一化结构组件类型。
     *
     * @param value    原始类型
     * @param fallback 空类型或未知类型的兜底类型
     * @return 组件类型
     */
    private String normalizeComponentType(String value, String fallback) {
        String type = ContentPayloads.text(value).toLowerCase().replace("-", "_");
        if (type.isBlank()) {
            return ContentPayloads.text(fallback).toLowerCase().replace("-", "_");
        }
        if ("compare".equals(type) || type.contains("compare") || type.contains("comparison") || type.contains("table") || type.contains("表")) {
            return "table";
        }
        if (type.contains("card") || type.contains("cards") || type.contains("list") || type.contains("要点") || type.contains("卡片")) {
            return "cards";
        }
        if (type.contains("quote")
                || type.contains("blockquote")
                || type.contains("judgment")
                || type.contains("key_point")
                || type.contains("highlight")
                || type.contains("判断")
                || type.contains("引用")
                || type.contains("金句")) {
            return "key_judgment";
        }
        if ("paragraph".equals(type) || "paragraph_block".equals(type) || "body".equals(type) || "正文".equals(type)) {
            return "";
        }
        if ("key_judgment".equals(type)) {
            return type;
        }
        return ContentPayloads.text(fallback).toLowerCase().replace("-", "_");
    }

    /**
     * 构造读者收获说明。
     *
     * @param sourceType 来源类型
     * @return 读者收获
     */
    private String readerPayoff(String sourceType) {
        if ("hotspot".equals(sourceType) || "hotspot_expansion".equals(sourceType)) {
            return "读者能看清这条消息和自身判断、选择、成本或风险的关系。";
        }
        if ("link".equals(sourceType) || "file".equals(sourceType)) {
            return "读者能从素材里带走一个更清楚的判断框架，而不是只读到摘要。";
        }
        return "读者能围绕标题里的问题获得有边界、有依据的判断。";
    }

    /**
     * 构造素材使用规则。
     *
     * @param sourceType 来源类型
     * @return 素材使用规则
     */
    private String sourceUseRule(String sourceType) {
        if ("hotspot".equals(sourceType) || "hotspot_expansion".equals(sourceType)) {
            return "先抓热点里的硬事实、冲突或变化，再写它改变了什么；不要追热度本身。";
        }
        if ("link".equals(sourceType)) {
            return "链接内容只提供素材和切口，正文要重组叙述顺序，不写成摘要或翻译稿。";
        }
        if ("file".equals(sourceType)) {
            return "从资料里挑最有信息量的事实、场景或问题作为入口，不写成资料摘抄。";
        }
        return "围绕标题收缩判断边界，没有外部素材时不编造数据、案例或采访。";
    }

    /**
     * 构造默认禁止推断清单。
     *
     * @param sourceType 来源类型
     * @return 禁止推断清单
     */
    private PayloadArray defaultDoNotInfer(String sourceType) {
        PayloadArray result = new PayloadArray();
        result.add("不要补写素材里没有的数据、采访、内部动机或确定性结论");
        result.add("不要沿用原文段落节奏，正文要基于事实卡重新组织");
        if ("hotspot".equals(sourceType) || "hotspot_expansion".equals(sourceType)) {
            result.add("不要把热点标题直接当文章逻辑，要重新提炼冲突和影响");
        }
        if ("title".equals(sourceType)) {
            result.add("没有外部素材时收缩判断边界，不编造新闻事实或具体案例");
        }
        return result;
    }

    /**
     * 构造字数预算。
     *
     * @param wordCountRange 字数范围
     * @return 字数预算
     */
    private PayloadObject wordCountBudget(Object wordCountRange) {
        WordCountRange range = resolveWordCountRange(wordCountRange);
        return wordCountBudget(wordCountRange, plannedSectionCount(range));
    }

    /**
     * 按实际规划小节数构造字数预算。
     *
     * @param wordCountRange 字数范围
     * @param sectionCount   正文小节数
     * @return 字数预算
     */
    private PayloadObject wordCountBudget(Object wordCountRange, int sectionCount) {
        WordCountRange range = resolveWordCountRange(wordCountRange);
        int targetTotal;
        int leadChars;
        int ctaChars;
        if (range.maximum() == null) {
            targetTotal = range.minimum() + 600;
            leadChars = 140;
            ctaChars = 120;
        } else {
            targetTotal = (range.minimum() + range.maximum()) / 2;
            if (range.maximum() <= 1000) {
                targetTotal = Math.min(range.maximum() - 100, Math.max(range.minimum() + 120, targetTotal));
                leadChars = 90;
                ctaChars = 60;
            } else {
                leadChars = 140;
                ctaChars = 120;
            }
        }
        int effectiveSectionCount = Math.max(1, sectionCount);
        int bodyChars = Math.max(effectiveSectionCount * 90, targetTotal - leadChars - ctaChars);
        PayloadObject budget = new PayloadObject();
        budget.put("range", blankDefault(wordCountRange, DEFAULT_WORD_COUNT_RANGE));
        budget.put("label", range.label());
        budget.put("minimum", range.minimum());
        budget.put("target_total", targetTotal);
        budget.put("maximum", range.maximum());
        budget.put("lead_chars", leadChars);
        budget.put("cta_chars", ctaChars);
        budget.put("per_section", Math.max(80, bodyChars / effectiveSectionCount));
        return budget;
    }

    /**
     * 根据字数范围估算规划小节数。
     *
     * @param range 字数范围
     * @return 小节数
     */
    private int plannedSectionCount(WordCountRange range) {
        int targetTotal = range.maximum() == null ? range.minimum() + 900 : (range.minimum() + range.maximum()) / 2;
        if (targetTotal <= 1200) {
            return 2;
        }
        if (targetTotal <= 3200) {
            return 3;
        }
        return 4;
    }

    /**
     * 构造默认规划小节。
     *
     * @param sourceType 来源类型
     * @param payload    生成负载
     * @return 规划小节数组
     */
    private PayloadArray plannedSections(String sourceType, PayloadObject payload) {
        WordCountRange range = resolveWordCountRange(payload.get("word_count_range"));
        int count = plannedSectionCount(range);
        int targetChars = Math.max(260, intValue(wordCountBudget(payload.get("word_count_range"), count).get("per_section"), 260));
        PayloadArray sections = new PayloadArray();
        if ("hotspot".equals(sourceType) || "hotspot_expansion".equals(sourceType)) {
            sections.add(plannedSection(1, "事实和冲突", "先讲清这条消息真正发生了什么，以及它和读者有什么关系。", "热点标题、来源、发布时间、摘要里的硬事实", targetChars));
            sections.add(plannedSection(2, "变化和影响", "解释这件事改变了哪些动作、成本、流程、选择或认知。", "素材里的变化、争议、数字或关键对象", targetChars));
            sections.add(plannedSection(3, "边界和判断", "收束到读者下一步应该如何理解，不拔高素材没有支撑的结论。", "禁止推断边界和账号读者关系", targetChars));
            sections.add(plannedSection(4, "后续观察", "长稿需要继续展开时，只写素材能支撑的后续动作、风险或观察点。", "已提供素材中的后续动作和可观察变化", targetChars));
        } else if ("link".equals(sourceType) || "file".equals(sourceType)) {
            sections.add(plannedSection(1, "最硬素材", "从材料里挑最有信息量的事实、场景或问题切入。", "原文参考和补充摘录", targetChars));
            sections.add(plannedSection(2, "重组解释", "不按来源顺序摘要，而是按读者理解成本重组逻辑。", "材料里的事实、观点、案例或定义", targetChars));
            sections.add(plannedSection(3, "可用判断", "把素材落到一个可带走的判断、边界或行动提醒。", "素材支持范围和禁止推断边界", targetChars));
            sections.add(plannedSection(4, "边界延展", "长稿需要继续展开时，只补充素材能支撑的适用边界和下一步观察。", "材料中的限制条件、适用范围和读者关系", targetChars));
        } else {
            sections.add(plannedSection(1, "最小背景", "先补足读者理解标题所需的最小上下文。", "标题里的对象、问题、情绪或冲突", targetChars));
            sections.add(plannedSection(2, "具体展开", "把题目拆成具体对象、场景、代价或选择来写。", "账号定位和读者关系", targetChars));
            sections.add(plannedSection(3, "判断边界", "在没有外部素材时收缩判断，不编造数据或案例。", "素材缺口和禁止推断边界", targetChars));
            sections.add(plannedSection(4, "回扣标题", "长稿需要继续展开时，回到标题问题本身，给出有边界的收束。", "标题、账号定位和读者可感知的问题", targetChars));
        }
        while (sections.size() > count) {
            sections.remove(sections.size() - 1);
        }
        return sections;
    }

    /**
     * 构造单个规划小节。
     *
     * @param index 小节序号
     * @param heading 小节标题
     * @param goal 小节任务
     * @param evidenceAnchor 支撑锚点
     * @param targetChars 目标字数
     * @return 规划小节
     */
    private PayloadObject plannedSection(int index, String heading, String goal, String evidenceAnchor, int targetChars) {
        PayloadObject section = new PayloadObject();
        section.put("plan_section_id", "section_" + String.format("%02d", index));
        section.put("plan_section_index", index);
        section.put("heading", heading);
        section.put("goal", goal);
        section.put("evidence_anchor", evidenceAnchor);
        section.put("target_chars", targetChars);
        section.put("rhythm_note", "按内容复杂度决定段落数量，不写成等长三段式。");
        section.put("suggested_element", "paragraph");
        return section;
    }

    /**
     * 根据已生成正文补齐内容规划的小节信息。
     *
     * @param contentPlan   原内容规划
     * @param body          正文内容
     * @param contentFormat 正文格式
     * @param payload       生成负载
     * @return 补齐后的内容规划
     */
    private PayloadObject enrichContentPlanWithGeneratedSections(PayloadObject contentPlan, String body, String contentFormat, PayloadObject payload) {
        PayloadObject plan = contentPlan == null ? new PayloadObject() : new PayloadObject(contentPlan);
        PayloadArray generatedSections = parseGeneratedSections(body, contentFormat);
        PayloadArray plannedSections = nullToArray(plan.array("sections"));
        plan.put("generated_sections", generatedSections);
        plan.put("generated_section_count", generatedSections.size());
        String generatedLeadText = firstParagraphText(body, contentFormat);
        if (!generatedLeadText.isBlank()) {
            plan.put("generated_lead_text", generatedLeadText);
        }
        if (plannedSections.isEmpty() && !generatedSections.isEmpty()) {
            plan.put("sections", generatedSections);
            plan.put("section_count", generatedSections.size());
            if (ContentPayloads.valueOrEmpty(plan.get("lead_angle")).isBlank()) {
                plan.put("lead_angle", generatedLeadText);
            }
            if (ContentPayloads.valueOrEmpty(plan.get("core_thesis")).isBlank()) {
                Object fallbackTitle = payload == null
                        ? plan.get("title")
                        : firstNotBlank(payload.get("custom_title"), payload.get("hotspot_title"), payload.get("title"), plan.get("title"));
                plan.put("core_thesis", blankDefault(fallbackTitle, DEFAULT_TITLE));
            }
            if (ContentPayloads.valueOrEmpty(plan.get("reader_payoff")).isBlank()) {
                plan.put("reader_payoff", "围绕正文主体小节推进阅读理解");
            }
        } else {
            plan.put("section_count", plannedSections.size());
        }
        if (plan.get("visual_plan") == null) {
            plan.put("visual_plan", new PayloadObject());
        }
        return plan;
    }

    /**
     * 从生成正文中解析主体小节。
     *
     * @param body          正文内容
     * @param contentFormat 正文格式
     * @return 小节列表
     */
    private PayloadArray parseGeneratedSections(String body, String contentFormat) {
        PayloadArray result = "html".equals(contentFormat)
                ? parseHtmlGeneratedSections(body)
                : parseMarkdownGeneratedSections(body);
        if (!result.isEmpty()) {
            return result;
        }
        return fallbackGeneratedSections(body, contentFormat);
    }

    /**
     * 从 HTML 正文中解析小节。
     *
     * @param body HTML 正文
     * @return 小节列表
     */
    private PayloadArray parseHtmlGeneratedSections(String body) {
        PayloadArray result = new PayloadArray();
        String html = ContentPayloads.valueOrEmpty(body);
        Matcher matcher = HTML_SECTION_HEADING_PATTERN.matcher(html);
        List<SectionHeading> headings = new ArrayList<>();
        while (matcher.find()) {
            String heading = htmlText(matcher.group(1));
            if (!heading.isBlank()) {
                headings.add(new SectionHeading(heading, matcher.start(), matcher.end()));
            }
        }
        for (int i = 0; i < headings.size(); i++) {
            SectionHeading heading = headings.get(i);
            int nextStart = i + 1 < headings.size() ? headings.get(i + 1).start() : html.length();
            String sectionText = htmlText(html.substring(heading.end(), Math.max(heading.end(), nextStart)));
            result.add(contentPlanSection(i + 1, heading.heading(), sectionText));
        }
        return result;
    }

    /**
     * 从 Markdown 正文中解析小节。
     *
     * @param body Markdown 正文
     * @return 小节列表
     */
    private PayloadArray parseMarkdownGeneratedSections(String body) {
        PayloadArray result = new PayloadArray();
        String markdown = ContentPayloads.valueOrEmpty(body);
        Matcher matcher = MARKDOWN_SECTION_HEADING_PATTERN.matcher(markdown);
        List<SectionHeading> headings = new ArrayList<>();
        while (matcher.find()) {
            String heading = ContentPayloads.text(matcher.group(1));
            if (!heading.isBlank()) {
                headings.add(new SectionHeading(heading, matcher.start(), matcher.end()));
            }
        }
        for (int i = 0; i < headings.size(); i++) {
            SectionHeading heading = headings.get(i);
            int nextStart = i + 1 < headings.size() ? headings.get(i + 1).start() : markdown.length();
            String sectionText = markdown.substring(heading.end(), Math.max(heading.end(), nextStart)).replaceAll("(?m)^#{1,6}\\s+", "").strip();
            result.add(contentPlanSection(i + 1, heading.heading(), sectionText));
        }
        return result;
    }

    /**
     * 正文没有小标题时按段落构造基础小节。
     *
     * @param body          正文内容
     * @param contentFormat 正文格式
     * @return 小节列表
     */
    private PayloadArray fallbackGeneratedSections(String body, String contentFormat) {
        PayloadArray result = new PayloadArray();
        String text = "html".equals(contentFormat) ? htmlText(body) : ContentPayloads.valueOrEmpty(body);
        List<String> paragraphs = new ArrayList<>();
        for (String paragraph : text.split("\\n\\s*\\n+")) {
            String normalized = paragraph.replaceAll("\\s+", " ").strip();
            if (!normalized.isBlank()) {
                paragraphs.add(normalized);
            }
        }
        if (paragraphs.isEmpty() && !text.isBlank()) {
            paragraphs.add(text.replaceAll("\\s+", " ").strip());
        }
        int targetCount = Math.max(1, Math.min(4, (int) Math.ceil(paragraphs.size() / 3.0)));
        int chunkSize = Math.max(1, (int) Math.ceil(paragraphs.size() * 1.0 / targetCount));
        for (int i = 0; i < targetCount && i * chunkSize < paragraphs.size(); i++) {
            int from = i * chunkSize;
            int to = Math.min(paragraphs.size(), from + chunkSize);
            String sectionText = String.join("\n", paragraphs.subList(from, to));
            String heading = i == 0 ? "开头与背景" : "主体推进 " + (i + 1);
            result.add(contentPlanSection(i + 1, heading, sectionText));
        }
        return result;
    }

    /**
     * 构造内容规划小节对象。
     *
     * @param index       小节序号
     * @param heading     小节标题
     * @param sectionText 小节正文
     * @return 小节对象
     */
    private PayloadObject contentPlanSection(int index, String heading, String sectionText) {
        PayloadObject section = new PayloadObject();
        section.put("plan_section_id", "section_" + String.format("%02d", index));
        section.put("plan_section_index", index);
        section.put("heading", blankDefault(heading, "第 " + index + " 节"));
        section.put("goal", clipText(sectionText, 120));
        section.put("evidence_anchor", clipText(sectionText, 160));
        section.put("suggested_element", "paragraph");
        section.put("slot_reason", "承载正文第 " + index + " 个主体部分");
        return section;
    }

    /**
     * 读取正文第一段作为导语说明。
     *
     * @param body          正文内容
     * @param contentFormat 正文格式
     * @return 第一段文本
     */
    private String firstParagraphText(String body, String contentFormat) {
        String text = "html".equals(contentFormat) ? htmlText(body) : ContentPayloads.valueOrEmpty(body);
        for (String paragraph : text.split("\\n\\s*\\n+")) {
            String normalized = paragraph.replaceAll("\\s+", " ").strip();
            if (!normalized.isBlank()) {
                return clipText(normalized, 160);
            }
        }
        return "";
    }

    /**
     * 解析种子标题。
     *
     * @param sourceType 来源类型
     * @param payload    生成负载
     * @return 种子标题
     */
    private String seedTitle(String sourceType, PayloadObject payload) {
        if ("hotspot".equals(sourceType) || "hotspot_expansion".equals(sourceType)) {
            return blankDefault(payload.get("hotspot_title"), DEFAULT_TITLE);
        }
        if ("file".equals(sourceType)) {
            return blankDefault(firstNotBlank(payload.get("custom_title"), payload.get("title"), payload.get("file_name")), DEFAULT_TITLE);
        }
        if ("link".equals(sourceType)) {
            return blankDefault(firstNotBlank(payload.get("custom_title"), payload.get("source_url")), DEFAULT_TITLE);
        }
        return blankDefault(payload.get("custom_title"), DEFAULT_TITLE);
    }

    /**
     * 清理模型返回正文。
     *
     * @param generated     模型原始返回
     * @param contentFormat 正文格式
     * @return 清理后的正文
     */
    private String cleanGeneratedBody(String generated, String contentFormat) {
        return generatedContentSanitizer.cleanGeneratedBody(generated, contentFormat);
    }

    /**
     * 校验模型返回内容是否可作为正文保存。
     *
     * @param body          正文内容
     * @param contentFormat 正文格式
     */
    private void validateGeneratedContent(String body, String contentFormat) {
        raiseIfModelRefusal(body);
        if ("html".equals(contentFormat) && !looksLikeHtmlFragment(body)) {
            throw new BusinessException(Code.ARTICLE_MODEL_OUTPUT_INVALID);
        }
        if (isAdviceLikeContent(body)) {
            throw new BusinessException(Code.ARTICLE_MODEL_OUTPUT_INVALID);
        }
        if (isInternalTemplateContent(body)) {
            throw new BusinessException(Code.ARTICLE_MODEL_OUTPUT_INVALID);
        }
        if (hasVisibleInternalControlFields(body)) {
            throw new BusinessException(Code.ARTICLE_MODEL_OUTPUT_INVALID);
        }
    }

    /**
     * 拒绝保存模型安全拒答文本。
     *
     * @param value 模型返回内容
     */
    private void raiseIfModelRefusal(String value) {
        if (looksLikeModelRefusal(value)) {
            throw new BusinessException(Code.ARTICLE_MODEL_OUTPUT_INVALID);
        }
    }

    /**
     * 判断模型返回是否像安全策略拒答。
     *
     * @param value 模型返回内容
     * @return 像拒答时返回 true
     */
    private boolean looksLikeModelRefusal(String value) {
        String text = visibleModelText(value);
        if (text.isBlank()) {
            return false;
        }
        String compact = text.replaceAll("\\s+", " ").toLowerCase().strip();
        if (compact.contains("gemini.google/policy-guidelines")) {
            return compact.length() <= 1200;
        }
        if (compact.length() > 900) {
            return false;
        }
        List<String> directMarkers = List.of(
                "i can help with many kinds of requests",
                "your request may go against my",
                "would go against my guidelines",
                "goes against my guidelines",
                "against my safety guidelines",
                "i can't assist with that request",
                "i cannot assist with that request",
                "i can't comply with that request",
                "i cannot comply with that request",
                "i'm sorry, but i can't",
                "i’m sorry, but i can’t"
        );
        for (String marker : directMarkers) {
            if (compact.contains(marker)) {
                return true;
            }
        }
        return (compact.contains("guidelines") || compact.contains("policy"))
                && (compact.contains("request") || compact.contains("assist") || compact.contains("help"))
                && (compact.contains("try something else") || compact.contains("something else i can try"));
    }

    /**
     * 提取模型返回的可见文本。
     *
     * @param value 模型返回内容
     * @return 可见文本
     */
    private String visibleModelText(String value) {
        String text = ContentPayloads.valueOrEmpty(value).strip();
        if (text.isBlank()) {
            return "";
        }
        if (text.contains("<") && text.contains(">")) {
            text = htmlText(text);
        }
        return text.replaceAll("\\s+", " ").strip();
    }

    /**
     * 判断正文是否像写作建议而不是成稿。
     *
     * @param body 正文内容
     * @return 像建议时返回 true
     */
    private boolean isAdviceLikeContent(String body) {
        String compact = compactContent(body);
        for (String marker : ADVICE_MARKERS) {
            if (compact.contains(marker)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断正文是否命中内部模板兜底句。
     *
     * @param body 正文内容
     * @return 命中内部模板时返回 true
     */
    private boolean isInternalTemplateContent(String body) {
        String compact = compactContent(body);
        int hitCount = 0;
        for (String marker : INTERNAL_TEMPLATE_MARKERS) {
            String markerCompact = compactContent(marker);
            if (!markerCompact.isBlank() && compact.contains(markerCompact)) {
                hitCount++;
            }
        }
        return hitCount >= 2;
    }

    /**
     * 判断正文可见文本是否泄露结构规划控制字段。
     *
     * @param body 正文内容
     * @return 泄露控制字段时返回 true
     */
    private boolean hasVisibleInternalControlFields(String body) {
        String visible = visibleModelText(body);
        if (visible.isBlank()) {
            return false;
        }
        return VISIBLE_INTERNAL_CONTROL_FIELD_PATTERN.matcher(visible).find();
    }

    /**
     * 判断内容是否像 HTML 片段。
     *
     * @param body 正文内容
     * @return 像 HTML 片段时返回 true
     */
    private boolean looksLikeHtmlFragment(String body) {
        String text = ContentPayloads.valueOrEmpty(body);
        return Pattern.compile("(?is)<\\s*(p|section|article|div|h[1-6]|blockquote|table|ul|ol|li|figure|img)\\b").matcher(text).find();
    }

    /**
     * 压缩内容供标记扫描。
     *
     * @param value 原始内容
     * @return 压缩后的可见文本
     */
    private String compactContent(String value) {
        return visibleModelText(value).replaceAll("\\s+", "");
    }

    /**
     * 提取模型生成标题。
     *
     * @param body          正文
     * @param contentFormat 正文格式
     * @param fallback      默认标题
     * @return 标题
     */
    private String extractGeneratedTitle(String body, String contentFormat, String fallback) {
        if ("html".equals(contentFormat)) {
            List<HtmlTopLevelNode> nodes = htmlTopLevelContentNodes(body);
            if (!nodes.isEmpty() && "h1".equals(nodes.getFirst().tagName())) {
                String title = htmlText(nodes.getFirst().html());
                if (!title.isBlank()) {
                    return title;
                }
            }
            return fallback;
        }
        String firstLine = firstNonBlankMarkdownLine(body);
        if (firstLine == null) {
            return fallback;
        }
        Matcher matcher = MARKDOWN_TITLE_PATTERN.matcher(firstLine);
        if (!matcher.matches()) {
            return fallback;
        }
        String fallbackTitle = ContentPayloads.valueOrEmpty(fallback).strip();
        String headingText = ContentPayloads.valueOrEmpty(matcher.group(2)).strip();
        String prefixStripped = stripDuplicateTitlePrefixText(headingText, fallbackTitle);
        if (prefixStripped != null && !prefixStripped.isBlank()) {
            return fallback;
        }
        if (matcher.group(1).length() == 1 || looksLikeDuplicateTitle(headingText, fallbackTitle)) {
            return headingText.isBlank() ? fallback : headingText;
        }
        return fallback;
    }

    /**
     * 读取 Markdown 正文第一个非空行。
     *
     * @param body Markdown 正文
     * @return 第一个非空行，不存在时返回 null
     */
    private String firstNonBlankMarkdownLine(String body) {
        String source = ContentPayloads.valueOrEmpty(body);
        if (source.isBlank()) {
            return null;
        }
        String[] lines = source.split("\\R", -1);
        for (String line : lines) {
            String current = line.strip();
            if (!current.isBlank()) {
                return current;
            }
        }
        return null;
    }

    /**
     * 去除正文开头重复 HTML 标题。
     *
     * @param body  正文
     * @param title 文章标题
     * @return 正文
     */
    private String stripLeadingHtmlTitle(String body, String title) {
        String source = ContentPayloads.valueOrEmpty(body).strip();
        String titleValue = ContentPayloads.valueOrEmpty(title).strip();
        if (source.isBlank()) {
            return source;
        }
        if (titleValue.isBlank()) {
            return stripAllHtmlH1Nodes(source).strip();
        }
        List<HtmlTopLevelNode> nodes = htmlTopLevelContentNodes(source);
        if (nodes.isEmpty()) {
            return stripAllHtmlH1Nodes(source).strip();
        }
        HtmlTopLevelNode firstNode = nodes.getFirst();
        String text = htmlText(firstNode.html()).strip();
        if (text.isBlank()) {
            return stripAllHtmlH1Nodes(source).strip();
        }
        if ("h1".equals(firstNode.tagName()) || (List.of("h2", "h3", "p", "section", "div").contains(firstNode.tagName()) && looksLikeDuplicateTitle(text, titleValue))) {
            return stripAllHtmlH1Nodes(replaceHtmlTopLevelNode(source, firstNode, "")).strip();
        }
        if (List.of("h2", "h3", "p", "section", "div").contains(firstNode.tagName())) {
            String prefixStripped = stripDuplicateTitlePrefixText(text, titleValue);
            if (prefixStripped != null) {
                String replacementName = List.of("h2", "h3").contains(firstNode.tagName()) ? "p" : firstNode.tagName();
                String replacement = prefixStripped.isBlank() ? "" : "<" + replacementName + ">" + HtmlUtils.htmlEscape(prefixStripped) + "</" + replacementName + ">";
                return stripAllHtmlH1Nodes(replaceHtmlTopLevelNode(source, firstNode, replacement)).strip();
            }
        }
        return stripAllHtmlH1Nodes(source).strip();
    }

    /**
     * 移除 HTML 正文中的 h1 节点，正文标题由文章字段单独保存。
     *
     * @param html HTML 正文
     * @return 移除 h1 后的正文
     */
    private String stripAllHtmlH1Nodes(String html) {
        return HTML_TITLE_PATTERN.matcher(ContentPayloads.valueOrEmpty(html)).replaceAll("");
    }

    /**
     * 去除正文开头重复 Markdown 标题。
     *
     * @param body  正文
     * @param title 文章标题
     * @return 正文
     */
    private String stripLeadingMarkdownTitle(String body, String title) {
        String source = ContentPayloads.valueOrEmpty(body);
        String titleValue = ContentPayloads.valueOrEmpty(title).strip();
        if (source.isBlank() || titleValue.isBlank()) {
            return source.strip();
        }
        String[] lines = source.split("\\R", -1);
        int firstContentIndex = -1;
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].strip().isBlank()) {
                firstContentIndex = i;
                break;
            }
        }
        if (firstContentIndex < 0) {
            return "";
        }
        String firstLine = lines[firstContentIndex].strip();
        Matcher headingMatcher = MARKDOWN_TITLE_PATTERN.matcher(firstLine);
        if (headingMatcher.matches()) {
            String headingText = headingMatcher.group(2).strip();
            String prefixStripped = stripDuplicateTitlePrefixText(headingText, titleValue);
            if (prefixStripped != null && !prefixStripped.isBlank()) {
                lines[firstContentIndex] = prefixStripped;
                return joinMarkdownLinesWithoutLeadingBlank(lines);
            }
            if (headingMatcher.group(1).length() == 1 || looksLikeDuplicateTitle(headingText, titleValue)) {
                lines[firstContentIndex] = "";
                return joinMarkdownLinesWithoutLeadingBlank(lines);
            }
        }
        String prefixStripped = stripDuplicateTitlePrefixText(firstLine, titleValue);
        if (prefixStripped != null && !prefixStripped.isBlank()) {
            lines[firstContentIndex] = prefixStripped;
            return joinMarkdownLinesWithoutLeadingBlank(lines);
        }
        if (looksLikeDuplicateTitle(firstLine, titleValue)) {
            lines[firstContentIndex] = "";
            return joinMarkdownLinesWithoutLeadingBlank(lines);
        }
        return source.strip();
    }

    /**
     * 替换 HTML 顶层节点。
     *
     * @param source      原始 HTML
     * @param node        顶层节点
     * @param replacement 替换 HTML
     * @return 替换后的 HTML
     */
    private String replaceHtmlTopLevelNode(String source, HtmlTopLevelNode node, String replacement) {
        String value = ContentPayloads.valueOrEmpty(source);
        int start = Math.max(0, Math.min(node.start(), value.length()));
        int end = Math.max(start, Math.min(node.end(), value.length()));
        return value.substring(0, start) + ContentPayloads.valueOrEmpty(replacement) + value.substring(end);
    }

    /**
     * 拼接 Markdown 行并移除开头空行。
     *
     * @param lines Markdown 行
     * @return 正文
     */
    private String joinMarkdownLinesWithoutLeadingBlank(String[] lines) {
        int start = 0;
        while (start < lines.length && ContentPayloads.valueOrEmpty(lines[start]).strip().isBlank()) {
            start++;
        }
        List<String> kept = new ArrayList<>();
        for (int i = start; i < lines.length; i++) {
            kept.add(lines[i]);
        }
        return String.join("\n", kept).strip();
    }

    /**
     * 构造标题匹配键。
     *
     * @param text 原始标题文本
     * @return 归一化后的匹配键
     */
    private String titleMatchKey(String text) {
        String value = TAG_PATTERN.matcher(ContentPayloads.valueOrEmpty(text)).replaceAll("");
        value = Pattern.compile("!\\[[^\\]]*]\\([^)]*\\)").matcher(value).replaceAll("");
        value = Pattern.compile("\\[([^\\]]+)]\\([^)]*\\)").matcher(value).replaceAll("$1");
        value = Pattern.compile("^[#>\\s*`_~「」《》“”\"'【】（）()\\[\\]:：|/\\-]+").matcher(value).replaceAll("");
        value = Pattern.compile("[#>\\s*`_~「」《》“”\"'【】（）()\\[\\]:：|/\\-]+$").matcher(value).replaceAll("");
        value = Pattern.compile("(?i)^(?:标题|文章标题|推荐标题|当前标题)\\s*[:：]\\s*").matcher(value).replaceAll("");
        return Pattern.compile("[\\s\\W_]+", Pattern.UNICODE_CHARACTER_CLASS)
                .matcher(value)
                .replaceAll("")
                .toLowerCase(Locale.ROOT);
    }

    /**
     * 判断文本是否像重复标题。
     *
     * @param text  待判断文本
     * @param title 文章标题
     * @return 重复标题时返回 true
     */
    private boolean looksLikeDuplicateTitle(String text, String title) {
        String textKey = titleMatchKey(text);
        String titleKey = titleMatchKey(title);
        if (textKey.isBlank() || titleKey.isBlank()) {
            return false;
        }
        if (textKey.equals(titleKey)) {
            return true;
        }
        String shorter = textKey.length() <= titleKey.length() ? textKey : titleKey;
        String longer = textKey.length() > titleKey.length() ? textKey : titleKey;
        if (shorter.length() >= 8 && longer.startsWith(shorter)) {
            return shorter.length() / (double) Math.max(1, longer.length()) >= 0.78;
        }
        return false;
    }

    /**
     * 从首行或首块正文里剥离标题前缀。
     *
     * @param text  首行文本
     * @param title 文章标题
     * @return 剥离后的正文；无法剥离时返回 null
     */
    private String stripDuplicateTitlePrefixText(String text, String title) {
        String raw = ContentPayloads.valueOrEmpty(text).strip();
        String titleValue = ContentPayloads.valueOrEmpty(title).strip();
        if (raw.isBlank() || titleValue.isBlank()) {
            return null;
        }
        List<String> candidates = new ArrayList<>();
        candidates.add(titleValue);
        String strippedTitle = titleValue.replaceAll("^[ #>*`_~「」《》“”\"'【】（）()\\[\\]:：|/\\-]+", "")
                .replaceAll("[ #>*`_~「」《》“”\"'【】（）()\\[\\]:：|/\\-]+$", "");
        if (!strippedTitle.isBlank() && !candidates.contains(strippedTitle)) {
            candidates.add(strippedTitle);
        }
        candidates.sort((left, right) -> Integer.compare(right.length(), left.length()));
        for (String candidate : candidates) {
            if (candidate.isBlank()) {
                continue;
            }
            if (raw.equals(candidate) || looksLikeDuplicateTitle(raw, candidate)) {
                return "";
            }
            if (raw.startsWith(candidate)) {
                String rest = raw.substring(candidate.length()).replaceFirst("^[ \\t\\r\\n:：,，。.!！?？\\-—|｜]+", "");
                if (titleMatchKey(rest).length() >= 6) {
                    return rest;
                }
            }
        }
        return null;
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
        return List.of("html_template", "learned_html_template", "markdown_template").contains(kind) ? "html" : "markdown";
    }

    /**
     * 根据字数范围和正文格式估算最大 token。
     *
     * @param wordCountRange 字数范围
     * @param contentFormat  正文格式
     * @return 最大 token 数
     */
    private int maxTokensForWordCount(Object wordCountRange, String contentFormat) {
        WordCountRange range = resolveWordCountRange(wordCountRange);
        int targetChars = range.maximum() == null ? range.minimum() + 900 : (range.minimum() + range.maximum()) / 2;
        int estimatedTokens;
        if ("html".equals(contentFormat)) {
            estimatedTokens = (int) (targetChars * 1.85) + 2200;
        } else {
            estimatedTokens = (int) (targetChars * 1.45) + 1600;
        }
        return Math.max(4096, Math.min(16000, estimatedTokens));
    }

    /**
     * 解析字数范围。
     *
     * @param wordCountRange 字数范围
     * @return 字数范围对象
     */
    private WordCountRange resolveWordCountRange(Object wordCountRange) {
        String value = blankDefault(wordCountRange, DEFAULT_WORD_COUNT_RANGE);
        return switch (value) {
            case "0-1000" -> new WordCountRange(600, 1000, "1000 字以内");
            case "1000-2000" -> new WordCountRange(1000, 2000, "1000-2000 字");
            case "3000-4000" -> new WordCountRange(3000, 4000, "3000-4000 字");
            case "4000-5000" -> new WordCountRange(4000, 5000, "4000-5000 字");
            case "5000+" -> new WordCountRange(5000, null, "5000 字以上");
            default -> new WordCountRange(2000, 3000, "2000-3000 字");
        };
    }

    /**
     * 读取文章可编辑正文。
     *
     * @param article       文章实体
     * @param contentFormat 正文格式
     * @return 正文
     */
    private String articleSourceContent(TbArticle article, String contentFormat) {
        return "html".equals(contentFormat)
                ? ContentPayloads.valueOrEmpty(article.getHtmlContent())
                : ContentPayloads.valueOrEmpty(article.getMarkdownContent());
    }

    /**
     * 提取 HTML 文本。
     *
     * @param html HTML 片段
     * @return 文本
     */
    private String htmlText(String html) {
        String withoutScript = SCRIPT_STYLE_PATTERN.matcher(ContentPayloads.valueOrEmpty(html)).replaceAll(" ");
        String withBreaks = withoutScript
                .replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("(?i)</p\\s*>", "\n")
                .replaceAll("(?i)</h[1-6]\\s*>", "\n")
                .replaceAll("(?i)</li\\s*>", "\n");
        String stripped = TAG_PATTERN.matcher(withBreaks).replaceAll(" ");
        String unescaped = decodeHtmlEntities(stripped).replace('\u00A0', ' ');
        return unescaped
                .replaceAll("[ \\t\\x0B\\f\\r]+", " ")
                .replaceAll("\\n\\s+", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .strip();
    }

    /**
     * 生成草稿审阅使用的纯文本。
     *
     * @param content       正文内容
     * @param contentFormat 正文格式
     * @return 审阅文本
     */
    private String reviewText(String content, String contentFormat) {
        String value = ContentPayloads.valueOrEmpty(content);
        if ("html".equals(contentFormat)) {
            return htmlText(value);
        }
        return value.replace("\r\n", "\n")
                .replace("\r", "\n")
                .replaceAll("[ \\t\\x0B\\f]+", " ")
                .replaceAll(" *\\n *", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .strip();
    }

    /**
     * 计算段落结构指标。
     *
     * @param text 审阅文本
     * @return 段落结构指标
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
            if (normalized.length() < 35) {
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
     * 判断正文是否呈现明显列表骨架。
     *
     * @param text 审阅文本
     * @return 列表骨架明显时返回 true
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
     * 收集文本命中的短语。
     *
     * @param text    审阅文本
     * @param phrases 短语列表
     * @param limit   最大数量
     * @return 命中短语
     */
    private PayloadArray matchedPhrases(String text, List<String> phrases, int limit) {
        PayloadArray result = new PayloadArray();
        String compact = ContentPayloads.valueOrEmpty(text).replaceAll("\\s+", "");
        for (String phrase : phrases) {
            if (result.size() >= limit) {
                break;
            }
            String needle = ContentPayloads.valueOrEmpty(phrase).replaceAll("\\s+", "");
            if (!needle.isBlank() && compact.contains(needle) && !result.contains(phrase)) {
                result.add(phrase);
            }
        }
        return result;
    }

    /**
     * 收集人味审阅命中项。
     *
     * @param text 审阅文本
     * @return 命中项
     */
    private PayloadObject humanizerHits(String text) {
        PayloadObject hits = new PayloadObject();
        hits.put("patterns", matchedPhrases(text, HUMANIZER_PATTERN_PHRASES, 8));
        return hits;
    }

    /**
     * 计算正文长度保护结果。
     *
     * @param beforeText 修订前文本
     * @param afterText  修订后文本
     * @return 长度保护结果
     */
    private PayloadObject lengthGuard(String beforeText, String afterText) {
        int original = visibleCharCount(beforeText);
        int min = Math.max(1, (int) Math.floor(original * 0.75));
        int max = Math.max(min, (int) Math.ceil(original * 1.25));
        int actual = visibleCharCount(afterText);
        PayloadObject guard = new PayloadObject();
        guard.put("min", min);
        guard.put("max", max);
        guard.put("ok", original == 0 || (actual >= min && actual <= max));
        guard.put("soft", true);
        guard.put("reason", original == 0 || (actual >= min && actual <= max) ? "" : "修订后正文长度偏离首稿范围");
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
     * 统计可见字符数量。
     *
     * @param text 原始文本
     * @return 可见字符数量
     */
    private int visibleCharCount(String text) {
        return ContentPayloads.valueOrEmpty(text).replaceAll("\\s+", "").length();
    }

    /**
     * 截取 JSON 数组前几项。
     *
     * @param source 原始数组
     * @param limit  最大数量
     * @return 截取后的数组
     */
    private PayloadArray limitArray(PayloadArray source, int limit) {
        PayloadArray result = new PayloadArray();
        if (source == null || limit <= 0) {
            return result;
        }
        for (int i = 0; i < source.size() && result.size() < limit; i++) {
            result.add(source.get(i));
        }
        return result;
    }

    /**
     * 解析质量检查循环上限。
     *
     * @param payload 生成负载
     * @return 最大轮次数
     */
    private int maxHumanizeAttempts(PayloadObject payload) {
        return Math.max(1, Math.min(intValue(payload == null ? null : payload.get("max_humanize_attempts"), DEFAULT_MAX_HUMANIZE_ATTEMPTS), 3));
    }

    /**
     * 保留三位小数。
     *
     * @param value 原始数值
     * @return 规整后的数值
     */
    private double roundDouble(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }

    /**
     * 按字节上限截断摘要。
     *
     * @param text 原始文本
     * @return 摘要
     */
    private String safeDigest(String text) {
        String normalized = ContentPayloads.valueOrEmpty(text).replaceAll("\\s+", " ").strip();
        if (normalized.isBlank()) {
            return "";
        }
        byte[] bytes = normalized.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= DIGEST_MAX_BYTES) {
            return normalized;
        }
        String ellipsis = "...";
        int limit = Math.max(0, DIGEST_MAX_BYTES - ellipsis.getBytes(StandardCharsets.UTF_8).length);
        StringBuilder builder = new StringBuilder();
        int used = 0;
        for (int i = 0; i < normalized.length(); i++) {
            String ch = String.valueOf(normalized.charAt(i));
            int size = ch.getBytes(StandardCharsets.UTF_8).length;
            if (used + size > limit) {
                break;
            }
            builder.append(ch);
            used += size;
        }
        return builder.toString().strip() + ellipsis;
    }

    /**
     * 查询文章生成任务策略。
     *
     * @return 策略配置
     */
    private PayloadObject generationPolicy() {
        QueueSettingsSnapshot settings = jobCenterService.queueSettings();
        PayloadObject policy = new PayloadObject();
        policy.put("timeout_seconds", Math.max(settings.defaultTimeoutSecondsValue(), 180));
        policy.put("max_attempts", 2);
        return policy;
    }

    /**
     * 填充文章公共字段。
     *
     * @param article 文章实体
     */
    private void fillArticleBase(TbArticle article) {
        LocalDateTime now = LocalDateTime.now();
        article.setRefreshTime(0L);
        article.setVersion(0L);
        article.setDeleted(0);
        article.setCreateTime(now);
        article.setUpdateTime(now);
    }

    /**
     * 向输出流写一行 NDJSON。
     *
     * @param outputStream 输出流
     * @param event        事件对象
     * @throws IOException 输出失败时抛出
     */
    private void writeNdjson(OutputStream outputStream, PayloadObject event) throws IOException {
        outputStream.write((ContentPayloads.toJsonString(event) + "\n").getBytes(StandardCharsets.UTF_8));
        outputStream.flush();
    }

    /**
     * 等待下一次事件轮询。
     */
    private void sleepBeforeNextEvent() {
        sleepQuietly(200L);
    }

    /**
     * 安静等待指定毫秒数。
     *
     * @param millis 毫秒数
     */
    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new TaskCanceledException();
        }
    }

    /**
     * 添加一行非空素材。
     *
     * @param lines 文本行列表
     * @param label 标签
     * @param value 内容
     */
    private void addLine(List<String> lines, String label, Object value) {
        String text = ContentPayloads.valueOrEmpty(value).strip();
        if (!text.isBlank()) {
            lines.add(label + "：" + text);
        }
    }

    /**
     * 添加带长度限制的素材片段。
     *
     * @param lines 文本行列表
     * @param label 标签
     * @param value 内容
     * @param limit 最大长度
     */
    private void addClippedSegment(List<String> lines, String label, Object value, int limit) {
        String text = ContentPayloads.valueOrEmpty(value).strip();
        if (!text.isBlank()) {
            lines.add(label + "：\n" + clipText(text, limit));
        }
    }

    /**
     * 添加上传文件素材片段。
     *
     * @param lines   文本行列表
     * @param payload 生成负载
     */
    private void addFileSourceSegment(List<String> lines, PayloadObject payload) {
        String fileName = ContentPayloads.valueOrEmpty(payload == null ? "" : payload.get("file_name"));
        if (fileName.isBlank()) {
            return;
        }
        addLine(lines, "上传文件名", fileName);
    }

    /**
     * 读取账号名称。
     *
     * @param account 平台账号
     * @return 账号名称
     */
    private String accountName(PlatformAccountShellDTO account) {
        return accountText(account == null ? null : account.getName());
    }

    /**
     * 读取账号文本字段。
     *
     * @param value 字段值
     * @return 文本
     */
    private String accountText(Object value) {
        return ContentPayloads.valueOrEmpty(value);
    }

    /**
     * 读取账号主题。
     *
     * @param account 平台账号
     * @return 账号主题文本
     */
    private String accountTopics(PlatformAccountShellDTO account) {
        return account == null || account.getTopics() == null ? "" : String.join("、", account.getTopics());
    }

    /**
     * 读取跟进要求。
     *
     * @param payload 生成负载
     * @return 跟进要求
     */
    private String followText(PayloadObject payload) {
        if (!truthy(payload.get("follow_enabled"))) {
            return "无";
        }
        return blankDefault(payload.get("follow_text"), "按当前素材自然跟进，不新增无依据内容。");
    }

    /**
     * 读取风险规避要求。
     *
     * @param payload 生成负载
     * @return 风险规避要求
     */
    private String riskText(PayloadObject payload) {
        String riskMode = ContentPayloads.valueOrEmpty(payload.get("risk_mode"));
        String riskText = ContentPayloads.valueOrEmpty(payload.get("risk_text"));
        if (riskMode.isBlank() && riskText.isBlank()) {
            return "无";
        }
        return "模式：" + blankDefault(riskMode, "auto") + "\n" + blankDefault(riskText, "按平台内容安全边界处理敏感表达。");
    }

    /**
     * 读取表单字段。
     *
     * @param formFields 表单字段
     * @param key        字段名
     * @return 字段值
     */
    private String field(Map<String, String> formFields, String key) {
        if (formFields == null) {
            return "";
        }
        return ContentPayloads.valueOrEmpty(formFields.get(key));
    }

    /**
     * 拆分字符串列表。
     *
     * @param value 原始文本
     * @param regex 分隔表达式
     * @return JSON 数组
     */
    private PayloadArray splitList(String value, String regex) {
        PayloadArray result = new PayloadArray();
        for (String item : ContentPayloads.valueOrEmpty(value).split(regex)) {
            String text = item.strip();
            if (!text.isBlank()) {
                result.add(text);
            }
        }
        return result;
    }

    /**
     * 读取表单中的文本数组字段，兼容 JSON 数组和换行文本。
     *
     * @param formFields 表单字段
     * @param key        字段名
     * @return 文本数组
     */
    private PayloadArray textArrayField(Map<String, String> formFields, String key) {
        String value = field(formFields, key).strip();
        PayloadArray result = new PayloadArray();
        if (value.isBlank()) {
            return result;
        }
        List<String> parsed = ContentPayloads.parseTextArray(value);
        if (!parsed.isEmpty()) {
            parsed.forEach(result::add);
            return result;
        }
        for (String item : value.split("\\R+")) {
            String text = item.strip();
            if (!text.isBlank()) {
                result.add(text);
            }
        }
        if (result.isEmpty()) {
            result.add(value);
        }
        return result;
    }

    /**
     * 拼接 JSON 数组文本。
     *
     * @param array JSON 数组
     * @return 文本
     */
    private String joinArray(PayloadArray array) {
        if (array == null || array.isEmpty()) {
            return "";
        }
        List<String> values = new ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            String text = ContentPayloads.valueOrEmpty(array.get(i));
            if (!text.isBlank()) {
                values.add(text);
            }
        }
        return String.join("、", values);
    }

    /**
     * 将对象解析为 JSON 数组。
     *
     * @param value 原始对象
     * @return JSON 数组
     */
    private PayloadArray jsonArrayValue(Object value) {
        if (value instanceof PayloadArray array) {
            return array;
        }
        if (value instanceof List<?> list) {
            PayloadArray array = new PayloadArray();
            array.addValues(list);
            return array;
        }
        return parsePayloadArray(value == null ? "[]" : String.valueOf(value));
    }

    private PayloadObject parsePayloadObject(String value) {
        try {
            PayloadObject object = PayloadObject.parse(ContentPayloads.blankDefault(value, "{}"));
            return object == null ? new PayloadObject() : object;
        } catch (Exception ignored) {
            return new PayloadObject();
        }
    }

    private PayloadArray parsePayloadArray(String value) {
        try {
            PayloadArray array = PayloadArray.parse(ContentPayloads.blankDefault(value, "[]"));
            return array == null ? new PayloadArray() : array;
        } catch (Exception ignored) {
            return new PayloadArray();
        }
    }

    /**
     * 返回第一个非空 JSON 数组。
     *
     * @param arrays 候选数组
     * @return JSON 数组
     */
    private PayloadArray firstArray(PayloadArray... arrays) {
        if (arrays == null) {
            return new PayloadArray();
        }
        for (PayloadArray array : arrays) {
            if (array != null && !array.isEmpty()) {
                return array;
            }
        }
        return new PayloadArray();
    }

    /**
     * 返回非空文本。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return 文本
     */
    private String blankDefault(Object value, String defaultValue) {
        return ContentPayloads.blankDefault(value, defaultValue);
    }

    /**
     * 返回第一个非空文本。
     *
     * @param values 候选值
     * @return 文本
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
     * 从生成负载中读取工作空间 ID。
     *
     * @param payload 生成负载
     * @return 工作空间 ID；不存在时返回 null
     */
    private Long workspaceIdFromPayload(PayloadObject payload) {
        if (payload == null) {
            return null;
        }
        return longValue(firstNotBlank(
                payload.get("workspaceId"),
                payload.get("workspace_id"),
                payload.get("workspaceID")
        ));
    }

    /**
     * 左侧截取文本。
     *
     * @param value 原始文本
     * @param limit 最大长度
     * @return 截取后的文本
     */
    private String leftClip(String value, int limit) {
        String text = ContentPayloads.valueOrEmpty(value);
        return text.length() <= limit ? text : text.substring(0, limit);
    }

    /**
     * 按上限截断文本。
     *
     * @param value 原始文本
     * @param limit 最大长度
     * @return 截断文本
     */
    private String clipText(String value, int limit) {
        String text = ContentPayloads.valueOrEmpty(value).strip();
        if (limit <= 0 || text.length() <= limit) {
            return text;
        }
        return text.substring(0, limit).replaceAll("[，,、；;。.!? \\n]+$", "") + "...";
    }

    /**
     * 保留首尾重点截断长素材。
     *
     * @param value 原始文本
     * @param limit 最大长度
     * @return 截断文本
     */
    private String clipPreserveEdges(String value, int limit) {
        String text = ContentPayloads.valueOrEmpty(value).strip();
        if (limit <= 0 || text.length() <= limit) {
            return text;
        }
        String marker = "\n\n【中间素材因长度限制略去；不要凭空补写被略去的事实，优先使用已提供原文、事实卡和禁止推断边界。】\n\n";
        int budget = Math.max(limit - marker.length(), 0);
        int headLength = Math.max((int) (budget * 0.68), 0);
        int tailLength = Math.max(budget - headLength, 0);
        String head = text.substring(0, Math.min(headLength, text.length())).replaceAll("[，,、；;。.!? \\n]+$", "");
        String tail = tailLength <= 0 ? "" : text.substring(Math.max(text.length() - tailLength, 0)).replaceAll("^[，,、；;。.!? \\n]+", "");
        return (head + marker + tail).strip();
    }

    /**
     * 判断文本是否包含任意关键词。
     *
     * @param haystack 待搜索文本
     * @param needles  关键词
     * @return 包含任意关键词时返回 true
     */
    private boolean containsAny(String haystack, String... needles) {
        String text = ContentPayloads.valueOrEmpty(haystack);
        for (String needle : needles) {
            if (!ContentPayloads.valueOrEmpty(needle).isBlank() && text.contains(needle.toLowerCase())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断参数是否为真值。
     *
     * @param value 原始值
     * @return 为真时返回 true
     */
    private boolean truthy(Object value) {
        String text = ContentPayloads.text(value).toLowerCase();
        return "1".equals(text) || "true".equals(text) || "yes".equals(text) || "on".equals(text);
    }

    /**
     * 按客户端和模型返回习惯解析可空布尔值。
     *
     * @param value 原始值
     * @return 可识别时返回布尔值，无法识别时返回 null
     */
    private Boolean payloadBoolValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value instanceof Number number) {
            return number.doubleValue() != 0D;
        }
        String text = ContentPayloads.text(value).toLowerCase(Locale.ROOT);
        if (text.isBlank()) {
            return null;
        }
        if (List.of("1", "true", "yes", "on").contains(text)) {
            return true;
        }
        if (List.of("0", "false", "no", "off").contains(text)) {
            return false;
        }
        return null;
    }

    /**
     * 将对象转为整数。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return 整数
     */
    private int intValue(Object value, int defaultValue) {
        try {
            String text = ContentPayloads.text(value);
            return text.isBlank() ? defaultValue : Integer.parseInt(text);
        } catch (Exception ignored) {
            return defaultValue;
        }
    }

    /**
     * 将对象转为浮点数。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return 浮点数
     */
    private double doubleValue(Object value, double defaultValue) {
        try {
            String text = ContentPayloads.text(value);
            return text.isBlank() ? defaultValue : Double.parseDouble(text);
        } catch (Exception ignored) {
            return defaultValue;
        }
    }

    /**
     * 将对象转为长整数。
     *
     * @param value 原始值
     * @return 长整数；无法转换时返回 null
     */
    private Long longValue(Object value) {
        try {
            String text = ContentPayloads.text(value);
            return text.isBlank() ? null : Long.parseLong(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * 返回非空 JSON 数组。
     *
     * @param array JSON 数组
     * @return JSON 数组
     */
    private PayloadArray nullToArray(PayloadArray array) {
        return array == null ? new PayloadArray() : array;
    }

    private PayloadObject templateAssetPackPayload(TemplateAssetPackSnapshot snapshot) {
        if (snapshot == null || snapshot.getPack() == null || !snapshot.getPack().isObject()) {
            return new PayloadObject();
        }
        try {
            return PayloadObject.parse(snapshot.getPack().toString());
        } catch (Exception ignored) {
            return new PayloadObject();
        }
    }

    /**
     * 返回 UTC ISO 时间文本。
     *
     * @return 时间文本
     */
    private String utcNowText() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
    }

    /**
     * 动作接口响应结果。
     *
     * @param code    业务错误码
     * @param payload    业务响应数据
     */
    record GenerationOperationResult(Code code, JsonNode payload, String message) {

        GenerationOperationResult {
            code = code == null ? Code.PARAM_VERIFY_FAILED : code;
            if (payload == null) {
                payload = OBJECT_MAPPER.createObjectNode();
            }
            message = ContentPayloads.valueOrEmpty(message);
        }

        GenerationOperationResult(Code code, JsonNode payload) {
            this(code, payload, "");
        }
    }

    /**
     * 文章生成任务提交 typed 响应。
     *
     * @param code         业务错误码
     * @param payload      任务提交响应
     * @param message      提示文案
     */
    public record ArticleGenerationResult(
            Code code,
            ArticleGenerationTaskVO payload,
            String message
    ) {
        public boolean success() {
            return Code.SUCCESS.equals(code);
        }
    }

    /**
     * 模板组件渲染上下文。
     *
     * @param templateKey 模板 key
     * @param byType      按组件类型分组的模板组件
     */
    private record TemplateComponentRenderContext(String templateKey, JsonNode byType) {
        TemplateComponentRenderContext {
            byType = byType == null ? OBJECT_MAPPER.createObjectNode() : byType;
        }
    }

    /**
     * 模型生成结果。
     *
     * @param title 标题
     * @param body  正文
     */
    private record GeneratedContent(String title, String body) {
    }

    /**
     * 草稿处理结果。
     *
     * @param generated        最终正文
     * @param draftReview      草稿审阅结果
     * @param draftRefined     是否完成自动全文修订
     * @param humanizeAttempts 已执行诊断轮次数
     */
    private record DraftRefinementResult(GeneratedContent generated, JsonNode draftReview, boolean draftRefined, int humanizeAttempts) {
        DraftRefinementResult {
            draftReview = draftReview == null ? OBJECT_MAPPER.createObjectNode() : draftReview;
        }
    }

    /**
     * 来源事实行评分结果。
     *
     * @param score 事实优先级分数
     * @param index 来源文本中的原始顺序
     * @param text  事实行文本
     */
    private record FactLine(int score, int index, String text) {
    }

    /**
     * 文章保存结果。
     *
     * @param articleId     编辑器内核文章 ID
     * @param contentItemId 内容资产 ID
     */
    private record SavedArticle(Long articleId, Long contentItemId) {
    }

    /**
     * 字数范围配置。
     *
     * @param minimum 最小字数
     * @param maximum 最大字数
     * @param label   展示文案
     */
    private record WordCountRange(int minimum, Integer maximum, String label) {
    }

    /**
     * 模板骨架角色节点集合。
     *
     * @param heroBlock     标题或首屏骨架
     * @param introBlock    导语骨架
     * @param sectionBlocks 正文段落骨架
     * @param ctaBlock      收尾骨架
     */
    private record TemplateHarnessShells(Element heroBlock, Element introBlock, List<Element> sectionBlocks, Element ctaBlock) {
    }

    /**
     * 账号文末配置。
     *
     * @param followEnabled 是否追加关注提示
     * @param followText    关注提示文案
     * @param riskEnabled   是否追加风险提示
     * @param riskMode      风险提示模式
     * @param riskText      风险提示文案
     */
    private record AccountTailConfig(boolean followEnabled, String followText, boolean riskEnabled, String riskMode, String riskText) {
    }

    /**
     * 正文小节标题定位信息。
     *
     * @param heading 标题文本
     * @param start   起始位置
     * @param end     结束位置
     */
    private record SectionHeading(String heading, int start, int end) {
    }

    /**
     * HTML 顶层节点定位信息。
     *
     * @param tagName    标签名
     * @param start      节点起始位置
     * @param openingEnd 开始标签结束位置
     * @param end        节点结束位置
     * @param openingTag 开始标签
     * @param html       完整节点 HTML
     */
    private record HtmlTopLevelNode(String tagName, int start, int openingEnd, int end, String openingTag, String html) {
    }

    /**
     * HTML 标签替换信息。
     *
     * @param start      替换起始位置
     * @param end        替换结束位置
     * @param openingTag 替换内容
     */
    private record HtmlTagReplacement(int start, int end, String openingTag) {
    }

    /**
     * HTML 祖先标签栈信息。
     *
     * @param tagName    标签名
     * @param openingTag 开始标签
     */
    private record HtmlAncestorTag(String tagName, String openingTag) {
    }

    /**
     * 任务取消异常。
     */
    private static class TaskCanceledException extends RuntimeException {
    }
}
