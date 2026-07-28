package com.pip.studio.module.content.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.service.TextModelRuntimeService;
import com.pip.studio.module.content.entity.TbArticle;
import com.pip.studio.module.content.entity.TbArticleVersion;
import com.pip.studio.module.content.entity.TbContentItem;
import com.pip.studio.module.content.model.dto.ArticlePublishConfirmationSnapshotDTO;
import com.pip.studio.module.content.model.dto.ArticlePublishSnapshotDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.execution.model.dto.ArticleEditorTaskDTO;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.content.mapper.TbArticleMapper;
import com.pip.studio.module.content.mapper.TbArticleVersionMapper;
import com.pip.studio.module.content.model.form.ArticleAssistForm;
import com.pip.studio.module.content.model.form.ArticleEditorSaveForm;
import com.pip.studio.module.content.model.vo.ArticleAssistVO;
import com.pip.studio.module.content.model.vo.ArticleDraftQuotaVO;
import com.pip.studio.module.content.model.vo.ArticleEditorPayloadVO;
import com.pip.studio.module.content.model.vo.ArticlePreviewVO;
import com.pip.studio.module.material.model.dto.PersonaPresetProfileDTO;
import com.pip.studio.module.material.model.dto.TemplateLibrarySnapshot;
import com.pip.studio.module.execution.model.dto.JobTaskRowDTO;
import com.pip.studio.module.operation.service.ArticleWorkspaceService;
import com.pip.studio.module.inspiration.model.vo.HotspotListVO;
import com.pip.studio.module.inspiration.model.vo.HotspotPaginationVO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.material.model.dto.StyleLibraryItemDTO;
import com.pip.studio.module.material.model.dto.TemplateOptionDTO;
import com.pip.studio.module.material.service.TemplateOptionService;
import com.pip.studio.module.material.service.StyleLibraryService;
import com.pip.studio.module.execution.service.JobCenterService;
import com.pip.studio.module.material.service.ObjectStorageService;
import com.pip.studio.module.material.service.PersonaPresetReferenceService;
import com.pip.studio.module.material.service.TemplateService;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.user.service.UserReferenceService;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


/**
 * 文章编辑服务，负责新建上下文、草稿保存、预览和编辑器读写。
 */
@Service
@RequiredArgsConstructor
public class ArticleEditorService {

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
     * 默认文章标题。
     */
    private static final String DEFAULT_TITLE = "未命名文章";
    /**
     * 摘要最大字节数。
     */
    private static final int DIGEST_MAX_BYTES = 120;
    /**
     * 编辑辅助模型调用超时时间。
     */
    private static final int ASSIST_MODEL_TIMEOUT_SECONDS = 90;
    /**
     * 编辑器时间展示格式。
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
     * Markdown 模板容器块匹配规则。
     */
    private static final Pattern TEMPLATE_CONTAINER_BLOCK_PATTERN = Pattern.compile("(?ims)^\\s*:::\\s*(lead|summary|quote|compare|cards|cta|dialogue|timeline|callout)([^\\n]*)\\n(.*?)^\\s*:::\\s*$");
    /**
     * Markdown 模板容器起始行匹配规则。
     */
    private static final Pattern TEMPLATE_CONTAINER_OPEN_PATTERN = Pattern.compile("(?im)^\\s*:::\\s*(lead|summary|quote|compare|cards|cta|dialogue|timeline|callout)([^\\n]*)$");
    /**
     * 文章 HTML 标签识别规则。
     */
    private static final Pattern ARTICLE_HTML_TAG_PATTERN = Pattern.compile("(?i)</?(?:html|body|p|section|article|div|span|blockquote|ul|ol|li|h[1-7])\\b[^>]*>");
    /**
     * Markdown 代码块起始标记清理规则。
     */
    private static final Pattern MARKDOWN_FENCE_START_PATTERN = Pattern.compile("^```(?:markdown)?\\s*");
    /**
     * Markdown 代码块结束标记清理规则。
     */
    private static final Pattern MARKDOWN_FENCE_END_PATTERN = Pattern.compile("\\s*```$");
    /**
     * Markdown 标题匹配规则。
     */
    private static final Pattern MARKDOWN_TITLE_PATTERN = Pattern.compile("^\\s{0,3}(#{1,6})\\s+(.+?)\\s*$");
    /**
     * HTML 一级标题匹配规则。
     */
    private static final Pattern HTML_TITLE_PATTERN = Pattern.compile("(?is)<h1\\b[^>]*>.*?</h1>");
    /**
     * HTML 起始标签匹配规则。
     */
    private static final Pattern HTML_OPEN_TAG_PATTERN = Pattern.compile("(?is)<([a-z][a-z0-9:-]*)\\b[^>]*>");
    /**
     * 预览区可聚焦编辑的 HTML 标签集合。
     */
    private static final Set<String> PREVIEW_FOCUSABLE_TAGS = Set.of(
            "p",
            "blockquote",
            "ul",
            "ol",
            "h1",
            "h2",
            "h3",
            "h4",
            "h5",
            "h6",
            "h7",
            "pre",
            "table",
            "hr"
    );
    /**
     * 重复段落符号清理规则。
     */
    private static final Pattern REPEATED_PARAGRAPH_SYMBOL_PATTERN = Pattern.compile("[#*_`>~\\-—。，、！？；：,.!?;:（）()「」《》\"“”'‘’]");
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
     * 低 AI 味校准规则提示词。
     */
    private static final String LOW_AI_CALIBRATION_RULES = """
            补充的低 AI 味校准规则：
            1. 表达风格去 AI 化
            - 替换生硬书面套话，禁用“随着科技发展”“近年来”这类空泛起手式。
            - 避免 AI 式中立无立场表述。不要只说“有影响”，要把观点落到具体判断上。
            - 技术点必须尽量搭配生活化类比、业务动作或落地案例，避免纯术语堆砌。

            2. 内容逻辑去 AI 化
            - 所有结论都要尽量配事实支撑、案例支撑或来源支撑，避免空泛推导。
            - 主动加入真实行业体感细节：团队怎么问、项目怎么推进、预算怎么改、流程卡在哪。
            - 禁用绝对化表述，删掉“100%”“完全”“肯定会”“必然”，改成“目前来看”“大概率”“多数情况下”“从现有案例看”。

            3. 排版结构去 AI 化
            - 禁止 3-5 行一断的碎片化短段落，优先写 2-4 个逻辑连贯的自然长段。
            - 禁用数字有序/无序列表当主要叙述方式，优先改成自然段里的递进表达。
            - 避免每句话单独成段，只有切换到新章节或新观点时再分段。

            4. 细节校准去 AI 化
            - 避免工整对仗的套话句式，把判断写回正常表达。
            - 允许少量轻微口语化衔接词，比如“说实话”“有意思的是”“其实很多人没注意到”“换个角度看”，但不要整篇都靠口头禅撑着。
            - 删除所有正确的废话，直接切入真正有信息量的内容。
            """;
    /**
     * Humanizer-zh 参考规则提示词。
     */
    private static final String HUMANIZER_ZH_RULES = """
            参考 Humanizer-zh 的降 AI 痕迹规则：
            - 不要动不动把普通事实写成“标志着某种转折”“反映更大趋势”“具有重要意义”；除非素材真的支持，否则直接写发生了什么、谁受影响、动作是什么。
            - 少写宣传腔和景观腔，像“充满活力”“令人惊叹”“迷人”“著名”“自然之美”这类词，优先换成可验证事实。
            - 不要用“专家认为”“业内人士指出”“一些观察者认为”“多个来源显示”这类模糊归因；能写清来源就写清，写不清就直接当成你的判断。
            - 少用否定式排比和递进式排比，也少用为了显得完整而强行凑三点。
            - 避免空泛升格，不要把每个产品动作、公司发布或市场变化都拔高成行业拐点、时代信号或长期趋势证明。
            - 如果一句话听起来像新闻稿、宣传文案或刻意设计的金句，通常要再改一遍，写回正常人会说的话。
            - 保留人的声音，可以有克制的态度、犹豫和保留，但不要表演人格。
            """;
    /**
     * 检测器感知的低 AI 写作规则提示词。
     */
    private static final String DETECTOR_AWARE_LOW_AI_RULES = """
            融合低 AI 味写作协议（以用户方法论为主，参考项目 playbook 和历史可取规则；规则只做事实、风控和排版参考，不决定文风）：
            - 写作前只在内部完成四个判断：这篇最核心的事实是什么、读者最容易误判哪里、哪些段落必须放锚点、结尾停在哪个现实问题上；这些判断不要输出成清单。
            - 方法论是思考顺序，不是版面模板。不要固定五段式，不要每篇都“开头引用块 + 标题 + 文本 + 中段引用块 + 结尾横线”，不同题材要长出不同结构。
            - 开头要尽快落到具名对象、具体数字、冲突事实或明确判断，禁止空泛背景、定义科普、摘要式开场；开头默认普通正文段，不整段加粗，不默认引用块、lead、summary 或大色块。时间表达必须来自素材里的事件时间，不能用采集时间或“最近”糊过去。
            - 禁止高 AI 味空话和检测器高风险词：值得关注、不容忽视、引发广泛讨论、带来深远影响、随着技术发展、机遇与挑战、具有重要意义、至关重要、无疑、重磅消息、未来可期、拭目以待、总的来说、综上所述。
            - 不要假装全面。正文至少有 2 处有边界的判断句，分散在不同部分，例如“目前看更像是……”“这件事短期先影响……”“这个前提如果变了，结论也要跟着变”，不能都堆在结尾。
            - 大幅压低检测器高敏句式：否定式排比、递进式排比、真正关键在于、核心问题是、这意味着、本质上、从这个角度看、换句话说、说白了。能删就删，必须表达转折时改成普通叙述。
            - 段落节奏不能匀速：主段落尽量写到公众号阅读里的 8-15 行，一个段落讲透一个逻辑；短段只用来转折或落锤，禁止一句话一段、连续短段和碎片化刷屏。
            - 标点按语境选择，不把“—/——”当低 AI 味工具。轻承接或自然停顿可用逗号，解释说明可用冒号；破折号只用于必要插入、语义突转或引语语气，不能批量替代普通标点。
            - 每个段落标题必须带一个具体锚点：时间、公司、产品、数字、政策条文、成本口径、业务动作或真实场景。HTML 正文里段落标题默认用 h3 中标题，素材不足时收缩论断，不编数据、不编采访、不编朋友经历。
            - 专业词只在必要时出现，出现后要落到大白话、业务动作或产业链环节；不要把术语堆成报告。
            - 组件只服务文章内核：先看当前模板实际提供的组件适用场景，再判断这一段是否真的需要组件；没有合适内容就用自然正文承载。任何组件都不能替代文章判断。
            - 结尾自然停住，不补“总结全文”“持续关注”“未来可期”；可以停在一个未完全解决的现实约束、下一步观察点或带边界的判断上。

            去 AI 味 7 条硬规则：
            1. 不要一句话一段。主段落必须是完整推导，通常承载 2-4 个句子和一个完整逻辑。
            2. 禁止“首先/其次/最后/综上所述”。需要递进时，用自然推进，比如“这笔账继续往下算”“这个变化先落到哪一环”“现在回头看”。
            3. 删除所有正确废话，尤其是“随着技术不断发展，行业持续进步”这类没有信息增量的句子。
            4. 软化绝对判断，把“必将颠覆、一定会、所有”改成“目前看、可能、大概率、估计、在这个前提下”。
            5. 不写上帝视角。要加入行业体感和时间参照，例如“两年前行业的共识是……但现实是……”“GPT-4 刚出来时，很多人觉得……”。
            6. 不写工整排比和对仗，尤其不要用否定式排比当核心句式。句子要有长有短，有转折、有保留，别像模板自动生成。
            7. 结尾不用升华，用类比、问句或留白停住；观点说完就停。
            8. 不靠破折号和断裂短段做人味；需要停顿时，优先重排句序、拆成两句、用逗号/句号/冒号/分号，或把短句并回自然段。
            """;

    private final TbArticleMapper articleMapper;
    private final TbArticleVersionMapper articleVersionMapper;
    private final UserService userService;
    private final UserReferenceService userReferenceService;
    private final PlatformAccountService platformAccountService;
    private final TemplateOptionService templateOptionService;
    private final PersonaPresetReferenceService personaPresetReferenceService;
    private final StyleLibraryService styleLibraryService;
    private final TemplateService templateService;
    private final ArticleWorkspaceService articleWorkspaceService;
    private final JobCenterService jobCenterService;
    private final TextModelRuntimeService textModelRuntimeService;
    private final ContentService contentApplicationService;
    private final ObjectStorageService objectStorageService;

    /**
     * 查询新建文章上下文并返回 typed VO。
     *
     * @param user         当前用户
     * @param sourceType   预填来源类型
     * @param hotspotTitle 预填热点标题
     * @param hotspotId    预填热点 ID
     * @return typed 动作响应
     */
    public ArticleEditorResult<ArticleEditorPayloadVO> newArticleContextResult(UserRefDTO user, String sourceType, String hotspotTitle, String hotspotId) {
        return toEditorResult(newArticleContext(user, sourceType, hotspotTitle, hotspotId));
    }

    /**
     * 查询新建文章上下文并返回 typed VO。
     *
     * @param userId       当前用户 ID
     * @param sourceType   预填来源类型
     * @param hotspotTitle 预填热点标题
     * @param hotspotId    预填热点 ID
     * @return typed 动作响应
     */
    public ArticleEditorResult<ArticleEditorPayloadVO> newArticleContextResult(Long userId, String sourceType, String hotspotTitle, String hotspotId) {
        UserRefDTO user = requireUser(userId);
        return user == null
                ? toEditorResult(failure(Code.USER_NOT_FOUND))
                : newArticleContextResult(user, sourceType, hotspotTitle, hotspotId);
    }

    /**
     * 保存当前正文为草稿并返回 typed VO。
     *
     * @param user 当前用户
     * @param form 保存请求
     * @return typed 动作响应
     */
    public ArticleEditorResult<ArticleEditorPayloadVO> saveDraft(UserRefDTO user, ArticleEditorSaveForm form) {
        return toEditorResult(saveDraft(user, draftSaveRequest(form)));
    }

    /**
     * 保存当前正文为草稿并返回 typed VO。
     *
     * @param userId 当前用户 ID
     * @param form   保存请求
     * @return typed 动作响应
     */
    public ArticleEditorResult<ArticleEditorPayloadVO> saveDraft(Long userId, ArticleEditorSaveForm form) {
        UserRefDTO user = requireUser(userId);
        return user == null
                ? toEditorResult(failure(Code.USER_NOT_FOUND))
                : saveDraft(user, form);
    }

    /**
     * 创建空白文章草稿并返回 typed VO。
     *
     * @param user 当前用户
     * @param form 创建请求
     * @return typed 动作响应
     */
    public ArticleEditorResult<ArticleEditorPayloadVO> createBlankDraft(UserRefDTO user, ArticleEditorSaveForm form) {
        return toEditorResult(createBlankDraft(user, editorSaveRequest(form)));
    }

    /**
     * 创建空白文章草稿并返回 typed VO。
     *
     * @param userId 当前用户 ID
     * @param form   创建请求
     * @return typed 动作响应
     */
    public ArticleEditorResult<ArticleEditorPayloadVO> createBlankDraft(Long userId, ArticleEditorSaveForm form) {
        UserRefDTO user = requireUser(userId);
        return user == null
                ? toEditorResult(failure(Code.USER_NOT_FOUND))
                : createBlankDraft(user, form);
    }

    /**
     * 生成文章预览并返回 typed VO。
     *
     * @param user 当前用户
     * @param form 预览请求
     * @return typed 动作响应
     */
    public ArticleEditorResult<ArticlePreviewVO> previewArticle(UserRefDTO user, ArticleEditorSaveForm form) {
        return toPreviewResult(previewArticle(user, editorSaveRequest(form)));
    }

    /**
     * 生成文章预览并返回 typed VO。
     *
     * @param userId 当前用户 ID
     * @param form   预览请求
     * @return typed 动作响应
     */
    public ArticleEditorResult<ArticlePreviewVO> previewArticle(Long userId, ArticleEditorSaveForm form) {
        UserRefDTO user = requireUser(userId);
        return user == null
                ? toPreviewResult(failure(Code.USER_NOT_FOUND))
                : previewArticle(user, form);
    }

    /**
     * 查询文章编辑器数据并返回 typed VO。
     *
     * @param user      当前用户
     * @param articleId 文章 ID
     * @return typed 动作响应
     */
    public ArticleEditorResult<ArticleEditorPayloadVO> articleEditorResult(UserRefDTO user, Long articleId) {
        return toEditorResult(articleEditor(user, articleId));
    }

    /**
     * 查询文章编辑器数据并返回 typed VO。
     *
     * @param userId    当前用户 ID
     * @param articleId 文章 ID
     * @return typed 动作响应
     */
    public ArticleEditorResult<ArticleEditorPayloadVO> articleEditorResult(Long userId, Long articleId) {
        UserRefDTO user = requireUser(userId);
        return user == null
                ? toEditorResult(failure(Code.USER_NOT_FOUND))
                : articleEditorResult(user, articleId);
    }

    /**
     * 保存文章编辑内容并返回 typed VO。
     *
     * @param user      当前用户
     * @param articleId 文章 ID
     * @param form      保存请求
     * @return typed 动作响应
     */
    public ArticleEditorResult<ArticleEditorPayloadVO> saveArticleEdit(UserRefDTO user, Long articleId, ArticleEditorSaveForm form) {
        return toEditorResult(saveArticleEdit(user, articleId, editorSaveRequest(form)));
    }

    /**
     * 保存文章编辑内容并返回 typed VO。
     *
     * @param userId    当前用户 ID
     * @param articleId 文章 ID
     * @param form      保存请求
     * @return typed 动作响应
     */
    public ArticleEditorResult<ArticleEditorPayloadVO> saveArticleEdit(Long userId, Long articleId, ArticleEditorSaveForm form) {
        UserRefDTO user = requireUser(userId);
        return user == null
                ? toEditorResult(failure(Code.USER_NOT_FOUND))
                : saveArticleEdit(user, articleId, form);
    }

    /**
     * 生成局部辅助文本并返回 typed VO。
     *
     * @param user      当前用户
     * @param articleId 文章 ID
     * @param form      辅助编辑请求
     * @return typed 动作响应
     */
    public ArticleEditorResult<ArticleAssistVO> assistArticleContent(UserRefDTO user, Long articleId, ArticleAssistForm form) {
        return toAssistResult(assistArticleContent(user, articleId, assistRequest(form)));
    }

    /**
     * 生成局部辅助文本并返回 typed VO。
     *
     * @param userId    当前用户 ID
     * @param articleId 文章 ID
     * @param form      辅助编辑请求
     * @return typed 动作响应
     */
    public ArticleEditorResult<ArticleAssistVO> assistArticleContent(Long userId, Long articleId, ArticleAssistForm form) {
        UserRefDTO user = requireUser(userId);
        return user == null
                ? toAssistResult(failure(Code.USER_NOT_FOUND))
                : assistArticleContent(user, articleId, form);
    }

    /**
     * 插入正文图片并返回 typed VO。
     *
     * @param user      当前用户
     * @param articleId 文章 ID
     * @param imageUrl  图片访问地址
     * @return typed 动作响应
     */
    public ArticleEditorResult<ArticleEditorPayloadVO> insertInlineImageResult(UserRefDTO user, Long articleId, String imageUrl) {
        return toEditorResult(insertInlineImage(user, articleId, imageUrl));
    }

    /**
     * 插入正文图片并返回 typed VO。
     *
     * @param userId    当前用户 ID
     * @param articleId 文章 ID
     * @param imageUrl  图片访问地址
     * @return typed 动作响应
     */
    public ArticleEditorResult<ArticleEditorPayloadVO> insertInlineImageResult(Long userId, Long articleId, String imageUrl) {
        UserRefDTO user = requireUser(userId);
        return user == null
                ? toEditorResult(failure(Code.USER_NOT_FOUND))
                : insertInlineImageResult(user, articleId, imageUrl);
    }

    /**
     * 重写指定段落并返回 typed VO。
     *
     * @param user           当前用户
     * @param articleId      文章 ID
     * @param sectionHeading 小节标题
     * @param instruction    额外重写要求
     * @return typed 动作响应
     */
    public ArticleEditorResult<ArticleEditorPayloadVO> regenerateSectionResult(UserRefDTO user, Long articleId, String sectionHeading, String instruction) {
        return toEditorResult(regenerateSection(user, articleId, sectionHeading, instruction));
    }

    /**
     * 重写指定段落并返回 typed VO。
     *
     * @param userId         当前用户 ID
     * @param articleId      文章 ID
     * @param sectionHeading 小节标题
     * @param instruction    额外重写要求
     * @return typed 动作响应
     */
    public ArticleEditorResult<ArticleEditorPayloadVO> regenerateSectionResult(Long userId, Long articleId, String sectionHeading, String instruction) {
        UserRefDTO user = requireUser(userId);
        return user == null
                ? toEditorResult(failure(Code.USER_NOT_FOUND))
                : regenerateSectionResult(user, articleId, sectionHeading, instruction);
    }

    /**
     * 构造新建文章页上下文。
     *
     * @param user         当前用户
     * @param sourceType   预填来源类型
     * @param hotspotTitle 预填热点标题
     * @param hotspotId    预填热点 ID
     * @return 动作响应结果
     */
    private OperationResult newArticleContext(UserRefDTO user, String sourceType, String hotspotTitle, String hotspotId) {
        try {
            return operationResult(newArticleContextPayload(user, sourceType, hotspotTitle, hotspotId));
        } catch (Exception ex) {
            return failure(Code.ERROR);
        }
    }

    /**
     * 保存当前正文为草稿。
     *
     * @param user    当前用户
     * @param request 保存请求
     * @return 动作响应结果
     */
    @Transactional(rollbackFor = Exception.class)
    private OperationResult saveDraft(UserRefDTO user, EditorSaveRequest request) {
        PlatformAccountShellDTO account = platformAccountService.activeShellOrNull(user.userId());
        if (account == null) {
            return failure(Code.ACCOUNT_NOT_BOUND);
        }
        EditorSaveRequest payload = request == null ? EditorSaveRequest.empty() : request;
        String contentFormat = resolveContentFormat("", payload.contentFormat());
        String sourceContent = "html".equals(contentFormat) ? text(payload.htmlContent()) : text(payload.markdownContent());
        if (sourceContent.strip().isBlank()) {
            return failure(Code.CONTENT_BODY_INVALID);
        }

        String title = blankDefault(payload.title(), DEFAULT_TITLE);
        String summary = text(payload.summary());
        String sourceType = blankDefault(payload.sourceType(), "title");
        String themeName = blankDefault(payload.themeName(), blankDefault(account.getDefaultTheme(), DEFAULT_THEME_NAME));
        String templateKind = blankDefault(payload.templateKind(), DEFAULT_TEMPLATE_KIND);
        String templateKey = blankDefault(payload.templateKey(), themeName);
        String templateScope = blankDefault(payload.templateScope(), DEFAULT_TEMPLATE_SCOPE);
        String templateLabel = text(payload.templateLabel());
        Long taskId = payload.taskId();

        ContentBundle content = normalizeArticleContent(title, sourceContent, contentFormat);
        String summaryText = resolveSummary(summary, content, content.safeTitle());
        ObjectNode sourcePayload = baseSourcePayload(themeName, templateKind, templateKey, templateScope, templateLabel, content.contentFormat(), taskId);
        sourcePayload.put("saved_from", taskId == null ? "manual" : "stream_partial");
        sourcePayload.put("task_id", taskId);

        TbArticle article = newArticleEntity(user, account, sourceType, themeName, content, summaryText, sourcePayload, taskId);
        articleMapper.insert(article);
        insertArticleVersion(
                article.getId(),
                1,
                "html".equals(content.contentFormat()) ? article.getHtmlContent() : content.versionContent()
        );
        linkTaskToArticle(user.userId(), taskId, article.getId());
        Long contentItemId = contentItemId(contentApplicationService.saveArticleContentVersion(user, account, article));

        ObjectNode response = editorPayload(user, article.getId());
        putContentItemId(response, contentItemId);
        response.put("message", "草稿已保存，现在可以继续富文本编辑。");
        return operationResult(response);
    }

    /**
     * 创建一篇可直接编辑的空白文章草稿。
     *
     * @param user    当前用户
     * @param request 创建请求
     * @return 编辑器响应结果
     */
    @Transactional(rollbackFor = Exception.class)
    private OperationResult createBlankDraft(UserRefDTO user, EditorSaveRequest request) {
        PlatformAccountShellDTO account = platformAccountService.activeShellOrNull(user.userId());
        if (account == null) {
            return failure(Code.ACCOUNT_NOT_BOUND);
        }
        EditorSaveRequest payload = request == null ? EditorSaveRequest.empty() : request;
        String title = blankDefault(payload.title(), DEFAULT_TITLE);
        String themeName = blankDefault(payload.themeName(), blankDefault(account.getDefaultTheme(), DEFAULT_THEME_NAME));
        String templateKind = blankDefault(payload.templateKind(), DEFAULT_TEMPLATE_KIND);
        String templateKey = blankDefault(payload.templateKey(), themeName);
        String templateScope = blankDefault(payload.templateScope(), DEFAULT_TEMPLATE_SCOPE);
        String templateLabel = text(payload.templateLabel());

        ContentBundle content = normalizeArticleContent(title, "<p><br></p>", "html");
        ObjectNode sourcePayload = baseSourcePayload(themeName, templateKind, templateKey, templateScope, templateLabel, "html", null);
        sourcePayload.put("saved_from", "manual");

        TbArticle article = newArticleEntity(user, account, "manual", themeName, content, "", sourcePayload, null);
        articleMapper.insert(article);
        insertArticleVersion(article.getId(), 1, article.getHtmlContent());
        Long contentItemId = contentItemId(contentApplicationService.saveArticleContentVersion(user, account, article));

        ObjectNode response = editorPayload(user, article.getId());
        putContentItemId(response, contentItemId);
        response.put("message", "空白文章已创建，可以直接编辑。");
        return operationResult(response);
    }

    /**
     * 构造文章预览响应。
     *
     * @param user    当前用户
     * @param request 预览请求
     * @return 动作响应结果
     */
    private OperationResult previewArticle(UserRefDTO user, EditorSaveRequest request) {
        EditorSaveRequest payload = request == null ? EditorSaveRequest.empty() : request;
        try {
            String title = text(payload.title());
            String themeName = blankDefault(payload.themeName(), DEFAULT_THEME_NAME);
            String templateKind = text(payload.templateKind());
            String contentFormat = resolveContentFormat(templateKind, payload.contentFormat());
            String markdownContent = text(payload.markdownContent());
            String htmlContent = text(payload.htmlContent());
            if (!"html".equals(contentFormat) && !htmlContent.strip().isBlank()) {
                contentFormat = "html";
            }
            String rawHtml = "html".equals(contentFormat) ? htmlContent : markdownToHtml(markdownContent);
            ObjectNode response = objectNode();
            response.put("ok", true);
            response.put("preview_doc", buildPreviewDocument(title, rawHtml, themeName));
            response.put("summary", safeDigest("html".equals(contentFormat) ? htmlText(rawHtml) : markdownContent));
            return operationResult(response);
        } catch (Exception ex) {
            return failure(Code.PARAM_VERIFY_FAILED);
        }
    }

    /**
     * 查询编辑器业务数据。
     *
     * @param user      当前用户
     * @param articleId 文章 ID
     * @return 动作响应结果
     */
    private OperationResult articleEditor(UserRefDTO user, Long articleId) {
        WorkspaceArticleResult resolved = resolveWorkspaceArticle(user.userId(), articleId);
        if (resolved.article() == null) {
            return failure(resolved.code());
        }
        return operationResult(editorPayload(user, articleId));
    }

    /**
     * 保存编辑器中的文章版本。
     *
     * @param user      当前用户
     * @param articleId 文章 ID
     * @param request   保存请求
     * @return 动作响应结果
     */
    @Transactional(rollbackFor = Exception.class)
    private OperationResult saveArticleEdit(UserRefDTO user, Long articleId, EditorSaveRequest request) {
        WorkspaceArticleResult resolved = resolveWorkspaceArticle(user.userId(), articleId);
        if (resolved.article() == null) {
            return failure(resolved.code());
        }
        TbArticle article = resolved.article();
        EditorSaveRequest payload = request == null ? EditorSaveRequest.empty() : request;
        ObjectNode sourcePayload = parseObjectNode(article.getSourcePayloadJson());

        String title = blankDefault(payload.title(), blankDefault(article.getTitle(), DEFAULT_TITLE));
        String summary = text(payload.summary());
        String contentFormat = resolveContentFormat(text(sourcePayload.get("template_kind")), firstNotBlank(payload.contentFormat(), sourcePayload.get("content_format"), "markdown"));
        String sourceContent = "html".equals(contentFormat) ? text(payload.htmlContent()) : text(payload.markdownContent());
        String themeName = blankDefault(payload.themeName(), blankDefault(article.getThemeName(), DEFAULT_THEME_NAME));
        String templateKind = blankDefault(payload.templateKind(), blankDefault(sourcePayload.get("template_kind"), DEFAULT_TEMPLATE_KIND));
        String templateKey = blankDefault(payload.templateKey(), blankDefault(sourcePayload.get("template_key"), themeName));
        String templateScope = blankDefault(payload.templateScope(), blankDefault(sourcePayload.get("template_scope"), DEFAULT_TEMPLATE_SCOPE));
        String templateLabel = blankDefault(payload.templateLabel(), text(sourcePayload.get("template_label")));

        ContentBundle content = normalizeArticleContent(title, sourceContent, contentFormat);
        ObjectNode nextSourcePayload = mergeTemplateSelection(sourcePayload, themeName, templateKind, templateKey, templateScope, templateLabel, content.contentFormat());
        String summaryText = resolveSummary(summary, content, content.safeTitle());
        String nextQuality = shouldKeepQuality(article, content) ? ContentPayloads.blankDefault(article.getQualityJson(), "{}") : "{}";

        article.setTitle(content.safeTitle());
        article.setMarkdownContent(content.markdownContent());
        String storedHtmlContent = storageText(article.getWorkspaceId(), content.htmlContent());
        article.setHtmlContent(storedHtmlContent);
        article.setSummary(summaryText);
        article.setQualityJson(nextQuality);
        article.setThemeName(themeName);
        article.setSourcePayloadJson(storageText(article.getWorkspaceId(), toJsonString(nextSourcePayload)));
        article.setUpdateTime(LocalDateTime.now());
        articleMapper.updateById(article);
        insertArticleVersion(
                article.getId(),
                nextVersionNo(article.getId()),
                "html".equals(content.contentFormat()) ? storedHtmlContent : content.versionContent()
        );
        Long contentItemId = contentItemId(contentApplicationService.saveArticleContentVersion(user, platformAccountService.shellByIdOrNull(user.userId(), article.getAccountId()), article));

        ObjectNode response = editorPayload(user, articleId);
        putContentItemId(response, contentItemId);
        response.put("message", "文章版本已保存。");
        return operationResult(response);
    }

    /**
     * 保存表单提交的文章编辑内容。
     *
     * @param user            当前用户
     * @param articleId       文章 ID
     * @param title           表单标题
     * @param summary         表单摘要
     * @param markdownContent 表单 Markdown 正文
     * @return 编辑器响应结果
     */
    @Transactional(rollbackFor = Exception.class)
    OperationResult saveArticleEditForm(UserRefDTO user, Long articleId, String title, String summary, String markdownContent) {
        WorkspaceArticleResult resolved = resolveWorkspaceArticle(user.userId(), articleId);
        if (resolved.article() == null) {
            return failure(resolved.code());
        }
        TbArticle article = resolved.article();
        ObjectNode sourcePayload = parseObjectNode(article.getSourcePayloadJson());
        String contentFormat = resolveContentFormat(text(sourcePayload.get("template_kind")), firstNotBlank(sourcePayload.get("content_format"), "markdown"));
        EditorSaveRequest request = editorSaveRequest(baseEditPayload(article, sourcePayload, contentFormat))
                .withTitle(blankDefault(title, blankDefault(article.getTitle(), DEFAULT_TITLE)))
                .withSummary(text(summary));
        if ("html".equals(contentFormat)) {
            request = request.withHtmlContent(ContentPayloads.valueOrEmpty(article.getHtmlContent()));
        } else {
            request = request.withMarkdownContent(ContentPayloads.valueOrEmpty(markdownContent));
        }
        return saveArticleEdit(user, articleId, request);
    }

    /**
     * 把已上传的正文图片插入文章正文并保存版本。
     *
     * @param user      当前用户
     * @param articleId 文章 ID
     * @param imageUrl  图片访问地址
     * @return 编辑器响应结果
     */
    @Transactional(rollbackFor = Exception.class)
    private OperationResult insertInlineImage(UserRefDTO user, Long articleId, String imageUrl) {
        WorkspaceArticleResult resolved = resolveWorkspaceArticle(user.userId(), articleId);
        if (resolved.article() == null) {
            return failure(resolved.code());
        }
        String url = ContentPayloads.valueOrEmpty(imageUrl).strip();
        if (url.isBlank()) {
            return failure(Code.FILE_UPLOAD_INVALID);
        }
        TbArticle article = resolved.article();
        ObjectNode sourcePayload = parseObjectNode(article.getSourcePayloadJson());
        String contentFormat = resolveContentFormat(text(sourcePayload.get("template_kind")), firstNotBlank(sourcePayload.get("content_format"), "markdown"));
        EditorSaveRequest request = editorSaveRequest(baseEditPayload(article, sourcePayload, contentFormat));
        if ("html".equals(contentFormat)) {
            String html = ContentPayloads.valueOrEmpty(article.getHtmlContent()).strip();
            String block = "<p><img src=\"" + escapeHtml(url) + "\" alt=\"配图\" /></p>";
            request = request.withHtmlContent(html.isBlank() ? block : html + "\n" + block);
        } else {
            String markdown = ContentPayloads.valueOrEmpty(article.getMarkdownContent()).strip();
            String block = "![配图](" + url + ")";
            request = request.withMarkdownContent(markdown.isBlank() ? block : markdown + "\n\n" + block + "\n");
        }
        OperationResult result = saveArticleEdit(user, articleId, request);
        return withMessage(result, "图片已插入正文。");
    }

    /**
     * 按小节标题重写文章中的指定段落。
     *
     * @param user           当前用户
     * @param articleId      文章 ID
     * @param sectionHeading 小节标题
     * @param instruction    额外重写要求
     * @return 编辑器响应结果
     */
    @Transactional(rollbackFor = Exception.class)
    private OperationResult regenerateSection(UserRefDTO user, Long articleId, String sectionHeading, String instruction) {
        WorkspaceArticleResult resolved = resolveWorkspaceArticle(user.userId(), articleId);
        if (resolved.article() == null) {
            return failure(resolved.code());
        }
        UserRefDTO userRef = user;
        String heading = ContentPayloads.valueOrEmpty(sectionHeading).strip();
        if (heading.isBlank()) {
            return failure(Code.PARAM_VERIFY_FAILED);
        }
        if (!textModelRuntimeService.ready(userRef, TextModelRuntimeService.ROLE_EXECUTOR)) {
            return failure(Code.TEXT_MODEL_CONFIG_INVALID);
        }
        TbArticle article = resolved.article();
        PlatformAccountShellDTO account = platformAccountService.shellByIdOrNull(user.userId(), article.getAccountId());
        String prompt = regenerateSectionPrompt(article, account, heading, instruction);
        try {
            String generated = textModelRuntimeService.invokeText(
                    userRef,
                    TextModelRuntimeService.ROLE_EXECUTOR,
                    articleSystemPrompt(article),
                    prompt,
                    0.85,
                    4096,
                    ASSIST_MODEL_TIMEOUT_SECONDS
            );
            String rewritten = cleanAssistGeneratedText(generated, "markdown");
            if (rewritten.isBlank() || isAdviceLikeMarkdown(rewritten)) {
                return failure(Code.ARTICLE_MODEL_OUTPUT_INVALID);
            }
            ObjectNode sourcePayload = parseObjectNode(article.getSourcePayloadJson());
            EditorSaveRequest request = editorSaveRequest(baseEditPayload(article, sourcePayload, "markdown"))
                    .withMarkdownContent(replaceMarkdownSection(article.getMarkdownContent(), heading, rewritten));
            OperationResult result = saveArticleEdit(user, articleId, request);
            return withMessage(result, "指定段落已重写。");
        } catch (Exception ex) {
            return failure(Code.ARTICLE_GENERATION_FAILED);
        }
    }

    /**
     * 基于当前正文上下文生成局部辅助编辑文本。
     *
     * @param user      当前用户
     * @param articleId 文章 ID
     * @param request   辅助编辑请求
     * @return 动作响应结果
     */
    private OperationResult assistArticleContent(UserRefDTO user, Long articleId, AssistRequest request) {
        WorkspaceArticleResult resolved = resolveWorkspaceArticle(user.userId(), articleId);
        if (resolved.article() == null) {
            return failure(resolved.code());
        }
        UserRefDTO userRef = user;
        AssistRequest payload = request == null ? AssistRequest.empty() : request;
        String operation = blankDefault(payload.operation(), "rewrite");
        String instruction = text(payload.instruction());
        String selectedText = ContentPayloads.valueOrEmpty(payload.selectedText());
        if (!List.of("rewrite", "insert").contains(operation)) {
            return failure(Code.PARAM_VERIFY_FAILED);
        }
        if ("rewrite".equals(operation) && selectedText.strip().isBlank()) {
            return failure(Code.PARAM_VERIFY_FAILED);
        }
        if (instruction.isBlank()) {
            return failure(Code.PARAM_VERIFY_FAILED);
        }
        if (!textModelRuntimeService.ready(userRef, TextModelRuntimeService.ROLE_EXECUTOR)) {
            return failure(Code.TEXT_MODEL_CONFIG_INVALID);
        }

        TbArticle article = resolved.article();
        PlatformAccountShellDTO account = platformAccountService.shellByIdOrNull(user.userId(), article.getAccountId());
        ObjectNode sourcePayload = parseObjectNode(article.getSourcePayloadJson());
        String contentFormat = resolveContentFormat(text(sourcePayload.get("template_kind")), firstNotBlank(payload.contentFormat(), sourcePayload.get("content_format"), "markdown"));
        String markdownContent = firstNotBlank(
                payload.markdownContent(),
                "html".equals(contentFormat) ? article.getHtmlContent() : article.getMarkdownContent()
        );
        String contextBefore = ContentPayloads.valueOrEmpty(payload.contextBefore());
        String contextAfter = ContentPayloads.valueOrEmpty(payload.contextAfter());
        String prompt = assistArticlePrompt(
                article,
                account,
                instruction,
                operation,
                markdownContent,
                contentFormat,
                selectedText,
                contextBefore,
                contextAfter
        );
        try {
            String generated = textModelRuntimeService.invokeText(
                    userRef,
                    TextModelRuntimeService.ROLE_EXECUTOR,
                    articleSystemPrompt(article),
                    prompt,
                    0.85,
                    4096,
                    ASSIST_MODEL_TIMEOUT_SECONDS
            );
            String cleaned = cleanAssistGeneratedText(generated, contentFormat);
        if (!cleaned.isBlank() && !isAdviceLikeMarkdown(cleaned)) {
            ObjectNode response = objectNode();
            response.put("ok", true);
            response.put("generated_text", cleaned);
            return operationResult(response);
        }
        } catch (Exception ex) {
            return failure(Code.ARTICLE_GENERATION_FAILED);
        }
        return failure(Code.ARTICLE_MODEL_OUTPUT_INVALID);
    }

    /**
     * 构造已保存文章的预览文档。
     *
     * @param article 文章实体
     * @return 预览 HTML 文档
     */
    public String articlePreviewDocument(TbArticle article) {
        return buildArticlePreview(article);
    }

    /**
     * 按文章 ID 构造预览文档。
     *
     * @param articleId 文章 ID
     * @return 预览 HTML 文档，文章不存在时返回空文本
     */
    public String articlePreviewDocument(Long articleId) {
        TbArticle article = articleId == null ? null : articleMapper.selectById(articleId);
        return article == null ? "" : buildArticlePreview(article);
    }

    /**
     * 查询发布确认页使用的文章快照，预览文档由编辑器服务负责生成。
     *
     * @param operatorUserId 操作者用户 ID
     * @param articleId      文章 ID
     * @return 发布确认页文章快照，文章不存在或不属于操作者时返回 null
     */
    public ArticlePublishConfirmationSnapshotDTO findPublishConfirmationSnapshot(Long operatorUserId, Long articleId) {
        return contentApplicationService.findOwnedArticlePublishConfirmationSnapshot(operatorUserId, articleId, articlePreviewDocument(articleId));
    }

    /**
     * 保存发布前确认的标题和摘要，不创建新的编辑版本。
     *
     * @param article 文章实体
     * @param title   发布标题
     * @param summary 发布摘要
     */
    public void savePublishContent(TbArticle article, String title, String summary) {
        ObjectNode sourcePayload = parseObjectNode(article.getSourcePayloadJson());
        String contentFormat = resolveContentFormat(text(sourcePayload.get("template_kind")), firstNotBlank(sourcePayload.get("content_format"), "markdown"));
        String sourceContent = "html".equals(contentFormat)
                ? ContentPayloads.valueOrEmpty(article.getHtmlContent())
                : ContentPayloads.valueOrEmpty(article.getMarkdownContent());
        ContentBundle content = normalizeArticleContent(title, sourceContent, contentFormat);
        String summaryText = resolveSummary(summary, content, content.safeTitle());
        String nextQuality = shouldKeepQuality(article, content) ? ContentPayloads.blankDefault(article.getQualityJson(), "{}") : "{}";

        article.setTitle(content.safeTitle());
        article.setMarkdownContent(content.markdownContent());
        article.setHtmlContent(storageText(article.getWorkspaceId(), content.htmlContent()));
        article.setSummary(summaryText);
        article.setQualityJson(nextQuality);
        article.setUpdateTime(LocalDateTime.now());
        articleMapper.updateById(article);
        syncArticleContentItem(article);
    }

    /**
     * 按文章 ID 保存发布标题、正文和摘要，并返回发布执行快照。
     *
     * @param articleId 文章 ID
     * @param title     发布标题
     * @param summary   发布摘要
     * @return 文章发布执行快照
     */
    public ArticlePublishSnapshotDTO savePublishContent(Long articleId, String title, String summary) {
        TbArticle article = articleId == null ? null : articleMapper.selectById(articleId);
        if (article == null) {
            throw new BusinessException(Code.ARTICLE_NOT_FOUND);
        }
        savePublishContent(article, title, summary);
        return contentApplicationService.findArticlePublishSnapshot(articleId);
    }

    private void syncArticleContentItem(TbArticle article) {
        if (article == null || article.getUserId() == null) {
            return;
        }
        UserRefDTO user = userReferenceService.userRef(article.getUserId());
        PlatformAccountShellDTO account = platformAccountService.shellByIdOrNull(article.getUserId(), article.getAccountId());
        contentApplicationService.ensureArticleContentItem(user, account, article);
    }

    /**
     * 构造辅助编辑模型提示词。
     *
     * @param article         文章实体
     * @param account         公众号账号
     * @param instruction     用户提示词
     * @param operation       操作类型
     * @param markdownContent 当前正文
     * @param contentFormat   正文格式
     * @param selectedText    选中文本
     * @param contextBefore   光标前文
     * @param contextAfter    光标后文
     * @return 用户提示词
     */
    private String assistArticlePrompt(TbArticle article, PlatformAccountShellDTO account, String instruction, String operation, String markdownContent, String contentFormat, String selectedText, String contextBefore, String contextAfter) {
        String operationName = "rewrite".equals(operation) ? "覆盖选中内容" : "在当前光标位置插入内容";
        String normalizedFormat = resolveContentFormat("", contentFormat);
        String sourceReference = "html".equals(normalizedFormat) ? htmlToMarkdown(markdownContent) : ContentPayloads.valueOrEmpty(markdownContent);
        String chosenText = selectedText.strip();
        if ("html".equals(normalizedFormat)) {
            return """
                    你是微信公众号可视化正文编辑助手。现在要基于现有草稿生成一小段可直接写回富文本正文的内容。

                    当前公众号：%s
                    目标读者：%s
                    主题方向：%s
                    写作人格：%s
                    风格说明：%s
                    语气：%s
                    当前文章标题：%s
                    操作目标：%s
                    用户提示词：%s

                    角色执行规则：
                    %s

                    当前选中文本：
                    %s

                    光标前文：
                    %s

                    光标后文：
                    %s

                    全文参考：
                    %s

                    低 AI 味校准规则：
                    %s

                    Humanizer-zh 规则：
                    %s

                    平台 AI 味前置压降规则：
                    %s

                    要求：
                    - 只返回可直接写回富文本正文的纯文本自然段，不要解释，不要加代码块
                    - 不要输出 Markdown 语法，不要输出 HTML 标签，不要返回项目符号或编号列表，除非用户提示里明确要求
                    - 保持和现有上下文同一语气、同一信息密度
                    - 如果是覆盖选中内容，就返回替换后的完整片段
                    - 如果是插入内容，就返回新增的那一小段，不要把原文重复写一遍
                    - 按低 AI 味改稿规则处理：口语化真实体感，按真人感拆解段落，避免工整对仗和中立平铺
                    - 不要把一两句话拆成独立短段；尽量把短句嵌进完整自然段里
                    - 替换空泛判断，把“重要、趋势、影响”落到真实场景、业务动作、成本、预算、部署、复盘或读者正在做的选择
                    - 不要擅自缩短选中内容；覆盖改写时保留原片段的信息量和事实点
                    - 不要编造具体朋友、采访和数据；可以用“一个做私有化部署的团队会问什么”这类泛化场景表达
                    """.formatted(
                    accountName(account),
                    accountText(account == null ? null : account.getAudience()),
                    accountTopics(account),
                    accountText(account == null ? null : account.getWritingPersona()),
                    accountText(account == null ? null : account.getStyleProfile()),
                    accountText(account == null ? null : account.getTone()),
                    blankDefault(article.getTitle(), DEFAULT_TITLE),
                    operationName,
                    instruction.strip(),
                    accountRoleExecutionRules(account),
                    chosenText.isBlank() ? "（当前没有选中文本）" : chosenText,
                    rightClip(contextBefore, 600),
                    leftClip(contextAfter, 400),
                    leftClip(sourceReference, 7000),
                    LOW_AI_CALIBRATION_RULES,
                    HUMANIZER_ZH_RULES,
                    DETECTOR_AWARE_LOW_AI_RULES
            );
        }
        return """
                你是微信公众号文章编辑助手。现在要基于现有草稿生成一小段可直接写回正文的 Markdown 片段。

                当前公众号：%s
                目标读者：%s
                主题方向：%s
                写作人格：%s
                风格说明：%s
                语气：%s
                当前文章标题：%s
                操作目标：%s
                用户提示词：%s

                角色执行规则：
                %s

                当前选中文本：
                %s

                光标前文：
                %s

                光标后文：
                %s

                全文参考：
                %s

                低 AI 味校准规则：
                %s

                Humanizer-zh 规则：
                %s

                平台 AI 味前置压降规则：
                %s

                要求：
                - 只返回一段可直接写回正文的 Markdown，不要解释，不要加代码块
                - 保持和现有上下文同一语气、同一信息密度
                - 如果是覆盖选中内容，就返回替换后的完整片段
                - 如果是插入内容，就返回新增的那一小段，不要把原文重复写一遍
                - 按低 AI 味改稿规则处理：口语化真实体感，按真人感拆解段落，避免工整对仗和中立平铺
                - 不要使用生硬数字列表、子弹点清单、PPT 式表达；把清单改成更自然、更完整的分段
                - 不要把一两句话拆成独立短段；尽量把短句嵌进完整自然段里
                - 替换空泛判断，把“重要、趋势、影响”落到真实场景、业务动作、成本、预算、部署、复盘或读者正在做的选择
                - 不要擅自缩短选中内容；覆盖改写时保留原片段的信息量和事实点
                - 不要编造具体朋友、采访和数据；可以用“一个做私有化部署的团队会问什么”这类泛化场景表达
                """.formatted(
                accountName(account),
                accountText(account == null ? null : account.getAudience()),
                accountTopics(account),
                accountText(account == null ? null : account.getWritingPersona()),
                accountText(account == null ? null : account.getStyleProfile()),
                accountText(account == null ? null : account.getTone()),
                blankDefault(article.getTitle(), DEFAULT_TITLE),
                operationName,
                instruction.strip(),
                accountRoleExecutionRules(account),
                chosenText.isBlank() ? "（当前没有选中文本）" : chosenText,
                rightClip(contextBefore, 600),
                leftClip(contextAfter, 400),
                leftClip(sourceReference, 7000),
                LOW_AI_CALIBRATION_RULES,
                HUMANIZER_ZH_RULES,
                DETECTOR_AWARE_LOW_AI_RULES
        );
    }

    /**
     * 构造段落重写提示词。
     *
     * @param article        文章实体
     * @param account        公众号账号
     * @param sectionHeading 小节标题
     * @param instruction    额外要求
     * @return 模型提示词
     */
    private String regenerateSectionPrompt(TbArticle article, PlatformAccountShellDTO account, String sectionHeading, String instruction) {
        return """
                请只重写这篇公众号文章中的一个段落，返回纯 Markdown 片段，不要带代码块。
                这次按低 AI 味改稿规则处理：保留原段事实和信息，不缩短、不删关键判断，把生硬书面语改成更像真人编辑的表达。

                文章标题：%s
                目标段落：%s
                账号风格：%s
                写作人格：%s
                语气：%s
                角色执行规则：
                %s
                额外指令：%s

                硬要求：
                - 不输出建议，只输出替换后的正文片段
                - 不要数字列表和子弹点堆砌，改成自然分段
                - 加入具体场景、业务动作、读者体感，但不要编造具体人物或数据
                - 口语化一点，允许短句和轻微自我修正，避免工整对仗

                原文：
                %s
                """.formatted(
                blankDefault(article.getTitle(), DEFAULT_TITLE),
                sectionHeading,
                text(account == null ? "" : account.getStyleProfile()),
                text(account == null ? "" : account.getWritingPersona()),
                text(account == null ? "" : account.getTone()),
                accountRoleExecutionRules(account),
                blankDefault(instruction, "降低 AI 味，补强行业案例和真人感"),
                ContentPayloads.valueOrEmpty(article.getMarkdownContent())
        ).strip();
    }

    /**
     * 构造保存编辑时的基础请求负载。
     *
     * @param article       文章实体
     * @param sourcePayload 来源负载
     * @param contentFormat 正文格式
     * @return 编辑请求负载
     */
    private ObjectNode baseEditPayload(TbArticle article, ObjectNode sourcePayload, String contentFormat) {
        ObjectNode payload = objectNode();
        String themeName = blankDefault(article.getThemeName(), DEFAULT_THEME_NAME);
        payload.put("title", blankDefault(article.getTitle(), DEFAULT_TITLE));
        payload.put("summary", text(article.getSummary()));
        payload.put("content_format", resolveContentFormat(sourcePayload == null ? "" : text(sourcePayload.get("template_kind")), contentFormat));
        payload.put("theme_name", themeName);
        payload.put("template_kind", blankDefault(sourcePayload == null ? "" : sourcePayload.get("template_kind"), DEFAULT_TEMPLATE_KIND));
        payload.put("template_key", blankDefault(sourcePayload == null ? "" : sourcePayload.get("template_key"), themeName));
        payload.put("template_scope", blankDefault(sourcePayload == null ? "" : sourcePayload.get("template_scope"), DEFAULT_TEMPLATE_SCOPE));
        payload.put("template_label", text(sourcePayload == null ? "" : sourcePayload.get("template_label")));
        return payload;
    }

    private EditorSaveRequest editorSaveRequest(ObjectNode payload) {
        ObjectNode source = payload == null ? objectNode() : payload;
        return new EditorSaveRequest(
                text(source.get("title")),
                text(source.get("summary")),
                text(source.get("content_format")),
                text(source.get("theme_name")),
                text(source.get("template_scope")),
                text(source.get("template_kind")),
                text(source.get("template_key")),
                text(source.get("template_label")),
                text(source.get("markdown_content")),
                text(source.get("html_content")),
                text(source.get("source_type")),
                longValue(source.get("task_id"))
        );
    }

    /**
     * 替换 Markdown 中指定二级小节的正文内容。
     *
     * @param markdown       原 Markdown
     * @param sectionHeading 小节标题
     * @param rewritten      重写后的片段
     * @return 替换后的 Markdown
     */
    private String replaceMarkdownSection(String markdown, String sectionHeading, String rewritten) {
        String[] lines = ContentPayloads.valueOrEmpty(markdown).split("\\R", -1);
        List<String> output = new ArrayList<>();
        boolean inSection = false;
        boolean inserted = false;
        String normalizedHeading = sectionHeading.strip();
        for (String line : lines) {
            if (line.startsWith("## ")) {
                if (inSection && !inserted) {
                    output.add("");
                    output.addAll(List.of(ContentPayloads.valueOrEmpty(rewritten).split("\\R")));
                    inserted = true;
                    inSection = false;
                }
                if (line.strip().equals(normalizedHeading)) {
                    output.add(line);
                    inSection = true;
                    continue;
                }
            }
            if (!inSection) {
                output.add(line);
            }
        }
        if (inSection && !inserted) {
            output.add("");
            output.addAll(List.of(ContentPayloads.valueOrEmpty(rewritten).split("\\R")));
        }
        return String.join("\n", output).strip();
    }

    /**
     * 构造正文模型系统提示词。
     *
     * @param article 文章实体
     * @return 系统提示词
     */
    private String articleSystemPrompt(TbArticle article) {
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
                """.formatted(blankDefault(article.getSourceType(), "draft")).strip();
    }

    /**
     * 清理模型返回的辅助编辑文本。
     *
     * @param generated     模型原始返回
     * @param contentFormat 正文格式
     * @return 可写回正文的文本
     */
    private String cleanAssistGeneratedText(String generated, String contentFormat) {
        String cleaned = ContentPayloads.valueOrEmpty(generated).strip();
        cleaned = MARKDOWN_FENCE_START_PATTERN.matcher(cleaned).replaceFirst("");
        cleaned = MARKDOWN_FENCE_END_PATTERN.matcher(cleaned).replaceFirst("");
        cleaned = templateContainersToPlainMarkdown(cleaned);
        if ("html".equals(resolveContentFormat("", contentFormat))) {
            cleaned = ARTICLE_HTML_TAG_PATTERN.matcher(cleaned).replaceAll("");
            cleaned = cleaned.replaceAll("\\n{3,}", "\n\n").strip();
        }
        return dedupeRepeatedParagraphs(cleaned).strip();
    }

    /**
     * 构造账号角色执行规则。
     *
     * @param account 公众号账号
     * @return 角色执行规则文本
     */
    private String accountRoleExecutionRules(PlatformAccountShellDTO account) {
        String persona = blankDefault(account == null ? "" : account.getWritingPersona(), "行业观察者");
        String audience = blankDefault(account == null ? "" : account.getAudience(), "行业关注者");
        String tone = blankDefault(account == null ? "" : account.getTone(), "直接、克制、有判断");
        String styleProfile = text(account == null ? "" : account.getStyleProfile());
        List<String> lines = new ArrayList<>();
        lines.add("角色优先执行规则：");
        lines.add("- 这篇要真的站在“" + persona + "”的位置写，不要只把它当标签。先关心：" + accountPersonaFocus(persona));
        lines.add("- 默认读者是“" + audience + "”。写的时候按他们最关心、已经知道和最烦的东西取舍：" + accountAudienceFocus(audience));
        lines.add("- 语气执行：" + accountToneFocus(tone));
        lines.add("- 风格落地：" + accountStyleFocus(styleProfile));
        lines.add("- 角色、读者、语气如果和通用模板习惯冲突，先服从这三项，再决定结构和组件。");
        lines.add("- 开头抓什么、术语解释到多深、举什么例子、结尾停在哪个问题上，都必须跟上面三项一致，不能写成通用公众号腔。");
        List<String> personaLines = personaProfilePromptLines(persona);
        if (!personaLines.isEmpty()) {
            lines.add("人格细则：");
            for (String line : personaLines) {
                lines.add("- " + line);
            }
        }
        return String.join("\n", lines);
    }

    /**
     * 解析写作人格关注点。
     *
     * @param persona 写作人格
     * @return 关注点说明
     */
    private String accountPersonaFocus(String persona) {
        String value = text(persona).toLowerCase();
        if (containsAny(value, "情感", "心理", "咨询师", "关系", "疗愈")) {
            return "先看具体处境、关系张力、情绪来源和读者真正卡住的选择，不要急着给标准答案。";
        }
        if (containsAny(value, "投资", "分析师", "研究", "基金", "估值", "证券")) {
            return "先看钱从哪来、利润落在哪、供需会不会变、市场是不是在错价。";
        }
        if (containsAny(value, "创始", "ceo", "老板", "管理", "决策")) {
            return "先看值不值得投、节奏会不会拖、组织要付出什么代价、最后谁背结果。";
        }
        if (containsAny(value, "产品", "运营", "增长", "市场", "品牌", "销售")) {
            return "先看用户动作有没有变、流程哪里变慢、转化链路会不会被改写、协同成本有没有上来。";
        }
        if (containsAny(value, "研发", "工程", "技术", "架构", "cto", "开发")) {
            return "先看实现约束、部署复杂度、性能成本、兼容和回滚风险，不要只谈概念。";
        }
        if (containsAny(value, "记者", "编辑", "观察", "主笔", "媒体")) {
            return "先抓最反常识的事实，再写共识怎么变、谁最先受影响，而不是平均归纳材料。";
        }
        if (containsAny(value, "顾问", "咨询", "策略")) {
            return "先看路线选择、前提条件、执行门槛和利弊，不给空洞正确答案。";
        }
        return "先抓这件事最硬的事实，再落到真实动作、代价和判断，不写成通用说明文。";
    }

    /**
     * 解析目标读者关注点。
     *
     * @param audience 目标读者
     * @return 读者取舍说明
     */
    private String accountAudienceFocus(String audience) {
        String value = text(audience).toLowerCase();
        if (containsAny(value, "情感", "关系", "亲密", "婚姻", "恋爱", "心理", "焦虑", "困惑")) {
            return "先回应他们正在经历的具体处境和选择，不要上来讲大道理，也不要把复杂关系简化成一句建议。";
        }
        if (containsAny(value, "研发", "工程", "技术", "开发", "架构")) {
            return "默认他们知道基础概念，不用从零科普；该讲的是性能、部署、成本、兼容和实施取舍。";
        }
        if (containsAny(value, "老板", "管理", "创业", "高管", "决策", "采购", "投资")) {
            return "优先回答投入产出、时间成本、风险边界、供给变化和要不要现在动。";
        }
        if (containsAny(value, "产品", "运营", "市场", "销售", "客服", "内容")) {
            return "优先讲流程、协同、转化、交付和一线执行感受，不要堆抽象行业黑话。";
        }
        if (containsAny(value, "普通", "大众", "小白", "用户", "消费者")) {
            return "先从他们已经感知到的变化讲起，术语要翻成人话，判断要接生活场景。";
        }
        if (containsAny(value, "学生", "家长", "老师", "教育")) {
            return "要讲清楚原理和应用边界，多用具体例子，少摆行业姿态。";
        }
        return "默认读者不想看背景铺垫和套话，他们要的是判断、解释和与自己有关的影响。";
    }

    /**
     * 解析账号语气执行规则。
     *
     * @param tone 语气说明
     * @return 语气规则
     */
    private String accountToneFocus(String tone) {
        String value = text(tone).toLowerCase();
        List<String> rules = new ArrayList<>();
        if (containsAny(value, "直接", "锋利", "犀利")) {
            rules.add("开头先下判断，少绕弯，关键句可以短一点，但不要情绪化发狠。");
        }
        if (containsAny(value, "克制", "冷静", "理性", "客观")) {
            rules.add("结论别喊满，少感叹号，少煽动词，靠事实和推导站住。");
        }
        if (containsAny(value, "朋友", "聊天", "轻松", "自然")) {
            rules.add("像在当面解释，转场可以更顺口一点，但不要网感口头禅泛滥。");
        }
        if (containsAny(value, "专业", "严谨")) {
            rules.add("术语和来源要更准，少形容词，少表态型空话。");
        }
        if (containsAny(value, "温和", "共情")) {
            rules.add("表达别像下判决，多给边界和条件，少训话。");
        }
        if (rules.isEmpty()) {
            rules.add("整体保持自然、克制、有判断，不写成模板公号腔。");
        }
        return String.join(" ", rules);
    }

    /**
     * 解析账号风格落地规则。
     *
     * @param styleProfile 风格说明
     * @return 风格规则
     */
    private String accountStyleFocus(String styleProfile) {
        String value = text(styleProfile);
        if (value.isBlank()) {
            return "把风格落到句子和段落层：信息密度、案例多少、判断锋利度、术语解释深浅，都要有明确取舍。";
        }
        return "把“" + value + "”落实到正文，不要只在提示里出现一次；要体现在段落密度、案例选择、判断力度和术语解释方式上。";
    }

    /**
     * 读取写作人格预设并生成模型规则。
     *
     * @param personaName 人格名称或标识
     * @return 人格规则行
     */
    private List<String> personaProfilePromptLines(String personaName) {
        ObjectNode profile = loadPersonaProfile(personaName);
        if (profile.isEmpty()) {
            return List.of();
        }
        List<String> lines = new ArrayList<>();
        String description = text(profile.get("description"));
        if (!description.isBlank()) {
            lines.add("人格基调贴近“" + description + "”，不要只把这个人格当标签。");
        }
        double voiceDensity = doubleValue(profile.get("voice_density"));
        if (voiceDensity >= 0.85) {
            lines.add("第一人称和即时反应可以明显出现，但要像真人自然冒出来，不能每段机械刷存在感。");
        } else if (voiceDensity >= 0.65) {
            lines.add("保留明显但克制的个人在场感，每隔几段露一次判断或体感，不要变成自述流水账。");
        } else if (voiceDensity > 0) {
            lines.add("个人声音点到为止，主体仍然靠事实、判断和外部对象推进。");
        }
        appendPersonaBoundaryLines(profile, lines);
        appendPersonaRhythmLines(profile, lines);
        appendPersonaStyleLines(profile, lines);
        return lines;
    }

    /**
     * 按名称加载启用中的人格预设。
     *
     * @param personaName 人格名称或标识
     * @return 人格配置
     */
    private ObjectNode loadPersonaProfile(String personaName) {
        PersonaPresetProfileDTO preset = personaPresetReferenceService.findEnabledProfile(personaName);
        if (preset == null) {
            return objectNode();
        }
        ObjectNode profile = parseObjectNode(preset.profileJson());
        if (!profile.hasNonNull("name")) {
            profile.put("name", text(preset.name()));
        }
        if (!profile.hasNonNull("description")) {
            profile.put("description", text(preset.description()));
        }
        return profile;
    }

    /**
     * 补充人格边界感规则。
     *
     * @param profile 人格配置
     * @param lines   规则行
     */
    private void appendPersonaBoundaryLines(ObjectNode profile, List<String> lines) {
        double uncertaintyRate = doubleValue(profile.get("uncertainty_rate"));
        ArrayNode expressions = objectArray(profile.get("uncertainty_expressions"));
        if (uncertaintyRate >= 0.12) {
            lines.add("可以更频繁保留迟疑、自我修正和边界意识，别把结论说满。");
        } else if (uncertaintyRate >= 0.06) {
            lines.add("需要保留适度边界感，关键判断不要写成百分之百确定。");
        } else if (uncertaintyRate > 0) {
            lines.add("整体判断可以更利落，但在大结论处仍要给事实边界。");
        }
        if (!expressions.isEmpty()) {
            List<String> samples = new ArrayList<>();
            for (int i = 0; i < expressions.size() && i < 2; i++) {
                samples.add("“" + text(expressions.get(i)) + "”");
            }
            lines.add("需要表达不确定性时，可偶尔借用类似 " + String.join(" / ", samples) + " 的句式，但不要整篇重复同一句。");
        }
    }

    /**
     * 补充人格段落节奏规则。
     *
     * @param profile 人格配置
     * @param lines   规则行
     */
    private void appendPersonaRhythmLines(ObjectNode profile, List<String> lines) {
        int paragraphMaxLength = intValue(profile.get("paragraph_max_length"));
        if (paragraphMaxLength > 0 && paragraphMaxLength <= 70) {
            lines.add("段落整体偏短，主段尽量控制在 " + paragraphMaxLength + " 字左右，允许更明显的停顿和换气。");
        } else if (paragraphMaxLength > 0 && paragraphMaxLength <= 95) {
            lines.add("段落保持中等长度，主段尽量控制在 " + paragraphMaxLength + " 字左右，不要拖成大段说明书。");
        } else if (paragraphMaxLength > 0) {
            lines.add("允许更完整的分析段，但单段也尽量控制在 " + paragraphMaxLength + " 字左右，别失控变成长墙。");
        }
        double singleSentenceRate = doubleValue(profile.get("single_sentence_paragraph_rate"));
        if (singleSentenceRate >= 0.2) {
            lines.add("可以较多使用短段承载关键判断或自我修正，但不要连续刷屏，也不要靠破折号制造停顿。");
        } else if (singleSentenceRate >= 0.1) {
            lines.add("偶尔用短段形成节奏变化，只放在关键判断或自然转场处，不要靠破折号制造停顿。");
        } else if (singleSentenceRate > 0) {
            lines.add("短段少用，只在特别需要收住判断或自然停顿的时候出现，不要靠破折号制造停顿。");
        }
    }

    /**
     * 补充人格写法和规避项规则。
     *
     * @param profile 人格配置
     * @param lines   规则行
     */
    private void appendPersonaStyleLines(ObjectNode profile, List<String> lines) {
        String dataReactionStyle = text(profile.get("data_reaction_style"));
        if (!dataReactionStyle.isBlank()) {
            lines.add(dataStyleHint(dataReactionStyle));
        }
        String dataIntroPattern = text(profile.get("data_intro_pattern"));
        if (!dataIntroPattern.isBlank()) {
            lines.add("涉及关键数据时，论证顺序尽量贴近“" + dataIntroPattern + "”，别把数字孤零零扔出来。");
        }
        String openingStyle = text(profile.get("opening_style"));
        if (!openingStyle.isBlank()) {
            lines.add(openingStyleHint(openingStyle));
        }
        String closingTendency = text(profile.get("closing_tendency"));
        if (!closingTendency.isBlank()) {
            lines.add(closingTendencyHint(closingTendency));
        }
        ArrayNode avoid = objectArray(profile.get("avoid"));
        if (!avoid.isEmpty()) {
            List<String> rows = new ArrayList<>();
            for (int i = 0; i < avoid.size() && i < 4; i++) {
                rows.add(text(avoid.get(i)));
            }
            lines.add("明确避免：" + String.join("；", rows) + "。");
        }
    }

    /**
     * 返回数据表达风格提示。
     *
     * @param dataReactionStyle 数据表达风格
     * @return 风格提示
     */
    private String dataStyleHint(String dataReactionStyle) {
        return switch (dataReactionStyle) {
            case "personal_first" -> "看到数据时先写场景或反应，再落到数字和解释。";
            case "analysis_first" -> "先给分析框架，再把数字嵌进论证里。";
            case "framework_first" -> "先搭分析框架，再用数据填框架，不要先堆数字。";
            case "story_wrapped" -> "把数据包进故事、场景或人物体感里，不要裸着摆报告。";
            case "evidence_chain" -> "把数据当证据链，服务明确论点，不要散点陈列。";
            case "signal_first" -> "先抛出信号和异动，再解释这组数据说明什么。";
            case "action_first" -> "先讲动作和执行，再落结果和复盘数据。";
            case "decision_first" -> "先交代决策和代价，再用数字说明为什么这么做。";
            case "explain_then_example" -> "先解释机制，再用数据或案例让它落地。";
            case "concept_first" -> "先讲概念和边界，再给例子或数据，不要跳着说。";
            default -> "数据呈现要服从“" + dataReactionStyle + "”这种节奏，不要平均用力。";
        };
    }

    /**
     * 返回开头方式提示。
     *
     * @param openingStyle 开头方式
     * @return 开头提示
     */
    private String openingStyleHint(String openingStyle) {
        return switch (openingStyle) {
            case "personal_moment" -> "开头可以从一个私人时刻、即时反应或具体场景切入，再带出主题。";
            case "news_hook" -> "开头优先用行业事件、数字或新闻钩子，不做长背景铺垫。";
            case "scene" -> "开头先给一个可感的画面或场景，再引出判断。";
            case "cold_open" -> "开头直接切核心矛盾，不铺垫，不寒暄。";
            case "thesis" -> "开头直接亮核心论点，再展开论证。";
            case "market_signal" -> "开头先抛市场异动、价格、财报或信号变化。";
            case "problem_scene" -> "开头先落到一个现实问题场景，再进入分析。";
            case "decision_scene" -> "开头先写决策瞬间、成本压力或要不要做的那一下。";
            case "reader_question" -> "开头可以用读者正在问的问题切入，但马上给判断，不要空问。";
            case "simple_question" -> "开头先抛一个朴素问题，再迅速落回现实处境。";
            default -> "开头尽量贴近“" + openingStyle + "”的进入方式，不要写成通用背景介绍。";
        };
    }

    /**
     * 返回结尾倾向提示。
     *
     * @param closingTendency 结尾倾向
     * @return 结尾提示
     */
    private String closingTendencyHint(String closingTendency) {
        return switch (closingTendency) {
            case "trailing_off" -> "结尾允许自然留白，像聊天停住，不要硬总结。";
            case "open_question" -> "结尾更适合停在一个仍未彻底回答的问题上。";
            case "sharp_statement" -> "结尾可以用一句定性判断收住，但不要喊口号。";
            case "image" -> "结尾可以回到一个画面或体感，把余味留住。";
            case "next_action" -> "结尾优先落到下一步动作、取舍或观察点。";
            case "hard_learned_takeaway" -> "结尾更像吃过亏后留下的经验判断，要有代价感。";
            case "practical_summary" -> "结尾可以收成一条实操判断，但别写成 PPT 总结页。";
            case "encouraging_clarity" -> "结尾更适合给出清晰边界和温和提醒，不要制造压力。";
            case "positioning_judgment" -> "结尾更适合落在站位、节奏和现在该怎么看。";
            default -> "结尾倾向贴近“" + closingTendency + "”，但仍以内容自然收束为先。";
        };
    }

    /**
     * 解析人格选项标签。
     *
     * @param name        人格标识
     * @param description 人格描述
     * @return 可匹配标签
     */
    private String personaOptionLabel(String name, String description) {
        String text = text(description);
        if (text.isBlank()) {
            return name;
        }
        for (String sep : List.of("——", "—", "：", "，")) {
            if (text.contains(sep)) {
                text = text.split(Pattern.quote(sep), 2)[0].strip();
                break;
            }
        }
        return text.isBlank() ? name : text;
    }

    /**
     * 将模板容器语法转换为普通 Markdown。
     *
     * @param markdownText 原始 Markdown
     * @return 普通 Markdown
     */
    private String templateContainersToPlainMarkdown(String markdownText) {
        String source = normalizeTemplateContainerMarkers(markdownText);
        if (!TEMPLATE_CONTAINER_OPEN_PATTERN.matcher(source).find()) {
            return ContentPayloads.valueOrEmpty(markdownText).strip();
        }
        String converted = TEMPLATE_CONTAINER_BLOCK_PATTERN.matcher(source).replaceAll(matchResult -> {
            String block = text(matchResult.group(1)).toLowerCase();
            String suffix = text(matchResult.group(2));
            String body = text(matchResult.group(3));
            if (body.isBlank()) {
                return "\n\n";
            }
            if ("summary".equals(block)) {
                return "\n\n" + joinPrefixedLines(containerListLines(body), "- ") + "\n\n";
            }
            if ("quote".equals(block)) {
                List<String> rows = new ArrayList<>();
                for (String line : body.split("\\R")) {
                    rows.add(line.strip().isBlank() ? ">" : "> " + line);
                }
                return "\n\n" + String.join("\n", rows) + "\n\n";
            }
            if ("cards".equals(block)) {
                List<String> rows = new ArrayList<>();
                for (String line : containerListLines(body)) {
                    if (line.contains("::")) {
                        String[] parts = line.split("::", 2);
                        rows.add("- **" + parts[0].strip() + "**：" + parts[1].strip());
                    } else {
                        rows.add("- " + line);
                    }
                }
                return "\n\n" + String.join("\n", rows) + "\n\n";
            }
            if ("compare".equals(block)) {
                String table = compareContainerMarkdown(suffix, body);
                if (!table.isBlank()) {
                    return table;
                }
            }
            return "\n\n" + body + "\n\n";
        });
        converted = converted.replaceAll("(?m)^\\s*:::\\s*(?:[a-zA-Z][\\w-]*)?[^\\n]*$", "");
        return converted.replaceAll("\\n{3,}", "\n\n").strip();
    }

    /**
     * 将模板容器语法转换为语义 HTML。
     *
     * @param markdownText 原始容器文本
     * @return 语义 HTML
     */
    private String templateContainersToSemanticHtml(String markdownText) {
        String source = normalizeTemplateContainerMarkers(markdownText);
        if (!TEMPLATE_CONTAINER_OPEN_PATTERN.matcher(source).find()) {
            return ContentPayloads.valueOrEmpty(markdownText).strip();
        }
        String converted = TEMPLATE_CONTAINER_BLOCK_PATTERN.matcher(source).replaceAll(matchResult -> {
            String html = semanticContainerHtml(matchResult.group(1), matchResult.group(2), matchResult.group(3));
            return html.isBlank() ? "\n\n" : "\n\n" + html + "\n\n";
        });
        converted = converted.replaceAll("(?m)^\\s*:::\\s*(?:[a-zA-Z][\\w-]*)?[^\\n]*$", "");
        return markdownLikeToHtml(converted);
    }

    /**
     * 渲染单个语义容器。
     *
     * @param kind    容器类型
     * @param suffix  容器后缀
     * @param content 容器正文
     * @return HTML 片段
     */
    private String semanticContainerHtml(String kind, String suffix, String content) {
        String block = text(kind).toLowerCase();
        String body = ContentPayloads.valueOrEmpty(content).strip();
        if (body.isBlank()) {
            return "";
        }
        if ("lead".equals(block)) {
            return "<section data-template-block=\"lead\">" + containerParagraphHtml(body) + "</section>";
        }
        if ("summary".equals(block)) {
            List<String> items = containerListLines(body);
            return items.isEmpty() ? "" : "<section data-template-block=\"summary\"><ul>" + listItemsHtml(items) + "</ul></section>";
        }
        if ("quote".equals(block)) {
            return "<blockquote data-template-block=\"quote\">" + containerParagraphHtml(body) + "</blockquote>";
        }
        if ("cards".equals(block)) {
            List<String> cards = new ArrayList<>();
            for (String line : containerListLines(body)) {
                String title = line;
                String cardBody = line;
                if (line.contains("::")) {
                    String[] parts = line.split("::", 2);
                    title = parts[0].strip();
                    cardBody = parts[1].strip();
                }
                String titleHtml = title.isBlank() ? "" : "<h3>" + inlineMarkdownToHtml(title) + "</h3>";
                String bodyHtml = cardBody.isBlank() ? "" : "<p>" + inlineMarkdownToHtml(cardBody) + "</p>";
                if (!titleHtml.isBlank() || !bodyHtml.isBlank()) {
                    cards.add("<article>" + titleHtml + bodyHtml + "</article>");
                }
            }
            return cards.isEmpty() ? "" : "<section data-template-block=\"cards\">" + String.join("", cards) + "</section>";
        }
        if ("compare".equals(block)) {
            String table = compareContainerHtml(suffix, body);
            return table.isBlank() ? "<section data-template-block=\"compare\">" + containerParagraphHtml(body) + "</section>" : table;
        }
        if ("cta".equals(block)) {
            return "<section data-template-block=\"cta\">" + containerParagraphHtml(body) + "</section>";
        }
        return "<section data-template-block=\"" + escapeHtml(block) + "\">" + containerParagraphHtml(body) + "</section>";
    }

    /**
     * 将 Markdown 风格文本转为基础 HTML。
     *
     * @param value Markdown 风格文本
     * @return HTML 片段
     */
    private String markdownLikeToHtml(String value) {
        String text = ContentPayloads.valueOrEmpty(value).strip();
        if (text.isBlank()) {
            return "";
        }
        StringBuilder html = new StringBuilder();
        for (String block : text.split("\\n\\s*\\n+")) {
            String current = block.strip();
            if (current.isBlank()) {
                continue;
            }
            if (current.matches("(?is)^<(p|section|article|div|h[1-6]|blockquote|table|ul|ol|li|figure|img)\\b.*")) {
                html.append(current);
                continue;
            }
            Matcher heading = Pattern.compile("(?s)^(#{1,6})\\s+(.+)$").matcher(current);
            if (heading.find()) {
                int level = Math.min(6, heading.group(1).length());
                html.append("<h").append(level).append(">").append(inlineMarkdownToHtml(heading.group(2).strip())).append("</h").append(level).append(">");
            } else if (isMarkdownListBlock(current)) {
                html.append("<ul>").append(listItemsHtml(containerListLines(current))).append("</ul>");
            } else if (current.lines().allMatch(line -> line.strip().startsWith(">"))) {
                String quote = current.replaceAll("(?m)^\\s*>\\s?", "").strip();
                html.append("<blockquote>").append(containerParagraphHtml(quote)).append("</blockquote>");
            } else {
                html.append("<p>").append(inlineMarkdownToHtml(current).replace("\n", "<br/>")).append("</p>");
            }
        }
        return html.toString().strip();
    }

    /**
     * 判断文本块是否是 Markdown 列表。
     *
     * @param value 文本块
     * @return 是列表时返回 true
     */
    private boolean isMarkdownListBlock(String value) {
        List<String> lines = ContentPayloads.valueOrEmpty(value).lines()
                .map(String::strip)
                .filter(line -> !line.isBlank())
                .toList();
        return !lines.isEmpty() && lines.stream().allMatch(line -> line.matches("^(?:[-*+]\\s+|\\d+[.)]\\s+).+"));
    }

    /**
     * 将容器正文渲染为段落 HTML。
     *
     * @param content 容器正文
     * @return 段落 HTML
     */
    private String containerParagraphHtml(String content) {
        List<String> paragraphs = new ArrayList<>();
        for (String paragraph : ContentPayloads.valueOrEmpty(content).strip().split("\\n\\s*\\n+")) {
            String value = paragraph.strip();
            if (!value.isBlank()) {
                paragraphs.add("<p>" + inlineMarkdownToHtml(value).replace("\n", "<br/>") + "</p>");
            }
        }
        return String.join("", paragraphs);
    }

    /**
     * 渲染 HTML 列表项。
     *
     * @param items 列表文本
     * @return HTML 列表项
     */
    private String listItemsHtml(List<String> items) {
        List<String> rows = new ArrayList<>();
        for (String item : items) {
            if (!item.isBlank()) {
                rows.add("<li>" + inlineMarkdownToHtml(item) + "</li>");
            }
        }
        return String.join("", rows);
    }

    /**
     * 将对比容器转换为 HTML 表格。
     *
     * @param suffix 容器后缀
     * @param body   容器正文
     * @return HTML 表格
     */
    private String compareContainerHtml(String suffix, String body) {
        List<String> rawLines = new ArrayList<>();
        for (String line : body.split("\\R")) {
            if (!line.strip().isBlank()) {
                rawLines.add(line.strip());
            }
        }
        String header = suffix;
        if (header.isBlank() && !rawLines.isEmpty() && rawLines.getFirst().contains("|")) {
            header = rawLines.removeFirst();
        }
        String leftLabel = "左侧";
        String rightLabel = "右侧";
        if (header.contains("|")) {
            String[] parts = header.split("\\|", 2);
            leftLabel = parts[0].strip().isBlank() ? leftLabel : parts[0].strip();
            rightLabel = parts[1].strip().isBlank() ? rightLabel : parts[1].strip();
        }
        List<String> rows = new ArrayList<>();
        for (String line : rawLines) {
            if (line.contains("|")) {
                String[] parts = line.split("\\|", 2);
                rows.add("<tr><td>" + inlineMarkdownToHtml(parts[0].strip()) + "</td><td>" + inlineMarkdownToHtml(parts[1].strip()) + "</td></tr>");
            }
        }
        if (rows.isEmpty()) {
            return "";
        }
        return "<table data-template-block=\"compare\"><thead><tr><th>" + inlineMarkdownToHtml(leftLabel) + "</th><th>" + inlineMarkdownToHtml(rightLabel) + "</th></tr></thead><tbody>" + String.join("", rows) + "</tbody></table>";
    }

    /**
     * 渲染基础 Markdown 行内标记。
     *
     * @param value 原始文本
     * @return HTML 文本
     */
    private String inlineMarkdownToHtml(String value) {
        String escaped = escapeHtml(value);
        escaped = Pattern.compile("\\*\\*([^*]+)\\*\\*").matcher(escaped).replaceAll(matchResult -> "<strong>" + matchResult.group(1).strip() + "</strong>");
        return Pattern.compile("`([^`]+)`").matcher(escaped).replaceAll(matchResult -> "<code>" + matchResult.group(1).strip() + "</code>");
    }

    /**
     * 归一化模板容器起止标记。
     *
     * @param text 原始文本
     * @return 归一化文本
     */
    private String normalizeTemplateContainerMarkers(String text) {
        String value = ContentPayloads.valueOrEmpty(text);
        value = TEMPLATE_CONTAINER_OPEN_PATTERN.matcher(value).replaceAll(matchResult -> ":::" + matchResult.group(1).toLowerCase() + (matchResult.group(2) == null ? "" : matchResult.group(2)));
        return value.replaceAll("(?m)^\\s*:::\\s*$", ":::");
    }

    /**
     * 将对比容器转换为 Markdown 表格。
     *
     * @param suffix 容器后缀
     * @param body   容器内容
     * @return 表格文本
     */
    private String compareContainerMarkdown(String suffix, String body) {
        List<String> rawLines = new ArrayList<>();
        for (String line : body.split("\\R")) {
            if (!line.strip().isBlank()) {
                rawLines.add(line.strip());
            }
        }
        String header = suffix;
        if (header.isBlank() && !rawLines.isEmpty() && rawLines.getFirst().contains("|")) {
            header = rawLines.removeFirst();
        }
        String leftLabel = "左侧";
        String rightLabel = "右侧";
        if (header.contains("|")) {
            String[] parts = header.split("\\|", 2);
            leftLabel = parts[0].strip().isBlank() ? leftLabel : parts[0].strip();
            rightLabel = parts[1].strip().isBlank() ? rightLabel : parts[1].strip();
        }
        List<String> rows = new ArrayList<>();
        for (String line : rawLines) {
            if (line.contains("|")) {
                String[] parts = line.split("\\|", 2);
                rows.add("| " + parts[0].strip() + " | " + parts[1].strip() + " |");
            }
        }
        if (rows.isEmpty()) {
            return "";
        }
        return "\n\n| " + leftLabel + " | " + rightLabel + " |\n| --- | --- |\n" + String.join("\n", rows) + "\n\n";
    }

    /**
     * 提取容器列表行。
     *
     * @param content 容器内容
     * @return 列表行
     */
    private List<String> containerListLines(String content) {
        List<String> lines = new ArrayList<>();
        for (String rawLine : ContentPayloads.valueOrEmpty(content).split("\\R")) {
            String line = rawLine.strip().replaceFirst("^(?:[-*+]\\s+|\\d+[.)]\\s+)", "").strip();
            if (!line.isBlank()) {
                lines.add(line);
            }
        }
        return lines;
    }

    /**
     * 为多行文本添加统一前缀。
     *
     * @param lines  文本行
     * @param prefix 前缀
     * @return 拼接后的文本
     */
    private String joinPrefixedLines(List<String> lines, String prefix) {
        List<String> result = new ArrayList<>();
        for (String line : lines) {
            result.add(prefix + line);
        }
        return String.join("\n", result);
    }

    /**
     * 去除重复段落。
     *
     * @param markdown Markdown 文本
     * @return 去重后的文本
     */
    private String dedupeRepeatedParagraphs(String markdown) {
        String[] blocks = ContentPayloads.valueOrEmpty(markdown).strip().split("\\n{2,}");
        List<String> seen = new ArrayList<>();
        List<String> result = new ArrayList<>();
        for (String block : blocks) {
            String normalized = block.replaceAll("\\s+", "");
            normalized = REPEATED_PARAGRAPH_SYMBOL_PATTERN.matcher(normalized).replaceAll("");
            if (normalized.length() >= 24 && seen.contains(normalized)) {
                continue;
            }
            if (normalized.length() >= 24) {
                seen.add(normalized);
            }
            if (!block.strip().isBlank()) {
                result.add(block.strip());
            }
        }
        return String.join("\n\n", result);
    }

    /**
     * 判断模型返回是否像写作建议。
     *
     * @param markdown Markdown 文本
     * @return 像建议时返回 true
     */
    private boolean isAdviceLikeMarkdown(String markdown) {
        String compact = ContentPayloads.valueOrEmpty(markdown).replaceAll("\\s+", "");
        for (String marker : ADVICE_MARKERS) {
            if (compact.contains(marker)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 返回账号名称文本。
     *
     * @param account 公众号账号
     * @return 账号名称
     */
    private String accountName(PlatformAccountShellDTO account) {
        return accountText(account == null ? null : account.getName());
    }

    /**
     * 返回账号字段文本。
     *
     * @param value 字段值
     * @return 文本
     */
    private String accountText(Object value) {
        return ContentPayloads.valueOrEmpty(value);
    }

    /**
     * 返回账号主题方向文本。
     *
     * @param account 公众号账号
     * @return 主题方向
     */
    private String accountTopics(PlatformAccountShellDTO account) {
        List<String> rows = new ArrayList<>();
        List<String> topics = account == null || account.getTopics() == null ? List.of() : account.getTopics();
        for (int i = 0; i < topics.size() && i < 5; i++) {
            String item = text(topics.get(i));
            if (!item.isBlank()) {
                rows.add(item);
            }
        }
        return String.join("、", rows);
    }

    /**
     * 右侧截取文本。
     *
     * @param value 原始文本
     * @param limit 最大字符数
     * @return 截取后的文本
     */
    private String rightClip(String value, int limit) {
        String text = ContentPayloads.valueOrEmpty(value);
        if (text.length() <= limit) {
            return text;
        }
        return text.substring(text.length() - limit);
    }

    /**
     * 左侧截取文本。
     *
     * @param value 原始文本
     * @param limit 最大字符数
     * @return 截取后的文本
     */
    private String leftClip(String value, int limit) {
        String text = ContentPayloads.valueOrEmpty(value);
        if (text.length() <= limit) {
            return text;
        }
        return text.substring(0, limit);
    }

    /**
     * 判断文本是否包含任一关键词。
     *
     * @param value    文本
     * @param keywords 关键词
     * @return 命中时返回 true
     */
    private boolean containsAny(String value, String... keywords) {
        for (String keyword : keywords) {
            if (value.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 将对象解析为 JSON 数组。
     *
     * @param value 原始对象
     * @return JSON 数组
     */
    private ArrayNode objectArray(Object value) {
        if (value instanceof ArrayNode array) {
            return array;
        }
        if (value instanceof List<?> list) {
            return toArrayNode(list);
        }
        return parseArrayNode(value == null ? "[]" : String.valueOf(value));
    }

    /**
     * 将对象转为 double。
     *
     * @param value 原始对象
     * @return double 值
     */
    private double doubleValue(Object value) {
        try {
            return Double.parseDouble(text(value));
        } catch (Exception ignored) {
            return 0D;
        }
    }

    /**
     * 将对象转为 int。
     *
     * @param value 原始对象
     * @return int 值
     */
    private int intValue(Object value) {
        try {
            return Integer.parseInt(text(value));
        } catch (Exception ignored) {
            return 0;
        }
    }

    /**
     * 构造新建文章页上下文数据。
     *
     * @param user         当前用户
     * @param sourceType   预填来源类型
     * @param hotspotTitle 预填热点标题
     * @param hotspotId    预填热点 ID
     * @return 新建文章页上下文数据
     */
    private ObjectNode newArticleContextPayload(UserRefDTO user, String sourceType, String hotspotTitle, String hotspotId) {
        Long userId = user.userId();
        PlatformAccountShellDTO account = platformAccountService.activeShellOrNull(userId);
        HotspotListVO hotspotPayload = emptyHotspotList(10, 0);
        ArrayNode hotspots = cloneArray(hotspotItemsPayload(hotspotPayload));
        ObjectNode selectedHotspot = selectHotspot(hotspots, hotspotId, hotspotTitle);
        hotspots = prependSelectedHotspot(hotspots, selectedHotspot);
        TemplateLibrarySnapshot templateSnapshot = templateService.templateLibrarySnapshot(userId);

        String prefillHotspotId = selectedHotspot == null ? text(hotspotId) : text(selectedHotspot.get("id"));
        String prefillHotspot = selectedHotspot == null ? text(hotspotTitle) : firstNotBlank(
                selectedHotspot.get("displayTitle"),
                selectedHotspot.get("display_title"),
                selectedHotspot.get("translatedTitle"),
                selectedHotspot.get("translated_title"),
                selectedHotspot.get("title"),
                hotspotTitle
        );

        ObjectNode result = objectNode();
        result.put("ok", true);
        result.set("session", toJsonNode(userService.buildSession(userId)));
        result.set("account", toJsonNode(account));
        result.set("accounts", toJsonNode(platformAccountService.listAccounts(userId).getAccounts()));
        result.set("hotspots", hotspots);
        result.set("hotspot_channels", hotspotChannelsPayload(hotspotPayload));
        result.set("hotspot_pagination", hotspotPaginationPayload(hotspotPayload));
        result.set("themes", templateOptionArray(templateOptionService.themeOptions()));
        result.set("styles", styleArray(styleLibraryService.listStyles(account == null ? null : account.getWorkspaceId(), account == null ? null : account.getId())));
        result.set("system_templates", templateSnapshotArray(templateSnapshot.getSystemTemplates()));
        result.set("learned_templates", templateSnapshotArray(templateSnapshot.getLearnedTemplates()));
        result.set("draft_quota", draftQuotaPayload(articleWorkspaceService.draftQuotaStatus(userId)));
        result.put("prefill_source_type", blankDefault(sourceType, "hotspot"));
        result.put("prefill_hotspot_id", prefillHotspotId);
        result.put("prefill_hotspot", prefillHotspot);
        return result;
    }

    private ObjectNode draftQuotaPayload(ArticleDraftQuotaVO quota) {
        ArticleDraftQuotaVO source = quota == null ? ArticleDraftQuotaVO.builder().unlimited(true).build() : quota;
        ObjectNode result = objectNode();
        result.put("limit", source.getLimit());
        result.put("unlimited", Boolean.TRUE.equals(source.getUnlimited()));
        result.put("open_drafts", source.getOpenDrafts() == null ? 0L : source.getOpenDrafts());
        result.put("pending_generations", source.getPendingGenerations() == null ? 0L : source.getPendingGenerations());
        result.put("used", source.getUsed() == null ? 0L : source.getUsed());
        result.put("remaining", source.getRemaining());
        return result;
    }

    /**
     * 构造编辑器响应数据。
     *
     * @param user      当前用户
     * @param articleId 文章 ID
     * @return 编辑器响应数据
     */
    ObjectNode editorPayload(UserRefDTO user, Long articleId) {
        WorkspaceArticleResult resolved = resolveWorkspaceArticle(user.userId(), articleId);
        TbArticle article = resolved.article();
        if (article == null) {
            return null;
        }
        PlatformAccountShellDTO account = platformAccountService.shellByIdOrNull(user.userId(), article.getAccountId());
        TemplateLibrarySnapshot templateSnapshot = templateService.templateLibrarySnapshot(user.userId());
        ArrayNode articleTasks = articleTasks(article);
        ObjectNode articlePayload = serializeArticleForEditor(article, articleTasks);

        ObjectNode result = objectNode();
        result.put("ok", true);
        result.set("session", toJsonNode(userService.buildSession(user.userId())));
        result.set("account", toJsonNode(account));
        result.set("article", articlePayload);
        result.put("preview_doc", buildArticlePreview(article));
        result.set("system_templates", templateSnapshotArray(templateSnapshot.getSystemTemplates()));
        result.set("learned_templates", templateSnapshotArray(templateSnapshot.getLearnedTemplates()));
        result.set("versions", articleVersions(articleId));
        result.set("article_tasks", articleTasks);
        return result;
    }

    /**
     * 构造编辑器文章对象。
     *
     * @param article      文章实体
     * @param articleTasks 文章关联任务
     * @return 编辑器文章对象
     */
    private ObjectNode serializeArticleForEditor(TbArticle article, ArrayNode articleTasks) {
        ArrayNode rows = articleRowsPayload(List.of(article));
        ObjectNode result = rows.isEmpty() ? objectNode() : objectAt(rows, 0);
        ObjectNode sourcePayload = parseObjectNode(publicText(article.getWorkspaceId(), article.getSourcePayloadJson()));
        Long contentItemId = contentApplicationService.findArticleContentItemId(article.getId(), article.getUserId());
        if (contentItemId != null) {
            result.put("contentItemId", contentItemId);
            result.put("content_item_id", contentItemId);
        }
        result.put("markdown_content", ContentPayloads.valueOrEmpty(article.getMarkdownContent()));
        result.put("html_content", publicText(article.getWorkspaceId(), article.getHtmlContent()));
        result.put("cover_image_path", publicText(article.getWorkspaceId(), article.getCoverImagePath()));
        result.set("quality", parseObjectNode(article.getQualityJson()));
        result.set("source_payload", sourcePayload);
        result.set("content_plan", resolveContentPlan(sourcePayload, articleTasks));
        return result;
    }

    private Long contentItemId(TbContentItem item) {
        return item == null ? null : item.getId();
    }

    private void putContentItemId(ObjectNode response, Long contentItemId) {
        if (response == null || contentItemId == null) {
            return;
        }
        JsonNode article = response.get("article");
        if (article instanceof ObjectNode articleObject) {
            articleObject.put("contentItemId", contentItemId);
            articleObject.put("content_item_id", contentItemId);
        }
    }

    /**
     * 查询文章版本列表。
     *
     * @param articleId 文章 ID
     * @return 文章版本响应列表
     */
    private ArrayNode articleVersions(Long articleId) {
        List<TbArticleVersion> versions = articleVersionMapper.selectList(new LambdaQueryWrapper<TbArticleVersion>()
                .eq(TbArticleVersion::getArticleId, articleId)
                .orderByDesc(TbArticleVersion::getVersionNo));
        ArrayNode result = arrayNode();
        for (TbArticleVersion version : versions) {
            ObjectNode item = objectNode();
            item.put("id", version.getId());
            item.put("version_no", version.getVersionNo() == null ? 0 : version.getVersionNo());
            item.put("created_at", formatDateTime(version.getCreateTime()));
            result.add(item);
        }
        return result;
    }

    /**
     * 查询文章关联任务列表。
     *
     * @param article 文章实体
     * @return 文章任务响应列表
     */
    private ArrayNode articleTasks(TbArticle article) {
        List<ArticleEditorTaskDTO> tasks = jobCenterService.listArticleEditorTasks(article.getId());
        ArrayNode rows = taskRowsPayload(tasks.stream().map(ArticleEditorTaskDTO::getRow).toList());
        for (int i = 0; i < rows.size(); i++) {
            ObjectNode row = objectAt(rows, i);
            ArticleEditorTaskDTO task = tasks.get(i);
            row.put("userId", task.getUserId());
            row.put("accountId", task.getAccountId());
            row.set("input", parseObjectNode(task.getInputJson()));
            row.set("output", parseObjectNode(task.getOutputJson()));
            row.put("createdAt", ContentPayloads.valueOrEmpty(task.getCreatedAt()));
            row.put("startedAt", ContentPayloads.valueOrEmpty(task.getStartedAt()));
            row.put("finishedAt", ContentPayloads.valueOrEmpty(task.getFinishedAt()));
        }
        return rows;
    }

    private ArrayNode taskRowsPayload(List<JobTaskRowDTO> rows) {
        if (rows == null || rows.isEmpty()) {
            return arrayNode();
        }
        return toArrayNode(rows);
    }

    /**
     * 从文章或任务输出中解析内容规划。
     *
     * @param sourcePayload 文章来源负载
     * @param articleTasks  文章关联任务
     * @return 内容规划对象
     */
    private ObjectNode resolveContentPlan(ObjectNode sourcePayload, ArrayNode articleTasks) {
        ObjectNode contentPlan = objectField(sourcePayload, "content_plan");
        if (contentPlan != null && !contentPlan.isEmpty()) {
            return contentPlan;
        }
        for (int i = articleTasks.size() - 1; i >= 0; i--) {
            ObjectNode output = objectField(objectAt(articleTasks, i), "output");
            ObjectNode taskPlan = objectField(output, "content_plan");
            if (taskPlan != null && !taskPlan.isEmpty()) {
                return taskPlan;
            }
        }
        return objectNode();
    }

    /**
     * 构造文章预览文档。
     *
     * @param article 文章实体
     * @return 预览 HTML 文档
     */
    private String buildArticlePreview(TbArticle article) {
        ObjectNode sourcePayload = parseObjectNode(publicText(article.getWorkspaceId(), article.getSourcePayloadJson()));
        String contentFormat = resolveContentFormat(text(sourcePayload.get("template_kind")), sourcePayload.get("content_format"));
        String htmlContent = publicText(article.getWorkspaceId(), article.getHtmlContent()).strip();
        if (!"html".equals(contentFormat) && !htmlContent.isBlank()) {
            contentFormat = "html";
        }
        String rawHtml = "html".equals(contentFormat) ? htmlContent : markdownToHtml(article.getMarkdownContent());
        if ("html".equals(contentFormat) && rawHtml.isBlank() && !ContentPayloads.valueOrEmpty(article.getMarkdownContent()).isBlank()) {
            rawHtml = markdownToHtml(article.getMarkdownContent());
        }
        boolean includeTitleBlock = isTemplatePreview(sourcePayload);
        return buildPreviewDocument(article.getTitle(), normalizePreviewHtml(rawHtml), article.getThemeName(), includeTitleBlock);
    }

    /**
     * 根据正文和标题构造可展示的预览文档。
     *
     * @param title     文章标题
     * @param rawHtml   正文 HTML
     * @param themeName 主题名称
     * @return 预览 HTML 文档
     */
    private String buildPreviewDocument(String title, String rawHtml, String themeName) {
        return buildPreviewDocument(title, rawHtml, themeName, true);
    }

    /**
     * 根据正文和标题构造可展示的预览文档。
     *
     * @param title             文章标题
     * @param rawHtml           正文 HTML
     * @param themeName         主题名称
     * @param includeTitleBlock 是否输出预览标题块
     * @return 预览 HTML 文档
     */
    private String buildPreviewDocument(String title, String rawHtml, String themeName, boolean includeTitleBlock) {
        String safeTitle = escapeHtml(text(title));
        String body = annotatePreviewHtmlFragment(normalizePreviewHtml(rawHtml));
        String themeClass = escapeHtml(blankDefault(themeName, DEFAULT_THEME_NAME));
        return """
                <!doctype html>
                <html lang="zh-CN">
                  <head>
                    <meta charset="utf-8" />
                    <meta name="viewport" content="width=device-width, initial-scale=1" />
                    <style>
                      body { margin: 0; background: #f6f7f9; color: #111827; font-family: -apple-system, BlinkMacSystemFont, "PingFang SC", "Microsoft YaHei", sans-serif; }
                      .preview-page { max-width: 760px; margin: 0 auto; padding: 28px 22px 44px; background: #fff; min-height: 100vh; box-sizing: border-box; }
                      h1 { font-size: 28px; line-height: 1.35; margin: 0 0 22px; font-weight: 700; }
                      h2 { font-size: 22px; line-height: 1.45; margin: 28px 0 12px; }
                      h3 { font-size: 18px; line-height: 1.5; margin: 22px 0 10px; }
                      p { margin: 12px 0; line-height: 1.85; font-size: 16px; }
                      img { max-width: 100%; height: auto; display: block; margin: 16px auto; }
                      blockquote { margin: 18px 0; padding: 10px 14px; border-left: 4px solid #07c160; background: #f7faf8; color: #374151; }
                      table { width: 100%; border-collapse: collapse; margin: 16px 0; font-size: 14px; }
                      th, td { border: 1px solid #e5e7eb; padding: 8px 10px; text-align: left; }
                    </style>
                  </head>
                  <body data-theme="{{theme}}">
                    <main class="preview-page">
                      {{titleBlock}}
                      {{body}}
                    </main>
                  </body>
                </html>
                """
                .replace("{{theme}}", themeClass)
                .replace("{{titleBlock}}", includeTitleBlock && !safeTitle.isBlank() ? "<h1 data-preview-source-role=\"title\">" + safeTitle + "</h1>" : "")
                .replace("{{body}}", body);
    }

    /**
     * 给预览 HTML 正文块追加编辑定位标记。
     *
     * @param rawHtml 原始 HTML 片段
     * @return 带预览定位标记的 HTML 片段
     */
    private String annotatePreviewHtmlFragment(String rawHtml) {
        String fragment = ContentPayloads.valueOrEmpty(rawHtml).strip();
        if (fragment.isBlank()) {
            return "";
        }
        Document document = Jsoup.parseBodyFragment(fragment);
        document.outputSettings().prettyPrint(false);
        int nextIndex = 0;
        for (Element child : document.body().children()) {
            int blockCount = annotatePreviewFocusTree(child, nextIndex, "body");
            if (blockCount <= 0) {
                continue;
            }
            nextIndex += blockCount;
        }
        return document.body().html();
    }

    /**
     * 递归标记预览区可编辑的逻辑块。
     *
     * @param node       当前节点
     * @param startIndex 起始逻辑块索引
     * @param sourceKind 来源类型
     * @return 当前节点消耗的逻辑块数量
     */
    private int annotatePreviewFocusTree(Element node, int startIndex, String sourceKind) {
        if (node == null) {
            return 0;
        }
        if (isTemplateAssetSourceNode(node)) {
            markPreviewFocusBlock(node, startIndex, 1, "template_asset");
            markPreviewSourceNode(node, startIndex, 1, "template_asset");
            return 1;
        }
        if (isPreviewFocusableNode(node)) {
            String resolvedKind = previewSourceKindForNode(node, sourceKind);
            markPreviewFocusBlock(node, startIndex, 1, node.normalName().isBlank() ? resolvedKind : node.normalName());
            markPreviewSourceNode(node, startIndex, 1, resolvedKind);
            return 1;
        }
        int consumed = 0;
        for (Element child : node.children()) {
            consumed += annotatePreviewFocusTree(child, startIndex + consumed, sourceKind);
        }
        return consumed;
    }

    /**
     * 标记预览区焦点块属性。
     *
     * @param node       当前节点
     * @param startIndex 起始索引
     * @param blockCount 逻辑块数量
     * @param kind       块类型
     */
    private void markPreviewFocusBlock(Element node, int startIndex, int blockCount, String kind) {
        if (node == null || blockCount <= 0) {
            return;
        }
        node.attr("data-preview-block-index", String.valueOf(Math.max(0, startIndex)));
        node.attr("data-preview-block-count", String.valueOf(Math.max(1, blockCount)));
        node.attr("data-preview-block-kind", blankDefault(kind, "body"));
    }

    /**
     * 标记预览区源码块属性。
     *
     * @param node       当前节点
     * @param startIndex 起始索引
     * @param blockCount 逻辑块数量
     * @param kind       来源类型
     */
    private void markPreviewSourceNode(Element node, int startIndex, int blockCount, String kind) {
        if (node == null || blockCount <= 0) {
            return;
        }
        node.attr("data-preview-source-index", String.valueOf(Math.max(0, startIndex)));
        node.attr("data-preview-source-count", String.valueOf(Math.max(1, blockCount)));
        node.attr("data-preview-source-kind", blankDefault(kind, "body"));
    }

    /**
     * 判断节点是否是模板素材来源节点。
     *
     * @param node 当前节点
     * @return 是模板素材来源节点时返回 true
     */
    private boolean isTemplateAssetSourceNode(Element node) {
        return node != null
                && ("template-asset".equals(node.attr("data-ww-source")) || node.hasAttr("data-template-asset-id"));
    }

    /**
     * 判断节点是否有可编辑内容。
     *
     * @param node 当前节点
     * @return 有可编辑内容时返回 true
     */
    private boolean previewNodeHasMeaningfulContent(Element node) {
        if (node == null) {
            return false;
        }
        return !node.text().strip().isBlank() || node.selectFirst("img, svg, table, pre, hr") != null;
    }

    /**
     * 判断节点是否是预览区可聚焦块。
     *
     * @param node 当前节点
     * @return 是可聚焦块时返回 true
     */
    private boolean isPreviewFocusableNode(Element node) {
        if (node == null) {
            return false;
        }
        if (isTemplateAssetSourceNode(node)) {
            return previewNodeHasMeaningfulContent(node);
        }
        String name = node.normalName();
        if (!PREVIEW_FOCUSABLE_TAGS.contains(name)) {
            return false;
        }
        if ("hr".equals(name)) {
            return true;
        }
        if (List.of("ul", "ol").contains(name)) {
            return node.children().stream().anyMatch(child -> "li".equals(child.normalName()));
        }
        if ("table".equals(name)) {
            return node.selectFirst("tr") != null;
        }
        return previewNodeHasMeaningfulContent(node);
    }

    /**
     * 解析预览区来源块类型。
     *
     * @param node     当前节点
     * @param fallback 兜底类型
     * @return 来源块类型
     */
    private String previewSourceKindForNode(Element node, String fallback) {
        if (isTemplateAssetSourceNode(node)) {
            return "template_asset";
        }
        String name = node == null ? "" : node.normalName();
        if (List.of("h1", "h2", "h3", "h4", "h5", "h6", "h7").contains(name)) {
            return "heading";
        }
        if ("blockquote".equals(name)) {
            return "quote";
        }
        if (List.of("ul", "ol").contains(name)) {
            return "list";
        }
        if ("pre".equals(name)) {
            return "code";
        }
        if ("table".equals(name)) {
            return "table";
        }
        if ("hr".equals(name)) {
            return "divider";
        }
        return blankDefault(fallback, "body");
    }

    /**
     * 判断当前文章预览是否需要模板标题块。
     *
     * @param sourcePayload 文章来源负载
     * @return 需要标题块时返回 true
     */
    private boolean isTemplatePreview(ObjectNode sourcePayload) {
        String templateKind = text(sourcePayload == null ? "" : sourcePayload.get("template_kind")).toLowerCase();
        return List.of("html_template", "learned_html_template", "markdown_template").contains(templateKind)
                && !text(sourcePayload == null ? "" : sourcePayload.get("template_key")).isBlank();
    }

    /**
     * 归一化预览 HTML，补齐容器语法并把正文图片代理到预览地址。
     *
     * @param rawHtml 原始 HTML
     * @return 预览用 HTML
     */
    private String normalizePreviewHtml(String rawHtml) {
        String html = ContentPayloads.valueOrEmpty(rawHtml).strip();
        if (html.isBlank()) {
            return "";
        }
        if (TEMPLATE_CONTAINER_OPEN_PATTERN.matcher(html).find()) {
            html = templateContainersToSemanticHtml(html);
        }
        return html;
    }

    /**
     * 构造文章实体。
     *
     * @param user          当前用户
     * @param account       当前账号
     * @param sourceType    来源类型
     * @param themeName     主题名称
     * @param content       正文内容
     * @param summary       摘要
     * @param sourcePayload 来源负载
     * @param taskId        关联任务 ID
     * @return 文章实体
     */
    private TbArticle newArticleEntity(UserRefDTO user, PlatformAccountShellDTO account, String sourceType, String themeName, ContentBundle content, String summary, ObjectNode sourcePayload, Long taskId) {
        TbArticle article = new TbArticle();
        fillBaseEntity(article);
        article.setWorkspaceId(account == null || account.getWorkspaceId() == null ? 0L : account.getWorkspaceId());
        article.setUserId(user.userId());
        article.setAccountId(account.getId());
        article.setTitle(content.safeTitle());
        article.setStatus("draft");
        article.setSourceType(sourceType);
        article.setSourcePayloadJson(storageText(article.getWorkspaceId(), toJsonString(sourcePayload)));
        article.setThemeName(themeName);
        article.setStyleName(firstNotBlank(account.getStyleProfile(), account.getWritingPersona()));
        article.setMarkdownContent(content.markdownContent());
        article.setHtmlContent(storageText(article.getWorkspaceId(), content.htmlContent()));
        article.setSummary(summary);
        article.setQualityJson("{}");
        article.setCoverImagePath("");
        article.setPublishedMediaId("");
        article.setLastTaskId(taskId);
        return article;
    }

    private String storageText(Long workspaceId, String value) {
        String source = value == null ? "" : value;
        if (workspaceId == null || workspaceId <= 0L || source.isBlank() || objectStorageService == null) {
            return source;
        }
        String normalized = objectStorageService.normalizeStorageReferences(workspaceId, source);
        return normalized == null ? source : normalized;
    }

    private String publicText(Long workspaceId, String value) {
        String source = value == null ? "" : value;
        if (workspaceId == null || workspaceId <= 0L || source.isBlank() || objectStorageService == null) {
            return source;
        }
        String resolved = objectStorageService.resolvePublicReferences(workspaceId, source);
        return resolved == null ? source : resolved;
    }

    /**
     * 填充公共持久化字段。
     *
     * @param article 文章实体
     */
    private void fillBaseEntity(TbArticle article) {
        LocalDateTime now = LocalDateTime.now();
        article.setRefreshTime(0L);
        article.setVersion(0L);
        article.setDeleted(0);
        article.setCreateTime(now);
        article.setUpdateTime(now);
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
     * 查询下一篇文章版本号。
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
     * 将任务关联到文章。
     *
     * @param userId    用户 ID
     * @param taskId    任务 ID
     * @param articleId 文章 ID
     */
    private void linkTaskToArticle(Long userId, Long taskId, Long articleId) {
        jobCenterService.linkTaskToArticle(userId, taskId, articleId);
    }

    /**
     * 归一化文章内容。
     *
     * @param title         标题
     * @param sourceContent 原始正文
     * @param contentFormat 正文格式
     * @return 归一化内容
     */
    private ContentBundle normalizeArticleContent(String title, String sourceContent, String contentFormat) {
        String fallbackTitle = blankDefault(title, DEFAULT_TITLE);
        String normalizedFormat = resolveContentFormat("", contentFormat);
        if ("html".equals(normalizedFormat)) {
            String sourceHtml = TEMPLATE_CONTAINER_OPEN_PATTERN.matcher(ContentPayloads.valueOrEmpty(sourceContent)).find()
                    ? templateContainersToSemanticHtml(sourceContent)
                    : ContentPayloads.valueOrEmpty(sourceContent).strip();
            TitleBody normalized = splitLeadingHtmlTitleFragment(sourceHtml, fallbackTitle);
            String safeHtml = normalized.body().strip();
            return new ContentBundle("html", blankDefault(normalized.title(), DEFAULT_TITLE), htmlToMarkdown(safeHtml), safeHtml, safeHtml);
        }
        String safeMarkdown = templateContainersToPlainMarkdown(sourceContent);
        TitleBody normalized = splitLeadingTitleHeading(safeMarkdown, fallbackTitle);
        String safeTitle = firstNotBlank(fallbackTitle, normalized.title(), DEFAULT_TITLE);
        String bodyMarkdown = normalized.body().strip();
        return new ContentBundle("markdown", safeTitle, bodyMarkdown, "", bodyMarkdown);
    }

    /**
     * 拆分 Markdown 开头标题和正文。
     *
     * @param markdown      Markdown 正文
     * @param fallbackTitle 默认标题
     * @return 标题与正文
     */
    private TitleBody splitLeadingTitleHeading(String markdown, String fallbackTitle) {
        String raw = ContentPayloads.valueOrEmpty(markdown);
        String fallback = blankDefault(fallbackTitle, DEFAULT_TITLE);
        String[] lines = raw.split("\\R", -1);
        int firstContentIndex = -1;
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].strip().isBlank()) {
                firstContentIndex = i;
                break;
            }
        }
        if (firstContentIndex < 0) {
            return new TitleBody(fallback, "");
        }
        String firstLine = lines[firstContentIndex].strip();
        Matcher headingMatcher = MARKDOWN_TITLE_PATTERN.matcher(firstLine);
        if (headingMatcher.matches()) {
            String headingText = headingMatcher.group(2).strip();
            String prefixStripped = stripDuplicateTitlePrefixText(headingText, fallback);
            if (prefixStripped != null && !prefixStripped.isBlank()) {
                lines[firstContentIndex] = prefixStripped;
                return new TitleBody(fallback, joinMarkdownBodyLines(lines));
            }
            if (headingMatcher.group(1).length() == 1 || looksLikeDuplicateTitle(headingText, fallback)) {
                lines[firstContentIndex] = "";
                return new TitleBody(blankDefault(headingText, fallback), joinMarkdownBodyLines(lines));
            }
        }
        String prefixStripped = stripDuplicateTitlePrefixText(firstLine, fallback);
        if (prefixStripped != null && !prefixStripped.isBlank()) {
            lines[firstContentIndex] = prefixStripped;
            return new TitleBody(fallback, joinMarkdownBodyLines(lines));
        }
        if (looksLikeDuplicateTitle(firstLine, fallback)) {
            lines[firstContentIndex] = "";
            return new TitleBody(fallback, joinMarkdownBodyLines(lines));
        }
        return new TitleBody(fallback, raw.strip());
    }

    /**
     * 拆分 HTML 开头标题和正文。
     *
     * @param html          HTML 正文
     * @param fallbackTitle 默认标题
     * @return 标题与正文
     */
    private TitleBody splitLeadingHtmlTitleFragment(String html, String fallbackTitle) {
        String source = ContentPayloads.valueOrEmpty(html).strip();
        String title = blankDefault(fallbackTitle, DEFAULT_TITLE);
        if (source.isBlank()) {
            return new TitleBody(title, "");
        }
        List<HtmlTopLevelNode> nodes = htmlTopLevelContentNodes(source);
        for (HtmlTopLevelNode node : nodes) {
            String text = htmlText(node.html()).replaceAll("\\s+", " ").strip();
            if (text.isBlank() && !Pattern.compile("(?is)<(?:img|table|pre|section)\\b").matcher(node.html()).find()) {
                continue;
            }
            if ("h1".equals(node.tagName()) && !text.isBlank()) {
                title = text;
                source = replaceHtmlTopLevelNode(source, node, "");
            } else if (List.of("h2", "h3", "p", "section", "div").contains(node.tagName()) && looksLikeDuplicateTitle(text, title)) {
                source = replaceHtmlTopLevelNode(source, node, "");
            } else if (List.of("h2", "h3", "p", "section", "div").contains(node.tagName())) {
                String prefixStripped = stripDuplicateTitlePrefixText(text, title);
                if (prefixStripped != null) {
                    if (prefixStripped.isBlank()) {
                        source = replaceHtmlTopLevelNode(source, node, "");
                    } else {
                        String replacementName = List.of("h2", "h3").contains(node.tagName()) ? "p" : node.tagName();
                        String replacement = "<" + replacementName + ">" + escapeHtml(prefixStripped) + "</" + replacementName + ">";
                        source = replaceHtmlTopLevelNode(source, node, replacement);
                    }
                }
            }
            break;
        }
        return new TitleBody(title, stripAllHtmlH1Nodes(source).strip());
    }

    /**
     * 拼接 Markdown 正文行，并移除开头空行。
     *
     * @param lines 正文行
     * @return 正文
     */
    private String joinMarkdownBodyLines(String[] lines) {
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
     * 读取 HTML 顶层内容节点。
     *
     * @param html HTML 正文
     * @return 顶层节点
     */
    private List<HtmlTopLevelNode> htmlTopLevelContentNodes(String html) {
        String source = ContentPayloads.valueOrEmpty(html);
        List<HtmlTopLevelNode> nodes = new ArrayList<>();
        Matcher matcher = HTML_OPEN_TAG_PATTERN.matcher(source);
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
     * 判断 HTML 顶层节点是否有内容。
     *
     * @param html 节点 HTML
     * @return 有内容时返回 true
     */
    private boolean isMeaningfulTopLevelHtmlNode(String html) {
        String value = ContentPayloads.valueOrEmpty(html);
        return !htmlText(value).isBlank() || Pattern.compile("(?is)<(?:img|table|pre|blockquote|ul|ol|section|article)\\b").matcher(value).find();
    }

    /**
     * 替换 HTML 顶层节点。
     *
     * @param source      原 HTML
     * @param node        顶层节点
     * @param replacement 替换内容
     * @return 替换后的 HTML
     */
    private String replaceHtmlTopLevelNode(String source, HtmlTopLevelNode node, String replacement) {
        String value = ContentPayloads.valueOrEmpty(source);
        int start = Math.max(0, Math.min(node.start(), value.length()));
        int end = Math.max(start, Math.min(node.end(), value.length()));
        return value.substring(0, start) + ContentPayloads.valueOrEmpty(replacement) + value.substring(end);
    }

    /**
     * 移除 HTML 正文中的 h1 节点。
     *
     * @param html HTML 正文
     * @return 移除 h1 后的正文
     */
    private String stripAllHtmlH1Nodes(String html) {
        return HTML_TITLE_PATTERN.matcher(ContentPayloads.valueOrEmpty(html)).replaceAll("");
    }

    /**
     * 提取完整 HTML 元素。
     *
     * @param html       HTML 正文
     * @param startIndex 起始位置
     * @param tagName    标签名
     * @return 元素 HTML
     */
    private String extractElementHtml(String html, int startIndex, String tagName) {
        String source = ContentPayloads.valueOrEmpty(html);
        if (startIndex < 0 || startIndex >= source.length()) {
            return "";
        }
        Matcher matcher = Pattern.compile("(?is)</?" + Pattern.quote(tagName) + "\\b[^>]*>").matcher(source);
        matcher.region(startIndex, source.length());
        int depth = 0;
        while (matcher.find()) {
            String token = matcher.group();
            if (token.startsWith("</")) {
                depth--;
                if (depth <= 0) {
                    return source.substring(startIndex, matcher.end());
                }
            } else if (!token.endsWith("/>")) {
                depth++;
            }
        }
        return source.substring(startIndex);
    }

    /**
     * 从首行中剥离重复标题前缀。
     *
     * @param text  首行文本
     * @param title 标题
     * @return 剥离结果；无法剥离时返回 null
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
     * 判断文本是否像重复标题。
     *
     * @param text  文本
     * @param title 标题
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
        return shorter.length() >= 8 && longer.startsWith(shorter) && shorter.length() / (double) Math.max(1, longer.length()) >= 0.78;
    }

    /**
     * 构造标题匹配键。
     *
     * @param text 文本
     * @return 匹配键
     */
    private String titleMatchKey(String text) {
        String value = TAG_PATTERN.matcher(ContentPayloads.valueOrEmpty(text)).replaceAll("");
        value = Pattern.compile("!\\[[^\\]]*]\\([^)]*\\)").matcher(value).replaceAll("");
        value = Pattern.compile("\\[([^\\]]+)]\\([^)]*\\)").matcher(value).replaceAll("$1");
        value = Pattern.compile("^[#>\\s*`_~「」《》“”\"'【】（）()\\[\\]:：|/\\-]+").matcher(value).replaceAll("");
        value = Pattern.compile("[#>\\s*`_~「」《》“”\"'【】（）()\\[\\]:：|/\\-]+$").matcher(value).replaceAll("");
        value = Pattern.compile("(?i)^(?:标题|文章标题|推荐标题|当前标题)\\s*[:：]\\s*").matcher(value).replaceAll("");
        return Pattern.compile("[\\s\\W_]+", Pattern.UNICODE_CHARACTER_CLASS).matcher(value).replaceAll("").toLowerCase();
    }

    /**
     * 构造来源负载基础字段。
     *
     * @param themeName     主题名称
     * @param templateKind  模板类型
     * @param templateKey   模板 key
     * @param templateScope 模板范围
     * @param templateLabel 模板名称
     * @param contentFormat 正文格式
     * @param taskId        任务 ID
     * @return 来源负载
     */
    private ObjectNode baseSourcePayload(String themeName, String templateKind, String templateKey, String templateScope, String templateLabel, String contentFormat, Long taskId) {
        ObjectNode payload = objectNode();
        payload.put("theme_name", themeName);
        payload.put("template_scope", templateScope);
        payload.put("template_kind", templateKind);
        payload.put("template_key", templateKey);
        payload.put("template_label", templateLabel);
        payload.put("content_format", resolveContentFormat(templateKind, contentFormat));
        payload.put("task_id", taskId);
        return payload;
    }

    /**
     * 合并模板选择字段。
     *
     * @param sourcePayload  原来源负载
     * @param themeName      主题名称
     * @param templateKind   模板类型
     * @param templateKey    模板 key
     * @param templateScope  模板范围
     * @param templateLabel  模板名称
     * @param contentFormat  正文格式
     * @return 更新后的来源负载
     */
    private ObjectNode mergeTemplateSelection(ObjectNode sourcePayload, String themeName, String templateKind, String templateKey, String templateScope, String templateLabel, String contentFormat) {
        ObjectNode result = sourcePayload == null ? objectNode() : sourcePayload.deepCopy();
        result.put("theme_name", themeName);
        result.put("template_scope", templateScope);
        result.put("template_kind", templateKind);
        result.put("template_key", templateKey);
        result.put("template_label", templateLabel);
        result.put("content_format", resolveContentFormat(templateKind, contentFormat));
        return result;
    }

    /**
     * 判断保存时是否保留质量检测结果。
     *
     * @param article 原文章实体
     * @param content 新内容
     * @return 是否保留
     */
    private boolean shouldKeepQuality(TbArticle article, ContentBundle content) {
        ObjectNode sourcePayload = parseObjectNode(article.getSourcePayloadJson());
        String existingFormat = resolveContentFormat(text(sourcePayload.get("template_kind")), sourcePayload.get("content_format"));
        String existingContent = "html".equals(content.contentFormat())
                ? ContentPayloads.valueOrEmpty(article.getHtmlContent())
                : ContentPayloads.valueOrEmpty(article.getMarkdownContent());
        return existingFormat.equals(content.contentFormat()) && Objects.equals(existingContent, "html".equals(content.contentFormat()) ? content.htmlContent() : content.markdownContent());
    }

    /**
     * 解析文章所属工作区。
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
     * 选择预填热点。
     *
     * @param hotspots     当前热点列表
     * @param hotspotId    热点 ID
     * @param hotspotTitle 热点标题
     * @return 热点对象
     */
    private ObjectNode selectHotspot(ArrayNode hotspots, String hotspotId, String hotspotTitle) {
        String cleanId = text(hotspotId);
        String cleanTitle = text(hotspotTitle);
        if (cleanId.isBlank() && cleanTitle.isBlank()) {
            return null;
        }
        for (int i = 0; i < hotspots.size(); i++) {
            ObjectNode item = objectAt(hotspots, i);
            if (hotspotMatches(item, cleanId, cleanTitle)) {
                return item;
            }
        }
        return null;
    }

    /**
     * 判断热点是否命中预填条件。
     *
     * @param item         热点对象
     * @param hotspotId    热点 ID
     * @param hotspotTitle 热点标题
     * @return 是否命中
     */
    private boolean hotspotMatches(ObjectNode item, String hotspotId, String hotspotTitle) {
        if (item == null) {
            return false;
        }
        if (!hotspotId.isBlank() && List.of(
                text(item.get("id")),
                text(item.get("title")),
                text(item.get("displayTitle")),
                text(item.get("display_title")),
                text(item.get("translatedTitle")),
                text(item.get("translated_title"))
        ).contains(hotspotId)) {
            return true;
        }
        return !hotspotTitle.isBlank() && List.of(
                text(item.get("title")),
                text(item.get("displayTitle")),
                text(item.get("display_title")),
                text(item.get("translatedTitle")),
                text(item.get("translated_title"))
        ).contains(hotspotTitle);
    }

    /**
     * 将选中的热点放到列表首位。
     *
     * @param hotspots 当前热点列表
     * @param selected 选中热点
     * @return 调整后的热点列表
     */
    private ArrayNode prependSelectedHotspot(ArrayNode hotspots, ObjectNode selected) {
        if (selected == null || selected.isEmpty()) {
            return hotspots;
        }
        String selectedId = text(selected.get("id"));
        ArrayNode result = arrayNode();
        result.add(selected);
        for (int i = 0; i < hotspots.size(); i++) {
            ObjectNode item = objectAt(hotspots, i);
            if (!selectedId.isBlank() && selectedId.equals(text(item.get("id")))) {
                continue;
            }
            result.add(item);
        }
        return result;
    }

    /**
     * 解析正文格式。
     *
     * @param templateKind    模板类型
     * @param requestedFormat 请求格式
     * @return 正文格式
     */
    private String resolveContentFormat(Object templateKind, Object requestedFormat) {
        String requested = text(requestedFormat).toLowerCase();
        if ("markdown".equals(requested) || "html".equals(requested)) {
            return requested;
        }
        String kind = text(templateKind).toLowerCase();
        return List.of("html_template", "learned_html_template", "markdown_template").contains(kind) ? "html" : "markdown";
    }

    /**
     * 根据正文和标题解析摘要。
     *
     * @param requestedSummary 请求摘要
     * @param content          正文内容
     * @param title            文章标题
     * @return 摘要
     */
    private String resolveSummary(String requestedSummary, ContentBundle content, String title) {
        if (!text(requestedSummary).isBlank()) {
            return safeDigest(requestedSummary);
        }
        String derived = "html".equals(content.contentFormat()) ? safeDigest(htmlText(content.htmlContent())) : safeDigest(content.markdownContent());
        return derived.isBlank() ? safeDigest("围绕 " + title + " 的草稿") : derived;
    }

    /**
     * 将 Markdown 转为基础 HTML。
     *
     * @param markdown Markdown 内容
     * @return HTML 片段
     */
    private String markdownToHtml(String markdown) {
        String value = ContentPayloads.valueOrEmpty(markdown).strip();
        if (value.isBlank()) {
            return "";
        }
        StringBuilder html = new StringBuilder();
        String[] blocks = value.split("\\n\\s*\\n");
        for (String block : blocks) {
            appendMarkdownBlock(html, block);
        }
        return html.toString();
    }

    /**
     * 追加单个 Markdown 块。
     *
     * @param html  输出 HTML
     * @param block Markdown 块
     */
    private void appendMarkdownBlock(StringBuilder html, String block) {
        String value = ContentPayloads.valueOrEmpty(block).strip();
        if (value.isBlank()) {
            return;
        }
        if (appendMarkdownTable(html, value)) {
            return;
        }
        if (appendMarkdownList(html, value)) {
            return;
        }
        if (appendMarkdownBlockquote(html, value)) {
            return;
        }
        if (appendMarkdownImage(html, value)) {
            return;
        }
        if (value.startsWith("### ")) {
            html.append("<h3>").append(escapeHtml(value.substring(4).strip())).append("</h3>");
            return;
        }
        if (value.startsWith("## ")) {
            html.append("<h2>").append(escapeHtml(value.substring(3).strip())).append("</h2>");
            return;
        }
        if (value.startsWith("# ")) {
            html.append("<h1>").append(escapeHtml(value.substring(2).strip())).append("</h1>");
            return;
        }
        html.append("<p>").append(escapeHtml(value).replace("\n", "<br />")).append("</p>");
    }

    /**
     * 追加 Markdown 图片块。
     *
     * @param html  输出 HTML
     * @param value Markdown 块
     * @return 成功处理时返回 true
     */
    private boolean appendMarkdownImage(StringBuilder html, String value) {
        Matcher matcher = Pattern.compile("!\\[([^]]*)]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)").matcher(value);
        if (!matcher.matches()) {
            return false;
        }
        String alt = escapeHtml(matcher.group(1).strip());
        String src = escapeHtml(matcher.group(2).strip());
        if (src.isBlank()) {
            return false;
        }
        html.append("<p><img src=\"").append(src).append("\" alt=\"").append(alt).append("\" /></p>");
        return true;
    }

    /**
     * 追加 Markdown 引用块。
     *
     * @param html  输出 HTML
     * @param value Markdown 块
     * @return 成功处理时返回 true
     */
    private boolean appendMarkdownBlockquote(StringBuilder html, String value) {
        String[] lines = value.split("\\R");
        List<String> parts = new ArrayList<>();
        for (String line : lines) {
            String trimmed = line.strip();
            if (!trimmed.startsWith(">")) {
                return false;
            }
            String text = trimmed.substring(1).strip();
            if (!text.isBlank()) {
                parts.add(inlineMarkdownToHtml(text));
            }
        }
        if (parts.isEmpty()) {
            return false;
        }
        html.append("<blockquote><p>").append(String.join("<br />", parts)).append("</p></blockquote>");
        return true;
    }

    /**
     * 追加 Markdown 列表块。
     *
     * @param html  输出 HTML
     * @param value Markdown 块
     * @return 成功处理时返回 true
     */
    private boolean appendMarkdownList(StringBuilder html, String value) {
        String[] lines = value.split("\\R");
        List<String> items = new ArrayList<>();
        boolean ordered = false;
        for (String line : lines) {
            String trimmed = line.strip();
            Matcher unorderedMatcher = Pattern.compile("^[-*+]\\s+(.+)$").matcher(trimmed);
            Matcher orderedMatcher = Pattern.compile("^\\d+[.)]\\s+(.+)$").matcher(trimmed);
            if (unorderedMatcher.matches()) {
                if (!items.isEmpty() && ordered) {
                    return false;
                }
                items.add(inlineMarkdownToHtml(unorderedMatcher.group(1).strip()));
                continue;
            }
            if (orderedMatcher.matches()) {
                if (!items.isEmpty() && !ordered) {
                    return false;
                }
                ordered = true;
                items.add(inlineMarkdownToHtml(orderedMatcher.group(1).strip()));
                continue;
            }
            return false;
        }
        if (items.isEmpty()) {
            return false;
        }
        String tag = ordered ? "ol" : "ul";
        html.append("<").append(tag).append(">");
        for (String item : items) {
            html.append("<li>").append(item).append("</li>");
        }
        html.append("</").append(tag).append(">");
        return true;
    }

    /**
     * 追加 Markdown 表格块。
     *
     * @param html  输出 HTML
     * @param value Markdown 块
     * @return 成功处理时返回 true
     */
    private boolean appendMarkdownTable(StringBuilder html, String value) {
        String[] lines = value.split("\\R");
        if (lines.length < 2 || !lines[0].contains("|") || !Pattern.compile("^\\s*\\|?\\s*:?-{3,}:?\\s*(\\|\\s*:?-{3,}:?\\s*)+\\|?\\s*$").matcher(lines[1]).matches()) {
            return false;
        }
        List<String> headers = markdownTableCells(lines[0]);
        if (headers.isEmpty()) {
            return false;
        }
        html.append("<table><thead><tr>");
        for (String header : headers) {
            html.append("<th>").append(inlineMarkdownToHtml(header)).append("</th>");
        }
        html.append("</tr></thead><tbody>");
        for (int i = 2; i < lines.length; i++) {
            List<String> cells = markdownTableCells(lines[i]);
            if (cells.isEmpty()) {
                continue;
            }
            html.append("<tr>");
            for (int j = 0; j < headers.size(); j++) {
                String cell = j < cells.size() ? cells.get(j) : "";
                html.append("<td>").append(inlineMarkdownToHtml(cell)).append("</td>");
            }
            html.append("</tr>");
        }
        html.append("</tbody></table>");
        return true;
    }

    /**
     * 拆分 Markdown 表格单元格。
     *
     * @param line 表格行
     * @return 单元格文本
     */
    private List<String> markdownTableCells(String line) {
        String value = ContentPayloads.valueOrEmpty(line).strip();
        if (value.startsWith("|")) {
            value = value.substring(1);
        }
        if (value.endsWith("|")) {
            value = value.substring(0, value.length() - 1);
        }
        List<String> cells = new ArrayList<>();
        for (String cell : value.split("\\|", -1)) {
            cells.add(cell.strip());
        }
        return cells;
    }

    /**
     * 将 HTML 转为简化 Markdown 文本。
     *
     * @param html HTML 片段
     * @return 文本内容
     */
    public String htmlToMarkdown(String html) {
        String source = ContentPayloads.valueOrEmpty(html).strip();
        if (source.isBlank()) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        Matcher matcher = HTML_OPEN_TAG_PATTERN.matcher(source);
        int cursor = 0;
        while (matcher.find(cursor)) {
            appendMarkdownTextPart(parts, source.substring(cursor, matcher.start()));
            String tagName = matcher.group(1).toLowerCase();
            String openingTag = matcher.group();
            boolean selfClosing = openingTag.endsWith("/>") || List.of("br", "hr", "img", "input", "meta", "link").contains(tagName);
            String element = selfClosing ? openingTag : extractElementHtml(source, matcher.start(), tagName);
            int end = Math.min(source.length(), matcher.start() + Math.max(openingTag.length(), element.length()));
            appendMarkdownTextPart(parts, renderHtmlBlockToMarkdown(tagName, openingTag, source.substring(matcher.start(), end)));
            cursor = Math.max(matcher.end(), end);
        }
        appendMarkdownTextPart(parts, source.substring(cursor));
        return String.join("\n\n", parts).replaceAll("\\n{3,}", "\n\n").strip();
    }

    /**
     * 追加非空 Markdown 片段。
     *
     * @param parts 片段列表
     * @param value 原始片段
     */
    private void appendMarkdownTextPart(List<String> parts, String value) {
        String text = ContentPayloads.valueOrEmpty(value).strip();
        if (!text.isBlank()) {
            parts.add(text);
        }
    }

    /**
     * 渲染 HTML 块为 Markdown。
     *
     * @param tagName    标签名
     * @param openingTag 开始标签
     * @param element    完整元素
     * @return Markdown 文本
     */
    private String renderHtmlBlockToMarkdown(String tagName, String openingTag, String element) {
        String tag = ContentPayloads.valueOrEmpty(tagName).toLowerCase();
        String html = ContentPayloads.valueOrEmpty(element);
        String inner = htmlInnerContent(tag, openingTag, html);
        if ("h1".equals(tag) || "h2".equals(tag) || "h3".equals(tag)) {
            String text = htmlText(html).replaceAll("\\s+", " ").strip();
            if (text.isBlank()) {
                return "";
            }
            return "#".repeat("h1".equals(tag) ? 1 : "h2".equals(tag) ? 2 : 3) + " " + text;
        }
        if ("p".equals(tag) || "li".equals(tag)) {
            return renderInlineHtmlToMarkdown(inner).strip();
        }
        if ("blockquote".equals(tag)) {
            String rendered = htmlToMarkdown(inner);
            if (rendered.isBlank()) {
                rendered = htmlText(inner);
            }
            List<String> lines = new ArrayList<>();
            for (String line : rendered.split("\\R")) {
                if (!line.strip().isBlank()) {
                    lines.add("> " + line.strip());
                }
            }
            return String.join("\n", lines);
        }
        if ("ul".equals(tag) || "ol".equals(tag)) {
            List<String> lines = new ArrayList<>();
            List<HtmlTopLevelNode> items = directChildHtmlNodes(inner, "li");
            for (int i = 0; i < items.size(); i++) {
                HtmlTopLevelNode item = items.get(i);
                String itemText = renderInlineHtmlToMarkdown(htmlInnerContent("li", item.openingTag(), item.html())).strip();
                if (!itemText.isBlank()) {
                    String prefix = "ol".equals(tag) ? (i + 1) + ". " : "- ";
                    lines.add(prefix + itemText);
                }
            }
            return String.join("\n", lines);
        }
        if ("pre".equals(tag)) {
            String code = htmlTextPreserveLines(inner).strip();
            return code.isBlank() ? "" : "```\n" + code + "\n```";
        }
        if ("hr".equals(tag)) {
            return "---";
        }
        if ("table".equals(tag)) {
            return renderHtmlTableToMarkdown(html);
        }
        if ("img".equals(tag)) {
            return renderInlineHtmlToMarkdown(html).strip();
        }
        return htmlToMarkdown(inner);
    }

    /**
     * 渲染 HTML 行内内容为 Markdown。
     *
     * @param html HTML 片段
     * @return Markdown 行内文本
     */
    private String renderInlineHtmlToMarkdown(String html) {
        String source = ContentPayloads.valueOrEmpty(html);
        if (source.isBlank()) {
            return "";
        }
        StringBuilder result = new StringBuilder();
        Matcher matcher = HTML_OPEN_TAG_PATTERN.matcher(source);
        int cursor = 0;
        while (matcher.find(cursor)) {
            result.append(htmlTextPreserveLines(source.substring(cursor, matcher.start())));
            String tagName = matcher.group(1).toLowerCase();
            String openingTag = matcher.group();
            boolean selfClosing = openingTag.endsWith("/>") || List.of("br", "hr", "img", "input", "meta", "link").contains(tagName);
            String element = selfClosing ? openingTag : extractElementHtml(source, matcher.start(), tagName);
            int end = Math.min(source.length(), matcher.start() + Math.max(openingTag.length(), element.length()));
            result.append(renderInlineElementToMarkdown(tagName, openingTag, source.substring(matcher.start(), end)));
            cursor = Math.max(matcher.end(), end);
        }
        result.append(htmlTextPreserveLines(source.substring(cursor)));
        return result.toString().replaceAll("[ \\t\\x0B\\f\\r]+", " ");
    }

    /**
     * 渲染单个行内 HTML 元素。
     *
     * @param tagName    标签名
     * @param openingTag 开始标签
     * @param element    完整元素
     * @return Markdown 行内文本
     */
    private String renderInlineElementToMarkdown(String tagName, String openingTag, String element) {
        String tag = ContentPayloads.valueOrEmpty(tagName).toLowerCase();
        if ("br".equals(tag)) {
            return "\n";
        }
        if ("img".equals(tag)) {
            String src = htmlAttribute(openingTag, "src").strip();
            String alt = htmlAttribute(openingTag, "alt").strip();
            return src.isBlank() ? "" : "![" + alt + "](" + src + ")";
        }
        String inner = htmlInnerContent(tag, openingTag, element);
        String children = renderInlineHtmlToMarkdown(inner).strip();
        if (children.isBlank()) {
            return "";
        }
        if ("strong".equals(tag) || "b".equals(tag)) {
            return "**" + children + "**";
        }
        if ("em".equals(tag) || "i".equals(tag)) {
            return "*" + children + "*";
        }
        if ("code".equals(tag)) {
            return "`" + children + "`";
        }
        if ("a".equals(tag)) {
            String href = htmlAttribute(openingTag, "href").strip();
            return href.isBlank() ? children : "[" + children + "](" + href + ")";
        }
        return children;
    }

    /**
     * 渲染 HTML 表格为 Markdown 表格。
     *
     * @param html 表格 HTML
     * @return Markdown 表格
     */
    private String renderHtmlTableToMarkdown(String html) {
        List<HtmlTopLevelNode> rowNodes = htmlElementNodesByTag(html, "tr");
        List<List<String>> rows = new ArrayList<>();
        for (HtmlTopLevelNode rowNode : rowNodes) {
            List<String> cells = new ArrayList<>();
            for (HtmlTopLevelNode cell : directChildHtmlNodes(htmlInnerContent("tr", rowNode.openingTag(), rowNode.html()), "th", "td")) {
                cells.add(htmlText(cell.html()).replace("\n", " ").replaceAll("\\s+", " ").strip());
            }
            if (cells.stream().anyMatch(cell -> !cell.isBlank())) {
                rows.add(cells);
            }
        }
        if (rows.isEmpty()) {
            return "";
        }
        List<String> headerRow = rows.getFirst();
        List<List<String>> bodyRows = rows.size() <= 1 ? List.of() : rows.subList(1, rows.size());
        int colCount = headerRow.size();
        for (List<String> row : bodyRows) {
            colCount = Math.max(colCount, row.size());
        }
        if (colCount <= 0) {
            return "";
        }
        List<String> header = normalizeTableRow(headerRow, colCount);
        boolean hasHeader = header.stream().anyMatch(cell -> !cell.isBlank());
        if (!hasHeader) {
            header = fallbackTableHeaders(colCount);
        }
        List<String> markdownRows = new ArrayList<>();
        markdownRows.add("| " + String.join(" | ", header) + " |");
        markdownRows.add("| " + String.join(" | ", java.util.Collections.nCopies(colCount, "---")) + " |");
        for (List<String> row : bodyRows) {
            markdownRows.add("| " + String.join(" | ", normalizeTableRow(row, colCount)) + " |");
        }
        return String.join("\n", markdownRows);
    }

    /**
     * 归一化表格行长度。
     *
     * @param row      原始行
     * @param colCount 列数
     * @return 归一化行
     */
    private List<String> normalizeTableRow(List<String> row, int colCount) {
        List<String> result = new ArrayList<>();
        for (int i = 0; i < colCount; i++) {
            String value = i < row.size() ? row.get(i) : "";
            result.add(value.replace("\n", " ").strip());
        }
        return result;
    }

    /**
     * 返回兜底表头。
     *
     * @param colCount 列数
     * @return 表头列表
     */
    private List<String> fallbackTableHeaders(int colCount) {
        return switch (colCount) {
            case 1 -> List.of("维度");
            case 2 -> List.of("维度", "说明");
            case 3 -> List.of("产业链环节", "现有状态", "变化");
            case 4 -> List.of("维度", "现有状态", "变化", "影响");
            default -> {
                List<String> headers = new ArrayList<>();
                for (int i = 1; i <= Math.max(1, colCount); i++) {
                    headers.add("列 " + i);
                }
                yield headers;
            }
        };
    }

    /**
     * 读取指定标签的所有 HTML 元素。
     *
     * @param html    HTML 片段
     * @param tagName 标签名
     * @return 元素列表
     */
    private List<HtmlTopLevelNode> htmlElementNodesByTag(String html, String tagName) {
        String source = ContentPayloads.valueOrEmpty(html);
        String expected = ContentPayloads.valueOrEmpty(tagName).toLowerCase();
        List<HtmlTopLevelNode> nodes = new ArrayList<>();
        Matcher matcher = HTML_OPEN_TAG_PATTERN.matcher(source);
        while (matcher.find()) {
            String currentTag = matcher.group(1).toLowerCase();
            if (!expected.equals(currentTag)) {
                continue;
            }
            String openingTag = matcher.group();
            String element = extractElementHtml(source, matcher.start(), currentTag);
            int end = Math.min(source.length(), matcher.start() + Math.max(openingTag.length(), element.length()));
            nodes.add(new HtmlTopLevelNode(currentTag, matcher.start(), matcher.end(), end, openingTag, source.substring(matcher.start(), end)));
        }
        return nodes;
    }

    /**
     * 读取直接子级 HTML 元素。
     *
     * @param html     HTML 片段
     * @param tagNames 标签名
     * @return 直接子级元素列表
     */
    private List<HtmlTopLevelNode> directChildHtmlNodes(String html, String... tagNames) {
        String source = ContentPayloads.valueOrEmpty(html);
        List<String> expected = new ArrayList<>();
        for (String tagName : tagNames) {
            expected.add(ContentPayloads.valueOrEmpty(tagName).toLowerCase());
        }
        List<HtmlTopLevelNode> nodes = new ArrayList<>();
        Matcher matcher = HTML_OPEN_TAG_PATTERN.matcher(source);
        int cursor = 0;
        while (matcher.find(cursor)) {
            String tagName = matcher.group(1).toLowerCase();
            String openingTag = matcher.group();
            boolean selfClosing = openingTag.endsWith("/>") || List.of("br", "hr", "img", "input", "meta", "link").contains(tagName);
            String element = selfClosing ? openingTag : extractElementHtml(source, matcher.start(), tagName);
            int end = Math.min(source.length(), matcher.start() + Math.max(openingTag.length(), element.length()));
            if (expected.contains(tagName)) {
                nodes.add(new HtmlTopLevelNode(tagName, matcher.start(), matcher.end(), end, openingTag, source.substring(matcher.start(), end)));
            }
            cursor = Math.max(matcher.end(), end);
        }
        return nodes;
    }

    /**
     * 读取元素内部 HTML。
     *
     * @param tagName    标签名
     * @param openingTag 开始标签
     * @param element    完整元素
     * @return 内部 HTML
     */
    private String htmlInnerContent(String tagName, String openingTag, String element) {
        String html = ContentPayloads.valueOrEmpty(element);
        String opening = ContentPayloads.valueOrEmpty(openingTag);
        if (html.length() <= opening.length()) {
            return "";
        }
        Matcher closing = Pattern.compile("(?is)</" + Pattern.quote(tagName) + ">\\s*$").matcher(html);
        int end = closing.find() ? closing.start() : html.length();
        return html.substring(Math.min(opening.length(), html.length()), Math.max(Math.min(opening.length(), html.length()), end));
    }

    /**
     * 读取 HTML 开始标签属性。
     *
     * @param openingTag 开始标签
     * @param attrName   属性名
     * @return 属性值
     */
    private String htmlAttribute(String openingTag, String attrName) {
        String tag = ContentPayloads.valueOrEmpty(openingTag);
        String name = Pattern.quote(ContentPayloads.valueOrEmpty(attrName));
        Matcher quoted = Pattern.compile("(?is)\\b" + name + "\\s*=\\s*([\"'])(.*?)\\1").matcher(tag);
        if (quoted.find()) {
            return htmlTextPreserveLines(quoted.group(2));
        }
        Matcher unquoted = Pattern.compile("(?is)\\b" + name + "\\s*=\\s*([^\\s>]+)").matcher(tag);
        return unquoted.find() ? htmlTextPreserveLines(unquoted.group(1)) : "";
    }

    /**
     * 提取 HTML 文本并尽量保留换行。
     *
     * @param html HTML 或文本
     * @return 文本
     */
    private String htmlTextPreserveLines(String html) {
        String withoutTags = TAG_PATTERN.matcher(ContentPayloads.valueOrEmpty(html)).replaceAll("");
        return withoutTags.replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'");
    }

    /**
     * 提取 HTML 文本。
     *
     * @param html HTML 片段
     * @return 文本内容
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
     * 按字节上限截断摘要。
     *
     * @param text 原始文本
     * @return 安全摘要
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
     * HTML 转义。
     *
     * @param value 原始文本
     * @return 转义后的文本
     */
    private String escapeHtml(String value) {
        return ContentPayloads.valueOrEmpty(value)
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    /**
     * 克隆 JSON 数组，空值返回空数组。
     *
     * @param array 原数组
     * @return 克隆数组
     */
    private ArrayNode cloneArray(ArrayNode array) {
        ArrayNode result = arrayNode();
        if (array == null) {
            return result;
        }
        result.addAll(array);
        return result;
    }

    private ArrayNode hotspotItemsPayload(HotspotListVO payload) {
        return toArrayNode(payload == null ? List.of() : payload.getItems());
    }

    private HotspotListVO emptyHotspotList(int limit, int offset) {
        return HotspotListVO.builder()
                .ok(true)
                .items(List.of())
                .channels(List.of())
                .pagination(HotspotPaginationVO.builder()
                        .limit(limit)
                        .offset(offset)
                        .total(0)
                        .nextOffset(offset)
                        .hasMore(false)
                        .build())
                .build();
    }

    private ArrayNode articleRowsPayload(List<TbArticle> articles) {
        return toArrayNode(articleWorkspaceService.articleRowsByArticleIds(articleIds(articles)));
    }

    private List<Long> articleIds(List<TbArticle> articles) {
        if (articles == null || articles.isEmpty()) {
            return List.of();
        }
        return articles.stream()
                .map(TbArticle::getId)
                .filter(Objects::nonNull)
                .toList();
    }

    private ArrayNode hotspotChannelsPayload(HotspotListVO payload) {
        return toArrayNode(payload == null ? List.of() : payload.getChannels());
    }

    private ObjectNode hotspotPaginationPayload(HotspotListVO payload) {
        return toObjectNode(payload == null || payload.getPagination() == null ? objectNode() : payload.getPagination());
    }

    /**
     * 返回非空 JSON 数组。
     *
     * @param array 原数组
     * @return JSON 数组
     */
    private ArrayNode nullToArray(ArrayNode array) {
        return array == null ? arrayNode() : array;
    }

    private ArrayNode templateSnapshotArray(JsonNode node) {
        if (node == null || !node.isArray()) {
            return arrayNode();
        }
        return node.deepCopy();
    }

    private ObjectNode objectNode() {
        return OBJECT_MAPPER.createObjectNode();
    }

    private ArrayNode arrayNode() {
        return OBJECT_MAPPER.createArrayNode();
    }

    private JsonNode toJsonNode(Object value) {
        if (value == null) {
            return OBJECT_MAPPER.nullNode();
        }
        if (value instanceof JsonNode node) {
            return node;
        }
        return OBJECT_MAPPER.valueToTree(value);
    }

    private ObjectNode toObjectNode(Object value) {
        JsonNode node = toJsonNode(value);
        return node != null && node.isObject() ? (ObjectNode) node : objectNode();
    }

    private ArrayNode toArrayNode(Object value) {
        JsonNode node = toJsonNode(value);
        return node != null && node.isArray() ? (ArrayNode) node : arrayNode();
    }

    private ObjectNode parseObjectNode(String value) {
        try {
            JsonNode node = OBJECT_MAPPER.readTree(ContentPayloads.blankDefault(value, "{}"));
            return node != null && node.isObject() ? (ObjectNode) node : objectNode();
        } catch (Exception ignored) {
            return objectNode();
        }
    }

    private ArrayNode parseArrayNode(String value) {
        try {
            JsonNode node = OBJECT_MAPPER.readTree(ContentPayloads.blankDefault(value, "[]"));
            return node != null && node.isArray() ? (ArrayNode) node : arrayNode();
        } catch (Exception ignored) {
            return arrayNode();
        }
    }

    private String toJsonString(JsonNode node) {
        try {
            return OBJECT_MAPPER.writeValueAsString(node == null ? objectNode() : node);
        } catch (Exception ignored) {
            return "{}";
        }
    }

    private ObjectNode objectAt(ArrayNode array, int index) {
        JsonNode node = array == null || index < 0 || index >= array.size() ? null : array.get(index);
        return node != null && node.isObject() ? (ObjectNode) node : objectNode();
    }

    private ObjectNode objectField(JsonNode root, String key) {
        JsonNode node = root == null || root.isNull() ? null : root.get(key);
        return node != null && node.isObject() ? (ObjectNode) node : objectNode();
    }

    /**
     * 返回 trim 后文本。
     *
     * @param value 原始值
     * @return 文本
     */
    private String text(Object value) {
        if (value instanceof JsonNode node) {
            if (node.isNull() || node.isMissingNode()) {
                return "";
            }
            return (node.isValueNode() ? node.asText("") : node.toString()).trim();
        }
        return ContentPayloads.text(value);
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
            String text = text(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    /**
     * 将对象转为 Long。
     *
     * @param value 原始值
     * @return Long 值或空
     */
    private Long longValue(Object value) {
        try {
            String text = text(value);
            return text.isBlank() ? null : Long.parseLong(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * 将编辑保存表单转换为当前服务内部请求。
     *
     * @param form 编辑保存表单
     * @return 内部请求
     */
    EditorSaveRequest editorSaveRequest(ArticleEditorSaveForm form) {
        return baseEditorSaveRequest(form, false);
    }

    /**
     * 将草稿保存表单转换为当前服务内部请求。
     *
     * @param form 草稿保存表单
     * @return 内部请求
     */
    EditorSaveRequest draftSaveRequest(ArticleEditorSaveForm form) {
        return baseEditorSaveRequest(form, true);
    }

    /**
     * 将辅助编辑表单转换为当前服务内部请求。
     *
     * @param form 辅助编辑表单
     * @return 内部请求
     */
    AssistRequest assistRequest(ArticleAssistForm form) {
        if (form == null) {
            return AssistRequest.empty();
        }
        return new AssistRequest(
                form.getOperation(),
                form.getInstruction(),
                form.getSelectedText(),
                form.getMarkdownContent(),
                form.getContentFormat(),
                form.getContextBefore(),
                form.getContextAfter()
        );
    }

    /**
     * 转换编辑器响应。
     *
     * @param result 服务动作结果
     * @return typed 编辑器响应
     */
    ArticleEditorPayloadVO toEditorPayload(OperationResult result) {
        JsonNode root = actionPayload(result);
        return ArticleEditorPayloadVO.builder()
                .ok(booleanValue(root.get("ok")))
                .message(nodeText(root.get("message")))
                .session(field(root, "session"))
                .account(field(root, "account"))
                .accounts(nullableField(root, "accounts"))
                .article(field(root, "article"))
                .previewDoc(nodeText(root.get("previewDoc")))
                .systemTemplates(nullableField(root, "systemTemplates"))
                .learnedTemplates(nullableField(root, "learnedTemplates"))
                .versions(nullableField(root, "versions"))
                .articleTasks(nullableField(root, "articleTasks"))
                .hotspots(nullableField(root, "hotspots"))
                .hotspotChannels(nullableField(root, "hotspotChannels"))
                .hotspotPagination(nullableField(root, "hotspotPagination"))
                .themes(nullableField(root, "themes"))
                .styles(nullableField(root, "styles"))
                .draftQuota(nullableField(root, "draftQuota"))
                .prefillSourceType(nodeText(root.get("prefillSourceType")))
                .prefillHotspotId(nodeText(root.get("prefillHotspotId")))
                .prefillHotspot(nodeText(root.get("prefillHotspot")))
                .build();
    }

    /**
     * 转换预览响应。
     *
     * @param result 服务动作结果
     * @return typed 预览响应
     */
    ArticlePreviewVO toPreview(OperationResult result) {
        JsonNode root = actionPayload(result);
        return ArticlePreviewVO.builder()
                .ok(booleanValue(root.get("ok")))
                .message(nodeText(root.get("message")))
                .previewDoc(nodeText(root.get("previewDoc")))
                .summary(nodeText(root.get("summary")))
                .build();
    }

    /**
     * 转换辅助编辑响应。
     *
     * @param result 服务动作结果
     * @return typed 辅助编辑响应
     */
    ArticleAssistVO toAssist(OperationResult result) {
        JsonNode root = actionPayload(result);
        return ArticleAssistVO.builder()
                .ok(booleanValue(root.get("ok")))
                .generatedText(nodeText(root.get("generatedText")))
                .message(nodeText(root.get("message")))
                .build();
    }

    /**
     * 读取编辑动作提示文案。
     *
     * @param result 服务动作结果
     * @return 提示文案
     */
    String actionMessage(OperationResult result) {
        JsonNode root = actionPayload(result);
        return nodeText(root.get("message"));
    }

    private ArticleEditorResult<ArticleEditorPayloadVO> toEditorResult(OperationResult result) {
        return toTypedEditorResult(result, toEditorPayload(result));
    }

    private ArticleEditorResult<ArticlePreviewVO> toPreviewResult(OperationResult result) {
        return toTypedEditorResult(result, toPreview(result));
    }

    private ArticleEditorResult<ArticleAssistVO> toAssistResult(OperationResult result) {
        return toTypedEditorResult(result, toAssist(result));
    }

    private <T> ArticleEditorResult<T> toTypedEditorResult(OperationResult result, T payload) {
        Code code = result == null ? Code.PARAM_VERIFY_FAILED : result.code();
        return new ArticleEditorResult<>(
                code,
                payload,
                Code.SUCCESS.equals(code) ? actionMessage(result) : code.getMessage()
        );
    }

    private OperationResult withMessage(OperationResult result, String message) {
        if (result == null || !result.success()) {
            return result;
        }
        ObjectNode payload = result.payload() != null && result.payload().isObject()
                ? ((ObjectNode) result.payload()).deepCopy()
                : objectNode();
        payload.put("message", message);
        return operationResult(payload);
    }

    private EditorSaveRequest baseEditorSaveRequest(ArticleEditorSaveForm form, boolean includeDraftFields) {
        ArticleEditorSaveForm source = form == null ? new ArticleEditorSaveForm() : form;
        return new EditorSaveRequest(
                source.getTitle(),
                source.getSummary(),
                source.getContentFormat(),
                source.getThemeName(),
                source.getTemplateScope(),
                source.getTemplateKind(),
                source.getTemplateKey(),
                source.getTemplateLabel(),
                source.getMarkdownContent(),
                source.getHtmlContent(),
                includeDraftFields ? source.getSourceType() : null,
                includeDraftFields ? source.getTaskId() : null
        );
    }

    OperationResult operationResult(ObjectNode payload) {
        return operationResult((JsonNode) payload);
    }

    OperationResult operationResult(JsonNode payload) {
        return new OperationResult(Code.SUCCESS, camelize(payload == null ? objectNode() : payload));
    }

    private JsonNode actionPayload(OperationResult result) {
        return result == null ? OBJECT_MAPPER.createObjectNode() : result.payload();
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

    private JsonNode field(JsonNode root, String key) {
        JsonNode value = nullableField(root, key);
        return value == null ? OBJECT_MAPPER.createObjectNode() : value;
    }

    private JsonNode nullableField(JsonNode root, String key) {
        if (root == null || root.isNull()) {
            return null;
        }
        JsonNode value = root.get(key);
        return value == null || value.isNull() ? null : value;
    }

    private String nodeText(JsonNode node) {
        if (node == null || node.isNull()) {
            return "";
        }
        return node.isTextual() ? node.asText() : node.asText("");
    }

    private Boolean booleanValue(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isBoolean()) {
            return node.asBoolean();
        }
        String value = node.asText("").trim().toLowerCase();
        if (value.isBlank()) {
            return null;
        }
        return "1".equals(value) || "true".equals(value) || "yes".equals(value) || "on".equals(value);
    }

    /**
     * 格式化时间字段。
     *
     * @param value 时间值
     * @return 格式化后的时间
     */
    private String formatDateTime(LocalDateTime value) {
        return value == null ? "" : DATE_TIME_FORMATTER.format(value);
    }

    /**
     * 构造错误动作响应。
     *
     * @return 动作响应
     */
    private OperationResult failure(Code code) {
        Code resolved = code == null ? Code.PARAM_VERIFY_FAILED : code;
        ObjectNode payload = objectNode();
        payload.put("ok", false);
        payload.put("message", resolved.getMessage());

        return new OperationResult(resolved, payload);
    }

    private UserRefDTO requireUser(Long userId) {
        return userReferenceService.userRef(userId);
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
     * 文章编辑 typed 动作响应。
     *
     * @param code         业务错误码
     * @param payload      typed 业务响应
     * @param message      提示文案
     * @param <T>          VO 类型
     */
    public record ArticleEditorResult<T>(
            Code code,
            T payload,
            String message
    ) {
        public ArticleEditorResult {
            code = code == null ? Code.SUCCESS : code;
            message = ContentPayloads.valueOrEmpty(message);
        }

        public boolean success() {
            return Code.SUCCESS.equals(code);
        }
    }

    private ArrayNode templateOptionArray(Collection<TemplateOptionDTO> items) {
        ArrayNode result = arrayNode();
        if (items == null) {
            return result;
        }
        for (TemplateOptionDTO item : items) {
            if (item == null) {
                continue;
            }
            ObjectNode payload = objectNode();
            payload.put("name", ContentPayloads.valueOrEmpty(item.getName()));
            payload.put("label", ContentPayloads.valueOrEmpty(item.getLabel()));
            payload.put("value", ContentPayloads.valueOrEmpty(item.getValue()));
            payload.put("description", ContentPayloads.valueOrEmpty(item.getDescription()));
            payload.put("summary", ContentPayloads.valueOrEmpty(item.getSummary()));
            payload.set("colors", toJsonNode(item.getColors() == null ? Map.of() : item.getColors()));
            result.add(payload);
        }
        return result;
    }

    private ArrayNode styleArray(Collection<StyleLibraryItemDTO> items) {
        ArrayNode result = arrayNode();
        if (items == null) {
            return result;
        }
        for (StyleLibraryItemDTO item : items) {
            if (item == null) {
                continue;
            }
            ObjectNode payload = objectNode();
            payload.put("id", item.getId());
            payload.put("name", ContentPayloads.valueOrEmpty(item.getName()));
            payload.put("status", ContentPayloads.valueOrEmpty(item.getStatus()));
            payload.put("status_label", ContentPayloads.valueOrEmpty(item.getStatusLabel()));
            payload.put("source_type_label", ContentPayloads.valueOrEmpty(item.getSourceTypeLabel()));
            payload.put("theme_key", ContentPayloads.valueOrEmpty(item.getThemeKey()));
            payload.put("notes", ContentPayloads.valueOrEmpty(item.getNotes()));
            payload.put("source_value", ContentPayloads.valueOrEmpty(item.getSourceValue()));
            payload.put("updated_at", ContentPayloads.valueOrEmpty(item.getUpdatedAt()));
            payload.put("preview_kind", ContentPayloads.valueOrEmpty(item.getPreviewKind()));
            payload.put("preview_key", ContentPayloads.valueOrEmpty(item.getPreviewKey()));
            payload.put("description", ContentPayloads.valueOrEmpty(item.getDescription()));
            payload.put("template_type", ContentPayloads.valueOrEmpty(item.getTemplateType()));
            payload.set("manifest", objectNode());
            payload.put("source_type", ContentPayloads.valueOrEmpty(item.getSourceType()));
            result.add(payload);
        }
        return result;
    }

    /**
     * 编辑器保存 / 预览内部请求。
     */
    record EditorSaveRequest(
            String title,
            String summary,
            String contentFormat,
            String themeName,
            String templateScope,
            String templateKind,
            String templateKey,
            String templateLabel,
            String markdownContent,
            String htmlContent,
            String sourceType,
            Long taskId
    ) {
        static EditorSaveRequest empty() {
            return new EditorSaveRequest(null, null, null, null, null, null, null, null, null, null, null, null);
        }

        EditorSaveRequest withTitle(String nextTitle) {
            return new EditorSaveRequest(nextTitle, summary, contentFormat, themeName, templateScope, templateKind, templateKey, templateLabel, markdownContent, htmlContent, sourceType, taskId);
        }

        EditorSaveRequest withSummary(String nextSummary) {
            return new EditorSaveRequest(title, nextSummary, contentFormat, themeName, templateScope, templateKind, templateKey, templateLabel, markdownContent, htmlContent, sourceType, taskId);
        }

        EditorSaveRequest withMarkdownContent(String nextMarkdownContent) {
            return new EditorSaveRequest(title, summary, contentFormat, themeName, templateScope, templateKind, templateKey, templateLabel, nextMarkdownContent, htmlContent, sourceType, taskId);
        }

        EditorSaveRequest withHtmlContent(String nextHtmlContent) {
            return new EditorSaveRequest(title, summary, contentFormat, themeName, templateScope, templateKind, templateKey, templateLabel, markdownContent, nextHtmlContent, sourceType, taskId);
        }
    }

    /**
     * 编辑器 AI 辅助内部请求。
     */
    record AssistRequest(
            String operation,
            String instruction,
            String selectedText,
            String markdownContent,
            String contentFormat,
            String contextBefore,
            String contextAfter
    ) {
        static AssistRequest empty() {
            return new AssistRequest(null, null, null, null, null, null, null);
        }
    }

    /**
     * 归一化正文内容。
     *
     * @param contentFormat  正文格式
     * @param safeTitle      文章标题
     * @param markdownContent Markdown 正文
     * @param htmlContent    HTML 正文
     * @param versionContent 版本快照正文
     */
    private record ContentBundle(String contentFormat, String safeTitle, String markdownContent, String htmlContent, String versionContent) {
    }

    /**
     * 标题正文拆分结果。
     *
     * @param title 标题
     * @param body  正文
     */
    private record TitleBody(String title, String body) {
    }

    /**
     * HTML 顶层节点信息。
     *
     * @param tagName    标签名
     * @param start      起始位置
     * @param openingEnd 开始标签结束位置
     * @param end        节点结束位置
     * @param openingTag 开始标签
     * @param html       节点 HTML
     */
    private record HtmlTopLevelNode(String tagName, int start, int openingEnd, int end, String openingTag, String html) {
    }

    /**
     * 工作区文章校验结果。
     *
     * @param article    文章实体
     * @param code       校验结果错误码
     */
    private record WorkspaceArticleResult(TbArticle article, Code code) {
    }
}
