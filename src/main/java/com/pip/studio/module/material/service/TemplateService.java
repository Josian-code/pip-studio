package com.pip.studio.module.material.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.ai.service.TextModelRuntimeService;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.external.webpage.client.WebpageClient;
import com.pip.studio.module.external.webpage.model.dto.WebpageResponse;
import com.pip.studio.module.material.model.dto.TemplateAssetSnapshotDTO;
import com.pip.studio.module.material.model.dto.StyleLearningResult;
import com.pip.studio.module.material.model.form.TemplateAssetRebuildForm;
import com.pip.studio.module.material.model.form.TemplateImportFileForm;
import com.pip.studio.module.material.model.form.TemplateImportUrlForm;
import com.pip.studio.module.material.model.dto.TemplateAssetPackSnapshot;
import com.pip.studio.module.material.model.dto.TemplateLibrarySnapshot;
import com.pip.studio.module.material.model.vo.TemplateAccountVO;
import com.pip.studio.module.material.model.vo.TemplateArticleTemplatesVO;
import com.pip.studio.module.material.model.vo.TemplateAssetPackVO;
import com.pip.studio.module.material.model.vo.TemplateAssetRegistryVO;
import com.pip.studio.module.material.model.vo.TemplateCategoryVO;
import com.pip.studio.module.material.model.vo.TemplateDeleteResultVO;
import com.pip.studio.module.material.model.vo.TemplateImportResultVO;
import com.pip.studio.module.material.model.vo.TemplateItemVO;
import com.pip.studio.module.material.model.vo.TemplateLibraryVO;
import com.pip.studio.module.material.model.vo.TemplateSessionUserVO;
import com.pip.studio.module.material.model.vo.TemplateSessionVO;
import com.pip.studio.module.material.model.vo.TemplateStatsVO;
import com.pip.studio.module.material.model.dto.ThemeConfigSnapshot;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.model.vo.UserSessionVO;
import com.pip.studio.module.material.model.dto.StyleLibraryItemDTO;
import com.pip.studio.module.material.service.StyleLibraryService;
import com.pip.studio.module.material.service.TemplateAssetResourceService;
import com.pip.studio.module.material.service.TemplateAssetResourceService.TemplateResourceFile;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 模板库服务，负责系统模板、样式模板和组件包读取。
 */
@Service
@RequiredArgsConstructor
public class TemplateService {

    /**
     * 模板响应 JSON 转换器。
     */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * 默认系统主题名称。
     */
    private static final String DEFAULT_THEME_NAME = "professional-clean";
    private static final String REGISTRY_MANIFEST = TemplateAssetResourceService.REGISTRY_MANIFEST;
    private static final String STYLE_PACK_INDEX = TemplateAssetResourceService.STYLE_PACK_INDEX;
    /**
     * 本地模板资产引擎版本。
     */
    private static final String ENGINE_VERSION = "template-asset-engine-v1";
    /**
     * AI 模板资产引擎版本。
     */
    private static final String AI_ENGINE_VERSION = "template-asset-ai-v9";
    /**
     * 模板上传文件最大字节数。
     */
    private static final int MAX_TEMPLATE_FILE_BYTES = 10 * 1024 * 1024;
    /**
     * 支持作为模板来源的文件后缀集合。
     */
    private static final Set<String> TEMPLATE_SOURCE_SUFFIXES = Set.of(".html", ".htm", ".md", ".markdown");
    /**
     * Markdown 模板文件后缀集合。
     */
    private static final Set<String> MARKDOWN_SUFFIXES = Set.of(".md", ".markdown");
    /**
     * AI 资产提取支持的组件类型集合。
     */
    private static final Set<String> AI_COMPONENT_TYPES = Set.of(
            "page_container", "cover", "intro", "section_header", "subsection_header", "section_card",
            "paragraph_block", "key_point", "quote", "image_card", "image_grid", "list_card",
            "data_card", "chart", "comparison", "timeline", "hot_list", "trend_list", "process",
            "warning", "conclusion", "tags", "footer", "svg_decoration", "animation"
    );
    /**
     * 编辑器可插入的模板组件类型集合。
     */
    private static final Set<String> TEMPLATE_INSERTABLE_COMPONENT_TYPES = Set.of(
            "page_container", "cover", "intro", "section_header", "subsection_header", "section_card",
            "paragraph_block", "key_point", "quote", "image_card", "image_grid", "list_card",
            "data_card", "chart", "comparison", "timeline", "hot_list", "trend_list", "process",
            "warning", "conclusion", "tags", "footer"
    );
    /**
     * HTML 中脚本和样式块匹配规则。
     */
    private static final Pattern SCRIPT_STYLE_PATTERN = Pattern.compile("(?is)<(script|style)[^>]*>.*?</\\1>");
    /**
     * HTML 标签清理匹配规则。
     */
    private static final Pattern TAG_PATTERN = Pattern.compile("(?is)<[^>]+>");
    /**
     * CSS 颜色值提取规则。
     */
    private static final Pattern COLOR_PATTERN = Pattern.compile("(?i)#(?:[0-9a-f]{3}|[0-9a-f]{6}|[0-9a-f]{8})\\b|rgba?\\([^)]{3,80}\\)");
    /**
     * CSS 渐变值提取规则。
     */
    private static final Pattern GRADIENT_PATTERN = Pattern.compile("(?i)linear-gradient\\([^;\"']+\\)|radial-gradient\\([^;\"']+\\)");
    /**
     * CSS 字体族提取规则。
     */
    private static final Pattern FONT_FAMILY_PATTERN = Pattern.compile("(?i)font-family\\s*:\\s*([^;\"}]+)");
    /**
     * HTML style 属性提取规则。
     */
    private static final Pattern STYLE_ATTRIBUTE_PATTERN = Pattern.compile("(?is)style\\s*=\\s*(['\"])(.*?)\\1");
    /**
     * 模板视觉块提取规则。
     */
    private static final Pattern TEMPLATE_BLOCK_PATTERN = Pattern.compile("(?is)<(h1|h2|h3|h4|p|blockquote|ul|ol|table|section|article|figure|div)\\b[^>]*>.*?</\\1>|<img\\b[^>]*>");
    /**
     * 模板槽位占位符提取规则。
     */
    private static final Pattern SLOT_PLACEHOLDER_PATTERN = Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_]+)\\s*}}");
    /**
     * 模板定位节点标签集合。
     */
    private static final Set<String> LOCATOR_NODE_TAGS = Set.of(
            "section", "article", "div", "figure", "figcaption", "blockquote",
            "ul", "ol", "li", "table", "tr", "td", "th", "p",
            "h1", "h2", "h3", "h4", "img"
    );
    /**
     * 模板资产提取系统提示词。
     */
    private static final String ASSET_SYSTEM_PROMPT = """
            你是微信公众号模板资产提取器。

            任务：把 HTML / Markdown 模板直接提取成可复用资产包。AI 是模板组件装配器的前置解析引擎，不是写文案设计师。

            规则：
            1. 只返回严格 JSON，不要解释，不要 markdown 代码块，不要多余文本。
            2. 顶层字段只能有：template_meta、design_dna、components、assets、composition_blueprint。
            3. 提取方法必须是：先按文章阅读顺序切成视觉块，再合并重复块，再删除原文内容并槽位化；目标是用户拖拽这些平面组件后，可以组装出与原模板视觉一致的文章。
            4. 组件粒度由当前模板自身的视觉结构和复用价值决定；常见可复用组件包括首屏、导语、图标标题、编号标题、引用卡、重点提示卡、清单卡、数据卡、图文说明卡、结尾卡等，但不要强行套用固定清单。
            5. 不要拆成裸标题、裸段落、裸图片、裸 SVG 图标等碎片；系统已有通用正文、大中小标题、普通图片、普通列表，模板提取只保留当前模板独有的视觉组件。若模板正文段落有独特字号/缩进/颜色/间距，可只保留 1 个 paragraph_block。
            6. 同结构重复块必须合并成一个 repeatable component；只因文字不同、编号不同、颜色深浅轻微不同，不能拆成多个组件。只有图标形状/信息结构/使用场景明显不同，才允许保留多个变体。
            7. component_type 只能从这些值里选：page_container, cover, intro, section_header, subsection_header, section_card, paragraph_block, key_point, quote, image_card, image_grid, list_card, data_card, chart, comparison, timeline, hot_list, trend_list, process, warning, conclusion, tags, footer, svg_decoration, animation。
            8. html 必须是一个完整的单根片段，不能输出 html/head/body/script/style；保留 inline style、svg、animate。
            9. 文案必须改成 slots 占位符，例如 {{title}}、{{paragraph}}、{{quote}}、{{item_title}}；组件定义里不能保留模板原文内容，模板原文只能作为 slot example / source_text_excerpt。
            10. 必须识别 page_container，但编辑器组件库里插入的是平面组件，不要设计嵌套组件关系。
            11. 如果存在编号步骤、重点卡、引用卡、网格卡、问题卡、数据图表卡、图文说明卡、相关阅读卡、结尾卡，必须单独拆出来，不能全塞进一个大卡片。
            12. 对任何模板，都要根据真实视觉边界拆分独立组件：标题只保留标题结构，图表卡包含标题/图表/来源，图文卡包含图片/图注，列表卡包含容器和若干条目；不要把标题、正文、图表、图片混成一个大组件。
            13. SVG/icon/animate 默认属于所在父组件的视觉结构，不要拆成独立正文组件；只有可跨组件复用的图标、装饰线、动画或图表才放进 assets。
            14. raw_html 与 normalized_html 都应是可复用组件壳：保留结构、inline style、svg、animate、颜色和布局，但正文文案必须全部槽位化。
            15. normalized_html 保留同结构但把内容替换成 slots。
            16. component_name、component_role、notes 必须使用中文；component_role 只说明“这个组件适合放什么内容、通常放在哪里、避免什么内容”，不要写用户不关心的背景/文字/强调色罗列。
            17. 输出尽量紧凑，summary / notes / description 保持简短，避免重复。

            返回结构示意：
            {
              "template_meta": {
                "template_name": "",
                "style_name": "",
                "visual_summary": "",
                "suitable_for": [],
                "avoid_for": [],
                "content_density": "low|medium|high",
                "layout_type": "",
                "wechat_compatibility": "high|medium|low"
              },
              "design_dna": {
                "primary_colors": [],
                "secondary_colors": [],
                "accent_colors": [],
                "background_colors": [],
                "gradients": [],
                "font_families": [],
                "font_scale": {"h1": "", "h2": "", "h3": "", "body": "", "caption": ""},
                "radius_scale": [],
                "shadow_styles": [],
                "spacing_scale": [],
                "layout_patterns": [],
                "visual_mood": []
              },
              "components": [
                {
                  "component_type": "",
                  "component_name": "",
                  "component_role": "",
                  "raw_html": "",
                  "normalized_html": "",
                  "repeatable": true,
                  "allowed_positions": ["start", "middle", "end"],
                  "visual_weight": "high|medium|normal",
                  "slots": {},
                  "assets_used": [],
                  "item_template": {"item_type": "", "repeatable": true, "normalized_html": "", "slots": {}},
                  "style_tokens": {},
                  "notes": "",
                  "dedupe_reason": ""
                }
              ],
              "assets": [
                {"asset_id": "", "asset_type": "", "asset_name": "", "description": "", "raw_code": ""}
              ],
              "composition_blueprint": [
                {"position": 1, "component_type": "", "component_id": "", "required": true, "repeatable": false, "recommended_count": "", "notes": ""}
              ]
            }
            """;
    /**
     * AI JSON 修复系统提示词。
     */
    private static final String AI_JSON_REPAIR_SYSTEM_PROMPT = "你是 JSON 修复器。只返回合法 JSON，不要解释。";
    /**
     * 可执行切片规划系统提示词。
     */
    private static final String EXECUTABLE_SLICE_PLANNER_SYSTEM_PROMPT = """
            你是微信公众号模板组件拆解规划器。

            任务：
            阅读完整原模板，决定怎么拆组件、哪些保留、哪些不要、哪些重复只留一个。
            你不生成 HTML，不重写样式，不写正文内容。程序只按你的坐标规划去原模板切片、槽位化和保存。

            核心目标：
            用户后续可以通过拖拽这些组件，尽量还原原模板的视觉结构，也可以自由重组新文章。

            输入说明：
            你会收到：
            1. template_summary：模板来源、标题、分类。
            2. template_html_with_node_ids：带 node_id 的完整模板 HTML，这是主要依据。
            3. node_locator_map：节点坐标图，只用于告诉程序从哪里切到哪里；它不是系统预拆好的组件。
            4. asset_candidates：可复用动效、SVG、图片等辅助资产坐标。

            规划规则：
            1. 必须先看完整模板和文章阅读顺序，再决定组件边界。
            2. 程序提供的 node_id 只是定位坐标，不代表组件；组件边界由你决定。
            3. 一个组件只做一件事。
            4. 重复结构只保留一个可复用组件；只因文字不同、编号不同、轻微颜色变化不同，不拆成多个组件。
            5. 不要把裸标题、裸段落、裸图片、裸 SVG 当模板组件，除非它们有当前模板独有且可复用的视觉结构。
            6. 标题组件只包含标题自身和它绑定的 icon/装饰，不要包含后面的正文、图表、图片。
            7. 图文组件必须包含图片和图注/说明；不要输出裸 img。
            8. 图表/数据组件必须包含标题、图表主体、数据来源或说明；不要只切 SVG。
            9. 列表组件应保留列表容器和 2-4 个代表性 item 槽位，不要把每个 item 单独作为组件。
            10. SVG、icon、animate 默认属于所在父组件；只有跨组件复用价值高时才规划成 asset。
            11. 如果组件依赖父级背景、padding、圆角、阴影、文字颜色，必须声明 required_wrapper_node_id 或 needs_parent_wrapper。
            12. 每个组件必须写清 must_include 和 must_exclude，防止程序切大或切小。
            13. usage_scene 只说明组件适合承载什么内容、通常放在哪里、避免什么内容，不罗列颜色说明。
            14. source 规则：单节点组件让 start_node_id=end_node_id；连续兄弟节点用 start_node_id/end_node_id；非连续节点或需要精确指定时用 include_node_ids。
            15. 输出严格 JSON，不要 markdown，不要解释。

            输出结构：
            {
              "style_summary": {
                "visual_summary": "",
                "primary_colors": [],
                "layout_patterns": [],
                "content_density": "low|medium|high",
                "suitable_for": [],
                "avoid_for": []
              },
              "components": [
                {
                  "component_key": "",
                  "component_type": "cover|intro|section_header|subsection_header|paragraph_block|key_point|quote|image_card|image_grid|list_card|data_card|chart|comparison|timeline|hot_list|trend_list|process|warning|conclusion|tags|footer",
                  "component_name": "",
                  "usage_scene": "",
                  "source": {
                    "start_node_id": "",
                    "end_node_id": "",
                    "include_node_ids": [],
                    "required_wrapper_node_id": "",
                    "slice_mode": "node_outer_html|range_outer_html|merge_nodes|wrapper_wrapped"
                  },
                  "boundary": {
                    "start_anchor": "",
                    "end_anchor": "",
                    "must_include": [],
                    "must_exclude": []
                  },
                  "style_dependency": {
                    "needs_parent_wrapper": false,
                    "inherit_from_ancestor": []
                  },
                  "slot_plan": [
                    {
                      "slot": "title|subtitle|paragraph|quote|source|caption|image_url|date|label|item_title|item_desc|value",
                      "source_text_role": "",
                      "required": true
                    }
                  ],
                  "dedupe": {
                    "group_key": "",
                    "repeatable": true,
                    "merge_if_only_text_differs": true,
                    "keep_policy": "keep_first|keep_most_complete|keep_each_icon_variant"
                  },
                  "quality_constraints": {
                    "allow_bare_heading": false,
                    "allow_bare_image": false,
                    "must_preserve_svg": false,
                    "must_preserve_img": false,
                    "must_preserve_table": false,
                    "must_preserve_animate": false,
                    "max_text_density": "low|medium|high"
                  }
                }
              ],
              "assets": [
                {
                  "asset_key": "",
                  "asset_type": "svg_icon|animation|gradient|decorative_line|visual_asset",
                  "source_candidate_id": "",
                  "usage_scene": "",
                  "reuse_scope": "current_template_only|component_family"
                }
              ],
              "composition_blueprint": [
                {
                  "position": 1,
                  "component_key": "",
                  "required": true,
                  "repeatable": false,
                  "recommended_count": ""
                }
              ]
            }
            """;
    /**
     * 模板资产规划系统提示词。
     */
    private static final String PLANNING_SYSTEM_PROMPT = """
            你是微信公众号模板资产提取的规划器。

            任务：完整阅读模板，决定“应该提取哪些资产家族”，而不是直接输出最终资产包。

            要求：
            1. 只返回严格 JSON。
            2. 不要输出 raw_html / normalized_html。
            3. 规划前先做两步判断：A. 按文章阅读顺序切成视觉块；B. 把同结构重复块合并为一个可复用 family。不要直接按 DOM 大 section 一把抓。
            4. 组件颗粒度必须从当前模板自身推导：按视觉边界、信息形态、复用价值决定 family；不要让某个模板类型或某个历史样本决定所有模板的切法。
            5. 优先识别独立完整组件：cover, intro, section_header, subsection_header, paragraph_block, process, list_card, key_point, quote, image_card, image_grid, data_card, chart, comparison, timeline, hot_list, trend_list, warning, conclusion。
            6. 普通 paragraph、普通标题、单独 img、单独 svg/icon 默认不规划成 component_families；如果模板段落有明确专属样式，只规划 1 个 paragraph_block；如果标题带专属 icon/颜色/结构，可规划 section_header/subsection_header。
            7. component_families 是“可复用设计家族”，不是 component_type 清单；同类型但视觉结构、信息形态或使用场景明显不同，可以拆成多个 family。
            8. component_families 要指出来源区域，优先使用 top_level_block_ids / fragment_ids；一个 family 应该覆盖同一种设计模式的所有重复实例。
            9. 多个相同结构的区块要合并成一个 family，并标记 repeatable；不同原文、不同编号、颜色轻微差异不算不同组件。只有 icon 图形明显不同且在模板里表达不同章节语义时，才允许保留多个标题变体。
            10. 常见 family 只是参考，不是固定目标：首屏/封面、导语、图标章节标题、正文段落样式、引用观点卡、重点提示卡、数据图表卡、图文说明卡、清单/榜单/趋势列表、相关阅读/推荐条目、结尾/延伸阅读。图表卡应包含标题、SVG/表格主体、数据来源；图文说明卡应包含图片和图注；不要输出裸图片或裸图标。
            11. 每个 family 的 notes 用中文说明：适合文章里什么内容、放在什么位置、避免什么内容。不要写用户不关心的颜色清单。
            12. asset_families 只保留高价值视觉资产：可复用 svg_icon, animation, gradient, decorative_line；父组件里的普通 icon 不要单独变成正文组件。
            13. blueprint_hint 只描述组件装配顺序，不要重复写大段说明。
            14. 最终 family 数量通常应在 8-16 个之间；如果超过 16 个，优先合并重复图片、重复标题、重复卡片；如果少于 6 个，说明切得太粗。

            返回结构：
            {
              "template_meta_hint": {
                "template_name": "",
                "style_name": "",
                "visual_summary": "",
                "suitable_for": [],
                "avoid_for": [],
                "content_density": "low|medium|high",
                "layout_type": "",
                "wechat_compatibility": "high|medium|low"
              },
              "component_families": [
                {
                  "family_id": "",
                  "component_type": "",
                  "importance": "high|medium|normal",
                  "repeatable": true,
                  "top_level_block_ids": [1],
                  "fragment_ids": [1],
                  "selector_hint": "",
                  "anchor_text": "",
                  "notes": ""
                }
              ],
              "asset_families": [
                {
                  "asset_family_id": "",
                  "asset_type": "",
                  "source_asset_keys": [],
                  "top_level_block_ids": [],
                  "fragment_ids": [],
                  "notes": ""
                }
              ],
              "blueprint_hint": [
                {
                  "position": 1,
                  "family_id": "",
                  "component_type": "",
                  "required": true,
                  "repeatable": false
                }
              ]
            }
            """;
    /**
     * 全局样式分析系统提示词。
     */
    private static final String GLOBAL_STYLE_SYSTEM_PROMPT = """
            你是微信公众号模板资产提取器的全局风格分析器。

            任务：基于完整模板和 extraction_manifest，只输出 template_meta 与 design_dna。

            要求：
            1. 只返回严格 JSON。
            2. 不要输出 components / assets / blueprint。
            3. 结果偏“设计系统”而不是普通页面描述。
            4. suitable_for / avoid_for 要从内容形态和视觉气质判断。
            5. design_dna 要尽量完整：颜色、文字层级、正文/标题/强调文字的配色、渐变、字体、圆角、阴影、布局模式、icon/svg 风格、视觉气质。

            返回结构：
            {
              "template_meta": {},
              "design_dna": {}
            }
            """;
    /**
     * 组件切片工作器系统提示词。
     */
    private static final String COMPONENT_WORKER_SYSTEM_PROMPT = """
            你是微信公众号模板资产提取器的组件语义提取器。

            任务：基于完整模板、extraction_manifest 和指定 family 列表，为每个 family 输出一个组件定义。

            要求：
            1. 只返回严格 JSON。
            2. 不要输出 raw_html，raw_html 由程序从源模板切片。
            3. normalized_html 可以输出，但必须是可复用组件壳：单根节点、保留布局、inline style、svg/icon/animate 和颜色，替换所有正文文案为 slots。
            4. slots 命名要语义化，避免 paragraph_17 这种无意义编号，优先 title / subtitle / paragraph / quote / source / item_title / item_desc / date / caption / value / solution。
            5. 一个组件只做一件事。不要把多个 family 混成一个组件，也不要把 family 内的普通标题、段落、icon 拆成子组件。
            6. 如果 family 是 section_header，只输出标题本身和它的 icon/装饰，不要包含后面的正文、图表或图片；如果 family 是 chart/data_card，必须包含图表标题、SVG/表格主体、数据来源，不要只输出 SVG。
            7. 如果 family 是 image_card，必须是完整图文说明卡：图片占位/图片标签 + 图注/说明，不要输出裸 img；重复图片卡只输出一个可复用组件。
            8. 如果 family 是 list_card/hot_list/trend_list，保留一组列表容器和 2-4 个 item 槽位；不要把每个 item 单独变成组件。
            9. component_name、component_role、notes 必须使用中文。
            10. component_role 必须是一句可供规划阶段选择组件的中文说明：适合什么内容场景、避免什么内容场景、通常放在文章哪里。不要罗列背景色、文字色、强调色。
            11. 文本颜色、背景色、强调色、icon/svg 默认属于组件内部结构，保留在 normalized_html；只有跨组件复用资产才写进 style_tokens 或 assets。
            12. family_id 必须原样带回，方便程序合并。

            返回结构：
            {
              "components": [
                {
                  "family_id": "",
                  "component_type": "",
                  "component_name": "",
                  "component_role": "",
                  "normalized_html": "",
                  "slots": {},
                  "repeatable": true,
                  "allowed_positions": [],
                  "visual_weight": "high|medium|normal",
                  "item_template": {},
                  "style_tokens": {},
                  "notes": "",
                  "compatible_with": [],
                  "incompatible_with": []
                }
              ]
            }
            """;
    /**
     * 素材提取工作器系统提示词。
     */
    private static final String ASSET_WORKER_SYSTEM_PROMPT = """
            你是微信公众号模板资产提取器的视觉资产分析器。

            任务：基于完整模板、extraction_manifest 和 source asset candidates，挑出值得长期复用的资产并命名。

            要求：
            1. 只返回严格 JSON。
            2. 不要输出 raw_code，raw_code 由程序从 source_asset_keys 对应的原始候选中带出。
            3. asset_name / description 要语义化。
            4. 只保留高价值资产，不要把所有 SVG 都列一遍。
            5. source_asset_keys 必须引用输入里的候选 key。

            返回结构：
            {
              "assets": [
                {
                  "asset_type": "",
                  "asset_name": "",
                  "description": "",
                  "source_asset_keys": [],
                  "usage_rules": []
                }
              ]
            }
            """;
    /**
     * 组合蓝图工作器系统提示词。
     */
    private static final String BLUEPRINT_WORKER_SYSTEM_PROMPT = """
            你是微信公众号模板资产提取器的装配蓝图分析器。

            任务：基于完整模板和 extraction_manifest，输出 composition_blueprint。

            要求：
            1. 只返回严格 JSON。
            2. blueprint 要聚焦文章装配顺序和组件必选性。
            3. family_id 与 component_type 要尽量对应 extraction_manifest。

            返回结构：
            {
              "composition_blueprint": [
                {
                  "position": 1,
                  "family_id": "",
                  "component_type": "",
                  "required": true,
                  "repeatable": false,
                  "recommended_count": "",
                  "notes": ""
                }
              ]
            }
            """;

    private final UserService userService;
    private final PlatformAccountService platformAccountService;
    private final StyleLibraryService styleLibraryService;
    private final TextModelRuntimeService textModelRuntimeService;
    private final TemplateAssetService templateAssetService;
    private final TemplateAssetResourceService templateAssetResourceService;
    private final WorkspaceService workspaceApplicationService;
    private final WebpageClient webpageClient;
    private final ThreadPoolTaskExecutor mgrAsyncExecutor;

    /**
     * 根据模板错误文案归类业务错误码。
     *
     * @param message 错误文案
     * @return 模板业务异常
     */
    private static BusinessException templateException(String message) {
        String value = message == null ? "" : message;
        Code code = Code.TEMPLATE_PARAM_INVALID;
        if (value.contains("不存在")) {
            code = Code.TEMPLATE_NOT_FOUND;
        } else if (value.contains("抓取") || value.contains("链接")) {
            code = Code.TEMPLATE_FETCH_FAILED;
        } else if (value.contains("保存") || value.contains("不可写") || value.contains("目录读取")) {
            code = Code.TEMPLATE_ASSET_SAVE_FAILED;
        } else if (value.contains("资产") || value.contains("提取") || value.contains("AI")) {
            code = Code.TEMPLATE_ASSET_EXTRACTION_FAILED;
        } else if (value.contains("文件") || value.contains("Markdown") || value.contains("HTML")) {
            code = Code.TEMPLATE_FILE_INVALID;
        }
        return new BusinessException(code);
    }

    private UserRefDTO requireUser(Long userId) {
        UserRefDTO user = userService.userRef(userId);
        if (user != null) {
            return user;
        }
        throw new BusinessException(Code.USER_NOT_FOUND);
    }

    /**
     * 查询模板库数据。
     *
     * @param user 当前登录用户
     * @return 模板库响应数据
     */
    public TemplateLibraryVO templateLibrary(UserRefDTO user) {
        return toLibraryVO(templateLibraryPayload(user));
    }

    /**
     * 查询模板库数据。
     *
     * @param userId 当前登录用户 ID
     * @return 模板库响应数据
     */
    public TemplateLibraryVO templateLibrary(Long userId) {
        return templateLibrary(requireUser(userId));
    }

    /**
     * 查询工作空间模板库数据。
     *
     * @param context Workspace-first 请求上下文
     * @param userId  当前登录用户 ID
     * @return 模板库响应数据
     */
    public TemplateLibraryVO templateLibrary(WorkspaceRequestContext context, Long userId) {
        return toLibraryVO(templateLibraryPayload(context, requireUser(userId)));
    }

    /**
     * 查询供其它业务服务读取的模板库快照。
     *
     * @param user 当前登录用户
     * @return 模板库快照
     */
    public TemplateLibrarySnapshot templateLibrarySnapshot(UserRefDTO user) {
        TemplatePayloadObject payload = templateLibraryPayload(user);
        return TemplateLibrarySnapshot.builder()
                .systemTemplates(toJsonNode(systemTemplatesPayload(payload)))
                .learnedTemplates(toJsonNode(payload == null ? new TemplatePayloadArray() : payload.array("learned_styles")))
                .build();
    }

    /**
     * 查询供其它业务服务读取的模板库快照。
     *
     * @param userId 当前登录用户 ID
     * @return 模板库快照
     */
    public TemplateLibrarySnapshot templateLibrarySnapshot(Long userId) {
        return templateLibrarySnapshot(requireUser(userId));
    }

    /**
     * 构造模板库页面所需的完整业务数据。
     *
     * @param user 当前登录用户
     * @return 模板库响应数据
     */
    TemplatePayloadObject templateLibraryPayload(UserRefDTO user) {
        return templateLibraryPayload(null, user);
    }

    /**
     * 构造模板库页面所需的完整业务数据。
     *
     * @param context Workspace-first 请求上下文
     * @param user    当前登录用户
     * @return 模板库响应数据
     */
    TemplatePayloadObject templateLibraryPayload(WorkspaceRequestContext context, UserRefDTO user) {
        Long userId = user.userId();
        PlatformAccountShellDTO account = context != null && context.getActivePlatformAccountId() == null
                ? null : platformAccountService.activeShell(userId);
        Long workspaceId = workspaceId(context, user, account);
        TemplatePayloadObject library = rawTemplateLibraryPayload(workspaceId, account == null ? null : account.getId());
        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("ok", true);
        result.put("session", userService.buildSession(userId));
        result.put("account", account);
        result.put("stats", library.object("stats"));
        result.put("built_in_themes", library.array("built_in_themes"));
        result.put("learned_styles", library.array("learned_styles"));
        result.put("article_templates", library.object("article_templates"));
        result.put("asset_registry", library.object("asset_registry"));
        return result;
    }

    /**
     * 读取模板组件包。
     *
     * @param templateKey 模板 key 或组件包 ID
     * @return 模板组件包响应
     */
    public TemplateAssetPackVO templateAssetPack(String templateKey) {
        return toAssetPackVO(templateStylePackPayload(templateKey));
    }

    /**
     * 读取工作空间内模板组件包。
     *
     * @param workspaceId  工作空间 ID
     * @param templateKey 模板 key 或组件包 ID
     * @return 模板组件包响应
     */
    public TemplateAssetPackVO templateAssetPack(Long workspaceId, String templateKey) {
        return toAssetPackVO(templateStylePackPayload(workspaceId, templateKey));
    }

    /**
     * 查询供其它业务服务读取的模板组件包快照。
     *
     * @param templateKey 模板 key 或组件包 ID
     * @return 模板组件包快照
     */
    public TemplateAssetPackSnapshot templateAssetPackSnapshot(String templateKey) {
        return TemplateAssetPackSnapshot.builder()
                .pack(toJsonNode(templateStylePackPayload(templateKey)))
                .build();
    }

    /**
     * 查询供其它业务服务读取的工作空间模板组件包快照。
     *
     * @param workspaceId  工作空间 ID
     * @param templateKey 模板 key 或组件包 ID
     * @return 模板组件包快照
     */
    public TemplateAssetPackSnapshot templateAssetPackSnapshot(Long workspaceId, String templateKey) {
        return TemplateAssetPackSnapshot.builder()
                .pack(toJsonNode(templateStylePackPayload(workspaceId, templateKey)))
                .build();
    }

    /**
     * 读取模板组件包并补齐客户端预览所需的展示 HTML。
     *
     * @param templateKey 模板 key 或组件包 ID
     * @return 组件包 JSON
     */
    TemplatePayloadObject templateStylePackPayload(String templateKey) {
        return templateStylePackPayload(null, templateKey);
    }

    /**
     * 读取模板组件包并补齐客户端预览所需的展示 HTML。
     *
     * @param workspaceId  工作空间 ID
     * @param templateKey 模板 key 或组件包 ID
     * @return 组件包 JSON
     */
    TemplatePayloadObject templateStylePackPayload(Long workspaceId, String templateKey) {
        String key = text(templateKey);
        if (key.isBlank()) {
            throw templateException("缺少模板 key。");
        }
        TemplatePayloadObject dbPack = loadWorkspaceStylePack(workspaceId, key);
        if (dbPack != null && !dbPack.isEmpty()) {
            return ensurePackPreviewHtml(dbPack);
        }
        TemplatePayloadObject summary = findStylePackSummary(key);
        if (summary == null) {
            throw templateException("资产包不存在，请先重建模板资产库。");
        }
        TemplatePayloadObject pack = loadStylePack(summary);
        if (pack == null || pack.isEmpty()) {
            throw templateException("资产包不存在，请先重建模板资产库。");
        }
        return ensurePackPreviewHtml(pack);
    }

    private TemplatePayloadArray systemTemplatesPayload(TemplatePayloadObject templatePayload) {
        TemplatePayloadObject source = templatePayload == null ? new TemplatePayloadObject() : templatePayload;
        TemplatePayloadArray result = new TemplatePayloadArray();
        TemplatePayloadArray builtInThemes = source.array("built_in_themes");
        if (builtInThemes != null) {
            result.addAll(builtInThemes);
        }
        TemplatePayloadObject articleTemplates = source.object("article_templates");
        TemplatePayloadArray items = articleTemplates == null ? null : articleTemplates.array("items");
        if (items != null) {
            result.addAll(items);
        }
        return result;
    }

    /**
     * 根据预览类型读取模板预览 HTML。
     *
     * @param previewKind 预览类型
     * @param previewKey  预览 key
     * @return 预览 HTML 文档
     */
    public String templatePreviewDoc(String previewKind, String previewKey) {
        return templatePreviewDoc(null, previewKind, previewKey);
    }

    /**
     * 根据预览类型读取模板预览 HTML。
     *
     * @param context     Workspace-first 请求上下文
     * @param previewKind 预览类型
     * @param previewKey  预览 key
     * @return 预览 HTML 文档
     */
    public String templatePreviewDoc(WorkspaceRequestContext context, String previewKind, String previewKey) {
        String kind = text(previewKind);
        String key = text(previewKey);
        if ("system_theme".equals(kind) || "learned_theme".equals(kind)) {
            return buildThemePreviewDoc(context, key);
        }
        if ("html_template".equals(kind)) {
            return buildHtmlTemplatePreviewDoc(context, key);
        }
        if ("markdown_template".equals(kind)) {
            return buildMarkdownTemplatePreviewDoc(context, key);
        }
        if ("learned_html_template".equals(kind)) {
            return buildLearnedHtmlTemplatePreviewDoc(key);
        }
        throw templateException("不支持的模板预览类型");
    }

    /**
     * 构造模板预览失败时的 HTML 文档。
     *
     * @param message 展示文案
     * @return 兜底 HTML 文档
     */
    public String templatePreviewFallback(String message) {
        String safeMessage = escapeHtml(TemplatePayloads.blankDefault(message, "预览暂时不可用"));
        return """
                <!doctype html>
                <html lang="zh-CN">
                  <head>
                    <meta charset="utf-8" />
                    <meta name="viewport" content="width=device-width, initial-scale=1" />
                    <style>
                      body {
                        margin: 0;
                        min-height: 100vh;
                        display: grid;
                        place-items: center;
                        background: linear-gradient(180deg, #f8fafc 0%, #eef2f6 100%);
                        font-family: -apple-system, BlinkMacSystemFont, "PingFang SC", "Microsoft YaHei", sans-serif;
                        color: #475467;
                      }
                      .box {
                        max-width: 420px;
                        padding: 24px 26px;
                        border-radius: 20px;
                        background: rgba(255,255,255,.92);
                        border: 1px solid rgba(15,23,42,.08);
                        box-shadow: 0 20px 40px rgba(15,23,42,.08);
                        line-height: 1.8;
                      }
                    </style>
                  </head>
                  <body>
                    <div class="box">{{message}}</div>
                  </body>
                </html>
                """.replace("{{message}}", safeMessage);
    }

    /**
     * 删除用户学习模板并返回刷新后的模板库数据。
     *
     * @param user    当前登录用户
     * @param styleId 风格记录 ID
     * @return 删除结果和模板库响应数据
     */
    TemplatePayloadObject deleteLearnedStylePayload(UserRefDTO user, Long styleId) {
        return deleteLearnedStylePayload(null, user, styleId);
    }

    /**
     * 删除工作空间学习模板并返回刷新后的模板库数据。
     *
     * @param context Workspace-first 请求上下文
     * @param user    当前登录用户
     * @param styleId 风格记录 ID
     * @return 删除结果和模板库响应数据
     */
    TemplatePayloadObject deleteLearnedStylePayload(WorkspaceRequestContext context, UserRefDTO user, Long styleId) {
        PlatformAccountShellDTO account = platformAccountService.activeShell(user.userId());
        Long workspaceId = workspaceId(context, user, account);
        StyleLibraryService.DeleteStyleResult deleteResult = styleLibraryService.deleteLearnedStyle(workspaceId, styleId);
        if (deleteResult.deleted()) {
            cleanupUnusedLearnedTemplateFiles(deleteResult.themeKeys());
        }
        TemplatePayloadObject result = templateLibraryPayload(context, user);
        result.put("message", deleteResult.message());
        result.put("deleted", deleteResult.deleted());
        if (!deleteResult.deleted()) {
            result.put("ok", false);
        }
        return result;
    }

    /**
     * 删除用户学习模板并返回 typed 响应。
     *
     * @param user    当前登录用户
     * @param styleId 风格记录 ID
     * @return 删除结果和模板库响应数据
     */
    public TemplateDeleteResultVO deleteLearnedStyle(UserRefDTO user, Long styleId) {
        return toDeleteResultVO(deleteLearnedStylePayload(user, styleId));
    }

    /**
     * 删除工作空间学习模板并返回 typed 响应。
     *
     * @param context Workspace-first 请求上下文
     * @param userId  当前登录用户 ID
     * @param styleId 风格记录 ID
     * @return 删除结果和模板库响应数据
     */
    public TemplateDeleteResultVO deleteLearnedStyle(WorkspaceRequestContext context, Long userId, Long styleId) {
        return toDeleteResultVO(deleteLearnedStylePayload(context, requireUser(userId), styleId));
    }

    /**
     * 删除用户学习模板并返回 typed 响应。
     *
     * @param userId  当前登录用户 ID
     * @param styleId 风格记录 ID
     * @return 删除结果和模板库响应数据
     */
    public TemplateDeleteResultVO deleteLearnedStyle(Long userId, Long styleId) {
        return deleteLearnedStyle(requireUser(userId), styleId);
    }

    /**
     * 保存上传的模板文件并提取组件包。
     *
     * @param user 当前登录用户
     * @param form 模板文件导入请求
     * @return 导入结果和刷新后的模板库数据
     */
    TemplatePayloadObject importTemplateFilePayload(UserRefDTO user, TemplateImportFileForm form) {
        return importTemplateFilePayload(null, user, form);
    }

    /**
     * 保存上传的模板文件并提取组件包。
     *
     * @param context Workspace-first 请求上下文
     * @param user    当前登录用户
     * @param form    模板文件导入请求
     * @return 导入结果和刷新后的模板库数据
     */
    TemplatePayloadObject importTemplateFilePayload(WorkspaceRequestContext context, UserRefDTO user, TemplateImportFileForm form) {
        TemplateImportFileForm safeForm = form == null ? new TemplateImportFileForm() : form;
        return importTemplateFilePayload(context,
                user,
                safeForm.getTemplateFile(),
                safeForm.getTemplateName(),
                TemplatePayloads.blankDefault(safeForm.getCategory(), "用户上传"));
    }

    /**
     * 保存上传的模板文件并返回 typed 响应。
     *
     * @param user 当前登录用户
     * @param form 模板文件导入请求
     * @return 导入结果和刷新后的模板库数据
     */
    public TemplateImportResultVO importTemplateFile(UserRefDTO user, TemplateImportFileForm form) {
        return toImportResultVO(importTemplateFilePayload(user, form));
    }

    /**
     * 保存上传的模板文件并返回 typed 响应。
     *
     * @param context Workspace-first 请求上下文
     * @param userId  当前登录用户 ID
     * @param form    模板文件导入请求
     * @return 导入结果和刷新后的模板库数据
     */
    public TemplateImportResultVO importTemplateFile(WorkspaceRequestContext context, Long userId, TemplateImportFileForm form) {
        return toImportResultVO(importTemplateFilePayload(context, requireUser(userId), form));
    }

    /**
     * 保存上传的模板文件并返回 typed 响应。
     *
     * @param userId 当前登录用户 ID
     * @param form   模板文件导入请求
     * @return 导入结果和刷新后的模板库数据
     */
    public TemplateImportResultVO importTemplateFile(Long userId, TemplateImportFileForm form) {
        return importTemplateFile(requireUser(userId), form);
    }

    private TemplatePayloadObject importTemplateFilePayload(WorkspaceRequestContext context, UserRefDTO user, MultipartFile templateFile, String templateName, String category) {
        if (templateFile == null || templateFile.isEmpty()) {
            throw templateException("模板文件为空。");
        }
        String originalFilename = text(templateFile.getOriginalFilename());
        String suffix = fileSuffix(originalFilename);
        if (originalFilename.isBlank() || !TEMPLATE_SOURCE_SUFFIXES.contains(suffix)) {
            throw templateException("只支持上传 HTML 或 Markdown 模板文件。");
        }
        if (templateFile.getSize() > MAX_TEMPLATE_FILE_BYTES) {
            throw templateException("模板文件不能超过 10MB。");
        }
        String sourceContent;
        try {
            sourceContent = new String(templateFile.getBytes(), StandardCharsets.UTF_8).trim();
        } catch (IOException ex) {
            throw templateException("模板文件读取失败。");
        }
        if (sourceContent.isBlank()) {
            throw templateException("模板文件为空。");
        }
        TemplateAssetSnapshotDTO asset = saveImportedTemplateSource(context,
                user,
                sourceContent,
                TemplatePayloads.blankDefault(templateName, fileStem(originalFilename)),
                category,
                "uploaded_template",
                originalFilename,
                suffix);
        TemplatePayloadObject result = rebuildImportedTemplateAsset(asset, "rules", user);
        result.put("library", templateLibraryPayload(context, user));
        return result;
    }

    /**
     * 抓取模板链接并提取组件包。
     *
     * @param user 当前登录用户
     * @param form 链接导入请求
     * @return 导入结果和刷新后的模板库数据
     */
    TemplatePayloadObject importTemplateUrlPayload(UserRefDTO user, TemplateImportUrlForm form) {
        return importTemplateUrlPayload(null, user, form);
    }

    /**
     * 抓取模板链接并提取组件包。
     *
     * @param context Workspace-first 请求上下文
     * @param user    当前登录用户
     * @param form    链接导入请求
     * @return 导入结果和刷新后的模板库数据
     */
    TemplatePayloadObject importTemplateUrlPayload(WorkspaceRequestContext context, UserRefDTO user, TemplateImportUrlForm form) {
        TemplateImportUrlForm safeForm = form == null ? new TemplateImportUrlForm() : form;
        String sourceUrl = text(safeForm.getSourceUrl());
        String templateName = TemplatePayloads.blankDefault(safeForm.getTemplateName(), "链接模板");
        String category = TemplatePayloads.blankDefault(safeForm.getCategory(), "用户上传");
        if (!sourceUrl.startsWith("http://") && !sourceUrl.startsWith("https://")) {
            throw templateException("请输入有效的 http 或 https 链接。");
        }
        String html = fetchTemplateHtml(sourceUrl);
        if (html.isBlank()) {
            throw templateException("链接没有返回可提取的 HTML。");
        }
        TemplateAssetSnapshotDTO asset = saveImportedTemplateSource(context,
                user,
                html,
                templateName,
                category,
                "link_template",
                sourceUrl,
                ".html");
        TemplatePayloadObject result = rebuildImportedTemplateAsset(asset, "rules", user);
        result.put("library", templateLibraryPayload(context, user));
        return result;
    }

    /**
     * 抓取模板链接并返回 typed 响应。
     *
     * @param user 当前登录用户
     * @param form 链接导入请求
     * @return 导入结果和刷新后的模板库数据
     */
    public TemplateImportResultVO importTemplateUrl(UserRefDTO user, TemplateImportUrlForm form) {
        return toImportResultVO(importTemplateUrlPayload(user, form));
    }

    /**
     * 抓取模板链接并返回 typed 响应。
     *
     * @param context Workspace-first 请求上下文
     * @param userId  当前登录用户 ID
     * @param form    链接导入请求
     * @return 导入结果和刷新后的模板库数据
     */
    public TemplateImportResultVO importTemplateUrl(WorkspaceRequestContext context, Long userId, TemplateImportUrlForm form) {
        return toImportResultVO(importTemplateUrlPayload(context, requireUser(userId), form));
    }

    /**
     * 抓取模板链接并返回 typed 响应。
     *
     * @param userId 当前登录用户 ID
     * @param form   链接导入请求
     * @return 导入结果和刷新后的模板库数据
     */
    public TemplateImportResultVO importTemplateUrl(Long userId, TemplateImportUrlForm form) {
        return importTemplateUrl(requireUser(userId), form);
    }

    /**
     * 按请求重建模板组件包索引。
     *
     * @param user 当前登录用户
     * @param form 重建请求
     * @return 重建结果和刷新后的模板库数据
     */
    TemplatePayloadObject rebuildTemplateAssetRegistryPayload(UserRefDTO user, TemplateAssetRebuildForm form) {
        return rebuildTemplateAssetRegistryPayload(null, user, form);
    }

    /**
     * 按请求重建模板组件包索引。
     *
     * @param context Workspace-first 请求上下文
     * @param user    当前登录用户
     * @param form    重建请求
     * @return 重建结果和刷新后的模板库数据
     */
    TemplatePayloadObject rebuildTemplateAssetRegistryPayload(WorkspaceRequestContext context, UserRefDTO user, TemplateAssetRebuildForm form) {
        TemplateAssetRebuildForm safeForm = form == null ? new TemplateAssetRebuildForm() : form;
        String templateKey = text(safeForm.getTemplateKey());
        String mode = "ai".equalsIgnoreCase(text(safeForm.getMode())) ? "ai" : "rules";
        TemplatePayloadObject result = rebuildTemplateAssetRegistry(templateKey, mode, user);
        result.put("library", templateLibraryPayload(context, user));
        return result;
    }

    /**
     * 按请求重建模板组件包索引并返回 typed 响应。
     *
     * @param user 当前登录用户
     * @param form 重建请求
     * @return 重建结果和刷新后的模板库数据
     */
    public TemplateImportResultVO rebuildTemplateAssets(UserRefDTO user, TemplateAssetRebuildForm form) {
        return toImportResultVO(rebuildTemplateAssetRegistryPayload(user, form));
    }

    /**
     * 按请求重建模板组件包索引并返回 typed 响应。
     *
     * @param context Workspace-first 请求上下文
     * @param userId  当前登录用户 ID
     * @param form    重建请求
     * @return 重建结果和刷新后的模板库数据
     */
    public TemplateImportResultVO rebuildTemplateAssets(WorkspaceRequestContext context, Long userId, TemplateAssetRebuildForm form) {
        return toImportResultVO(rebuildTemplateAssetRegistryPayload(context, requireUser(userId), form));
    }

    /**
     * 按请求重建模板组件包索引并返回 typed 响应。
     *
     * @param userId 当前登录用户 ID
     * @param form   重建请求
     * @return 重建结果和刷新后的模板库数据
     */
    public TemplateImportResultVO rebuildTemplateAssets(Long userId, TemplateAssetRebuildForm form) {
        return rebuildTemplateAssets(requireUser(userId), form);
    }

    private TemplateLibraryVO toLibraryVO(TemplatePayloadObject payload) {
        TemplatePayloadObject source = payload == null ? new TemplatePayloadObject() : payload;
        return TemplateLibraryVO.builder()
                .ok(source.booleanObject("ok"))
                .session(toSessionVO(source.get("session")))
                .account(toAccountVO(source.get("account")))
                .stats(toStatsVO(source.object("stats")))
                .builtInThemes(toItemList(source.array("built_in_themes")))
                .learnedStyles(toItemList(source.array("learned_styles")))
                .articleTemplates(toArticleTemplatesVO(source.object("article_templates")))
                .assetRegistry(toAssetRegistryVO(source.object("asset_registry")))
                .build();
    }

    private TemplateAssetPackVO toAssetPackVO(TemplatePayloadObject pack) {
        return TemplateAssetPackVO.builder()
                .ok(true)
                .pack(toJsonNode(pack == null ? Map.of() : pack))
                .build();
    }

    private TemplateDeleteResultVO toDeleteResultVO(TemplatePayloadObject payload) {
        TemplatePayloadObject source = payload == null ? new TemplatePayloadObject() : payload;
        return TemplateDeleteResultVO.builder()
                .ok(source.booleanObject("ok"))
                .message(text(source, "message"))
                .deleted(source.booleanObject("deleted"))
                .library(toLibraryVO(source))
                .build();
    }

    private TemplateImportResultVO toImportResultVO(TemplatePayloadObject payload) {
        TemplatePayloadObject source = payload == null ? new TemplatePayloadObject() : payload;
        return TemplateImportResultVO.builder()
                .ok(source.booleanObject("ok"))
                .message(text(source, "message"))
                .library(toLibraryVO(source.object("library")))
                .manifest(toJsonNode(source.get("manifest")))
                .pack(toJsonNode(source.get("pack")))
                .packs(toJsonNode(source.get("packs")))
                .build();
    }

    private TemplateSessionVO toSessionVO(Object payload) {
        if (payload instanceof UserSessionVO session) {
            return TemplateSessionVO.builder()
                    .user(session.getUser() == null ? null : TemplateSessionUserVO.builder()
                            .id(session.getUser().getId())
                            .name(text(session.getUser().getName()))
                            .role(text(session.getUser().getRole()))
                            .build())
                    .build();
        }
        if (payload == null) {
            return null;
        }
        if (isJsonNull(payload)) {
            return null;
        }
        if (!(payload instanceof TemplatePayloadObject)) {
            return toSessionVO(TemplatePayloadObject.parse(TemplatePayloadObject.toJSONString(payload)));
        }
        TemplatePayloadObject object = (TemplatePayloadObject) payload;
        return toSessionVO(object);
    }

    private TemplateSessionVO toSessionVO(TemplatePayloadObject payload) {
        if (payload == null || payload.isEmpty()) {
            return null;
        }
        TemplatePayloadObject user = payload.object("user");
        return TemplateSessionVO.builder()
                .user(user == null ? null : TemplateSessionUserVO.builder()
                        .id(longValue(user.get("id")))
                        .name(text(user, "name"))
                        .role(text(user, "role"))
                        .build())
                .build();
    }

    private TemplateAccountVO toAccountVO(Object payload) {
        if (payload instanceof PlatformAccountShellDTO account) {
            return TemplateAccountVO.builder()
                    .id(account.getId())
                    .name(text(account.getName()))
                    .build();
        }
        if (payload instanceof TemplatePayloadObject object) {
            return toAccountVO(object);
        }
        if (payload == null) {
            return null;
        }
        if (isJsonNull(payload)) {
            return null;
        }
        return toAccountVO(TemplatePayloadObject.parse(TemplatePayloadObject.toJSONString(payload)));
    }

    private boolean isJsonNull(Object payload) {
        return payload instanceof JsonNode node && (node.isNull() || node.isMissingNode());
    }

    private TemplateAccountVO toAccountVO(TemplatePayloadObject payload) {
        if (payload == null || payload.isEmpty()) {
            return null;
        }
        return TemplateAccountVO.builder()
                .id(longValue(payload.get("id")))
                .name(text(payload, "name"))
                .build();
    }

    private TemplateStatsVO toStatsVO(TemplatePayloadObject payload) {
        TemplatePayloadObject source = payload == null ? new TemplatePayloadObject() : payload;
        return TemplateStatsVO.builder()
                .articleTemplateCount(integerValue(source.get("article_template_count")))
                .articleTemplateCategoryCount(integerValue(source.get("article_template_category_count")))
                .builtInThemeCount(integerValue(source.get("built_in_theme_count")))
                .learnedStyleCount(integerValue(source.get("learned_style_count")))
                .templateAssetPackCount(integerValue(source.get("template_asset_pack_count")))
                .templateAssetComponentCount(integerValue(source.get("template_asset_component_count")))
                .build();
    }

    private TemplateArticleTemplatesVO toArticleTemplatesVO(TemplatePayloadObject payload) {
        TemplatePayloadObject source = payload == null ? new TemplatePayloadObject() : payload;
        return TemplateArticleTemplatesVO.builder()
                .available(source.booleanObject("available"))
                .categories(toCategoryList(source.array("categories")))
                .items(toItemList(source.array("items")))
                .build();
    }

    private TemplateAssetRegistryVO toAssetRegistryVO(TemplatePayloadObject payload) {
        TemplatePayloadObject source = payload == null ? new TemplatePayloadObject() : payload;
        return TemplateAssetRegistryVO.builder()
                .componentCount(integerValue(source.get("component_count")))
                .stylePackCount(integerValue(source.get("style_pack_count")))
                .build();
    }

    private List<TemplateCategoryVO> toCategoryList(TemplatePayloadArray payload) {
        List<TemplateCategoryVO> result = new ArrayList<>();
        TemplatePayloadArray source = payload == null ? new TemplatePayloadArray() : payload;
        for (Object item : source) {
            if (item instanceof TemplatePayloadObject object) {
                result.add(TemplateCategoryVO.builder()
                        .name(text(object, "name"))
                        .count(integerValue(object.get("count")))
                        .build());
            }
        }
        return result;
    }

    private List<TemplateItemVO> toItemList(TemplatePayloadArray payload) {
        List<TemplateItemVO> result = new ArrayList<>();
        TemplatePayloadArray source = payload == null ? new TemplatePayloadArray() : payload;
        for (Object item : source) {
            if (item instanceof TemplatePayloadObject object) {
                result.add(toItemVO(object));
            }
        }
        return result;
    }

    private TemplateItemVO toItemVO(TemplatePayloadObject item) {
        return TemplateItemVO.builder()
                .id(text(item, "id"))
                .name(text(item, "name"))
                .label(text(item, "label"))
                .description(text(item, "description"))
                .category(text(item, "category"))
                .notes(text(item, "notes"))
                .engine(text(item, "engine"))
                .sourceValue(text(item, "source_value"))
                .themeKey(text(item, "theme_key"))
                .previewKind(text(item, "preview_kind"))
                .previewKey(text(item, "preview_key"))
                .build();
    }

    private JsonNode toJsonNode(Object value) {
        if (value == null) {
            return NullNode.getInstance();
        }
        try {
            return OBJECT_MAPPER.readTree(TemplatePayloadObject.toJSONString(value));
        } catch (Exception ignored) {
            return NullNode.getInstance();
        }
    }

    private TemplatePayloadObject toJsonObject(JsonNode node) {
        if (node == null || node.isNull() || !node.isObject()) {
            return new TemplatePayloadObject();
        }
        try {
            return TemplatePayloadObject.parse(OBJECT_MAPPER.writeValueAsString(node));
        } catch (Exception ignored) {
            return new TemplatePayloadObject();
        }
    }

    private Long longValue(Object value) {
        try {
            String parsed = text(value);
            return parsed.isBlank() ? null : Long.parseLong(parsed);
        } catch (Exception ignored) {
            return null;
        }
    }

    private Integer integerValue(Object value) {
        Long parsed = longValue(value);
        return parsed == null ? 0 : parsed.intValue();
    }

    private String text(TemplatePayloadObject payload, String key) {
        return text(payload == null ? null : payload.get(key));
    }

    /**
     * 从链接学习用户风格主题和版式骨架。
     *
     * @param name      风格名称
     * @param sourceUrl 来源链接
     * @return 学习结果
     */
    public StyleLearningResult learnStyleLink(String name, String sourceUrl) {
        String themeKey = safeThemeKey(name, sourceUrl);
        try {
            String html = fetchTemplateHtml(sourceUrl);
            String contentHtml = extractLearningArticleContent(html);
            String title = learningArticleTitle(html, name);
            TemplatePayloadObject designDna = extractDesignDna(contentHtml, "用户学习");
            String themeCss = learnedThemeCss(learnedThemeColors(designDna), designDna);
            String snapshotHtml = learnedTemplateSnapshotHtml(themeKey, title, contentHtml, themeCss);
            return new StyleLearningResult(themeKey, "ready", "已提取版式骨架：" + themeKey, themeCss, snapshotHtml);
        } catch (Exception ex) {
            return new StyleLearningResult(themeKey, "learning_failed", left(TemplatePayloads.blankDefault(ex.getMessage(), "样式学习失败"), 500), "", "");
        }
    }

    /**
     * 请求模板链接正文。
     *
     * @param sourceUrl 模板链接
     * @return HTML 文本
     */
    private String fetchTemplateHtml(String sourceUrl) {
        try {
            if (webpageClient == null) {
                throw templateException("链接模板抓取能力不可用。");
            }
            WebpageResponse result = webpageClient.fetch(sourceUrl);
            return TemplatePayloads.valueOrEmpty(result == null ? "" : result.html()).trim();
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw templateException("链接模板抓取失败：" + left(ex.getMessage(), 160));
        }
    }

    /**
     * 提取可用于学习的公众号正文 HTML。
     *
     * @param html 链接 HTML
     * @return 正文 HTML
     */
    private String extractLearningArticleContent(String html) {
        String raw = TemplatePayloads.valueOrEmpty(html);
        String lower = raw.toLowerCase();
        int anchor = firstPositive(lower.indexOf("id=\"js_content\""), lower.indexOf("id='js_content'"));
        if (anchor < 0) {
            throw templateException("#js_content not found");
        }
        int start = Math.max(0, raw.lastIndexOf('<', anchor));
        int end = Math.min(raw.length(), start + 120_000);
        String content = raw.substring(start, end);
        if (plainText(content).isBlank()) {
            throw templateException("样式学习失败");
        }
        return content;
    }

    /**
     * 提取学习链接的标题。
     *
     * @param html         链接 HTML
     * @param fallbackName 兜底名称
     * @return 标题
     */
    private String learningArticleTitle(String html, String fallbackName) {
        String title = firstRegexPlainText(html, "(?is)<h1[^>]*(?:class=['\"][^'\"]*rich_media_title[^'\"]*['\"]|id=['\"]activity-name['\"])[^>]*>(.*?)</h1>");
        if (title.isBlank()) {
            title = firstHtmlText(html, "title");
        }
        return TemplatePayloads.blankDefault(title, fallbackName);
    }

    /**
     * 推导学习主题颜色。
     *
     * @param designDna 设计特征
     * @return 颜色配置
     */
    private TemplatePayloadObject learnedThemeColors(TemplatePayloadObject designDna) {
        TemplatePayloadArray primaryColors = designDna.array("primary_colors") == null ? new TemplatePayloadArray() : designDna.array("primary_colors");
        TemplatePayloadArray accentColors = designDna.array("accent_colors") == null ? new TemplatePayloadArray() : designDna.array("accent_colors");
        TemplatePayloadArray textColors = designDna.array("text_colors") == null ? new TemplatePayloadArray() : designDna.array("text_colors");
        TemplatePayloadArray backgroundColors = designDna.array("background_colors") == null ? new TemplatePayloadArray() : designDna.array("background_colors");
        TemplatePayloadObject colors = new TemplatePayloadObject();
        colors.put("primary", firstColor(primaryColors, "#2563eb"));
        colors.put("secondary", firstColor(accentColors, "#3b82f6", colors.string("primary")));
        colors.put("text", firstColor(textColors, "#333333"));
        colors.put("text_light", "#666666");
        colors.put("background", firstColor(backgroundColors, "#ffffff"));
        colors.put("code_bg", "#1e293b");
        colors.put("code_color", "#e2e8f0");
        colors.put("quote_border", colors.string("primary"));
        colors.put("quote_bg", "#eff6ff");
        colors.put("border_radius", firstJsonArrayValue(designDna.array("radius_scale"), "8px"));
        return colors;
    }

    /**
     * 生成学习主题 CSS。
     *
     * @param colors    颜色配置
     * @param designDna 设计特征
     * @return CSS 文本
     */
    private String learnedThemeCss(TemplatePayloadObject colors, TemplatePayloadObject designDna) {
        ThemeConfigSnapshot defaultTheme = templateAssetResourceService == null ? null : templateAssetResourceService.themeConfig(DEFAULT_THEME_NAME);
        String css = defaultTheme == null ? "" : defaultTheme.baseCssValue();
        if (css.isBlank()) {
            css = "body { font-size: 16px; line-height: 1.8; color: #333333; background: #ffffff; }";
        }
        css = css.replace("#2563eb", colors.string("primary"))
                .replace("#3b82f6", colors.string("secondary"))
                .replace("#333333", colors.string("text"))
                .replace("#666666", colors.string("text_light"))
                .replace("#1e293b", colors.string("code_bg"))
                .replace("#e2e8f0", colors.string("code_color"))
                .replace("#eff6ff", colors.string("quote_bg"));
        String fontFamily = firstJsonArrayValue(designDna.array("font_families"), "");
        if (!fontFamily.isBlank()) {
            css = Pattern.compile("(?is)(body\\s*\\{[^}]*font-family:\\s*)[^;]+;")
                    .matcher(css)
                    .replaceFirst("$1" + Matcher.quoteReplacement(fontFamily) + ";");
        }
        String radius = colors.string("border_radius");
        if (!text(radius).isBlank()) {
            css = css.replace("border-radius: 8px", "border-radius: " + radius)
                    .replace("border-radius: 4px", "border-radius: " + radius);
        }
        return css;
    }

    /**
     * 构造学习模板骨架 HTML。
     *
     * @param themeKey    主题键
     * @param title       来源标题
     * @param contentHtml 正文 HTML
     * @return HTML 文档
     */
    private String learnedTemplateSnapshotHtml(String themeKey, String title, String contentHtml, String themeCss) {
        String css = text(themeCss);
        if (css.isBlank() && templateAssetResourceService != null) {
            css = templateAssetResourceService.themeConfig(themeKey).baseCssValue();
        }
        return """
                <!doctype html>
                <html lang="zh-CN">
                  <head>
                    <meta charset="utf-8" />
                    <meta name="viewport" content="width=device-width, initial-scale=1" />
                    <style>%s</style>
                  </head>
                  <body>
                    <h1>%s</h1>
                    %s
                  </body>
                </html>
                """.formatted(css, escapeHtml(TemplatePayloads.blankDefault(title, "公众号文章")), learnedSkeletonBlocks(contentHtml));
    }

    /**
     * 从正文提取占位骨架区块。
     *
     * @param contentHtml 正文 HTML
     * @return 骨架区块 HTML
     */
    private String learnedSkeletonBlocks(String contentHtml) {
        Matcher matcher = TEMPLATE_BLOCK_PATTERN.matcher(stripNoise(contentHtml));
        List<String> blocks = new ArrayList<>();
        int order = 0;
        while (matcher.find() && blocks.size() < 8) {
            String fragment = matcher.group();
            if (plainText(fragment).length() < 4 && !fragment.toLowerCase().contains("<img")) {
                continue;
            }
            order++;
            blocks.add(skeletonBlock(fragment, order));
        }
        if (blocks.isEmpty()) {
            blocks.add("<p>这里是正文内容占位，用来展示段落容器和阅读节奏。</p>");
            blocks.add("<blockquote>这里是引用或重点提示的占位内容。</blockquote>");
        }
        return String.join("\n", blocks);
    }

    /**
     * 构造单个占位骨架区块。
     *
     * @param fragment 来源片段
     * @param order    区块序号
     * @return 占位区块
     */
    private String skeletonBlock(String fragment, int order) {
        String lower = fragment.toLowerCase();
        String style = firstStyleAttribute(fragment);
        String attr = style.isBlank() ? "" : " style=\"" + escapeHtml(sanitizeInlineStyle(style)) + "\"";
        if (lower.startsWith("<h1") || lower.startsWith("<h2") || lower.startsWith("<h3") || lower.startsWith("<h4")) {
            return "<h2" + attr + ">小标题占位 " + order + "</h2>";
        }
        if (lower.contains("<img")) {
            return "<figure" + attr + "><div class=\"wx-template-image-box\">图片占位</div><figcaption>图片说明占位</figcaption></figure>";
        }
        if (lower.startsWith("<blockquote") || lower.contains("border-left")) {
            return "<blockquote" + attr + ">这里是引用或强调内容占位。</blockquote>";
        }
        if (lower.startsWith("<ul") || lower.startsWith("<ol")) {
            return "<ul" + attr + "><li>列表要点占位</li><li>补充说明占位</li></ul>";
        }
        return "<p" + attr + ">这里是正文内容占位，用来展示段落留白、字号和阅读节奏。</p>";
    }

    /**
     * 保存用户导入的模板源码为 Workspace 内模板资产事实。
     *
     * @param context      Workspace-first 请求上下文
     * @param user         当前用户
     * @param content      模板源码
     * @param templateName 模板名称
     * @param category     模板分类
     * @param sourceType   来源类型
     * @param sourceValue  来源值
     * @param suffix       文件后缀
     * @return 模板资产快照
     */
    private TemplateAssetSnapshotDTO saveImportedTemplateSource(WorkspaceRequestContext context,
                                                               UserRefDTO user,
                                                               String content,
                                                               String templateName,
                                                               String category,
                                                               String sourceType,
                                                               String sourceValue,
                                                               String suffix) {
        if (templateAssetService == null) {
            throw templateException("模板资产服务不可用。");
        }
        PlatformAccountShellDTO account = activeAccountOrNull(user);
        Long workspaceId = workspaceId(context, user, account);
        Long accountId = context == null || context.getActivePlatformAccountId() == null
                ? account == null ? null : account.getId()
                : context.getActivePlatformAccountId();
        String sourceFormat = MARKDOWN_SUFFIXES.contains(fileSuffix("x" + suffix)) ? "markdown" : "html";
        return templateAssetService.saveImportedSource(
                workspaceId,
                user == null ? null : user.userId(),
                accountId,
                templateName,
                text(category).matches(".*[\\u4e00-\\u9fff].*") ? text(category) : "用户上传",
                sourceType,
                sourceValue,
                sourceFormat,
                content
        );
    }

    /**
     * 为导入模板构建组件包并沉淀为 Workspace 模板资产事实。
     *
     * @param asset 模板资产快照
     * @param mode  提取模式
     * @param user  当前用户
     * @return 重建结果
     */
    private TemplatePayloadObject rebuildImportedTemplateAsset(TemplateAssetSnapshotDTO asset, String mode, UserRefDTO user) {
        if (asset == null) {
            throw templateException("模板资产不存在，无法提取资产包。");
        }
        String extractionMode = resolveExtractionMode(mode, user);
        TemplatePayloadObject pack = extractImportedTemplateAsset(asset, extractionMode, user);
        applyImportedTemplateIdentity(pack, asset);
        TemplatePayloadObject summary = stylePackSummary(pack);
        String engineVersion = text(pack.object("template_meta").get("engine_version"));
        templateAssetService.saveStylePack(
                asset.getWorkspaceId(),
                asset.getTemplateId(),
                TemplatePayloads.prettyJson(pack),
                TemplatePayloads.prettyJson(summary),
                text(pack.get("asset_preview_html")),
                extractionMode,
                engineVersion
        );
        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("ok", true);
        result.put("message", "ai".equals(extractionMode) ? "模板资产包已用 AI 重建。" : "模板组件包已重建。");
        result.put("manifest", workspaceAssetRegistry(asset.getWorkspaceId(), loadJsonObject(REGISTRY_MANIFEST)));
        result.put("pack", summary);
        return result;
    }

    /**
     * 从导入模板源码构造组件包。
     *
     * @param asset          模板资产快照
     * @param extractionMode 提取模式
     * @param user           当前用户
     * @return 组件包
     */
    private TemplatePayloadObject extractImportedTemplateAsset(TemplateAssetSnapshotDTO asset, String extractionMode, UserRefDTO user) {
        String sourceText = text(asset.getSourceContent());
        String sourceFile = asset.getTemplateId();
        String category = TemplatePayloads.blankDefault(asset.getCategory(), "用户上传");
        String templateName = TemplatePayloads.blankDefault(asset.getTemplateName(), "用户导入模板");
        String sourceKind = "markdown".equals(asset.getSourceFormat()) ? "markdown_template" : "imported_html";
        if ("markdown_template".equals(sourceKind)) {
            String renderedHtml = simpleMarkdownToHtml(sourceText);
            String title = markdownTitle(sourceText, templateName);
            if ("ai".equals(extractionMode)) {
                return buildTemplateStylePackWithAi(renderedHtml, sourceFile, category, title, sourceKind, asset.getSourceValue(), asset.getSourceHash(), user);
            }
            return buildTemplateStylePack(renderedHtml, sourceFile, category, title, sourceKind, asset.getSourceValue(), asset.getSourceHash(), extractionMode);
        }
        if ("ai".equals(extractionMode)) {
            return buildTemplateStylePackWithAi(sourceText, sourceFile, category, templateName, sourceKind, asset.getSourceValue(), asset.getSourceHash(), user);
        }
        return buildTemplateStylePack(sourceText, sourceFile, category, templateName, sourceKind, asset.getSourceValue(), asset.getSourceHash(), extractionMode);
    }

    /**
     * 用模板资产事实覆盖组件包身份字段。
     *
     * @param pack  组件包
     * @param asset 模板资产快照
     */
    private void applyImportedTemplateIdentity(TemplatePayloadObject pack, TemplateAssetSnapshotDTO asset) {
        TemplatePayloadObject meta = pack.object("template_meta");
        meta.put("template_id", asset.getTemplateId());
        meta.put("template_name", asset.getTemplateName());
        meta.put("source_file", asset.getTemplateId());
        meta.put("source_kind", "markdown".equals(asset.getSourceFormat()) ? "markdown_template" : "imported_html");
        meta.put("source_format", asset.getSourceFormat());
        meta.put("source_url", asset.getSourceValue());
        meta.put("source_hash", asset.getSourceHash());
        pack.put("template_meta", meta);
        TemplatePayloadObject storage = pack.object("storage");
        storage.put("style_pack_path", "db:tb_template_asset/" + asset.getTemplateId());
        storage.put("registry_dir", "db:tb_template_asset");
        pack.put("storage", storage);
    }

    /**
     * 重建模板组件包注册表。
     *
     * @param templateKey 模板相对路径
     * @param mode        提取模式
     * @param user        当前用户
     * @return 重建结果
     */
    private TemplatePayloadObject rebuildTemplateAssetRegistry(String templateKey, String mode, UserRefDTO user) {
        List<TemplateResourceFile> resources = templateAssetResourceService == null
                ? List.of()
                : templateAssetResourceService.listAllArticleTemplateResources(TEMPLATE_SOURCE_SUFFIXES);
        if (resources.isEmpty()) {
            TemplatePayloadObject manifest = saveAssetRegistry(List.of());
            TemplatePayloadObject result = new TemplatePayloadObject();
            result.put("ok", false);
            result.put("message", "模板目录不存在。");
            result.put("manifest", manifest);
            result.put("packs", new TemplatePayloadArray());
            return result;
        }
        String extractionMode = resolveExtractionMode(mode, user);
        String key = text(templateKey);
        if (!key.isBlank()) {
            TemplateResourceFile resource = templateAssetResourceService == null
                    ? null
                    : templateAssetResourceService.articleTemplateResource(key, TEMPLATE_SOURCE_SUFFIXES);
            if (resource == null) {
                throw templateException("模板不存在，无法提取资产包。");
            }
            return extractSingleTemplateAndUpdateRegistry(resource, extractionMode, user);
        }
        return extractAllTemplateStylePacks(resources, extractionMode, user);
    }

    /**
     * 校验并返回模板提取模式。
     *
     * @param mode 请求模式
     * @param user 当前用户
     * @return 提取模式
     */
    private String resolveExtractionMode(String mode, UserRefDTO user) {
        String normalized = "ai".equalsIgnoreCase(text(mode)) ? "ai" : "rules";
        if ("ai".equals(normalized) && !textModelRuntimeService.ready(user, TextModelRuntimeService.ROLE_STRATEGY)) {
            throw templateException("当前账号还没有配置可用的策略模型，无法执行 AI 模板提取。");
        }
        return normalized;
    }

    /**
     * 重建单个模板组件包并更新注册表。
     *
     * @param resource       模板资源快照
     * @param extractionMode 提取模式
     * @param user           当前用户
     * @return 重建结果
     */
    private TemplatePayloadObject extractSingleTemplateAndUpdateRegistry(TemplateResourceFile resource, String extractionMode, UserRefDTO user) {
        TemplatePayloadObject pack = extractTemplateFile(resource, extractionMode, user);
        String currentId = pack.object("template_meta").string("template_id");
        List<TemplatePayloadObject> packs = new ArrayList<>();
        TemplatePayloadArray index = loadJsonArray(STYLE_PACK_INDEX);
        for (Object value : index) {
            TemplatePayloadObject item = value instanceof TemplatePayloadObject jsonObject ? jsonObject : TemplatePayloadObject.parse(TemplatePayloadObject.toJSONString(value));
            if (currentId.equals(text(item.get("template_id")))) {
                continue;
            }
            TemplatePayloadObject loaded = loadStylePack(item);
            if (loaded != null && !loaded.isEmpty()) {
                packs.add(loaded);
            }
        }
        packs.add(pack);
        TemplatePayloadObject manifest = saveAssetRegistry(packs);
        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("ok", true);
        result.put("message", "ai".equals(extractionMode) ? "模板资产包已用 AI 重建。" : "模板组件包已重建。");
        result.put("manifest", manifest);
        result.put("pack", stylePackSummary(pack));
        return result;
    }

    /**
     * 批量提取模板组件包。
     *
     * @param resources      模板资源快照列表
     * @param extractionMode 提取模式
     * @param user           当前用户
     * @return 批量提取结果
     */
    private TemplatePayloadObject extractAllTemplateStylePacks(List<TemplateResourceFile> resources, String extractionMode, UserRefDTO user) {
        List<TemplatePayloadObject> packs = new ArrayList<>();
        for (TemplateResourceFile resource : resources) {
            packs.add(extractTemplateFile(resource, extractionMode, user));
        }
        TemplatePayloadObject manifest = saveAssetRegistry(packs);
        TemplatePayloadArray summaries = new TemplatePayloadArray();
        for (TemplatePayloadObject pack : packs) {
            summaries.add(stylePackSummary(pack));
        }
        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("ok", true);
        result.put("message", "ai".equals(extractionMode) ? "已用 AI 提取 " + packs.size() + " 个模板资产包。" : "已提取 " + packs.size() + " 个模板组件包。");
        result.put("manifest", manifest);
        result.put("packs", summaries);
        return result;
    }

    /**
     * 从模板文件提取组件包。
     *
     * @param resource       模板资源快照
     * @param extractionMode 提取模式
     * @param user           当前用户
     * @return 组件包
     */
    private TemplatePayloadObject extractTemplateFile(TemplateResourceFile resource, String extractionMode, UserRefDTO user) {
        String sourceText = text(resource.content());
        String relativePath = text(resource.relativePath());
        String category = templateCategory(relativePath);
        String suffix = text(resource.suffix());
        if (MARKDOWN_SUFFIXES.contains(suffix)) {
            String renderedHtml = simpleMarkdownToHtml(sourceText);
            String title = markdownTitle(sourceText, resource.fileStem());
            if ("ai".equals(extractionMode)) {
                return buildTemplateStylePackWithAi(renderedHtml, relativePath, category, title, "markdown_template", "", sha1(sourceText, 40), user);
            }
            return buildTemplateStylePack(renderedHtml, relativePath, category, title, "markdown_template", "", sha1(sourceText, 40), extractionMode);
        }
        String cleanTemplateName = resource.fileStem();
        if ("ai".equals(extractionMode)) {
            return buildTemplateStylePackWithAi(sourceText, relativePath, category, cleanTemplateName, "local_html", "", sha1(sourceText, 40), user);
        }
        return buildTemplateStylePack(sourceText, relativePath, category, cleanTemplateName, "local_html", "", sha1(sourceText, 40), extractionMode);
    }

    /**
     * 构造模板组件包。
     *
     * @param html           模板 HTML
     * @param sourceFile     模板相对路径
     * @param category       模板分类
     * @param templateName   模板名称
     * @param sourceKind     来源类型
     * @param sourceUrl      来源链接
     * @param sourceHash     来源摘要
     * @param extractionMode 提取模式
     * @return 组件包
     */
    private TemplatePayloadObject buildTemplateStylePack(String html, String sourceFile, String category, String templateName, String sourceKind, String sourceUrl, String sourceHash, String extractionMode) {
        String templateId = templateIdForSource(sourceFile);
        String cleanHtml = TemplatePayloads.valueOrEmpty(html);
        String title = TemplatePayloads.blankDefault(firstHtmlText(cleanHtml, "h1"), TemplatePayloads.blankDefault(firstHtmlText(cleanHtml, "title"), templateName));
        TemplatePayloadObject designDna = extractDesignDna(cleanHtml, category);
        TemplatePayloadArray assets = extractAssets(cleanHtml, templateId);
        TemplatePayloadArray components = buildComponents(cleanHtml, templateId, category, assets);
        components = curateTemplateComponentsForReuse(components);
        components = attachComponentHierarchy(components);
        assets = pruneUnusedAssets(finalizeAssetsUsage(assets, components));
        TemplatePayloadObject slots = aggregateSlots(components);
        TemplatePayloadArray warnings = wechatWarnings(cleanHtml);
        TemplatePayloadObject templateMeta = new TemplatePayloadObject();
        templateMeta.put("template_id", templateId);
        templateMeta.put("template_name", TemplatePayloads.blankDefault(title, templateId));
        templateMeta.put("source_file", sourceFile);
        templateMeta.put("source_kind", sourceKind);
        templateMeta.put("source_format", "markdown_template".equals(sourceKind) ? "markdown" : "html");
        templateMeta.put("source_url", TemplatePayloads.valueOrEmpty(sourceUrl));
        templateMeta.put("source_hash", TemplatePayloads.blankDefault(sourceHash, sha1(cleanHtml, 40)));
        templateMeta.put("style_name", TemplatePayloads.blankDefault(category, "其他模板") + "模板组件");
        templateMeta.put("template_type", "wechat_article_html");
        templateMeta.put("visual_summary", visualSummary(designDna, cleanHtml));
        templateMeta.put("suitable_for", toJsonArray(List.of(TemplatePayloads.blankDefault(category, "其他模板"))));
        templateMeta.put("avoid_for", new TemplatePayloadArray());
        templateMeta.put("content_density", contentDensity(cleanHtml));
        templateMeta.put("layout_type", layoutType(cleanHtml));
        templateMeta.put("has_animation", containsAny(cleanHtml.toLowerCase(), "<animate", "animation:"));
        templateMeta.put("has_svg", cleanHtml.toLowerCase().contains("<svg"));
        templateMeta.put("has_image", cleanHtml.toLowerCase().contains("<img"));
        templateMeta.put("has_chart", cleanHtml.toLowerCase().contains("<table") || cleanHtml.toLowerCase().contains("<svg"));
        templateMeta.put("wechat_compatibility", warnings.isEmpty() ? "high" : "medium");
        templateMeta.put("extracted_at", Instant.now().toString());
        templateMeta.put("engine_version", "ai".equals(extractionMode) ? "template-asset-ai-v9" : ENGINE_VERSION);
        templateMeta.put("extraction_mode", "ai".equals(extractionMode) ? "ai" : "rules");

        TemplatePayloadObject pack = new TemplatePayloadObject();
        pack.put("template_meta", templateMeta);
        pack.put("design_dna", designDna);
        pack.put("components", components);
        pack.put("assets", assets);
        pack.put("slots", slots);
        pack.put("usage_rules", usageRules(components));
        pack.put("composition_blueprint", compositionBlueprint(components));
        enrichTemplateStylePack(pack);
        pack.put("assembly_index", assemblyIndex(pack));
        pack.put("quality_score", qualityScore(components, assets, warnings));
        pack.put("extraction_validation", extractionValidation(templateId, components, warnings));
        pack.put("extraction_report", extractionReport(components, assets, slots, warnings));
        TemplatePayloadObject storage = new TemplatePayloadObject();
        storage.put("style_pack_path", "style_packs/" + templateId + ".json");
        storage.put("registry_dir", "design_asset_registry");
        pack.put("storage", storage);
        pack.put("asset_preview_html", buildAssetPreviewHtml(pack));
        return pack;
    }

    /**
     * 使用策略模型构造模板组件包。
     *
     * @param html         模板 HTML
     * @param sourceFile   模板相对路径
     * @param category     模板分类
     * @param templateName 模板名称
     * @param sourceKind   来源类型
     * @param sourceUrl    来源链接
     * @param sourceHash   来源摘要
     * @param user         当前用户
     * @return 组件包
     */
    private TemplatePayloadObject buildTemplateStylePackWithAi(String html, String sourceFile, String category, String templateName, String sourceKind, String sourceUrl, String sourceHash, UserRefDTO user) {
        String templateId = templateIdForSource(sourceFile);
        String cleanHtml = TemplatePayloads.valueOrEmpty(html);
        if (cleanHtml.isBlank()) {
            throw templateException("模板内容为空，无法提取资产。");
        }
        try {
            return buildTemplateStylePackWithAiExecutablePlan(cleanHtml, sourceFile, category, templateName, sourceKind, sourceUrl, sourceHash, templateId, user);
        } catch (RuntimeException ex) {
            TemplatePayloadObject fallbackPack = buildTemplateStylePackWithAiSinglePass(cleanHtml, sourceFile, category, templateName, sourceKind, sourceUrl, sourceHash, templateId, user, "ai_single_pass_fallback", "single_pass_fallback", ex.getMessage());
            TemplatePayloadObject extractionDebug = fallbackPack.object("extraction_debug");
            if (extractionDebug == null) {
                extractionDebug = new TemplatePayloadObject();
            }
            extractionDebug.put("fallback_reason", clipText(ex.getMessage(), 500));
            fallbackPack.put("extraction_debug", extractionDebug);
            return fallbackPack;
        }
    }

    /**
     * 使用整模板切片规划构造模板组件包。
     *
     * @param cleanHtml    模板 HTML
     * @param sourceFile   模板相对路径
     * @param category     模板分类
     * @param templateName 模板名称
     * @param sourceKind   来源类型
     * @param sourceUrl    来源链接
     * @param sourceHash   来源摘要
     * @param templateId   模板 ID
     * @param user         当前用户
     * @return 组件包
     */
    private TemplatePayloadObject buildTemplateStylePackWithAiExecutablePlan(String cleanHtml, String sourceFile, String category, String templateName, String sourceKind, String sourceUrl, String sourceHash, String templateId, UserRefDTO user) {
        TemplatePayloadArray parserAssets = extractAssets(cleanHtml, templateId);
        TemplatePayloadObject locatorPayload = aiTemplateLocatorPromptPayload(cleanHtml, sourceFile, category, templateName, sourceKind, templateId, parserAssets);
        TemplatePayloadObject promptPayload = locatorPayload.object("prompt_payload");
        TemplatePayloadObject sourceCatalog = locatorPayload.object("source_catalog");
        String rawPlan = textModelRuntimeService.invokeText(
                user,
                TextModelRuntimeService.ROLE_STRATEGY,
                EXECUTABLE_SLICE_PLANNER_SYSTEM_PROMPT,
                TemplatePayloadObject.toJSONString(promptPayload),
                0.1,
                9000,
                120
        );
        TemplatePayloadObject slicePlan = normalizeExecutableSlicePlan(
                parseAiJsonObjectWithRepair(rawPlan, user, "AI 模板切片规划没有返回合法 JSON。"),
                sourceCatalog.array("candidates")
        );
        TemplatePayloadObject prepared = buildPreparedComponentsFromExecutablePlan(slicePlan, sourceCatalog.array("candidates"));
        TemplatePayloadArray preparedComponents = prepared.array("components");
        TemplatePayloadArray sliceWarnings = prepared.array("warnings");
        if (preparedComponents == null || preparedComponents.isEmpty()) {
            throw templateException("AI 已返回规划，但没有得到可执行的组件切片。");
        }
        TemplatePayloadArray assets = normalizeAiAssets(new TemplatePayloadArray(), new TemplatePayloadArray(), templateId, parserAssets);
        TemplatePayloadArray components = normalizeAiComponents(preparedComponents, templateId, category, assets);
        if (components.isEmpty()) {
            throw templateException("AI 已返回规划，但没有得到可落盘的组件。");
        }
        if (components.stream().noneMatch(item -> "page_container".equals(((TemplatePayloadObject) item).string("component_type")))) {
            components.add(0, pageContainerComponent(cleanHtml, templateId, assets));
        }
        components = curateTemplateComponentsForReuse(components);
        components = markFlatComponentHierarchy(components);
        components = resolveComponentAssetRefs(components, assets);
        assets = pruneUnusedAssets(finalizeAssetsUsage(assets, components));
        TemplatePayloadObject slots = aggregateSlots(components);
        TemplatePayloadArray warnings = executableExtractionWarnings(cleanHtml, components, assets, sliceWarnings);
        TemplatePayloadObject styleSummary = slicePlan.object("style_summary") == null ? new TemplatePayloadObject() : slicePlan.object("style_summary");
        TemplatePayloadObject designDna = executableDesignDna(styleSummary, cleanHtml, category);
        TemplatePayloadObject templateMeta = executableTemplateMeta(styleSummary, cleanHtml, sourceFile, category, templateName, sourceKind, sourceUrl, sourceHash, templateId, warnings);

        TemplatePayloadObject pack = new TemplatePayloadObject();
        pack.put("template_meta", templateMeta);
        pack.put("design_dna", designDna);
        pack.put("components", components);
        pack.put("assets", assets);
        pack.put("slots", slots);
        pack.put("composition_blueprint", normalizeExecutableBlueprint(slicePlan.array("composition_blueprint"), components));
        pack.put("usage_rules", aiUsageRules(components, "ai_full_template_plan_parallel_slice"));
        pack.put("quality_score", qualityScore(components, assets, warnings));
        pack.put("extraction_validation", executableExtractionValidation(components, assets, slots, sourceCatalog, warnings, sliceWarnings));
        pack.put("extraction_report", executableExtractionReport(components, assets, slots, sourceCatalog, slicePlan));
        pack.put("asset_pack_manifest", aiAssetPackManifest(templateId, "single_llm_full_template_plan_parallel_slice", sourceKind, sourceFile, ""));
        pack.put("extraction_debug", executableExtractionDebug(slicePlan, sourceCatalog, sliceWarnings));
        enrichTemplateStylePack(pack);
        pack.put("assembly_index", assemblyIndex(pack));
        TemplatePayloadObject storage = new TemplatePayloadObject();
        storage.put("style_pack_path", "style_packs/" + templateId + ".json");
        storage.put("registry_dir", "design_asset_registry");
        pack.put("storage", storage);
        pack.put("asset_preview_html", buildAssetPreviewHtml(pack));
        return pack;
    }

    /**
     * 使用多阶段策略模型构造模板组件包。
     *
     * @param cleanHtml    模板 HTML
     * @param sourceFile   模板相对路径
     * @param category     模板分类
     * @param templateName 模板名称
     * @param sourceKind   来源类型
     * @param sourceUrl    来源链接
     * @param sourceHash   来源摘要
     * @param templateId   模板 ID
     * @param user         当前用户
     * @return 组件包
     */
    private TemplatePayloadObject buildTemplateStylePackWithAiMultistage(String cleanHtml, String sourceFile, String category, String templateName, String sourceKind, String sourceUrl, String sourceHash, String templateId, UserRefDTO user) {
        TemplatePayloadArray parserAssets = extractAssets(cleanHtml, templateId);
        TemplatePayloadObject sourceCatalog = aiTemplateSourceCatalog(cleanHtml, parserAssets);
        TemplatePayloadObject planningPayload = aiPlanningPromptPayload(cleanHtml, sourceFile, category, templateName, sourceKind, templateId, sourceCatalog);
        String planningRaw = textModelRuntimeService.invokeText(
                user,
                TextModelRuntimeService.ROLE_STRATEGY,
                PLANNING_SYSTEM_PROMPT,
                TemplatePayloadObject.toJSONString(planningPayload),
                0.1,
                5000,
                120
        );
        TemplatePayloadObject planningManifest = normalizePlanningManifest(parseAiJsonObjectWithRepair(planningRaw, user, "AI 模板资产规划没有返回合法 JSON。"), sourceCatalog);
        TemplatePayloadArray componentFamilies = planningManifest.array("component_families");
        Map<String, CompletableFuture<TemplatePayloadObject>> workerFutures = new LinkedHashMap<>();
        workerFutures.put("global", CompletableFuture.supplyAsync(
                () -> invokeAiWorkerJson(user, GLOBAL_STYLE_SYSTEM_PROMPT, aiGlobalWorkerPayload(cleanHtml, planningManifest), 4500),
                mgrAsyncExecutor
        ));
        workerFutures.put("core_components", CompletableFuture.supplyAsync(
                () -> invokeAiWorkerJson(user, COMPONENT_WORKER_SYSTEM_PROMPT, aiComponentWorkerPayload(cleanHtml, planningManifest, aiFilterFamilies(componentFamilies, false)), 5500),
                mgrAsyncExecutor
        ));
        workerFutures.put("repeatable_components", CompletableFuture.supplyAsync(
                () -> invokeAiWorkerJson(user, COMPONENT_WORKER_SYSTEM_PROMPT, aiComponentWorkerPayload(cleanHtml, planningManifest, aiFilterFamilies(componentFamilies, true)), 6500),
                mgrAsyncExecutor
        ));
        workerFutures.put("assets", CompletableFuture.supplyAsync(
                () -> invokeAiWorkerJson(user, ASSET_WORKER_SYSTEM_PROMPT, aiAssetWorkerPayload(cleanHtml, planningManifest, sourceCatalog), 4500),
                mgrAsyncExecutor
        ));
        workerFutures.put("blueprint", CompletableFuture.supplyAsync(
                () -> invokeAiWorkerJson(user, BLUEPRINT_WORKER_SYSTEM_PROMPT, aiBlueprintWorkerPayload(cleanHtml, planningManifest), 3500),
                mgrAsyncExecutor
        ));
        TemplatePayloadObject workerOutputs = invokeAiWorkersInParallel(workerFutures);

        TemplatePayloadObject workerErrors = aiWorkerErrors(workerOutputs);
        TemplatePayloadArray preparedComponents = aiPreparedComponentsFromManifest(planningManifest, workerOutputs, cleanHtml);
        if (preparedComponents.isEmpty()) {
            throw templateException("AI 规划完成，但没有得到可落盘的组件。");
        }

        TemplatePayloadObject assetWorker = workerOutputs.object("assets") == null ? new TemplatePayloadObject() : workerOutputs.object("assets");
        TemplatePayloadArray assets = normalizeAiAssets(assetWorker.array("assets"), planningManifest.array("asset_families"), templateId, parserAssets);
        TemplatePayloadArray components = normalizeAiComponents(preparedComponents, templateId, category, assets);
        if (components.isEmpty()) {
            throw templateException("AI 规划完成，但没有得到可落盘的组件。");
        }
        if (components.stream().noneMatch(item -> "page_container".equals(((TemplatePayloadObject) item).string("component_type")))) {
            components.add(0, pageContainerComponent(cleanHtml, templateId, assets));
        }
        components = curateTemplateComponentsForReuse(components);
        components = attachComponentHierarchy(components);
        components = resolveComponentAssetRefs(components, assets);
        assets = pruneUnusedAssets(finalizeAssetsUsage(assets, components));
        TemplatePayloadObject globalResult = workerOutputs.object("global") == null ? new TemplatePayloadObject() : workerOutputs.object("global");
        TemplatePayloadObject designDna = mergeJsonObjects(extractDesignDna(cleanHtml, category), globalResult.object("design_dna"));
        TemplatePayloadObject meta = mergeJsonObjects(planningManifest.object("template_meta_hint"), globalResult.object("template_meta"));
        TemplatePayloadObject slots = aggregateSlots(components);
        TemplatePayloadArray warnings = wechatWarnings(cleanHtml);
        TemplatePayloadObject templateMeta = aiTemplateMetaPayload(meta, cleanHtml, sourceFile, category, templateName, sourceKind, sourceUrl, sourceHash, templateId, warnings, "ai_multistage");

        TemplatePayloadObject pack = new TemplatePayloadObject();
        pack.put("template_meta", templateMeta);
        pack.put("design_dna", designDna);
        pack.put("components", components);
        pack.put("assets", assets);
        pack.put("slots", slots);
        pack.put("usage_rules", aiUsageRules(components, "ai_manifest_parallel_extraction"));
        pack.put("composition_blueprint", aiMultistageBlueprint(workerOutputs, planningManifest, components));
        enrichTemplateStylePack(pack);
        pack.put("assembly_index", assemblyIndex(pack));
        pack.put("quality_score", qualityScore(components, assets, warnings));
        pack.put("extraction_validation", aiExtractionValidation(templateId, components, warnings, sourceCatalog));
        pack.put("extraction_report", aiExtractionReport(components, assets, slots, warnings, planningManifest, workerErrors));
        pack.put("asset_pack_manifest", aiAssetPackManifest(templateId, "planner_parallel_workers_merge", sourceKind, sourceFile, ""));
        pack.put("extraction_debug", aiExtractionDebug(planningManifest, workerOutputs, workerErrors));
        TemplatePayloadObject storage = new TemplatePayloadObject();
        storage.put("style_pack_path", "style_packs/" + templateId + ".json");
        storage.put("registry_dir", "design_asset_registry");
        pack.put("storage", storage);
        pack.put("asset_preview_html", buildAssetPreviewHtml(pack));
        return pack;
    }

    /**
     * 使用单次策略模型构造模板组件包。
     *
     * @param cleanHtml          模板 HTML
     * @param sourceFile         模板相对路径
     * @param category           模板分类
     * @param templateName       模板名称
     * @param sourceKind         来源类型
     * @param sourceUrl          来源链接
     * @param sourceHash         来源摘要
     * @param templateId         模板 ID
     * @param user               当前用户
     * @param extractionMode     提取模式
     * @param extractionStrategy 提取策略
     * @param fallbackReason     回退原因
     * @return 组件包
     */
    private TemplatePayloadObject buildTemplateStylePackWithAiSinglePass(String cleanHtml, String sourceFile, String category, String templateName, String sourceKind, String sourceUrl, String sourceHash, String templateId, UserRefDTO user, String extractionMode, String extractionStrategy, String fallbackReason) {
        TemplatePayloadArray parserAssets = extractAssets(cleanHtml, templateId);
        TemplatePayloadObject promptPayload = aiTemplatePromptPayload(cleanHtml, sourceFile, category, templateName, sourceKind, parserAssets);
        String raw = textModelRuntimeService.invokeText(
                user,
                TextModelRuntimeService.ROLE_STRATEGY,
                ASSET_SYSTEM_PROMPT,
                TemplatePayloadObject.toJSONString(promptPayload),
                0.1,
                7000,
                120
        );
        TemplatePayloadObject extracted = parseAiAssetPackWithRepair(raw, user);
        TemplatePayloadObject meta = aiTemplateMeta(extracted);
        TemplatePayloadArray assets = normalizeAiAssets(extracted.array("assets"), extracted.array("asset_families"), templateId, parserAssets);
        TemplatePayloadArray rawComponents = aiRawComponents(extracted, cleanHtml);
        TemplatePayloadArray components = normalizeAiComponents(rawComponents, templateId, category, assets);
        if (components.isEmpty()) {
            throw templateException("AI 没有提取到可用模块。");
        }
        if (components.stream().noneMatch(item -> "page_container".equals(((TemplatePayloadObject) item).string("component_type")))) {
            components.add(0, pageContainerComponent(cleanHtml, templateId, assets));
        }
        components = curateTemplateComponentsForReuse(components);
        components = attachComponentHierarchy(components);
        components = resolveComponentAssetRefs(components, assets);
        assets = pruneUnusedAssets(finalizeAssetsUsage(assets, components));
        TemplatePayloadObject designDna = extracted.object("design_dna") == null || extracted.object("design_dna").isEmpty()
                ? extractDesignDna(cleanHtml, category)
                : extracted.object("design_dna");
        TemplatePayloadObject slots = aggregateSlots(components);
        TemplatePayloadArray warnings = wechatWarnings(cleanHtml);
        TemplatePayloadObject templateMeta = aiTemplateMetaPayload(meta, cleanHtml, sourceFile, category, templateName, sourceKind, sourceUrl, sourceHash, templateId, warnings, extractionMode);

        TemplatePayloadObject pack = new TemplatePayloadObject();
        pack.put("template_meta", templateMeta);
        pack.put("design_dna", designDna);
        pack.put("components", components);
        pack.put("assets", assets);
        pack.put("slots", slots);
        pack.put("usage_rules", aiUsageRules(components, extractionMode));
        pack.put("composition_blueprint", normalizeAiCompositionBlueprint(extracted, components));
        enrichTemplateStylePack(pack);
        pack.put("assembly_index", assemblyIndex(pack));
        pack.put("quality_score", qualityScore(components, assets, warnings));
        pack.put("extraction_validation", extractionValidation(templateId, components, warnings));
        pack.put("extraction_report", extractionReport(components, assets, slots, warnings));
        pack.put("asset_pack_manifest", aiAssetPackManifest(templateId, extractionStrategy, sourceKind, sourceFile, fallbackReason));
        TemplatePayloadObject storage = new TemplatePayloadObject();
        storage.put("style_pack_path", "style_packs/" + templateId + ".json");
        storage.put("registry_dir", "design_asset_registry");
        pack.put("storage", storage);
        pack.put("asset_preview_html", buildAssetPreviewHtml(pack));
        return pack;
    }

    /**
     * 构造 AI 模板提取输入。
     *
     * @param html         模板 HTML
     * @param sourceFile   模板相对路径
     * @param category     模板分类
     * @param templateName 模板名称
     * @param sourceKind   来源类型
     * @return 模型输入 JSON
     */
    private TemplatePayloadObject aiTemplatePromptPayload(String html, String sourceFile, String category, String templateName, String sourceKind, TemplatePayloadArray parserAssets) {
        TemplatePayloadArray topLevelBlocks = aiBlockFragments(html);
        TemplatePayloadObject payload = new TemplatePayloadObject();
        payload.put("template_name", TemplatePayloads.blankDefault(templateName, "未命名模板"));
        payload.put("category", TemplatePayloads.blankDefault(category, "其他模板"));
        payload.put("source_file", TemplatePayloads.valueOrEmpty(sourceFile));
        payload.put("source_kind", TemplatePayloads.valueOrEmpty(sourceKind));
        payload.put("goal", "直接提取微信公众号模板资产包，输出 design_dna、components、assets、composition_blueprint");
        payload.put("block_outline", aiBlockOutlineFromFragments(topLevelBlocks));
        payload.put("top_level_sections", aiTopLevelSections(topLevelBlocks));
        payload.put("reusable_fragment_hints", aiReusableFragmentHints(topLevelBlocks));
        payload.put("svg_catalog", aiSvgCatalog(parserAssets));
        payload.put("pattern_hints", aiPatternHints(html));
        payload.put("asset_candidates", aiAssetCandidates(parserAssets));
        payload.put("rendered_html", clipText(compactHtml(html), 6000));
        return payload;
    }

    /**
     * 构造多阶段 AI 模板提取的源目录。
     *
     * @param html         模板 HTML
     * @param parserAssets 本地解析资产
     * @return 源目录
     */
    private TemplatePayloadObject aiTemplateSourceCatalog(String html, TemplatePayloadArray parserAssets) {
        TemplatePayloadArray blocks = aiBlockFragments(html);
        TemplatePayloadArray fragments = aiSpecialFragmentsFromBlocks(blocks);
        TemplatePayloadArray topLevelBlocks = new TemplatePayloadArray();
        for (Object value : blocks) {
            if (!(value instanceof TemplatePayloadObject block)) {
                continue;
            }
            TemplatePayloadObject item = new TemplatePayloadObject();
            item.put("id", block.intValue("block_id"));
            item.put("index", block.intValue("index"));
            item.put("block_id", block.intValue("block_id"));
            item.put("source_kind", block.string("source_kind"));
            item.put("tag", block.string("tag"));
            item.put("heading", block.string("heading"));
            item.put("text_excerpt", block.string("text_excerpt"));
            item.put("signals", block.array("signals") == null ? new TemplatePayloadArray() : block.array("signals"));
            item.put("has_svg", block.booleanValue("has_svg"));
            item.put("has_image", block.booleanValue("has_image"));
            item.put("has_animation", block.booleanValue("has_animation"));
            item.put("html_excerpt", clipText(block.string("raw_html"), 1600));
            item.put("raw_html", block.string("raw_html"));
            topLevelBlocks.add(item);
        }
        TemplatePayloadArray reusableFragments = new TemplatePayloadArray();
        for (Object value : fragments) {
            if (!(value instanceof TemplatePayloadObject fragment)) {
                continue;
            }
            TemplatePayloadObject item = new TemplatePayloadObject();
            item.put("id", fragment.intValue("fragment_id"));
            item.put("index", fragment.intValue("index"));
            item.put("fragment_id", fragment.intValue("fragment_id"));
            item.put("source_block_id", fragment.intValue("source_block_id"));
            item.put("source_kind", fragment.string("source_kind"));
            item.put("tag", fragment.string("tag"));
            item.put("heading", fragment.string("heading"));
            item.put("signals", fragment.array("signals") == null ? new TemplatePayloadArray() : fragment.array("signals"));
            item.put("text_excerpt", fragment.string("text_excerpt"));
            item.put("html_excerpt", clipText(fragment.string("raw_html"), 1000));
            item.put("raw_html", fragment.string("raw_html"));
            reusableFragments.add(item);
        }
        TemplatePayloadObject catalog = new TemplatePayloadObject();
        catalog.put("top_level_blocks", topLevelBlocks);
        catalog.put("fragments", reusableFragments);
        catalog.put("asset_candidates", aiAssetCandidates(parserAssets));
        return catalog;
    }

    /**
     * 构造多阶段规划器输入。
     *
     * @param html          模板 HTML
     * @param sourceFile    模板相对路径
     * @param category      模板分类
     * @param templateName  模板名称
     * @param sourceKind    来源类型
     * @param templateId    模板 ID
     * @param sourceCatalog 源目录
     * @return 规划器输入
     */
    private TemplatePayloadObject aiPlanningPromptPayload(String html, String sourceFile, String category, String templateName, String sourceKind, String templateId, TemplatePayloadObject sourceCatalog) {
        TemplatePayloadObject payload = new TemplatePayloadObject();
        payload.put("template_id", templateId);
        payload.put("template_name", TemplatePayloads.blankDefault(templateName, "未命名模板"));
        payload.put("category", TemplatePayloads.blankDefault(category, "其他模板"));
        payload.put("source_file", TemplatePayloads.valueOrEmpty(sourceFile));
        payload.put("source_kind", TemplatePayloads.valueOrEmpty(sourceKind));
        payload.put("goal", "先规划微信公众号模板资产家族，再交给 worker 生成最终组件包。");
        payload.put("top_level_blocks", sourceCatalog.array("top_level_blocks"));
        payload.put("fragments", sourceCatalog.array("fragments"));
        payload.put("asset_candidates", sourceCatalog.array("asset_candidates"));
        payload.put("rendered_html", clipText(compactHtml(html), 20000));
        return payload;
    }

    /**
     * 构造整模板切片规划输入和源码目录。
     *
     * @param html         模板 HTML
     * @param sourceFile   模板相对路径
     * @param category     模板分类
     * @param templateName 模板名称
     * @param sourceKind   来源类型
     * @param templateId   模板 ID
     * @param parserAssets 本地解析资产
     * @return 规划输入和源码目录
     */
    private TemplatePayloadObject aiTemplateLocatorPromptPayload(String html, String sourceFile, String category, String templateName, String sourceKind, String templateId, TemplatePayloadArray parserAssets) {
        TemplatePayloadObject locatorCatalog = aiDomLocatorCatalog(html);
        TemplatePayloadArray candidates = locatorCatalog.array("candidates") == null ? new TemplatePayloadArray() : locatorCatalog.array("candidates");
        TemplatePayloadObject templateSummary = new TemplatePayloadObject();
        templateSummary.put("template_id", templateId);
        templateSummary.put("template_name", TemplatePayloads.blankDefault(templateName, "未命名模板"));
        templateSummary.put("category", TemplatePayloads.blankDefault(category, "其他模板"));
        templateSummary.put("source_file", TemplatePayloads.valueOrEmpty(sourceFile));
        templateSummary.put("source_kind", TemplatePayloads.valueOrEmpty(sourceKind));
        templateSummary.put("pattern_hints", toJsonArray(List.of(layoutType(html), contentDensity(html))));

        TemplatePayloadObject promptPayload = new TemplatePayloadObject();
        promptPayload.put("template_summary", templateSummary);
        promptPayload.put("template_html_with_node_ids", clipText(compactHtml(locatorCatalog.string("annotated_html")), 60000));
        promptPayload.put("node_locator_map", locatorPromptView(candidates));
        promptPayload.put("asset_candidates", aiAssetCandidates(parserAssets));

        TemplatePayloadObject sourceCatalog = new TemplatePayloadObject();
        sourceCatalog.put("asset_candidates", parserAssets == null ? new TemplatePayloadArray() : parserAssets);
        sourceCatalog.put("candidates", candidates);
        sourceCatalog.put("locator_count", candidates.size());

        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("prompt_payload", promptPayload);
        result.put("source_catalog", sourceCatalog);
        return result;
    }

    /**
     * 构造可供模型定位的 DOM 节点目录和带节点 ID 的 HTML。
     *
     * @param html 模板 HTML
     * @return 节点目录和标注后的 HTML
     */
    private TemplatePayloadObject aiDomLocatorCatalog(String html) {
        Document document = Jsoup.parseBodyFragment(TemplatePayloads.valueOrEmpty(html));
        document.outputSettings().prettyPrint(false);
        document.select("script,style,noscript").remove();

        List<Element> nodes = new ArrayList<>();
        for (Element element : document.getAllElements()) {
            if (locatorNodeShouldMap(element)) {
                nodes.add(element);
            }
        }

        Map<Element, String> nodeIds = new IdentityHashMap<>();
        int sequence = 1;
        for (Element element : nodes) {
            String nodeId = "node_%04d".formatted(sequence++);
            nodeIds.put(element, nodeId);
            element.attr("data-pip-node-id", nodeId);
        }

        TemplatePayloadArray candidates = new TemplatePayloadArray();
        for (int i = 0; i < nodes.size(); i++) {
            candidates.add(locatorCandidate(nodes.get(i), nodeIds, i + 1));
        }

        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("candidates", candidates);
        result.put("annotated_html", document.body() == null ? document.outerHtml() : document.body().html());
        return result;
    }

    /**
     * 判断 DOM 节点是否应提供给模型作为可切片坐标。
     *
     * @param element DOM 节点
     * @return 是否需要映射
     */
    private boolean locatorNodeShouldMap(Element element) {
        String tagName = element == null ? "" : element.tagName().toLowerCase(Locale.ROOT);
        if (!LOCATOR_NODE_TAGS.contains(tagName) || isInsideSvgNode(element)) {
            return false;
        }
        if ("div".equals(tagName) && element.text().trim().isBlank()
                && element.selectFirst("svg,img,table,ul,ol,blockquote") == null) {
            return false;
        }
        return true;
    }

    /**
     * 判断节点是否处在 SVG 内部。
     *
     * @param element DOM 节点
     * @return 是否位于 SVG 内部
     */
    private boolean isInsideSvgNode(Element element) {
        if (element == null) {
            return false;
        }
        for (Element parent : element.parents()) {
            if ("svg".equalsIgnoreCase(parent.tagName())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 构造单个节点定位记录。
     *
     * @param element DOM 节点
     * @param nodeIds 节点 ID 映射
     * @param index   DOM 顺序
     * @return 节点定位记录
     */
    private TemplatePayloadObject locatorCandidate(Element element, Map<Element, String> nodeIds, int index) {
        String nodeId = nodeIds.getOrDefault(element, "");
        TemplatePayloadArray ancestors = new TemplatePayloadArray();
        for (Element parent : element.parents()) {
            String parentNodeId = nodeIds.get(parent);
            if (parentNodeId != null && !parentNodeId.isBlank()) {
                ancestors.add(parentNodeId);
            }
        }
        String parentId = ancestors.isEmpty() ? "" : ancestors.string(0);
        String rawHtml = stripLocatorAttrs(element.outerHtml());
        TemplatePayloadObject candidate = new TemplatePayloadObject();
        candidate.put("candidate_id", nodeId);
        candidate.put("node_id", nodeId);
        candidate.put("parent_id", TemplatePayloads.valueOrEmpty(parentId));
        candidate.put("ancestor_ids", ancestors);
        candidate.put("dom_path", locatorDomPath(element));
        candidate.put("source_kind", "locator_node");
        candidate.put("source_index", index);
        candidate.put("dom_order", index);
        candidate.put("depth", element.parents().size());
        candidate.put("tag_name", element.tagName());
        candidate.put("heading", aiSourceHeading(rawHtml));
        candidate.put("text_excerpt", clipText(plainText(rawHtml), 220));
        candidate.put("visual_signals", aiFragmentSignals(rawHtml));
        candidate.put("style_context", locatorStyleContext(rawHtml));
        candidate.put("contains", locatorContains(rawHtml));
        candidate.put("raw_html", rawHtml);
        candidate.put("html_excerpt", clipText(rawHtml, 900));
        return candidate;
    }

    /**
     * 构造节点路径描述。
     *
     * @param element DOM 节点
     * @return 路径描述
     */
    private String locatorDomPath(Element element) {
        List<String> parts = new ArrayList<>();
        Element current = element;
        while (current != null && !current.tagName().startsWith("#")) {
            String tagName = current.tagName();
            Element parent = current.parent();
            int sameTagCount = 0;
            int sameTagIndex = 0;
            if (parent != null) {
                for (Element child : parent.children()) {
                    if (tagName.equals(child.tagName())) {
                        sameTagCount++;
                        if (child == current) {
                            sameTagIndex = sameTagCount;
                        }
                    }
                }
            }
            parts.add(sameTagCount > 1 ? tagName + ":nth-of-type(" + Math.max(1, sameTagIndex) + ")" : tagName);
            current = parent;
        }
        int from = Math.max(0, parts.size() - 8);
        List<String> selected = parts.subList(from, parts.size());
        List<String> reversed = new ArrayList<>();
        for (int i = selected.size() - 1; i >= 0; i--) {
            reversed.add(selected.get(i));
        }
        return String.join(" > ", reversed);
    }

    /**
     * 构造给模型看的节点目录，去掉完整 HTML。
     *
     * @param candidates 完整节点目录
     * @return 提示词节点目录
     */
    private TemplatePayloadArray locatorPromptView(TemplatePayloadArray candidates) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        for (Object value : candidates == null ? new TemplatePayloadArray() : candidates) {
            if (!(value instanceof TemplatePayloadObject candidate)) {
                continue;
            }
            TemplatePayloadObject item = new TemplatePayloadObject(candidate);
            item.remove("raw_html");
            result.add(item);
        }
        return result;
    }

    /**
     * 在模板片段上标注节点 ID，供模型理解坐标。
     *
     * @param html       模板 HTML
     * @param candidates 节点目录
     * @return 带节点 ID 的模板 HTML
     */
    private String annotateTemplateHtmlWithLocatorIds(String html, TemplatePayloadArray candidates) {
        String annotated = stripNoise(html);
        for (Object value : candidates == null ? new TemplatePayloadArray() : candidates) {
            if (!(value instanceof TemplatePayloadObject candidate)) {
                continue;
            }
            String rawHtml = text(candidate.get("raw_html"));
            String nodeId = text(candidate.get("node_id"));
            if (rawHtml.isBlank() || nodeId.isBlank()) {
                continue;
            }
            int index = annotated.indexOf(rawHtml);
            if (index < 0) {
                continue;
            }
            annotated = annotated.substring(0, index) + addLocatorAttribute(rawHtml, nodeId) + annotated.substring(index + rawHtml.length());
        }
        return annotated;
    }

    /**
     * 给片段首个标签加节点 ID 属性。
     *
     * @param html   HTML 片段
     * @param nodeId 节点 ID
     * @return 标注后的 HTML
     */
    private String addLocatorAttribute(String html, String nodeId) {
        Matcher matcher = Pattern.compile("(?is)^\\s*<([a-z0-9-]+)(\\s|>|/)").matcher(TemplatePayloads.valueOrEmpty(html));
        if (!matcher.find()) {
            return html;
        }
        int insertAt = matcher.start(2);
        return html.substring(0, insertAt) + " data-pip-node-id=\"" + escapeHtml(nodeId) + "\"" + html.substring(insertAt);
    }

    /**
     * 构造节点样式上下文。
     *
     * @param html HTML 片段
     * @return 样式上下文
     */
    private TemplatePayloadObject locatorStyleContext(String html) {
        String style = firstStyleAttribute(html);
        TemplatePayloadObject context = new TemplatePayloadObject();
        context.put("display", cssPropertyValue(style, "display"));
        context.put("background", cssPropertyValue(style, "background"));
        context.put("color", cssPropertyValue(style, "color"));
        context.put("padding", cssPropertyValue(style, "padding"));
        context.put("margin", cssPropertyValue(style, "margin"));
        context.put("border", firstNonBlank(cssPropertyValue(style, "border"), cssPropertyValue(style, "border-left")));
        context.put("border_radius", cssPropertyValue(style, "border-radius"));
        context.put("box_shadow", cssPropertyValue(style, "box-shadow"));
        context.put("has_inline_style", !style.isBlank());
        return context;
    }

    /**
     * 从 style 文本中读取指定属性。
     *
     * @param style    style 文本
     * @param property 属性名
     * @return 属性值
     */
    private String cssPropertyValue(String style, String property) {
        Matcher matcher = Pattern.compile("(?i)(?:^|;)\\s*" + Pattern.quote(property) + "\\s*:\\s*([^;]+)").matcher(TemplatePayloads.valueOrEmpty(style));
        return matcher.find() ? matcher.group(1).trim() : "";
    }

    /**
     * 构造节点包含内容摘要。
     *
     * @param html HTML 片段
     * @return 包含内容摘要
     */
    private TemplatePayloadObject locatorContains(String html) {
        String lower = TemplatePayloads.valueOrEmpty(html).toLowerCase(Locale.ROOT);
        TemplatePayloadObject contains = new TemplatePayloadObject();
        contains.put("svg", lower.contains("<svg"));
        contains.put("img", lower.contains("<img"));
        contains.put("table", lower.contains("<table"));
        contains.put("animate", containsAny(lower, "<animate", "<animatemotion", "animation:"));
        contains.put("list", containsAny(lower, "<ul", "<ol", "<li"));
        contains.put("heading", Pattern.compile("(?is)<h[1-4]\\b").matcher(lower).find());
        contains.put("quote", lower.contains("<blockquote") || aiQuoteLikeFragment(html));
        contains.put("text_length", plainText(html).length());
        return contains;
    }

    /**
     * 解析普通 AI JSON 对象，失败时请求策略模型修复一次。
     *
     * @param raw          模型原始文本
     * @param user         当前用户
     * @param errorMessage 解析失败消息
     * @return JSON 对象
     */
    private TemplatePayloadObject parseAiJsonObjectWithRepair(String raw, UserRefDTO user, String errorMessage) {
        TemplatePayloadObject parsed = parseAiJsonObject(raw);
        if (parsed != null) {
            return parsed;
        }
        String repairRaw = textModelRuntimeService.invokeText(
                user,
                TextModelRuntimeService.ROLE_STRATEGY,
                AI_JSON_REPAIR_SYSTEM_PROMPT,
                "请把下面内容修成合法 JSON，并保持原语义，不要新增大段内容：\n" + aiJsonRepairInput(raw),
                0,
                5000,
                120
        );
        parsed = parseAiJsonObject(repairRaw);
        if (parsed != null) {
            return parsed;
        }
        throw templateException(errorMessage);
    }

    /**
     * 解析普通 AI JSON 对象，不做结构约束。
     *
     * @param raw 模型原始文本
     * @return JSON 对象，解析失败时返回 null
     */
    private TemplatePayloadObject parseAiJsonObject(String raw) {
        for (String candidate : aiJsonCandidates(raw)) {
            for (String variant : aiJsonParseVariants(candidate)) {
                try {
                    return TemplatePayloadObject.parse(variant);
                } catch (Exception ignored) {
                    // 继续尝试下一种截取方式。
                }
            }
        }
        return null;
    }

    /**
     * 归一化规划器输出。
     *
     * @param raw           规划器输出
     * @param sourceCatalog 源目录
     * @return 规划清单
     */
    private TemplatePayloadObject normalizePlanningManifest(TemplatePayloadObject raw, TemplatePayloadObject sourceCatalog) {
        TemplatePayloadObject result = raw == null ? new TemplatePayloadObject() : new TemplatePayloadObject(raw);
        result.put("template_meta_hint", raw == null || raw.object("template_meta_hint") == null ? new TemplatePayloadObject() : raw.object("template_meta_hint"));
        result.put("component_families", normalizePlanningFamilies(raw == null ? null : raw.array("component_families")));
        result.put("asset_families", raw == null || raw.array("asset_families") == null ? new TemplatePayloadArray() : raw.array("asset_families"));
        result.put("blueprint_hint", raw == null || raw.array("blueprint_hint") == null ? new TemplatePayloadArray() : raw.array("blueprint_hint"));
        result.put("source_stats", aiSourceStats(sourceCatalog));
        return result;
    }

    /**
     * 归一化规划组件家族。
     *
     * @param families 原始组件家族
     * @return 组件家族数组
     */
    private TemplatePayloadArray normalizePlanningFamilies(TemplatePayloadArray families) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        if (families == null || families.isEmpty()) {
            return result;
        }
        int sequence = 1;
        for (Object value : families) {
            if (!(value instanceof TemplatePayloadObject family) || sequence > 80) {
                continue;
            }
            TemplatePayloadObject normalized = new TemplatePayloadObject(family);
            String componentType = safeToken(firstNonBlank(text(family.get("component_type")), text(family.get("module_type")), text(family.get("type"))), "section_card");
            if (!AI_COMPONENT_TYPES.contains(componentType)) {
                componentType = "section_card";
            }
            normalized.put("family_id", safeToken(firstNonBlank(text(family.get("family_id")), text(family.get("component_id")), "family_" + sequence), "family_" + sequence));
            normalized.put("component_type", componentType);
            normalized.put("importance", normalizeChoice(family.get("importance"), Set.of("high", "medium", "normal"), "normal"));
            normalized.put("repeatable", family.booleanObject("repeatable") == null ? defaultRepeatable(componentType) : family.booleanValue("repeatable"));
            normalized.put("top_level_block_ids", aiIntegerJsonArray(firstNonBlankValue(family, "top_level_block_ids", "block_ids", "block_indexes")));
            normalized.put("fragment_ids", aiIntegerJsonArray(firstNonBlankValue(family, "fragment_ids", "index")));
            normalized.put("dom_order", sequence);
            result.add(normalized);
            sequence++;
        }
        return result;
    }

    /**
     * 读取对象中第一项非空字段值。
     *
     * @param object 字段来源
     * @param keys   候选字段名
     * @return 字段值
     */
    private Object firstNonBlankValue(TemplatePayloadObject object, String... keys) {
        if (object == null) {
            return null;
        }
        for (String key : keys) {
            Object value = object.get(key);
            if (value instanceof TemplatePayloadArray array && !array.isEmpty()) {
                return array;
            }
            if (!text(value).isBlank()) {
                return value;
            }
        }
        return null;
    }

    /**
     * 把模型返回值转成整数 JSON 数组。
     *
     * @param value 模型返回值
     * @return 整数数组
     */
    private TemplatePayloadArray aiIntegerJsonArray(Object value) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        for (Integer item : aiIntegerList(value)) {
            if (!result.contains(item)) {
                result.add(item);
            }
        }
        return result;
    }

    /**
     * 归一化整模板切片规划结果。
     *
     * @param raw        模型原始规划
     * @param candidates 节点目录
     * @return 归一化规划
     */
    private TemplatePayloadObject normalizeExecutableSlicePlan(TemplatePayloadObject raw, TemplatePayloadArray candidates) {
        TemplatePayloadObject data = raw == null ? new TemplatePayloadObject() : raw;
        Map<String, TemplatePayloadObject> candidateMap = candidateMapById(candidates);
        TemplatePayloadArray components = new TemplatePayloadArray();
        TemplatePayloadArray rawComponents = data.array("components") == null ? new TemplatePayloadArray() : data.array("components");
        Set<String> seenKeys = new HashSet<>();
        int sequence = 1;
        for (Object value : rawComponents) {
            if (!(value instanceof TemplatePayloadObject item) || sequence > 80) {
                continue;
            }
            TemplatePayloadObject component = normalizeExecutableComponent(item, candidateMap, sequence);
            if (component.isEmpty()) {
                continue;
            }
            String componentKey = text(component.get("component_key"));
            if (!seenKeys.add(componentKey)) {
                component.put("component_key", componentKey + "_" + "%03d".formatted(sequence));
            }
            components.add(component);
            sequence++;
        }
        components.sort(Comparator.comparingInt(item -> intValue(((TemplatePayloadObject) item).get("dom_order")) <= 0 ? 999999 : intValue(((TemplatePayloadObject) item).get("dom_order"))));
        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("style_summary", data.object("style_summary") == null ? new TemplatePayloadObject() : data.object("style_summary"));
        result.put("components", components);
        result.put("assets", data.array("assets") == null ? new TemplatePayloadArray() : data.array("assets"));
        result.put("composition_blueprint", data.array("composition_blueprint") == null ? new TemplatePayloadArray() : data.array("composition_blueprint"));
        return result;
    }

    /**
     * 归一化单个可执行切片组件规划。
     *
     * @param item         模型组件规划
     * @param candidateMap 节点索引
     * @param sequence     序号
     * @return 组件规划
     */
    private TemplatePayloadObject normalizeExecutableComponent(TemplatePayloadObject item, Map<String, TemplatePayloadObject> candidateMap, int sequence) {
        String componentType = safeToken(text(item.get("component_type")), "");
        if (!TEMPLATE_INSERTABLE_COMPONENT_TYPES.contains(componentType) || "page_container".equals(componentType)) {
            return new TemplatePayloadObject();
        }
        TemplatePayloadObject source = item.object("source") == null ? new TemplatePayloadObject() : item.object("source");
        String startId = normalizeCandidateId(firstNonBlank(text(source.get("start_node_id")), text(source.get("start_candidate_id"))), candidateMap);
        String endId = normalizeCandidateId(firstNonBlank(text(source.get("end_node_id")), text(source.get("end_candidate_id"))), candidateMap);
        String primaryId = normalizeCandidateId(firstNonBlank(
                text(source.get("primary_node_id")),
                text(source.get("primary_candidate_id")),
                text(source.get("primary_id")),
                startId
        ), candidateMap);
        TemplatePayloadArray rawIncludeIds = firstNonBlankArray(source, "include_node_ids", "include_candidate_ids", "node_ids", "candidate_ids");
        List<String> explicitIds = normalizeCandidateIds(rawIncludeIds, candidateMap, rawIncludeIds.isEmpty() ? "" : primaryId);
        List<String> rangeIds = startId.isBlank() ? List.of() : candidateIdsInRange(startId, endId, candidateMap);
        List<String> includeIds = dedupeNestedCandidateIds(explicitIds.isEmpty() ? (rangeIds.isEmpty() ? (primaryId.isBlank() ? List.of() : List.of(primaryId)) : rangeIds) : explicitIds, candidateMap);
        if (includeIds.isEmpty()) {
            return new TemplatePayloadObject();
        }
        TemplatePayloadObject styleDependency = item.object("style_dependency") == null ? new TemplatePayloadObject() : item.object("style_dependency");
        String requiredAncestorId = normalizeCandidateId(firstNonBlank(text(source.get("required_wrapper_node_id")), text(source.get("required_ancestor_id"))), candidateMap);
        if (requiredAncestorId.isBlank() && Boolean.TRUE.equals(styleDependency.booleanObject("needs_parent_wrapper"))) {
            requiredAncestorId = text(candidateMap.get(includeIds.get(0)).get("parent_id"));
        }
        String componentKey = safeToken(text(item.get("component_key")), componentType + "_" + "%03d".formatted(sequence));
        TemplatePayloadObject dedupe = item.object("dedupe") == null ? new TemplatePayloadObject() : item.object("dedupe");
        TemplatePayloadObject normalizedSource = new TemplatePayloadObject();
        normalizedSource.put("primary_candidate_id", primaryId.isBlank() ? includeIds.get(0) : primaryId);
        normalizedSource.put("include_candidate_ids", toJsonArray(includeIds));
        normalizedSource.put("required_ancestor_id", requiredAncestorId);
        normalizedSource.put("slice_mode", normalizeSliceMode(source.get("slice_mode")));
        normalizedSource.put("start_node_id", startId);
        normalizedSource.put("end_node_id", endId);

        TemplatePayloadObject component = new TemplatePayloadObject();
        component.put("component_key", componentKey);
        component.put("component_type", componentType);
        component.put("component_name", TemplatePayloads.blankDefault(item.get("component_name"), componentDisplayName(componentType)));
        component.put("usage_scene", TemplatePayloads.blankDefault(item.get("usage_scene"), componentReuseRole(componentType)));
        component.put("source", normalizedSource);
        component.put("boundary", item.object("boundary") == null ? new TemplatePayloadObject() : item.object("boundary"));
        component.put("style_dependency", styleDependency);
        component.put("slot_plan", item.array("slot_plan") == null ? new TemplatePayloadArray() : item.array("slot_plan"));
        component.put("dedupe", dedupe);
        component.put("quality_constraints", item.object("quality_constraints") == null ? new TemplatePayloadObject() : item.object("quality_constraints"));
        component.put("repeatable", dedupe.booleanObject("repeatable") == null ? defaultRepeatable(componentType) : dedupe.booleanValue("repeatable"));
        component.put("dom_order", executableDomOrder(includeIds, candidateMap, sequence));
        return component;
    }

    /**
     * 构造节点 ID 到节点记录的索引。
     *
     * @param candidates 节点目录
     * @return 节点索引
     */
    private Map<String, TemplatePayloadObject> candidateMapById(TemplatePayloadArray candidates) {
        Map<String, TemplatePayloadObject> result = new LinkedHashMap<>();
        for (Object value : candidates == null ? new TemplatePayloadArray() : candidates) {
            if (!(value instanceof TemplatePayloadObject candidate)) {
                continue;
            }
            String candidateId = safeToken(firstNonBlank(text(candidate.get("candidate_id")), text(candidate.get("node_id"))), "");
            if (!candidateId.isBlank()) {
                result.put(candidateId, candidate);
            }
        }
        return result;
    }

    /**
     * 归一化节点 ID。
     *
     * @param value        原始节点 ID
     * @param candidateMap 节点索引
     * @return 有效节点 ID
     */
    private String normalizeCandidateId(String value, Map<String, TemplatePayloadObject> candidateMap) {
        String key = safeToken(value, "");
        return candidateMap.containsKey(key) ? key : "";
    }

    /**
     * 归一化节点 ID 列表。
     *
     * @param raw          原始节点 ID 列表
     * @param candidateMap 节点索引
     * @param primaryId    主节点 ID
     * @return 有效节点 ID 列表
     */
    private List<String> normalizeCandidateIds(TemplatePayloadArray raw, Map<String, TemplatePayloadObject> candidateMap, String primaryId) {
        List<String> result = new ArrayList<>();
        if (!text(primaryId).isBlank() && candidateMap.containsKey(primaryId)) {
            result.add(primaryId);
        }
        for (Object value : raw == null ? new TemplatePayloadArray() : raw) {
            String candidateId = normalizeCandidateId(text(value), candidateMap);
            if (!candidateId.isBlank() && !result.contains(candidateId)) {
                result.add(candidateId);
            }
        }
        return result;
    }

    /**
     * 读取对象中的第一个非空数组。
     *
     * @param object 来源对象
     * @param keys   字段名
     * @return 数组
     */
    private TemplatePayloadArray firstNonBlankArray(TemplatePayloadObject object, String... keys) {
        if (object == null) {
            return new TemplatePayloadArray();
        }
        for (String key : keys) {
            Object value = object.get(key);
            if (value instanceof TemplatePayloadArray array && !array.isEmpty()) {
                return array;
            }
            String text = text(value);
            if (!text.isBlank()) {
                TemplatePayloadArray result = new TemplatePayloadArray();
                for (String part : text.split("[,，、/|\\s]+")) {
                    if (!part.isBlank()) {
                        result.add(part);
                    }
                }
                return result;
            }
        }
        return new TemplatePayloadArray();
    }

    /**
     * 查询起止节点之间的节点 ID。
     *
     * @param startId      起点节点 ID
     * @param endId        终点节点 ID
     * @param candidateMap 节点索引
     * @return 节点 ID 列表
     */
    private List<String> candidateIdsInRange(String startId, String endId, Map<String, TemplatePayloadObject> candidateMap) {
        if (startId.isBlank() || !candidateMap.containsKey(startId)) {
            return List.of();
        }
        String normalizedEnd = endId.isBlank() ? startId : endId;
        if (!candidateMap.containsKey(normalizedEnd)) {
            normalizedEnd = startId;
        }
        int startOrder = intValue(candidateMap.get(startId).get("dom_order"));
        int endOrder = intValue(candidateMap.get(normalizedEnd).get("dom_order"));
        int low = Math.min(startOrder, endOrder);
        int high = Math.max(startOrder, endOrder);
        List<String> result = new ArrayList<>();
        candidateMap.entrySet().stream()
                .sorted(Comparator.comparingInt(entry -> intValue(entry.getValue().get("dom_order"))))
                .forEach(entry -> {
                    int order = intValue(entry.getValue().get("dom_order"));
                    if (order >= low && order <= high) {
                        result.add(entry.getKey());
                    }
                });
        return result;
    }

    /**
     * 去掉已被父节点覆盖的子节点。
     *
     * @param ids          节点 ID
     * @param candidateMap 节点索引
     * @return 去重后的节点 ID
     */
    private List<String> dedupeNestedCandidateIds(List<String> ids, Map<String, TemplatePayloadObject> candidateMap) {
        List<String> selected = ids == null ? List.of() : ids.stream().filter(candidateMap::containsKey).distinct().toList();
        Set<String> selectedSet = new HashSet<>(selected);
        List<String> result = new ArrayList<>();
        for (String candidateId : selected) {
            TemplatePayloadArray ancestors = candidateMap.get(candidateId).array("ancestor_ids");
            boolean covered = false;
            for (Object value : ancestors == null ? new TemplatePayloadArray() : ancestors) {
                if (selectedSet.contains(safeToken(text(value), ""))) {
                    covered = true;
                    break;
                }
            }
            if (!covered && !result.contains(candidateId)) {
                result.add(candidateId);
            }
        }
        return result;
    }

    /**
     * 归一化切片模式。
     *
     * @param value 原始切片模式
     * @return 切片模式
     */
    private String normalizeSliceMode(Object value) {
        return switch (safeToken(text(value), "candidate_outer_html")) {
            case "node_outer_html", "candidate_outer_html" -> "candidate_outer_html";
            case "range_outer_html", "merge_nodes", "merge_candidates" -> "merge_candidates";
            case "wrapper_wrapped", "ancestor_wrapped" -> "ancestor_wrapped";
            default -> "candidate_outer_html";
        };
    }

    /**
     * 计算组件 DOM 顺序。
     *
     * @param includeIds    组件包含节点
     * @param candidateMap  节点索引
     * @param defaultOrder  默认顺序
     * @return DOM 顺序
     */
    private int executableDomOrder(List<String> includeIds, Map<String, TemplatePayloadObject> candidateMap, int defaultOrder) {
        int result = Integer.MAX_VALUE;
        for (String candidateId : includeIds == null ? List.<String>of() : includeIds) {
            TemplatePayloadObject candidate = candidateMap.get(candidateId);
            if (candidate != null) {
                int order = intValue(candidate.get("dom_order"));
                if (order > 0) {
                    result = Math.min(result, order);
                }
            }
        }
        return result == Integer.MAX_VALUE ? defaultOrder : result;
    }

    /**
     * 按切片规划构造可落盘组件候选。
     *
     * @param plan       归一化规划
     * @param candidates 节点目录
     * @return 组件候选和切片告警
     */
    private TemplatePayloadObject buildPreparedComponentsFromExecutablePlan(TemplatePayloadObject plan, TemplatePayloadArray candidates) {
        Map<String, TemplatePayloadObject> candidateMap = candidateMapById(candidates);
        TemplatePayloadArray result = new TemplatePayloadArray();
        TemplatePayloadArray warnings = new TemplatePayloadArray();
        Set<String> seenDedupe = new HashSet<>();
        TemplatePayloadArray components = plan == null || plan.array("components") == null ? new TemplatePayloadArray() : plan.array("components");
        int sequence = 1;
        for (Object value : components) {
            if (!(value instanceof TemplatePayloadObject component)) {
                continue;
            }
            TemplatePayloadObject dedupe = component.object("dedupe") == null ? new TemplatePayloadObject() : component.object("dedupe");
            String dedupeKey = safeToken(firstNonBlank(text(dedupe.get("group_key")), text(component.get("component_key"))), "");
            String keepPolicy = text(dedupe.get("keep_policy"));
            if (!dedupeKey.isBlank() && seenDedupe.contains(dedupeKey) && !"keep_each_icon_variant".equals(keepPolicy)) {
                continue;
            }
            if (!dedupeKey.isBlank()) {
                seenDedupe.add(dedupeKey);
            }
            TemplatePayloadObject sliced = executableComponentHtml(component, candidateMap);
            String rawHtml = text(sliced.get("html"));
            TemplatePayloadArray localWarnings = sliced.array("warnings") == null ? new TemplatePayloadArray() : sliced.array("warnings");
            for (Object warning : localWarnings) {
                warnings.add(firstNonBlank(text(component.get("component_name")), text(component.get("component_key"))) + "：" + text(warning));
            }
            if (rawHtml.isBlank()) {
                warnings.add(firstNonBlank(text(component.get("component_name")), text(component.get("component_key"))) + " 没有得到有效切片。");
                continue;
            }
            TemplatePayloadObject placeholderized = placeholderizedComponent(rawHtml, text(component.get("component_type")));
            String normalizedHtml = text(placeholderized.get("html"));
            if (normalizedHtml.isBlank()) {
                warnings.add(firstNonBlank(text(component.get("component_name")), text(component.get("component_key"))) + " 槽位化失败。");
                continue;
            }
            TemplatePayloadObject prepared = new TemplatePayloadObject();
            prepared.put("component_key", component.get("component_key"));
            prepared.put("component_type", component.get("component_type"));
            prepared.put("component_name", component.get("component_name"));
            prepared.put("component_role", component.get("usage_scene"));
            prepared.put("raw_html", rawHtml);
            prepared.put("normalized_html", normalizedHtml);
            prepared.put("wechat_safe_html", normalizedHtml);
            prepared.put("repeatable", component.booleanObject("repeatable") == null ? defaultRepeatable(text(component.get("component_type"))) : component.booleanValue("repeatable"));
            prepared.put("allowed_positions", usagePositions(text(component.get("component_type"))));
            prepared.put("visual_weight", defaultVisualWeight(text(component.get("component_type")), rawHtml));
            prepared.put("slots", placeholderized.object("slots") == null ? componentSlots(text(component.get("component_type"))) : placeholderized.object("slots"));
            prepared.put("style_tokens", new TemplatePayloadObject());
            prepared.put("notes", executableComponentNotes(component, localWarnings));
            prepared.put("dedupe_reason", dedupeKey.isBlank() ? "" : "智能切片规划去重。");
            prepared.put("source_text_excerpt", clipText(plainText(rawHtml), 180));
            prepared.put("dom_order", intValue(component.get("dom_order")) <= 0 ? sequence : intValue(component.get("dom_order")));
            result.add(prepared);
            sequence++;
        }
        TemplatePayloadObject output = new TemplatePayloadObject();
        output.put("components", result);
        output.put("warnings", warnings);
        return output;
    }

    /**
     * 根据规划切出组件 HTML。
     *
     * @param component    组件规划
     * @param candidateMap 节点索引
     * @return HTML 和告警
     */
    private TemplatePayloadObject executableComponentHtml(TemplatePayloadObject component, Map<String, TemplatePayloadObject> candidateMap) {
        TemplatePayloadObject source = component.object("source") == null ? new TemplatePayloadObject() : component.object("source");
        TemplatePayloadArray includeIds = source.array("include_candidate_ids") == null ? new TemplatePayloadArray() : source.array("include_candidate_ids");
        List<String> ids = new ArrayList<>();
        for (Object value : includeIds) {
            String candidateId = normalizeCandidateId(text(value), candidateMap);
            if (!candidateId.isBlank() && !ids.contains(candidateId)) {
                ids.add(candidateId);
            }
        }
        ids = dedupeNestedCandidateIds(ids, candidateMap);
        TemplatePayloadArray warnings = new TemplatePayloadArray();
        if (ids.isEmpty()) {
            warnings.add("缺少有效节点坐标。");
            TemplatePayloadObject empty = new TemplatePayloadObject();
            empty.put("html", "");
            empty.put("warnings", warnings);
            return empty;
        }
        List<String> snippets = ids.stream().map(id -> text(candidateMap.get(id).get("raw_html"))).filter(item -> !item.isBlank()).toList();
        String sliceMode = text(source.get("slice_mode"));
        String html = "merge_candidates".equals(sliceMode) || snippets.size() > 1 ? mergeCandidateHtml(snippets) : sanitizeTemplateFragmentHtml(snippets.get(0));
        String ancestorId = normalizeCandidateId(text(source.get("required_ancestor_id")), candidateMap);
        TemplatePayloadObject styleDependency = component.object("style_dependency") == null ? new TemplatePayloadObject() : component.object("style_dependency");
        if (!ancestorId.isBlank() && candidateMap.containsKey(ancestorId) && !ids.contains(ancestorId)
                && ("ancestor_wrapped".equals(sliceMode) || Boolean.TRUE.equals(styleDependency.booleanObject("needs_parent_wrapper")))) {
            html = wrapSliceWithAncestorStyle(html, text(candidateMap.get(ancestorId).get("raw_html")));
        }
        html = stripLocatorAttrs(html);
        collectBoundaryWarnings(warnings, component, html);
        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("html", html);
        result.put("warnings", warnings);
        return result;
    }

    /**
     * 合并多个候选节点 HTML。
     *
     * @param snippets HTML 片段
     * @return 合并后的 HTML
     */
    private String mergeCandidateHtml(List<String> snippets) {
        StringBuilder builder = new StringBuilder();
        for (String snippet : snippets == null ? List.<String>of() : snippets) {
            String html = sanitizeTemplateFragmentHtml(snippet);
            if (!html.isBlank()) {
                builder.append(html);
            }
        }
        if (builder.isEmpty()) {
            return "";
        }
        return "<section data-template-slice-merge=\"1\" style=\"margin:0 0 20px;box-sizing:border-box;\">" + builder + "</section>";
    }

    /**
     * 用祖先节点的外层样式包裹切片。
     *
     * @param innerHtml    内部 HTML
     * @param ancestorHtml 祖先 HTML
     * @return 包裹后的 HTML
     */
    private String wrapSliceWithAncestorStyle(String innerHtml, String ancestorHtml) {
        String tag = firstTagName(ancestorHtml);
        String style = firstStyleAttribute(ancestorHtml);
        if (tag.isBlank() || style.isBlank()) {
            return sanitizeTemplateFragmentHtml(innerHtml);
        }
        return "<" + tag + " style=\"" + escapeHtml(style) + "\" data-template-slice-wrapper=\"1\">" + sanitizeTemplateFragmentHtml(innerHtml) + "</" + tag + ">";
    }

    /**
     * 移除内部节点定位属性。
     *
     * @param html HTML 片段
     * @return 清理后的 HTML
     */
    private String stripLocatorAttrs(String html) {
        return sanitizeTemplateFragmentHtml(TemplatePayloads.valueOrEmpty(html).replaceAll("(?is)\\sdata-pip-node-id\\s*=\\s*(['\"]).*?\\1", ""));
    }

    /**
     * 根据边界约束收集切片告警。
     *
     * @param warnings  告警数组
     * @param component 组件规划
     * @param html      切片 HTML
     */
    private void collectBoundaryWarnings(TemplatePayloadArray warnings, TemplatePayloadObject component, String html) {
        TemplatePayloadObject boundary = component.object("boundary") == null ? new TemplatePayloadObject() : component.object("boundary");
        for (Object token : normalizeStringArray(boundary.get("must_include"), "")) {
            if (!tokenPresentInHtml(text(token), html)) {
                warnings.add("切片可能缺少必须元素：" + text(token));
            }
        }
        for (Object token : normalizeStringArray(boundary.get("must_exclude"), "")) {
            if (tokenPresentInHtml(text(token), html)) {
                warnings.add("切片可能包含了不应包含的内容：" + text(token));
            }
        }
        TemplatePayloadObject quality = component.object("quality_constraints") == null ? new TemplatePayloadObject() : component.object("quality_constraints");
        for (String key : List.of("svg", "img", "table", "animate")) {
            String flag = "must_preserve_" + key;
            if (Boolean.TRUE.equals(quality.booleanObject(flag)) && !tokenPresentInHtml(key, html)) {
                warnings.add("切片未保留规划要求的 " + key + "。");
            }
        }
    }

    /**
     * 判断约束 token 是否出现在 HTML 中。
     *
     * @param token 约束 token
     * @param html  HTML
     * @return 是否存在
     */
    private boolean tokenPresentInHtml(String token, String html) {
        String normalizedToken = text(token).toLowerCase(Locale.ROOT);
        if (normalizedToken.isBlank()) {
            return true;
        }
        String lowerHtml = TemplatePayloads.valueOrEmpty(html).toLowerCase(Locale.ROOT);
        String text = plainText(html).toLowerCase(Locale.ROOT);
        return switch (normalizedToken) {
            case "svg", "icon" -> lowerHtml.contains("<svg");
            case "img", "image" -> lowerHtml.contains("<img");
            case "table" -> lowerHtml.contains("<table");
            case "chart" -> lowerHtml.contains("<svg") || lowerHtml.contains("<table");
            case "animate" -> containsAny(lowerHtml, "<animate", "<animatemotion", "animation:");
            case "heading" -> Pattern.compile("(?is)<h[1-4]\\b").matcher(lowerHtml).find();
            case "quote" -> lowerHtml.contains("<blockquote") || text.contains("“") || text.contains("”") || text.contains("——");
            case "list" -> containsAny(lowerHtml, "<ul", "<ol", "<li");
            case "caption" -> containsAny(text, "图注", "说明", "来源");
            case "source" -> containsAny(text, "来源", "source");
            default -> lowerHtml.contains(normalizedToken) || text.contains(normalizedToken);
        };
    }

    /**
     * 将组件 HTML 文案替换为槽位。
     *
     * @param rawHtml       原始 HTML
     * @param componentType 组件类型
     * @return 槽位化结果
     */
    private TemplatePayloadObject placeholderizedComponent(String rawHtml, String componentType) {
        String html = sanitizeTemplateFragmentHtml(rawHtml);
        TemplatePayloadObject slots = new TemplatePayloadObject();
        Matcher matcher = Pattern.compile("(?s)>([^<>]+)<").matcher(html);
        StringBuffer buffer = new StringBuffer();
        int textIndex = 1;
        while (matcher.find()) {
            String rawText = matcher.group(1);
            String plain = rawText.replaceAll("\\s+", " ").trim();
            if (plain.isBlank() || plain.matches("\\{\\{\\s*[a-zA-Z0-9_]+\\s*}}")) {
                matcher.appendReplacement(buffer, Matcher.quoteReplacement(">" + rawText + "<"));
                continue;
            }
            String slotKey = uniqueSlotKey(slots, executableSlotKeyForText(plain, componentType, textIndex));
            slots.put(slotKey, executableSlotSpec(slotKey, plain));
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(">{{" + slotKey + "}}<"));
            textIndex++;
        }
        matcher.appendTail(buffer);
        TemplatePayloadObject imageReplaced = replaceImageSourcesWithSlot(buffer.toString(), slots);
        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("html", imageReplaced.string("html"));
        result.put("slots", slots);
        return result;
    }

    /**
     * 把图片地址替换为图片槽位。
     *
     * @param html  HTML
     * @param slots 槽位定义
     * @return 替换结果
     */
    private TemplatePayloadObject replaceImageSourcesWithSlot(String html, TemplatePayloadObject slots) {
        Matcher matcher = Pattern.compile("(?is)(<img\\b[^>]*?\\s+src\\s*=\\s*)(['\"])(.*?)\\2").matcher(TemplatePayloads.valueOrEmpty(html));
        StringBuffer buffer = new StringBuffer();
        boolean changed = false;
        while (matcher.find()) {
            String original = matcher.group(3);
            if (!text(original).isBlank() && !original.contains("{{")) {
                slots.putIfAbsent("image_url", executableSlotSpec("image_url", original));
                matcher.appendReplacement(buffer, Matcher.quoteReplacement(matcher.group(1) + matcher.group(2) + "{{image_url}}" + matcher.group(2)));
                changed = true;
            }
        }
        matcher.appendTail(buffer);
        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("html", changed ? buffer.toString() : html);
        return result;
    }

    /**
     * 根据原文内容推断槽位 key。
     *
     * @param plainText     原文文本
     * @param componentType 组件类型
     * @param index         文本序号
     * @return 槽位 key
     */
    private String executableSlotKeyForText(String plainText, String componentType, int index) {
        String text = TemplatePayloads.valueOrEmpty(plainText);
        String type = TemplatePayloads.valueOrEmpty(componentType);
        if (type.contains("quote") || text.contains("“") || text.contains("”")) {
            return "quote";
        }
        if (text.matches(".*\\d+(\\.\\d+)?%?.*") && text.length() <= 24) {
            return "value";
        }
        if (containsAny(text, "来源", "Source", "source")) {
            return "source";
        }
        if (type.contains("image") && text.length() <= 80) {
            return "caption";
        }
        if (index == 1 && text.length() <= 42) {
            return "title";
        }
        if (index == 2 && text.length() <= 80) {
            return "subtitle";
        }
        return "paragraph";
    }

    /**
     * 生成不重复的槽位 key。
     *
     * @param slots   已有槽位
     * @param baseKey 基础 key
     * @return 唯一槽位 key
     */
    private String uniqueSlotKey(TemplatePayloadObject slots, String baseKey) {
        String base = safeToken(baseKey, "paragraph");
        if (!slots.containsKey(base)) {
            return base;
        }
        int index = 2;
        while (slots.containsKey(base + "_" + index)) {
            index++;
        }
        return base + "_" + index;
    }

    /**
     * 构造槽位描述。
     *
     * @param slotKey  槽位 key
     * @param original 原始文本
     * @return 槽位描述
     */
    private TemplatePayloadObject executableSlotSpec(String slotKey, String original) {
        TemplatePayloadObject slot = new TemplatePayloadObject();
        slot.put("label", slotKey);
        slot.put("type", slotKey.contains("image") ? "image" : "text");
        slot.put("required", true);
        slot.put("original", clipText(original, 160));
        return slot;
    }

    /**
     * 构造组件备注。
     *
     * @param component     组件规划
     * @param localWarnings 切片告警
     * @return 备注
     */
    private String executableComponentNotes(TemplatePayloadObject component, TemplatePayloadArray localWarnings) {
        String notes = text(component.get("usage_scene"));
        if (localWarnings == null || localWarnings.isEmpty()) {
            return notes;
        }
        List<String> parts = new ArrayList<>();
        if (!notes.isBlank()) {
            parts.add(notes);
        }
        for (Object warning : localWarnings) {
            parts.add(text(warning));
        }
        return String.join("；", parts);
    }

    /**
     * 构造整模板切片提取告警。
     *
     * @param html          模板 HTML
     * @param components    组件列表
     * @param assets        资产列表
     * @param sliceWarnings 切片告警
     * @return 告警数组
     */
    private TemplatePayloadArray executableExtractionWarnings(String html, TemplatePayloadArray components, TemplatePayloadArray assets, TemplatePayloadArray sliceWarnings) {
        TemplatePayloadArray warnings = wechatWarnings(html);
        for (Object warning : sliceWarnings == null ? new TemplatePayloadArray() : sliceWarnings) {
            String text = text(warning);
            if (!text.isBlank() && !warnings.contains(text)) {
                warnings.add(text);
            }
        }
        if (components.size() <= 4) {
            warnings.add("组件数量偏少，建议检查模板结构是否足够完整。");
        }
        if (assets.isEmpty() && containsAny(TemplatePayloads.valueOrEmpty(html).toLowerCase(Locale.ROOT), "<svg", "<img", "<animate")) {
            warnings.add("模板包含视觉元素，但当前未形成独立资产。");
        }
        return warnings;
    }

    /**
     * 构造整模板切片提取的设计特征。
     *
     * @param styleSummary 模型风格摘要
     * @param html         模板 HTML
     * @param category     模板分类
     * @return 设计特征
     */
    private TemplatePayloadObject executableDesignDna(TemplatePayloadObject styleSummary, String html, String category) {
        TemplatePayloadObject designDna = extractDesignDna(html, category);
        TemplatePayloadObject summary = styleSummary == null ? new TemplatePayloadObject() : styleSummary;
        if (summary.array("primary_colors") != null && !summary.array("primary_colors").isEmpty()) {
            designDna.put("primary_colors", summary.array("primary_colors"));
        }
        if (summary.array("layout_patterns") != null && !summary.array("layout_patterns").isEmpty()) {
            designDna.put("layout_patterns", summary.array("layout_patterns"));
        }
        if (!text(summary.get("visual_summary")).isBlank()) {
            designDna.put("visual_mood", toJsonArray(List.of(text(summary.get("visual_summary")))));
        }
        if (!text(summary.get("content_density")).isBlank()) {
            designDna.put("content_density", normalizeChoice(summary.get("content_density"), Set.of("low", "medium", "high"), contentDensity(html)));
        }
        return designDna;
    }

    /**
     * 构造整模板切片提取的模板元信息。
     *
     * @param styleSummary 模型风格摘要
     * @param cleanHtml    模板 HTML
     * @param sourceFile   模板相对路径
     * @param category     模板分类
     * @param templateName 模板名称
     * @param sourceKind   来源类型
     * @param sourceUrl    来源链接
     * @param sourceHash   来源摘要
     * @param templateId   模板 ID
     * @param warnings     告警
     * @return 模板元信息
     */
    private TemplatePayloadObject executableTemplateMeta(TemplatePayloadObject styleSummary, String cleanHtml, String sourceFile, String category, String templateName, String sourceKind, String sourceUrl, String sourceHash, String templateId, TemplatePayloadArray warnings) {
        TemplatePayloadObject summary = styleSummary == null ? new TemplatePayloadObject() : styleSummary;
        TemplatePayloadObject meta = new TemplatePayloadObject();
        meta.put("template_id", templateId);
        meta.put("template_name", TemplatePayloads.blankDefault(templateName, TemplatePayloads.blankDefault(firstHtmlText(cleanHtml, "h1"), templateId)));
        meta.put("source_file", sourceFile);
        meta.put("source_kind", sourceKind);
        meta.put("source_format", "markdown_template".equals(sourceKind) ? "markdown" : "html");
        meta.put("source_url", TemplatePayloads.valueOrEmpty(sourceUrl));
        meta.put("source_hash", TemplatePayloads.blankDefault(sourceHash, sha1(cleanHtml, 40)));
        meta.put("style_name", TemplatePayloads.blankDefault(summary.get("style_name"), TemplatePayloads.blankDefault(category, "其他模板") + "AI模板资产"));
        meta.put("template_type", "wechat_article_html");
        meta.put("visual_summary", TemplatePayloads.blankDefault(summary.get("visual_summary"), "AI 规划、本地切片生成的模板资产视图"));
        meta.put("suitable_for", normalizeStringArray(summary.get("suitable_for"), category));
        meta.put("avoid_for", normalizeStringArray(summary.get("avoid_for"), ""));
        meta.put("content_density", normalizeChoice(summary.get("content_density"), Set.of("low", "medium", "high"), contentDensity(cleanHtml)));
        meta.put("layout_type", layoutType(cleanHtml));
        meta.put("has_animation", containsAny(cleanHtml.toLowerCase(Locale.ROOT), "<animate", "<animatemotion", "animation:"));
        meta.put("has_svg", cleanHtml.toLowerCase(Locale.ROOT).contains("<svg"));
        meta.put("has_image", cleanHtml.toLowerCase(Locale.ROOT).contains("<img"));
        meta.put("has_chart", cleanHtml.toLowerCase(Locale.ROOT).contains("<table") || cleanHtml.toLowerCase(Locale.ROOT).contains("<svg"));
        meta.put("wechat_compatibility", warnings == null || warnings.isEmpty() ? "high" : "medium");
        meta.put("extracted_at", Instant.now().toString());
        meta.put("engine_version", AI_ENGINE_VERSION);
        meta.put("extraction_mode", "ai_full_template_plan");
        return meta;
    }

    /**
     * 标记平面组件层级。
     *
     * @param components 组件列表
     * @return 平面层级组件列表
     */
    private TemplatePayloadArray markFlatComponentHierarchy(TemplatePayloadArray components) {
        if (components == null || components.isEmpty()) {
            return new TemplatePayloadArray();
        }
        TemplatePayloadObject page = firstComponentByType(components, "page_container");
        String pageId = page == null ? "" : text(page.get("component_id"));
        TemplatePayloadArray pageChildren = new TemplatePayloadArray();
        TemplatePayloadArray pageTypes = new TemplatePayloadArray();
        for (Object value : components) {
            if (!(value instanceof TemplatePayloadObject component)) {
                continue;
            }
            String componentId = text(component.get("component_id"));
            String componentType = text(component.get("component_type"));
            if ("page_container".equals(componentType)) {
                component.put("component_level", 0);
                component.put("parent_component_id", "");
                continue;
            }
            component.put("component_level", 1);
            component.put("parent_component_id", pageId);
            component.put("child_component_ids", new TemplatePayloadArray());
            component.put("contains_component_types", new TemplatePayloadArray());
            addUniqueText(pageChildren, componentId);
            addUniqueText(pageTypes, componentType);
        }
        if (page != null) {
            page.put("child_component_ids", pageChildren);
            page.put("contains_component_types", pageTypes);
        }
        TemplatePayloadArray ordered = new TemplatePayloadArray();
        for (Object value : components) {
            if (value instanceof TemplatePayloadObject component && "page_container".equals(text(component.get("component_type")))) {
                addOrderedComponent(ordered, component);
            }
        }
        TemplatePayloadArray rest = new TemplatePayloadArray();
        for (Object value : components) {
            if (value instanceof TemplatePayloadObject component && !"page_container".equals(text(component.get("component_type")))) {
                rest.add(component);
            }
        }
        rest.sort(Comparator.comparingInt(item -> intValue(((TemplatePayloadObject) item).get("dom_order")) <= 0 ? 999999 : intValue(((TemplatePayloadObject) item).get("dom_order"))));
        for (Object value : rest) {
            if (value instanceof TemplatePayloadObject component) {
                addOrderedComponent(ordered, component);
            }
        }
        return ordered;
    }

    /**
     * 归一化整模板切片装配蓝图。
     *
     * @param rawBlueprint 模型蓝图
     * @param components   组件列表
     * @return 装配蓝图
     */
    private TemplatePayloadArray normalizeExecutableBlueprint(TemplatePayloadArray rawBlueprint, TemplatePayloadArray components) {
        Map<String, TemplatePayloadObject> byKey = new LinkedHashMap<>();
        for (Object value : components == null ? new TemplatePayloadArray() : components) {
            if (!(value instanceof TemplatePayloadObject component)) {
                continue;
            }
            String key = text(component.get("component_key"));
            if (!key.isBlank()) {
                byKey.put(key, component);
            }
        }
        TemplatePayloadArray result = new TemplatePayloadArray();
        if (rawBlueprint != null) {
            for (Object value : rawBlueprint) {
                if (!(value instanceof TemplatePayloadObject raw)) {
                    continue;
                }
                TemplatePayloadObject component = byKey.get(safeToken(text(raw.get("component_key")), ""));
                if (component == null) {
                    continue;
                }
                String componentType = text(component.get("component_type"));
                TemplatePayloadObject item = new TemplatePayloadObject();
                item.put("position", intValue(raw.get("position")) <= 0 ? result.size() + 1 : intValue(raw.get("position")));
                item.put("component_type", componentType);
                item.put("component_id", component.get("component_id"));
                item.put("required", raw.booleanObject("required") == null ? Set.of("cover", "intro", "conclusion", "footer").contains(componentType) : raw.booleanValue("required"));
                item.put("repeatable", raw.booleanObject("repeatable") == null ? Boolean.TRUE.equals(component.booleanObject("repeatable")) : raw.booleanValue("repeatable"));
                item.put("recommended_count", TemplatePayloads.blankDefault(raw.get("recommended_count"), recommendedCount(componentType, Boolean.TRUE.equals(component.booleanObject("repeatable")))));
                item.put("notes", component.get("component_name"));
                result.add(item);
            }
        }
        if (result.isEmpty()) {
            return compositionBlueprint(components);
        }
        result.sort(Comparator.comparingInt(item -> intValue(((TemplatePayloadObject) item).get("position")) <= 0 ? 999 : intValue(((TemplatePayloadObject) item).get("position"))));
        TemplatePayloadObject page = firstComponentByType(components, "page_container");
        if (page != null) {
            TemplatePayloadObject pageItem = new TemplatePayloadObject();
            pageItem.put("position", 1);
            pageItem.put("component_type", "page_container");
            pageItem.put("component_id", page.get("component_id"));
            pageItem.put("required", true);
            pageItem.put("repeatable", false);
            pageItem.put("recommended_count", "");
            pageItem.put("notes", page.get("component_name"));
            result.add(0, pageItem);
        }
        return result;
    }

    /**
     * 返回推荐使用次数。
     *
     * @param componentType 组件类型
     * @param repeatable    是否可重复
     * @return 推荐次数
     */
    private String recommendedCount(String componentType, boolean repeatable) {
        if (!repeatable) {
            return "";
        }
        return switch (TemplatePayloads.valueOrEmpty(componentType)) {
            case "section_card", "paragraph_block" -> "2-5";
            case "list_card", "process", "timeline" -> "1-3";
            default -> "1-2";
        };
    }

    /**
     * 构造整模板切片提取校验结果。
     *
     * @param components    组件列表
     * @param assets        资产列表
     * @param slots         槽位信息
     * @param sourceCatalog 源目录
     * @param warnings      告警
     * @param sliceWarnings 切片告警
     * @return 校验结果
     */
    private TemplatePayloadObject executableExtractionValidation(TemplatePayloadArray components, TemplatePayloadArray assets, TemplatePayloadObject slots, TemplatePayloadObject sourceCatalog, TemplatePayloadArray warnings, TemplatePayloadArray sliceWarnings) {
        TemplatePayloadObject stats = new TemplatePayloadObject();
        stats.put("component_count", components.size());
        stats.put("asset_count", assets.size());
        stats.put("slot_count", slots.size());
        stats.put("locator_node_count", sourceCatalog == null || sourceCatalog.array("candidates") == null ? 0 : sourceCatalog.array("candidates").size());
        stats.put("slice_warning_count", sliceWarnings == null ? 0 : sliceWarnings.size());
        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("passed", warnings == null || warnings.isEmpty());
        result.put("warnings", warnings == null ? new TemplatePayloadArray() : warnings);
        result.put("stats", stats);
        return result;
    }

    /**
     * 构造整模板切片提取报告。
     *
     * @param components    组件列表
     * @param assets        资产列表
     * @param slots         槽位信息
     * @param sourceCatalog 源目录
     * @param slicePlan     切片规划
     * @return 提取报告
     */
    private TemplatePayloadObject executableExtractionReport(TemplatePayloadArray components, TemplatePayloadArray assets, TemplatePayloadObject slots, TemplatePayloadObject sourceCatalog, TemplatePayloadObject slicePlan) {
        TemplatePayloadObject report = extractionReport(components, assets, slots, new TemplatePayloadArray());
        report.put("locator_node_count", sourceCatalog == null || sourceCatalog.array("candidates") == null ? 0 : sourceCatalog.array("candidates").size());
        report.put("planned_component_count", slicePlan == null || slicePlan.array("components") == null ? 0 : slicePlan.array("components").size());
        return report;
    }

    /**
     * 构造整模板切片调试信息。
     *
     * @param slicePlan     切片规划
     * @param sourceCatalog 源目录
     * @param sliceWarnings 切片告警
     * @return 调试信息
     */
    private TemplatePayloadObject executableExtractionDebug(TemplatePayloadObject slicePlan, TemplatePayloadObject sourceCatalog, TemplatePayloadArray sliceWarnings) {
        TemplatePayloadObject debug = new TemplatePayloadObject();
        debug.put("executable_plan", slicePlan == null ? new TemplatePayloadObject() : slicePlan);
        debug.put("locator_node_count", sourceCatalog == null || sourceCatalog.array("candidates") == null ? 0 : sourceCatalog.array("candidates").size());
        debug.put("slice_warnings", sliceWarnings == null ? new TemplatePayloadArray() : sliceWarnings);
        return debug;
    }

    /**
     * 构造源目录统计信息。
     *
     * @param sourceCatalog 源目录
     * @return 统计信息
     */
    private TemplatePayloadObject aiSourceStats(TemplatePayloadObject sourceCatalog) {
        TemplatePayloadObject stats = new TemplatePayloadObject();
        TemplatePayloadArray topLevelBlocks = sourceCatalog == null ? new TemplatePayloadArray() : sourceCatalog.array("top_level_blocks");
        TemplatePayloadArray fragments = sourceCatalog == null ? new TemplatePayloadArray() : sourceCatalog.array("fragments");
        TemplatePayloadArray assetCandidates = sourceCatalog == null ? new TemplatePayloadArray() : sourceCatalog.array("asset_candidates");
        stats.put("top_level_block_count", topLevelBlocks == null ? 0 : topLevelBlocks.size());
        stats.put("fragment_count", fragments == null ? 0 : fragments.size());
        stats.put("asset_candidate_count", assetCandidates == null ? 0 : assetCandidates.size());
        return stats;
    }

    /**
     * 构造全局风格 worker 输入。
     *
     * @param html             模板 HTML
     * @param planningManifest 规划清单
     * @return worker 输入
     */
    private TemplatePayloadObject aiGlobalWorkerPayload(String html, TemplatePayloadObject planningManifest) {
        TemplatePayloadObject payload = new TemplatePayloadObject();
        payload.put("extraction_manifest", planningManifest);
        payload.put("rendered_html", clipText(compactHtml(html), 20000));
        return payload;
    }

    /**
     * 构造组件 worker 输入。
     *
     * @param html             模板 HTML
     * @param planningManifest 规划清单
     * @param families         组件家族
     * @return worker 输入
     */
    private TemplatePayloadObject aiComponentWorkerPayload(String html, TemplatePayloadObject planningManifest, TemplatePayloadArray families) {
        TemplatePayloadObject payload = new TemplatePayloadObject();
        payload.put("extraction_manifest", planningManifest);
        payload.put("families", families);
        payload.put("rendered_html", clipText(compactHtml(html), 20000));
        return payload;
    }

    /**
     * 构造资产 worker 输入。
     *
     * @param html             模板 HTML
     * @param planningManifest 规划清单
     * @param sourceCatalog    源目录
     * @return worker 输入
     */
    private TemplatePayloadObject aiAssetWorkerPayload(String html, TemplatePayloadObject planningManifest, TemplatePayloadObject sourceCatalog) {
        TemplatePayloadArray candidates = new TemplatePayloadArray();
        TemplatePayloadArray source = sourceCatalog == null ? new TemplatePayloadArray() : sourceCatalog.array("asset_candidates");
        if (source != null) {
            for (int i = 0; i < source.size() && i < 24; i++) {
                TemplatePayloadObject item = source.object(i);
                if (item == null) {
                    continue;
                }
                TemplatePayloadObject candidate = new TemplatePayloadObject();
                candidate.put("candidate_key", item.get("candidate_key"));
                candidate.put("asset_type", item.get("asset_type"));
                candidate.put("description", item.get("description"));
                candidate.put("raw_excerpt", firstNonBlank(text(item.get("raw_excerpt")), text(item.get("html_excerpt"))));
                candidates.add(candidate);
            }
        }
        TemplatePayloadObject payload = new TemplatePayloadObject();
        payload.put("extraction_manifest", planningManifest);
        payload.put("asset_candidates", candidates);
        payload.put("rendered_html", clipText(compactHtml(html), 20000));
        return payload;
    }

    /**
     * 构造装配蓝图 worker 输入。
     *
     * @param html             模板 HTML
     * @param planningManifest 规划清单
     * @return worker 输入
     */
    private TemplatePayloadObject aiBlueprintWorkerPayload(String html, TemplatePayloadObject planningManifest) {
        TemplatePayloadArray families = new TemplatePayloadArray();
        TemplatePayloadArray source = planningManifest == null ? new TemplatePayloadArray() : planningManifest.array("component_families");
        if (source != null) {
            for (Object value : source) {
                if (!(value instanceof TemplatePayloadObject item)) {
                    continue;
                }
                TemplatePayloadObject family = new TemplatePayloadObject();
                family.put("family_id", item.get("family_id"));
                family.put("component_type", item.get("component_type"));
                family.put("repeatable", item.get("repeatable"));
                family.put("importance", item.get("importance"));
                families.add(family);
            }
        }
        TemplatePayloadObject payload = new TemplatePayloadObject();
        payload.put("extraction_manifest", planningManifest);
        payload.put("families", families);
        payload.put("rendered_html", clipText(compactHtml(html), 20000));
        return payload;
    }

    /**
     * 按核心和可重复两组过滤组件家族。
     *
     * @param families       全部组件家族
     * @param repeatableOnly 是否只保留可重复家族
     * @return 过滤后的家族
     */
    private TemplatePayloadArray aiFilterFamilies(TemplatePayloadArray families, boolean repeatableOnly) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        if (families == null || families.isEmpty()) {
            return result;
        }
        for (Object value : families) {
            if (!(value instanceof TemplatePayloadObject family)) {
                continue;
            }
            boolean repeatable = family.booleanObject("repeatable") == null ? defaultRepeatable(family.string("component_type")) : family.booleanValue("repeatable");
            if (repeatable == repeatableOnly) {
                result.add(family);
            }
        }
        return result;
    }

    /**
     * 调用单个 AI worker 并解析 JSON。
     *
     * @param user         当前用户
     * @param systemPrompt 系统提示词
     * @param payload      输入载荷
     * @param maxTokens    最大输出 token 数
     * @return worker 输出
     */
    private TemplatePayloadObject invokeAiWorkerJson(UserRefDTO user, String systemPrompt, TemplatePayloadObject payload, int maxTokens) {
        try {
            String raw = textModelRuntimeService.invokeText(
                    user,
                    TextModelRuntimeService.ROLE_STRATEGY,
                    systemPrompt,
                    TemplatePayloadObject.toJSONString(payload),
                    0.1,
                    maxTokens,
                    120
            );
            return parseAiJsonObjectWithRepair(raw, user, "AI worker 没有返回合法 JSON。");
        } catch (RuntimeException ex) {
            TemplatePayloadObject error = new TemplatePayloadObject();
            error.put("_error", TemplatePayloads.valueOrEmpty(ex.getMessage()));
            return error;
        }
    }

    /**
     * 并行执行多阶段模板资产 worker。
     *
     * @param futures worker 任务 future 映射
     * @return worker 输出，单个任务失败时对应值包含错误信息
     */
    private TemplatePayloadObject invokeAiWorkersInParallel(Map<String, CompletableFuture<TemplatePayloadObject>> futures) {
        TemplatePayloadObject outputs = new TemplatePayloadObject();
        if (futures == null || futures.isEmpty()) {
            return outputs;
        }
        for (Map.Entry<String, CompletableFuture<TemplatePayloadObject>> entry : futures.entrySet()) {
            TemplatePayloadObject output = entry.getValue()
                    .exceptionally(ex -> aiWorkerError(ex == null ? "" : ex.getMessage()))
                    .join();
            outputs.put(entry.getKey(), output);
        }
        return outputs;
    }

    /**
     * 构造 worker 错误输出。
     *
     * @param message 错误消息
     * @return 错误输出
     */
    private TemplatePayloadObject aiWorkerError(String message) {
        TemplatePayloadObject error = new TemplatePayloadObject();
        error.put("_error", clipText(TemplatePayloads.valueOrEmpty(message), 500));
        return error;
    }

    /**
     * 收集 worker 错误。
     *
     * @param workerOutputs worker 输出
     * @return 错误映射
     */
    private TemplatePayloadObject aiWorkerErrors(TemplatePayloadObject workerOutputs) {
        TemplatePayloadObject errors = new TemplatePayloadObject();
        if (workerOutputs == null || workerOutputs.isEmpty()) {
            return errors;
        }
        for (String key : workerOutputs.keySet()) {
            TemplatePayloadObject output = workerOutputs.object(key);
            String error = output == null ? "" : text(output.get("_error"));
            if (!error.isBlank()) {
                errors.put(key, error);
            }
        }
        return errors;
    }

    /**
     * 基于规划清单和 worker 语义合并可落盘组件。
     *
     * @param planningManifest 规划清单
     * @param workerOutputs    worker 输出
     * @param sourceHtml       源模板 HTML
     * @return 组件候选数组
     */
    private TemplatePayloadArray aiPreparedComponentsFromManifest(TemplatePayloadObject planningManifest, TemplatePayloadObject workerOutputs, String sourceHtml) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        TemplatePayloadArray families = planningManifest == null ? new TemplatePayloadArray() : planningManifest.array("component_families");
        Map<String, TemplatePayloadObject> workerByFamilyId = aiWorkerComponentsByFamilyId(workerOutputs);
        TemplatePayloadArray sourceBlocks = aiTemplateSourceSlices(sourceHtml);
        Set<String> usedFamilyIds = new HashSet<>();
        if (families != null) {
            int sequence = 1;
            for (Object value : families) {
                if (!(value instanceof TemplatePayloadObject family)) {
                    continue;
                }
                String familyId = text(family.get("family_id"));
                TemplatePayloadObject worker = workerByFamilyId.get(familyId);
                TemplatePayloadObject component = new TemplatePayloadObject(family);
                if (worker != null) {
                    component.putAll(worker);
                }
                component.put("family_id", familyId);
                component.put("component_type", firstNonBlank(text(component.get("component_type")), text(family.get("component_type"))));
                component.put("component_id", firstNonBlank(text(component.get("component_id")), familyId));
                component.put("component_name", firstNonBlank(text(component.get("component_name")), text(family.get("family_name")), componentDisplayName(component.string("component_type"))));
                component.put("component_role", firstNonBlank(text(component.get("component_role")), text(family.get("notes")), componentUsageRules(component.string("component_type")).string("content_policy")));
                component.put("repeatable", component.booleanObject("repeatable") == null ? family.booleanValue("repeatable") : component.booleanValue("repeatable"));
                String localHtml = aiFamilyHtmlFromSource(family, sourceBlocks);
                String semanticHtml = firstNonBlank(
                        text(component.get("normalized_html")),
                        text(component.get("raw_html")),
                        text(component.get("html")),
                        text(component.get("wechat_safe_html"))
                );
                String html = preferStylePreservingHtml(localHtml, semanticHtml);
                if (html.isBlank()) {
                    continue;
                }
                component.put("normalized_html", html);
                component.put("raw_html", firstNonBlank(text(component.get("raw_html")), html));
                component.put("wechat_safe_html", firstNonBlank(text(component.get("wechat_safe_html")), html));
                component.put("position", sequence);
                result.add(component);
                usedFamilyIds.add(familyId);
                sequence++;
            }
        }
        for (Object value : aiWorkerComponents(workerOutputs)) {
            if (!(value instanceof TemplatePayloadObject worker)) {
                continue;
            }
            String familyId = text(worker.get("family_id"));
            if (!familyId.isBlank() && usedFamilyIds.contains(familyId)) {
                continue;
            }
            String html = firstNonBlank(text(worker.get("normalized_html")), text(worker.get("raw_html")), text(worker.get("html")), text(worker.get("wechat_safe_html")));
            if (html.isBlank()) {
                continue;
            }
            TemplatePayloadObject component = new TemplatePayloadObject(worker);
            component.put("normalized_html", html);
            component.put("raw_html", firstNonBlank(text(component.get("raw_html")), html));
            component.put("wechat_safe_html", firstNonBlank(text(component.get("wechat_safe_html")), html));
            result.add(component);
        }
        return result;
    }

    /**
     * 建立 family_id 到 worker 组件的映射。
     *
     * @param workerOutputs worker 输出
     * @return family_id 映射
     */
    private Map<String, TemplatePayloadObject> aiWorkerComponentsByFamilyId(TemplatePayloadObject workerOutputs) {
        Map<String, TemplatePayloadObject> result = new LinkedHashMap<>();
        for (Object value : aiWorkerComponents(workerOutputs)) {
            if (!(value instanceof TemplatePayloadObject component)) {
                continue;
            }
            String familyId = text(component.get("family_id"));
            if (!familyId.isBlank() && !result.containsKey(familyId)) {
                result.put(familyId, component);
            }
        }
        return result;
    }

    /**
     * 汇总组件 worker 输出的组件数组。
     *
     * @param workerOutputs worker 输出
     * @return 组件数组
     */
    private TemplatePayloadArray aiWorkerComponents(TemplatePayloadObject workerOutputs) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        if (workerOutputs == null || workerOutputs.isEmpty()) {
            return result;
        }
        for (String key : List.of("core_components", "repeatable_components")) {
            TemplatePayloadObject output = workerOutputs.object(key);
            TemplatePayloadArray components = output == null ? null : output.array("components");
            if (components != null && !components.isEmpty()) {
                result.addAll(components);
            }
        }
        return result;
    }

    /**
     * 浅合并两个 JSON 对象。
     *
     * @param base     基础对象
     * @param override 覆盖对象
     * @return 合并结果
     */
    private TemplatePayloadObject mergeJsonObjects(TemplatePayloadObject base, TemplatePayloadObject override) {
        TemplatePayloadObject result = new TemplatePayloadObject();
        if (base != null) {
            result.putAll(base);
        }
        if (override != null) {
            for (String key : override.keySet()) {
                Object value = override.get(key);
                if (value != null && !text(value).isBlank()) {
                    result.put(key, value);
                }
            }
        }
        return result;
    }

    /**
     * 构造 AI 模板元信息。
     *
     * @param meta           模型元信息
     * @param cleanHtml      模板 HTML
     * @param sourceFile     模板相对路径
     * @param category       模板分类
     * @param templateName   模板名称
     * @param sourceKind     来源类型
     * @param sourceUrl      来源链接
     * @param sourceHash     来源摘要
     * @param templateId     模板 ID
     * @param warnings       兼容告警
     * @param extractionMode 提取模式
     * @return 模板元信息
     */
    private TemplatePayloadObject aiTemplateMetaPayload(TemplatePayloadObject meta, String cleanHtml, String sourceFile, String category, String templateName, String sourceKind, String sourceUrl, String sourceHash, String templateId, TemplatePayloadArray warnings, String extractionMode) {
        TemplatePayloadObject source = meta == null ? new TemplatePayloadObject() : meta;
        TemplatePayloadObject templateMeta = new TemplatePayloadObject();
        templateMeta.put("template_id", templateId);
        templateMeta.put("template_name", TemplatePayloads.blankDefault(source.get("template_name"), TemplatePayloads.blankDefault(templateName, templateId)));
        templateMeta.put("source_file", sourceFile);
        templateMeta.put("source_kind", sourceKind);
        templateMeta.put("source_format", "markdown_template".equals(sourceKind) ? "markdown" : "html");
        templateMeta.put("source_url", TemplatePayloads.valueOrEmpty(sourceUrl));
        templateMeta.put("source_hash", TemplatePayloads.blankDefault(sourceHash, sha1(cleanHtml, 40)));
        templateMeta.put("style_name", TemplatePayloads.blankDefault(source.get("style_name"), TemplatePayloads.blankDefault(category, "其他模板") + "AI模板资产"));
        templateMeta.put("template_type", "wechat_article_html");
        templateMeta.put("visual_summary", TemplatePayloads.blankDefault(source.get("visual_summary"), "AI 提取后的模板资产视图"));
        templateMeta.put("suitable_for", normalizeStringArray(source.get("suitable_for"), category));
        templateMeta.put("avoid_for", normalizeStringArray(source.get("avoid_for"), ""));
        templateMeta.put("content_density", normalizeChoice(source.get("content_density"), Set.of("low", "medium", "high"), contentDensity(cleanHtml)));
        templateMeta.put("layout_type", TemplatePayloads.blankDefault(source.get("layout_type"), layoutType(cleanHtml)));
        templateMeta.put("has_animation", containsAny(cleanHtml.toLowerCase(), "<animate", "animation:"));
        templateMeta.put("has_svg", cleanHtml.toLowerCase().contains("<svg"));
        templateMeta.put("has_image", cleanHtml.toLowerCase().contains("<img"));
        templateMeta.put("has_chart", cleanHtml.toLowerCase().contains("<table") || cleanHtml.toLowerCase().contains("<svg"));
        templateMeta.put("wechat_compatibility", normalizeChoice(source.get("wechat_compatibility"), Set.of("high", "medium", "low"), warnings.isEmpty() ? "high" : "medium"));
        templateMeta.put("extracted_at", Instant.now().toString());
        templateMeta.put("engine_version", AI_ENGINE_VERSION);
        templateMeta.put("extraction_mode", extractionMode);
        return templateMeta;
    }

    /**
     * 构造 AI 组件包使用规则。
     *
     * @param components 组件列表
     * @param generatedBy 生成来源标识
     * @return 使用规则
     */
    private TemplatePayloadObject aiUsageRules(TemplatePayloadArray components, String generatedBy) {
        TemplatePayloadObject rules = usageRules(components);
        rules.put("assembly_mode", "template_asset_modules_only");
        rules.put("drag_insert_enabled", true);
        rules.put("asset_pack_generated_by", generatedBy);
        return rules;
    }

    /**
     * 归一化多阶段装配蓝图。
     *
     * @param workerOutputs    worker 输出
     * @param planningManifest 规划清单
     * @param components       组件列表
     * @return 组合蓝图
     */
    private TemplatePayloadArray aiMultistageBlueprint(TemplatePayloadObject workerOutputs, TemplatePayloadObject planningManifest, TemplatePayloadArray components) {
        TemplatePayloadObject carrier = new TemplatePayloadObject();
        TemplatePayloadObject blueprintWorker = workerOutputs == null ? new TemplatePayloadObject() : workerOutputs.object("blueprint");
        TemplatePayloadArray workerBlueprint = blueprintWorker == null ? null : blueprintWorker.array("composition_blueprint");
        if (workerBlueprint != null && !workerBlueprint.isEmpty()) {
            carrier.put("composition_blueprint", workerBlueprint);
        } else {
            carrier.put("blueprint_hint", planningManifest == null ? new TemplatePayloadArray() : planningManifest.array("blueprint_hint"));
        }
        return normalizeAiCompositionBlueprint(carrier, components);
    }

    /**
     * 构造多阶段提取校验结果。
     *
     * @param templateId    模板 ID
     * @param components    组件列表
     * @param warnings      兼容告警
     * @param sourceCatalog 源目录
     * @return 校验结果
     */
    private TemplatePayloadObject aiExtractionValidation(String templateId, TemplatePayloadArray components, TemplatePayloadArray warnings, TemplatePayloadObject sourceCatalog) {
        TemplatePayloadObject validation = extractionValidation(templateId, components, warnings);
        TemplatePayloadObject stats = new TemplatePayloadObject();
        TemplatePayloadObject sourceStats = aiSourceStats(sourceCatalog);
        stats.put("component_count", components.size());
        stats.put("slot_count", aggregateSlots(components).size());
        stats.putAll(sourceStats);
        validation.put("stats", stats);
        return validation;
    }

    /**
     * 构造多阶段提取报告。
     *
     * @param components       组件列表
     * @param assets           资产列表
     * @param slots            插槽信息
     * @param warnings         兼容告警
     * @param planningManifest 规划清单
     * @param workerErrors     worker 错误
     * @return 提取报告
     */
    private TemplatePayloadObject aiExtractionReport(TemplatePayloadArray components, TemplatePayloadArray assets, TemplatePayloadObject slots, TemplatePayloadArray warnings, TemplatePayloadObject planningManifest, TemplatePayloadObject workerErrors) {
        TemplatePayloadObject report = extractionReport(components, assets, slots, warnings);
        TemplatePayloadArray families = planningManifest == null ? new TemplatePayloadArray() : planningManifest.array("component_families");
        report.put("planner_family_count", families == null ? 0 : families.size());
        report.put("worker_error_count", workerErrors == null ? 0 : workerErrors.size());
        return report;
    }

    /**
     * 构造组件包提取 manifest。
     *
     * @param templateId         模板 ID
     * @param extractionStrategy 提取策略
     * @param sourceKind         来源类型
     * @param sourceFile         模板相对路径
     * @param fallbackReason     回退原因
     * @return 提取 manifest
     */
    private TemplatePayloadObject aiAssetPackManifest(String templateId, String extractionStrategy, String sourceKind, String sourceFile, String fallbackReason) {
        TemplatePayloadObject manifest = new TemplatePayloadObject();
        manifest.put("template_id", templateId);
        manifest.put("extraction_engine", AI_ENGINE_VERSION);
        manifest.put("extraction_strategy", extractionStrategy);
        manifest.put("source_kind", sourceKind);
        manifest.put("source_file", TemplatePayloads.valueOrEmpty(sourceFile));
        if (!text(fallbackReason).isBlank()) {
            manifest.put("fallback_reason", clipText(fallbackReason, 500));
        }
        return manifest;
    }

    /**
     * 构造多阶段提取调试信息。
     *
     * @param planningManifest 规划清单
     * @param workerOutputs    worker 输出
     * @param workerErrors     worker 错误
     * @return 调试信息
     */
    private TemplatePayloadObject aiExtractionDebug(TemplatePayloadObject planningManifest, TemplatePayloadObject workerOutputs, TemplatePayloadObject workerErrors) {
        TemplatePayloadObject debug = new TemplatePayloadObject();
        debug.put("planning_manifest", planningManifest == null ? new TemplatePayloadObject() : planningManifest);
        debug.put("worker_outputs", workerOutputs == null ? new TemplatePayloadObject() : workerOutputs);
        debug.put("worker_errors", workerErrors == null ? new TemplatePayloadObject() : workerErrors);
        return debug;
    }

    /**
     * 构造模板资产候选摘要，供模型引用本地解析出的视觉资产。
     *
     * @param parserAssets 本地解析资产
     * @return 资产候选数组
     */
    private TemplatePayloadArray aiAssetCandidates(TemplatePayloadArray parserAssets) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        if (parserAssets == null || parserAssets.isEmpty()) {
            return result;
        }
        for (Object value : parserAssets) {
            if (!(value instanceof TemplatePayloadObject asset)) {
                continue;
            }
            TemplatePayloadObject candidate = new TemplatePayloadObject();
            candidate.put("candidate_key", asset.string("candidate_key"));
            candidate.put("asset_key", asset.string("asset_key"));
            candidate.put("asset_type", asset.string("asset_type"));
            candidate.put("asset_name", asset.string("asset_name"));
            candidate.put("description", asset.string("description"));
            candidate.put("html_excerpt", clipText(asset.string("raw_code"), 800));
            result.add(candidate);
        }
        return result;
    }

    /**
     * 构造模板视觉块摘要。
     *
     * @param html 模板 HTML
     * @return 视觉块数组
     */
    private TemplatePayloadArray aiBlockOutline(String html) {
        return aiBlockOutlineFromFragments(aiBlockFragments(html));
    }

    /**
     * 从视觉块片段构造模型用的块摘要。
     *
     * @param fragments 视觉块片段
     * @return 视觉块摘要
     */
    private TemplatePayloadArray aiBlockOutlineFromFragments(TemplatePayloadArray fragments) {
        TemplatePayloadArray blocks = new TemplatePayloadArray();
        for (Object value : fragments == null ? new TemplatePayloadArray() : fragments) {
            TemplatePayloadObject fragment = (TemplatePayloadObject) value;
            TemplatePayloadObject block = new TemplatePayloadObject();
            block.put("index", fragment.intValue("index"));
            block.put("tag", fragment.string("tag"));
            block.put("heading", fragment.string("heading"));
            block.put("text_excerpt", fragment.string("text_excerpt"));
            block.put("has_svg", fragment.booleanValue("has_svg"));
            block.put("has_image", fragment.booleanValue("has_image"));
            block.put("html_excerpt", clipText(fragment.string("raw_html"), 1200));
            blocks.add(block);
        }
        return blocks;
    }

    /**
     * 构造顶层视觉区块提示，供单次 AI 提取兜底使用。
     *
     * @param sourceBlocks 顶层视觉块
     * @return 顶层视觉区块提示
     */
    private TemplatePayloadArray aiTopLevelSections(TemplatePayloadArray sourceBlocks) {
        TemplatePayloadArray sections = new TemplatePayloadArray();
        for (Object value : sourceBlocks == null ? new TemplatePayloadArray() : sourceBlocks) {
            if (!(value instanceof TemplatePayloadObject block) || sections.size() >= 6) {
                continue;
            }
            TemplatePayloadObject item = new TemplatePayloadObject();
            item.put("index", block.intValue("index"));
            item.put("heading", block.string("heading"));
            item.put("text_excerpt", block.string("text_excerpt"));
            item.put("has_svg", block.booleanValue("has_svg"));
            item.put("has_animation", block.booleanValue("has_animation"));
            item.put("signals", block.array("signals") == null ? new TemplatePayloadArray() : block.array("signals"));
            item.put("html_excerpt", clipText(firstNonBlank(block.string("html_excerpt"), block.string("raw_html")), 900));
            sections.add(item);
        }
        return sections;
    }

    /**
     * 构造可复用片段提示，供单次 AI 提取兜底使用。
     *
     * @param sourceBlocks 顶层视觉块
     * @return 可复用片段提示
     */
    private TemplatePayloadArray aiReusableFragmentHints(TemplatePayloadArray sourceBlocks) {
        TemplatePayloadArray hints = new TemplatePayloadArray();
        TemplatePayloadArray fragments = aiSpecialFragmentsFromBlocks(sourceBlocks);
        for (Object value : fragments) {
            if (!(value instanceof TemplatePayloadObject fragment) || hints.size() >= 6) {
                continue;
            }
            TemplatePayloadObject item = new TemplatePayloadObject();
            item.put("heading", fragment.string("heading"));
            item.put("signals", fragment.array("signals") == null ? new TemplatePayloadArray() : fragment.array("signals"));
            item.put("text_excerpt", fragment.string("text_excerpt"));
            item.put("html_excerpt", clipText(firstNonBlank(fragment.string("html_excerpt"), fragment.string("raw_html")), 700));
            hints.add(item);
        }
        return hints;
    }

    /**
     * 构造 SVG 资产目录提示，供单次 AI 提取兜底使用。
     *
     * @param parserAssets 本地解析资产
     * @return SVG 资产目录
     */
    private TemplatePayloadArray aiSvgCatalog(TemplatePayloadArray parserAssets) {
        TemplatePayloadArray catalog = new TemplatePayloadArray();
        int index = 1;
        for (Object value : parserAssets == null ? new TemplatePayloadArray() : parserAssets) {
            if (!(value instanceof TemplatePayloadObject asset) || catalog.size() >= 4) {
                continue;
            }
            String rawCode = firstNonBlank(asset.string("raw_code"), asset.string("html_excerpt"));
            if (!rawCode.toLowerCase(Locale.ROOT).contains("<svg")) {
                continue;
            }
            TemplatePayloadObject item = new TemplatePayloadObject();
            item.put("index", index++);
            item.put("has_animation", containsAny(rawCode.toLowerCase(Locale.ROOT), "<animate", "animation:"));
            item.put("html_excerpt", clipText(rawCode, 420));
            catalog.add(item);
        }
        return catalog;
    }

    /**
     * 构造模板结构提示，供单次 AI 提取兜底使用。
     *
     * @param html 模板 HTML
     * @return 结构提示
     */
    private TemplatePayloadArray aiPatternHints(String html) {
        Document document = Jsoup.parseBodyFragment(TemplatePayloads.valueOrEmpty(html));
        document.select("script,style,noscript").remove();
        TemplatePayloadArray hints = new TemplatePayloadArray();
        int topLevelCount = document.body().children().size();
        if (topLevelCount >= 5) {
            hints.add("模板主体包含 " + topLevelCount + " 个顶层视觉卡片，不要压缩成过少组件。");
        }
        int numberedSteps = 0;
        for (Element heading : document.select("h3")) {
            if (heading.selectFirst("span") != null && Pattern.compile("\\d").matcher(heading.text()).find()) {
                numberedSteps++;
            }
        }
        if (numberedSteps >= 3) {
            hints.add("检测到 " + numberedSteps + " 个编号步骤标题，应抽成一个 repeatable 的步骤/列表组件。");
        }
        int grids = 0;
        int keyPoints = 0;
        int warningCards = 0;
        int quoteCards = 0;
        for (Element node : document.select("section,div,blockquote")) {
            String style = node.attr("style").toLowerCase(Locale.ROOT);
            String outerHtml = node.outerHtml().toLowerCase(Locale.ROOT);
            if (style.contains("grid-template-columns")) {
                grids++;
            }
            if (style.contains("border-left")) {
                keyPoints++;
            }
            if (style.contains("linear-gradient") && node.selectFirst("section") != null && outerHtml.contains("background: white")) {
                warningCards++;
            }
            if (node.selectFirst("svg") != null && containsAny(style, "font-style: italic", "font-style:italic")) {
                quoteCards++;
            }
        }
        if (keyPoints > 0) {
            hints.add("检测到带左侧强调边框的重点卡，应抽成 key_point 组件。");
        }
        if (quoteCards > 0) {
            hints.add("检测到带 SVG 图标的引用/金句卡，应抽成 quote 组件。");
        }
        if (grids > 0) {
            hints.add("检测到信息网格容器，应抽成 grid / image_grid 组件。");
        }
        if (warningCards >= 2) {
            hints.add("检测到 " + warningCards + " 个渐变边框问题卡，应抽成 repeatable warning 组件。");
        }
        if (document.selectFirst("animate") != null) {
            hints.add("模板含 animate 动效，相关 SVG / animation 资产必须保留。");
        }
        return firstItems(hints, 12);
    }

    /**
     * 构造模板视觉块完整片段，供提示词摘要和组件家族切片共用。
     *
     * @param html 模板 HTML
     * @return 视觉块完整片段
     */
    private TemplatePayloadArray aiBlockFragments(String html) {
        TemplatePayloadArray blocks = new TemplatePayloadArray();
        Matcher matcher = TEMPLATE_BLOCK_PATTERN.matcher(stripNoise(html));
        int index = 1;
        while (matcher.find() && blocks.size() < 24) {
            String fragment = sanitizeTemplateFragmentHtml(matcher.group());
            String text = plainText(fragment);
            if (text.length() < 10 && !containsAny(fragment.toLowerCase(), "<svg", "<img", "<table")) {
                continue;
            }
            TemplatePayloadObject block = new TemplatePayloadObject();
            block.put("id", index);
            block.put("index", index++);
            block.put("block_id", block.intValue("index"));
            block.put("source_kind", "top_level_block");
            block.put("tag", firstTagName(fragment));
            block.put("heading", aiSourceHeading(fragment));
            block.put("text_excerpt", clipText(text, 180));
            block.put("signals", aiBlockSignals(fragment));
            block.put("has_svg", fragment.toLowerCase().contains("<svg"));
            block.put("has_image", fragment.toLowerCase().contains("<img"));
            block.put("has_animation", containsAny(fragment.toLowerCase(), "<animate", "animation:"));
            block.put("raw_html", fragment);
            block.put("html_excerpt", clipText(fragment, 1800));
            blocks.add(block);
        }
        return blocks;
    }

    /**
     * 从顶层视觉块中提取可复用的小片段目录。
     *
     * @param sourceBlocks 顶层视觉块
     * @return 可复用片段目录
     */
    private TemplatePayloadArray aiSpecialFragmentsFromBlocks(TemplatePayloadArray sourceBlocks) {
        TemplatePayloadArray fragments = new TemplatePayloadArray();
        if (sourceBlocks == null || sourceBlocks.isEmpty()) {
            return fragments;
        }
        Set<String> seen = new HashSet<>();
        int sequence = 1;
        for (Object value : sourceBlocks) {
            if (!(value instanceof TemplatePayloadObject block) || fragments.size() >= 32) {
                continue;
            }
            int sourceBlockId = intValue(firstNonBlank(text(block.get("block_id")), text(block.get("index"))));
            String blockHtml = TemplatePayloads.valueOrEmpty(block.get("raw_html"));
            for (TemplatePayloadObject candidate : aiSpecialFragmentCandidates(blockHtml)) {
                if (fragments.size() >= 32) {
                    break;
                }
                String rawHtml = TemplatePayloads.valueOrEmpty(candidate.get("raw_html"));
                String text = plainText(rawHtml);
                TemplatePayloadArray signals = aiFragmentSignals(rawHtml);
                if (signals.isEmpty()) {
                    continue;
                }
                if (text.isBlank() && !containsAny(rawHtml.toLowerCase(Locale.ROOT), "<svg", "<img")) {
                    continue;
                }
                String signature = "%s|%s|%s".formatted(sourceBlockId, aiSignalSignature(signals), clipText(text, 120));
                if (!seen.add(signature)) {
                    continue;
                }
                TemplatePayloadObject fragment = new TemplatePayloadObject();
                fragment.put("id", sequence);
                fragment.put("index", sequence);
                fragment.put("fragment_id", sequence);
                fragment.put("source_block_id", sourceBlockId);
                fragment.put("source_kind", "fragment");
                fragment.put("tag", firstTagName(rawHtml));
                fragment.put("heading", aiSourceHeading(rawHtml));
                fragment.put("signals", signals);
                fragment.put("text_excerpt", clipText(text, 180));
                fragment.put("raw_html", rawHtml);
                fragment.put("html_excerpt", clipText(rawHtml, 1400));
                fragments.add(fragment);
                sequence++;
            }
        }
        return fragments;
    }

    /**
     * 提取候选小片段并按源码位置排序。
     *
     * @param html 顶层视觉块 HTML
     * @return 候选小片段
     */
    private List<TemplatePayloadObject> aiSpecialFragmentCandidates(String html) {
        List<TemplatePayloadObject> candidates = new ArrayList<>();
        String source = TemplatePayloads.valueOrEmpty(html);
        aiAppendSpecialFragmentCandidates(candidates, source, "(?is)<(section|div)\\b(?=[^>]*\\bstyle\\s*=\\s*(['\"])[^'\"]*(?:border-left|grid-template-columns|display\\s*:\\s*grid|linear-gradient)[^'\"]*\\2)[^>]*>.*?</\\1>");
        aiAppendSpecialFragmentCandidates(candidates, source, "(?is)<blockquote\\b[^>]*>.*?</blockquote>");
        aiAppendSpecialFragmentCandidates(candidates, source, "(?is)<h[2-4]\\b[^>]*>.*?</h[2-4]>");
        aiAppendSpecialFragmentCandidates(candidates, source, "(?is)<figure\\b[^>]*>.*?</figure>");
        aiAppendSpecialFragmentCandidates(candidates, source, "(?is)<table\\b[^>]*>.*?</table>");
        aiAppendSpecialFragmentCandidates(candidates, source, "(?is)<(?:ul|ol)\\b[^>]*>.*?</(?:ul|ol)>");
        candidates.sort(Comparator.comparingInt(item -> intValue(item.get("source_offset"))));
        return candidates;
    }

    /**
     * 追加符合正则的候选小片段。
     *
     * @param candidates 候选结果
     * @param html       顶层视觉块 HTML
     * @param regex      片段匹配表达式
     */
    private void aiAppendSpecialFragmentCandidates(List<TemplatePayloadObject> candidates, String html, String regex) {
        Matcher matcher = Pattern.compile(regex).matcher(html == null ? "" : html);
        while (matcher.find()) {
            String rawHtml = sanitizeTemplateFragmentHtml(matcher.group());
            if (rawHtml.isBlank()) {
                continue;
            }
            TemplatePayloadObject item = new TemplatePayloadObject();
            item.put("source_offset", matcher.start());
            item.put("raw_html", rawHtml);
            candidates.add(item);
        }
    }

    /**
     * 构造顶层块信号。
     *
     * @param html 顶层块 HTML
     * @return 信号数组
     */
    private TemplatePayloadArray aiBlockSignals(String html) {
        String lower = TemplatePayloads.valueOrEmpty(html).toLowerCase(Locale.ROOT);
        TemplatePayloadArray signals = new TemplatePayloadArray();
        aiAddSignal(signals, lower.contains("linear-gradient"), "gradient");
        aiAddSignal(signals, containsAny(lower, "<animate", "animation:"), "animated_svg");
        aiAddSignal(signals, lower.contains("<svg"), "svg");
        aiAddSignal(signals, containsAny(lower, "grid-template-columns", "display:grid", "display: grid"), "grid");
        aiAddSignal(signals, lower.contains("border-left"), "key_point");
        return signals;
    }

    /**
     * 构造小片段信号。
     *
     * @param html 小片段 HTML
     * @return 信号数组
     */
    private TemplatePayloadArray aiFragmentSignals(String html) {
        String value = TemplatePayloads.valueOrEmpty(html);
        String lower = value.toLowerCase(Locale.ROOT);
        String tag = firstTagName(value);
        TemplatePayloadArray signals = new TemplatePayloadArray();
        aiAddSignal(signals, lower.contains("border-left"), "key_point");
        aiAddSignal(signals, containsAny(lower, "grid-template-columns", "display:grid", "display: grid"), "grid");
        aiAddSignal(signals, lower.contains("linear-gradient"), "gradient");
        aiAddSignal(signals, containsAny(lower, "<animate", "animation:"), "animated_svg");
        aiAddSignal(signals, lower.contains("<svg"), "svg");
        aiAddSignal(signals, tag.matches("h[1-4]"), "heading");
        aiAddSignal(signals, "h1".equals(tag) || "h2".equals(tag), "section_heading");
        aiAddSignal(signals, "h3".equals(tag) || "h4".equals(tag), "subsection_heading");
        aiAddSignal(signals, tag.matches("h[1-4]") && lower.contains("<svg"), "icon_heading");
        aiAddSignal(signals, lower.contains("<img"), "image");
        aiAddSignal(signals, lower.contains("<table") || "table".equals(tag), "table");
        aiAddSignal(signals, lower.contains("<ul") || lower.contains("<ol") || "ul".equals(tag) || "ol".equals(tag), "list");
        aiAddSignal(signals, "h3".equals(tag) && lower.contains("<span") && Pattern.compile("\\d").matcher(plainText(value)).find(), "numbered_step_heading");
        aiAddSignal(signals, aiQuoteLikeFragment(value), "quote");
        aiAddSignal(signals, aiWarningLikeFragment(value), "warning");
        return signals;
    }

    /**
     * 按条件追加片段信号。
     *
     * @param signals 信号数组
     * @param enabled 是否追加
     * @param signal  信号名称
     */
    private void aiAddSignal(TemplatePayloadArray signals, boolean enabled, String signal) {
        if (enabled && !signals.contains(signal)) {
            signals.add(signal);
        }
    }

    /**
     * 生成片段信号签名。
     *
     * @param signals 信号数组
     * @return 信号签名
     */
    private String aiSignalSignature(TemplatePayloadArray signals) {
        List<String> values = new ArrayList<>();
        if (signals != null) {
            for (Object signal : signals) {
                String text = TemplatePayloads.valueOrEmpty(signal);
                if (!text.isBlank()) {
                    values.add(text);
                }
            }
        }
        return String.join("|", values);
    }

    /**
     * 提取源片段标题。
     *
     * @param html 片段 HTML
     * @return 标题文本
     */
    private String aiSourceHeading(String html) {
        for (String tag : List.of("h1", "h2", "h3", "h4")) {
            String value = firstHtmlText(html, tag);
            if (!value.isBlank()) {
                return clipText(value, 120);
            }
        }
        return "";
    }

    /**
     * 判断片段是否像引用卡。
     *
     * @param html 片段 HTML
     * @return 是否像引用卡
     */
    private boolean aiQuoteLikeFragment(String html) {
        String value = TemplatePayloads.valueOrEmpty(html);
        String text = plainText(value);
        if (text.isBlank()) {
            return false;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        return lower.startsWith("<blockquote")
                || containsAny(lower, "font-style: italic", "font-style:italic")
                || (lower.contains("<svg") && containsAny(text, "\"", "“", "”", "——", "—"));
    }

    /**
     * 判断片段是否像问题或提示卡。
     *
     * @param html 片段 HTML
     * @return 是否像问题或提示卡
     */
    private boolean aiWarningLikeFragment(String html) {
        String lower = TemplatePayloads.valueOrEmpty(html).toLowerCase(Locale.ROOT);
        return lower.contains("linear-gradient") && containsAny(lower, "background: white", "background:white");
    }

    /**
     * 解析模型返回的模板组件包 JSON，失败时请求策略模型修复一次 JSON。
     *
     * @param raw  模型原始文本
     * @param user 当前用户
     * @return 组件包 JSON
     */
    private TemplatePayloadObject parseAiAssetPackWithRepair(String raw, UserRefDTO user) {
        TemplatePayloadObject parsed = parseAiAssetPack(raw);
        if (parsed != null) {
            return parsed;
        }
        String repairInput = aiJsonRepairInput(raw);
        String repairRaw = textModelRuntimeService.invokeText(
                user,
                TextModelRuntimeService.ROLE_STRATEGY,
                AI_JSON_REPAIR_SYSTEM_PROMPT,
                "请把下面内容修成合法 JSON，并保持原语义，不要新增大段内容：\n" + repairInput,
                0,
                5000,
                120
        );
        parsed = parseAiAssetPack(repairRaw);
        if (parsed != null) {
            return parsed;
        }
        throw templateException("AI 模板资产提取没有返回合法 JSON。");
    }

    /**
     * 解析模型返回的模板组件包 JSON，不抛出解析异常。
     *
     * @param raw 模型原始文本
     * @return 组件包 JSON，解析失败时返回 null
     */
    private TemplatePayloadObject parseAiAssetPack(String raw) {
        for (String candidate : aiJsonCandidates(raw)) {
            for (String variant : aiJsonParseVariants(candidate)) {
                try {
                    TemplatePayloadObject parsed = TemplatePayloadObject.parse(variant);
                    if (looksLikeAiAssetPack(parsed)) {
                        return parsed;
                    }
                } catch (Exception ignored) {
                    // 继续尝试下一种截取方式。
                }
            }
        }
        return null;
    }

    /**
     * 构造 AI 输出中的 JSON 候选片段。
     *
     * @param raw 模型原始文本
     * @return JSON 候选片段
     */
    private List<String> aiJsonCandidates(String raw) {
        List<String> candidates = new ArrayList<>();
        String cleaned = TemplatePayloads.valueOrEmpty(raw).trim();
        if (cleaned.isBlank()) {
            return candidates;
        }
        cleaned = cleaned.replaceAll("(?is)<think>.*?</think>", "").trim();
        cleaned = cleaned
                .replaceFirst("(?is)^```(?:json)?\\s*", "")
                .replaceFirst("(?is)\\s*```$", "")
                .trim();
        addAiJsonCandidate(candidates, cleaned);
        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');
        if (start >= 0 && end > start) {
            addAiJsonCandidate(candidates, cleaned.substring(start, end + 1));
        }
        appendBalancedAiJsonCandidates(candidates, cleaned);
        return candidates;
    }

    /**
     * 追加一个不重复的 JSON 候选片段。
     *
     * @param candidates 候选列表
     * @param candidate  候选文本
     */
    private void addAiJsonCandidate(List<String> candidates, String candidate) {
        String value = TemplatePayloads.valueOrEmpty(candidate).trim();
        if (!value.isBlank() && !candidates.contains(value)) {
            candidates.add(value);
        }
    }

    /**
     * 从文本前几个左花括号开始扫描平衡 JSON 对象。
     *
     * @param candidates 候选列表
     * @param source     原始文本
     */
    private void appendBalancedAiJsonCandidates(List<String> candidates, String source) {
        String value = TemplatePayloads.valueOrEmpty(source);
        int starts = 0;
        for (int start = value.indexOf('{'); start >= 0 && starts < 3; start = value.indexOf('{', start + 1), starts++) {
            int depth = 0;
            boolean inString = false;
            boolean escaped = false;
            for (int index = start; index < value.length(); index++) {
                char current = value.charAt(index);
                if (inString) {
                    if (escaped) {
                        escaped = false;
                    } else if (current == '\\') {
                        escaped = true;
                    } else if (current == '"') {
                        inString = false;
                    }
                    continue;
                }
                if (current == '"') {
                    inString = true;
                    continue;
                }
                if (current == '{') {
                    depth++;
                } else if (current == '}') {
                    depth--;
                    if (depth == 0) {
                        addAiJsonCandidate(candidates, value.substring(start, index + 1));
                        break;
                    }
                }
            }
        }
    }

    /**
     * 构造 JSON 解析变体，兼容尾逗号和不可见控制字符。
     *
     * @param candidate 候选文本
     * @return 解析变体
     */
    private List<String> aiJsonParseVariants(String candidate) {
        List<String> variants = new ArrayList<>();
        String value = TemplatePayloads.valueOrEmpty(candidate).trim();
        if (value.isBlank()) {
            return variants;
        }
        variants.add(value);
        String cleaned = value
                .replaceFirst("^\\uFEFF", "")
                .replace("\r", "")
                .replaceAll(",(\\s*[}\\]])", "$1")
                .replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]", "");
        if (!cleaned.equals(value)) {
            variants.add(cleaned);
        }
        return variants;
    }

    /**
     * 构造 JSON 修复输入，避免把无关解释文本和过长内容继续交给模型。
     *
     * @param raw 模型原始文本
     * @return 修复输入
     */
    private String aiJsonRepairInput(String raw) {
        String value = TemplatePayloads.valueOrEmpty(raw).trim();
        int start = value.indexOf('{');
        if (start >= 0) {
            value = value.substring(start);
        }
        return clipText(value, 8000);
    }

    /**
     * 判断 JSON 是否像模板组件包。
     *
     * @param parsed 解析后的 JSON
     * @return 是否为组件包结构
     */
    private boolean looksLikeAiAssetPack(TemplatePayloadObject parsed) {
        return parsed != null && (parsed.containsKey("components") || parsed.containsKey("modules")
                || parsed.containsKey("component_families") || parsed.containsKey("template_meta")
                || parsed.containsKey("template_meta_hint") || parsed.containsKey("design_dna")
                || parsed.containsKey("assets") || parsed.containsKey("asset_families")
                || parsed.containsKey("composition_blueprint") || parsed.containsKey("blueprint_hint"));
    }

    /**
     * 读取 AI 返回的组件候选数组，兼容组件家族清单。
     *
     * @param extracted  模型返回对象
     * @param sourceHtml 原始模板 HTML
     * @return 组件候选数组
     */
    private TemplatePayloadArray aiRawComponents(TemplatePayloadObject extracted, String sourceHtml) {
        TemplatePayloadArray rawComponents = extracted.array("components");
        if (rawComponents != null && !rawComponents.isEmpty()) {
            return rawComponents;
        }
        rawComponents = extracted.array("modules");
        if (rawComponents != null && !rawComponents.isEmpty()) {
            return rawComponents;
        }
        return aiComponentsFromFamilies(extracted.array("component_families"), sourceHtml);
    }

    /**
     * 将组件家族清单转换成当前组件归一化器可消费的候选数组。
     *
     * @param families 组件家族清单
     * @param sourceHtml 原始模板 HTML
     * @return 组件候选数组
     */
    private TemplatePayloadArray aiComponentsFromFamilies(TemplatePayloadArray families, String sourceHtml) {
        TemplatePayloadArray components = new TemplatePayloadArray();
        if (families == null || families.isEmpty()) {
            return components;
        }
        TemplatePayloadArray sourceBlocks = aiTemplateSourceSlices(sourceHtml);
        int sequence = 1;
        for (Object value : families) {
            if (!(value instanceof TemplatePayloadObject family) || sequence > 80) {
                continue;
            }
            String html = firstNonBlank(
                    text(family.get("normalized_html")),
                    text(family.get("raw_html")),
                    text(family.get("html")),
                    text(family.get("wechat_safe_html")),
                    text(family.get("component_html")),
                    aiFamilyHtmlFromSource(family, sourceBlocks)
            );
            if (html.isBlank()) {
                continue;
            }
            TemplatePayloadObject component = new TemplatePayloadObject();
            String componentType = firstNonBlank(text(family.get("component_type")), text(family.get("module_type")), text(family.get("type")));
            component.put("component_type", componentType);
            component.put("component_id", TemplatePayloads.blankDefault(family.get("component_id"), text(family.get("family_id"))));
            component.put("component_name", firstNonBlank(text(family.get("component_name")), text(family.get("module_name")), text(family.get("family_name"))));
            component.put("component_role", firstNonBlank(text(family.get("component_role")), text(family.get("module_role")), text(family.get("notes"))));
            component.put("raw_html", firstNonBlank(text(family.get("raw_html")), html));
            component.put("normalized_html", html);
            component.put("wechat_safe_html", html);
            component.put("slots", family.object("slots"));
            component.put("assets_used", family.array("assets_used"));
            component.put("repeatable", family.booleanObject("repeatable"));
            component.put("allowed_positions", family.array("allowed_positions"));
            component.put("visual_weight", firstNonBlank(text(family.get("visual_weight")), text(family.get("importance"))));
            component.put("style_tokens", family.object("style_tokens"));
            component.put("notes", TemplatePayloads.valueOrEmpty(family.get("notes")));
            components.add(component);
            sequence++;
        }
        return components;
    }

    /**
     * 根据组件家族的块索引或锚点从源模板提取 HTML。
     *
     * @param family       组件家族
     * @param sourceBlocks 源模板视觉块
     * @return 匹配到的 HTML 片段
     */
    private String aiFamilyHtmlFromSource(TemplatePayloadObject family, TemplatePayloadArray sourceBlocks) {
        if (sourceBlocks == null || sourceBlocks.isEmpty()) {
            return "";
        }
        String componentType = TemplatePayloads.valueOrEmpty(family.get("component_type"));
        List<Integer> fragmentIds = aiIntegerList(family.get("fragment_ids"));
        List<Integer> blockIds = new ArrayList<>();
        blockIds.addAll(aiIntegerList(family.get("top_level_block_ids")));
        blockIds.addAll(aiIntegerList(family.get("block_ids")));
        blockIds.addAll(aiIntegerList(family.get("block_indexes")));
        blockIds.addAll(aiIntegerList(family.get("index")));
        List<TemplatePayloadObject> matchedFragments = aiSourceSlicesByIds(sourceBlocks, "fragment", fragmentIds);
        List<TemplatePayloadObject> matchedBlocks = aiSourceSlicesByIds(sourceBlocks, "top_level_block", blockIds);
        if (aiFragmentFirstComponent(componentType) && !matchedFragments.isEmpty()) {
            return aiJoinedSourceHtml(matchedFragments, false);
        }
        if (aiBlockFirstComponent(componentType) && !matchedBlocks.isEmpty()) {
            return aiJoinedSourceHtml(matchedBlocks, true);
        }
        if (!matchedFragments.isEmpty()) {
            return aiJoinedSourceHtml(matchedFragments, false);
        }
        if (!matchedBlocks.isEmpty()) {
            return aiJoinedSourceHtml(matchedBlocks, true);
        }
        List<TemplatePayloadObject> fallbackBlocks = aiSourceSlicesByIds(sourceBlocks, "top_level_block", fragmentIds);
        if (!fallbackBlocks.isEmpty()) {
            return aiJoinedSourceHtml(fallbackBlocks, true);
        }
        String anchorText = TemplatePayloads.valueOrEmpty(family.get("anchor_text"));
        if (!anchorText.isBlank()) {
            List<TemplatePayloadObject> anchorMatches = aiSourceSlicesByAnchor(sourceBlocks, anchorText, aiFragmentFirstComponent(componentType));
            if (!anchorMatches.isEmpty()) {
                return aiJoinedSourceHtml(anchorMatches, false);
            }
        }
        return "";
    }

    /**
     * 构造源模板全部可定位切片。
     *
     * @param sourceHtml 源模板 HTML
     * @return 顶层块和内部可复用片段
     */
    private TemplatePayloadArray aiTemplateSourceSlices(String sourceHtml) {
        TemplatePayloadArray topLevelBlocks = aiBlockFragments(sourceHtml);
        TemplatePayloadArray fragments = aiSpecialFragmentsFromBlocks(topLevelBlocks);
        TemplatePayloadArray slices = new TemplatePayloadArray();
        slices.addAll(topLevelBlocks);
        slices.addAll(fragments);
        return slices;
    }

    /**
     * 判断组件是否优先使用小片段。
     *
     * @param componentType 组件类型
     * @return 是否优先使用小片段
     */
    private boolean aiFragmentFirstComponent(String componentType) {
        return Set.of("section_header", "subsection_header", "key_point", "quote", "image_grid", "warning").contains(componentType);
    }

    /**
     * 判断组件是否优先使用顶层块。
     *
     * @param componentType 组件类型
     * @return 是否优先使用顶层块
     */
    private boolean aiBlockFirstComponent(String componentType) {
        return Set.of("cover", "intro", "conclusion", "section_card", "process", "page_container").contains(componentType);
    }

    /**
     * 按来源类型和编号匹配源切片。
     *
     * @param sourceSlices 源切片数组
     * @param sourceKind   来源类型
     * @param ids          编号列表
     * @return 匹配到的切片
     */
    private List<TemplatePayloadObject> aiSourceSlicesByIds(TemplatePayloadArray sourceSlices, String sourceKind, List<Integer> ids) {
        List<TemplatePayloadObject> result = new ArrayList<>();
        if (sourceSlices == null || sourceSlices.isEmpty() || ids == null || ids.isEmpty()) {
            return result;
        }
        for (Integer id : ids) {
            if (id == null || id <= 0) {
                continue;
            }
            for (Object value : sourceSlices) {
                if (value instanceof TemplatePayloadObject slice && aiSourceSliceMatches(slice, sourceKind, id) && !result.contains(slice)) {
                    result.add(slice);
                }
            }
        }
        return result;
    }

    /**
     * 判断源切片是否匹配指定编号。
     *
     * @param slice      源切片
     * @param sourceKind 来源类型
     * @param id         编号
     * @return 是否匹配
     */
    private boolean aiSourceSliceMatches(TemplatePayloadObject slice, String sourceKind, int id) {
        String actualKind = TemplatePayloads.valueOrEmpty(slice.get("source_kind"));
        if ("fragment".equals(sourceKind)) {
            return "fragment".equals(actualKind)
                    && (intValue(slice.get("fragment_id")) == id || intValue(slice.get("index")) == id || intValue(slice.get("id")) == id);
        }
        if ("fragment".equals(actualKind)) {
            return false;
        }
        return intValue(slice.get("block_id")) == id || intValue(slice.get("index")) == id || intValue(slice.get("id")) == id;
    }

    /**
     * 按锚点文本匹配源切片。
     *
     * @param sourceSlices  源切片数组
     * @param anchorText    锚点文本
     * @param fragmentFirst 是否优先搜索片段
     * @return 匹配到的切片
     */
    private List<TemplatePayloadObject> aiSourceSlicesByAnchor(TemplatePayloadArray sourceSlices, String anchorText, boolean fragmentFirst) {
        List<TemplatePayloadObject> result = new ArrayList<>();
        List<TemplatePayloadObject> fragments = new ArrayList<>();
        List<TemplatePayloadObject> blocks = new ArrayList<>();
        for (Object value : sourceSlices) {
            if (!(value instanceof TemplatePayloadObject slice)) {
                continue;
            }
            if ("fragment".equals(TemplatePayloads.valueOrEmpty(slice.get("source_kind")))) {
                fragments.add(slice);
            } else {
                blocks.add(slice);
            }
        }
        List<TemplatePayloadObject> ordered = new ArrayList<>();
        if (fragmentFirst) {
            ordered.addAll(fragments);
            ordered.addAll(blocks);
        } else {
            ordered.addAll(blocks);
            ordered.addAll(fragments);
        }
        for (TemplatePayloadObject slice : ordered) {
            String text = "%s %s %s".formatted(
                    TemplatePayloads.valueOrEmpty(slice.get("heading")),
                    TemplatePayloads.valueOrEmpty(slice.get("text_excerpt")),
                    plainText(TemplatePayloads.valueOrEmpty(slice.get("raw_html")))
            );
            if (text.contains(anchorText)) {
                result.add(slice);
                break;
            }
        }
        return result;
    }

    /**
     * 拼接源切片 HTML。
     *
     * @param slices        源切片
     * @param includeAll    是否拼接全部匹配项
     * @return 源 HTML
     */
    private String aiJoinedSourceHtml(List<TemplatePayloadObject> slices, boolean includeAll) {
        if (slices == null || slices.isEmpty()) {
            return "";
        }
        if (!includeAll) {
            return TemplatePayloads.valueOrEmpty(slices.get(0).get("raw_html"));
        }
        StringBuilder builder = new StringBuilder();
        for (TemplatePayloadObject slice : slices) {
            String html = TemplatePayloads.valueOrEmpty(slice.get("raw_html"));
            if (!html.isBlank()) {
                builder.append(html);
            }
        }
        return builder.toString();
    }

    /**
     * 把模型返回的单值或数组转成整数列表。
     *
     * @param value 模型返回值
     * @return 整数列表
     */
    private List<Integer> aiIntegerList(Object value) {
        List<Integer> result = new ArrayList<>();
        if (value instanceof TemplatePayloadArray array) {
            for (Object item : array) {
                int parsed = intValue(item);
                if (parsed > 0 && !result.contains(parsed)) {
                    result.add(parsed);
                }
            }
            return result;
        }
        int parsed = intValue(value);
        if (parsed > 0) {
            result.add(parsed);
        }
        return result;
    }

    /**
     * 读取 AI 返回的模板元信息，兼容规划提示元信息。
     *
     * @param extracted 模型返回对象
     * @return 模板元信息
     */
    private TemplatePayloadObject aiTemplateMeta(TemplatePayloadObject extracted) {
        TemplatePayloadObject meta = extracted.object("template_meta");
        if (meta != null && !meta.isEmpty()) {
            return meta;
        }
        meta = extracted.object("template_meta_hint");
        return meta == null ? new TemplatePayloadObject() : meta;
    }

    /**
     * 归一化 AI 返回资产列表。
     *
     * @param rawAssets    模型资产
     * @param templateId   模板 ID
     * @param parserAssets 本地解析资产
     * @return 资产数组
     */
    private TemplatePayloadArray normalizeAiAssets(TemplatePayloadArray rawAssets, TemplatePayloadArray rawAssetFamilies, String templateId, TemplatePayloadArray parserAssets) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        Set<String> seen = new HashSet<>();
        TemplatePayloadArray source = new TemplatePayloadArray();
        if (rawAssets != null && !rawAssets.isEmpty()) {
            source.addAll(rawAssets);
        }
        if (rawAssetFamilies != null && !rawAssetFamilies.isEmpty()) {
            source.addAll(rawAssetFamilies);
        }
        Map<String, TemplatePayloadObject> parserAssetByAlias = parserAssetAliasMap(parserAssets);
        int sequence = 1;
        for (Object value : source) {
            if (!(value instanceof TemplatePayloadObject raw)) {
                continue;
            }
            TemplatePayloadArray sourceAssetKeys = normalizeStringArray(raw.get("source_asset_keys"), "");
            TemplatePayloadObject sourceAsset = parserAssetForKeys(sourceAssetKeys, parserAssetByAlias);
            String rawCode = firstNonBlank(
                    text(raw.get("raw_code")),
                    text(raw.get("raw_html")),
                    text(raw.get("html")),
                    text(raw.get("code")),
                    sourceAsset == null ? "" : text(sourceAsset.get("raw_code"))
            );
            if (rawCode.isBlank()) {
                continue;
            }
            String assetType = TemplatePayloads.blankDefault(raw.get("asset_type"),
                    sourceAsset == null ? (rawCode.toLowerCase().contains("<svg") ? "svg" : "visual_asset") : sourceAsset.string("asset_type"));
            String signature = sha1(assetType + "|" + rawCode.replaceAll("\\s+", " "), 16);
            if (!seen.add(signature)) {
                continue;
            }
            String fallbackAssetKey = "%s_%03d".formatted(safeToken(assetType, "asset"), sequence);
            String assetKey = safeToken(firstNonBlank(
                    text(raw.get("asset_key")),
                    text(raw.get("asset_family_id")),
                    text(raw.get("asset_name")),
                    sourceAsset == null ? "" : text(sourceAsset.get("asset_key")),
                    sourceAsset == null ? "" : text(sourceAsset.get("candidate_key"))
            ), fallbackAssetKey);
            TemplatePayloadObject asset = new TemplatePayloadObject();
            asset.put("asset_id", TemplatePayloads.blankDefault(raw.get("asset_id"), "%s_%s".formatted(templateId, assetKey)));
            asset.put("template_id", templateId);
            asset.put("asset_key", assetKey);
            asset.put("candidate_key", TemplatePayloads.blankDefault(raw.get("candidate_key"), sourceAsset == null ? "" : sourceAsset.string("candidate_key")));
            asset.put("asset_family_id", TemplatePayloads.valueOrEmpty(raw.get("asset_family_id")));
            asset.put("asset_type", assetType);
            asset.put("asset_name", TemplatePayloads.blankDefault(raw.get("asset_name"), sourceAsset == null ? "模板资产 " + sequence : sourceAsset.string("asset_name")));
            asset.put("description", TemplatePayloads.blankDefault(raw.get("description"), sourceAsset == null ? "" : sourceAsset.string("description")));
            asset.put("raw_code", rawCode);
            asset.put("raw_html", rawCode);
            asset.put("source_asset_keys", validSourceAssetKeys(sourceAssetKeys, parserAssetByAlias));
            asset.put("usage_rules", raw.array("usage_rules") == null ? toJsonArray(List.of("只能在当前 template_id 内复用", "保留原始结构和 inline style")) : raw.array("usage_rules"));
            asset.put("used_by_components", raw.array("used_by_components") == null ? new TemplatePayloadArray() : raw.array("used_by_components"));
            result.add(asset);
            sequence++;
        }
        if (result.isEmpty() && parserAssets != null) {
            result.addAll(parserAssets);
        }
        return result;
    }

    /**
     * 构造本地资产别名索引。
     *
     * @param parserAssets 本地解析资产
     * @return 资产别名到资产对象的映射
     */
    private Map<String, TemplatePayloadObject> parserAssetAliasMap(TemplatePayloadArray parserAssets) {
        Map<String, TemplatePayloadObject> result = new LinkedHashMap<>();
        if (parserAssets == null || parserAssets.isEmpty()) {
            return result;
        }
        for (Object value : parserAssets) {
            if (!(value instanceof TemplatePayloadObject asset)) {
                continue;
            }
            putAssetAlias(result, asset.get("asset_id"), asset);
            putAssetAlias(result, asset.get("asset_key"), asset);
            putAssetAlias(result, asset.get("candidate_key"), asset);
            putAssetAlias(result, asset.get("asset_name"), asset);
            String rawCode = text(asset.get("raw_code"));
            if (!rawCode.isBlank()) {
                putAssetAlias(result, sha1(rawCode, 16), asset);
            }
        }
        return result;
    }

    /**
     * 按模型返回的来源资产 key 查找本地解析资产。
     *
     * @param sourceAssetKeys 来源资产 key
     * @param parserAssetByAlias 本地资产别名索引
     * @return 匹配到的本地资产
     */
    private TemplatePayloadObject parserAssetForKeys(TemplatePayloadArray sourceAssetKeys, Map<String, TemplatePayloadObject> parserAssetByAlias) {
        if (sourceAssetKeys == null || sourceAssetKeys.isEmpty() || parserAssetByAlias.isEmpty()) {
            return null;
        }
        for (Object key : sourceAssetKeys) {
            TemplatePayloadObject asset = parserAssetByAlias.get(assetAliasKey(key));
            if (asset != null) {
                return asset;
            }
        }
        return null;
    }

    /**
     * 过滤模型返回的来源资产 key，只保留能匹配本地资产的值。
     *
     * @param sourceAssetKeys 来源资产 key
     * @param parserAssetByAlias 本地资产别名索引
     * @return 有效来源资产 key
     */
    private TemplatePayloadArray validSourceAssetKeys(TemplatePayloadArray sourceAssetKeys, Map<String, TemplatePayloadObject> parserAssetByAlias) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        if (sourceAssetKeys == null || sourceAssetKeys.isEmpty() || parserAssetByAlias.isEmpty()) {
            return result;
        }
        for (Object key : sourceAssetKeys) {
            String text = text(key);
            if (!text.isBlank() && parserAssetByAlias.containsKey(assetAliasKey(text)) && !result.contains(text)) {
                result.add(text);
            }
        }
        return result;
    }

    /**
     * 提取组件中的资产引用别名。
     *
     * @param raw 模型组件对象
     * @return 资产引用数组
     */
    private TemplatePayloadArray aiAssetRefs(TemplatePayloadObject raw) {
        TemplatePayloadArray refs = new TemplatePayloadArray();
        appendAssetRefs(refs, raw.get("assets_used"));
        appendAssetRefs(refs, raw.get("asset_ids"));
        appendAssetRefs(refs, raw.get("asset_keys"));
        return refs;
    }

    /**
     * 追加资产引用到数组。
     *
     * @param refs 结果数组
     * @param rawRefs 原始引用
     */
    private void appendAssetRefs(TemplatePayloadArray refs, Object rawRefs) {
        if (rawRefs instanceof TemplatePayloadArray array) {
            for (Object value : array) {
                String text = text(value);
                if (!text.isBlank() && !refs.contains(text)) {
                    refs.add(text);
                }
            }
            return;
        }
        String text = text(rawRefs);
        if (!text.isBlank() && !refs.contains(text)) {
            refs.add(text);
        }
    }

    /**
     * 根据组件资产引用反填资产使用组件列表。
     *
     * @param assets     资产列表
     * @param components 组件列表
     * @return 已反填使用关系的资产列表
     */
    private TemplatePayloadArray finalizeAssetsUsage(TemplatePayloadArray assets, TemplatePayloadArray components) {
        if (assets == null || assets.isEmpty()) {
            return new TemplatePayloadArray();
        }
        TemplatePayloadArray componentSource = components == null ? new TemplatePayloadArray() : components;
        for (Object value : assets) {
            if (!(value instanceof TemplatePayloadObject asset)) {
                continue;
            }
            String assetId = text(asset.get("asset_id"));
            TemplatePayloadArray usedBy = new TemplatePayloadArray();
            if (!assetId.isBlank()) {
                for (Object componentValue : componentSource) {
                    if (!(componentValue instanceof TemplatePayloadObject component)) {
                        continue;
                    }
                    TemplatePayloadArray componentAssets = component.array("assets_used");
                    if (componentAssets == null || componentAssets.isEmpty()) {
                        componentAssets = component.array("asset_ids");
                    }
                    String componentId = text(component.get("component_id"));
                    if (componentAssets != null && componentAssets.contains(assetId) && !componentId.isBlank() && !usedBy.contains(componentId)) {
                        usedBy.add(componentId);
                    }
                }
            }
            asset.put("used_by_components", usedBy);
        }
        return assets;
    }

    /**
     * 将组件资产引用解析为真实资产 ID。
     *
     * @param components 组件列表
     * @param assets     资产列表
     * @return 已归一化资产引用的组件列表
     */
    private TemplatePayloadArray resolveComponentAssetRefs(TemplatePayloadArray components, TemplatePayloadArray assets) {
        if (components == null || components.isEmpty()) {
            return new TemplatePayloadArray();
        }
        TemplatePayloadArray result = new TemplatePayloadArray();
        for (Object value : components) {
            if (!(value instanceof TemplatePayloadObject component)) {
                continue;
            }
            TemplatePayloadObject normalized = new TemplatePayloadObject(component);
            TemplatePayloadArray refs = aiAssetRefs(component);
            TemplatePayloadArray assetIds = assetIdsForComponent(firstNonBlank(text(component.get("raw_html")), text(component.get("normalized_html"))), assets, refs);
            normalized.put("assets_used", assetIds);
            normalized.put("asset_ids", assetIds);
            result.add(normalized);
        }
        return result;
    }

    /**
     * 有明确资产使用关系时移除未被组件引用的资产。
     *
     * @param assets 资产列表
     * @return 清理后的资产列表
     */
    private TemplatePayloadArray pruneUnusedAssets(TemplatePayloadArray assets) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        if (assets == null || assets.isEmpty()) {
            return result;
        }
        for (Object value : assets) {
            if (value instanceof TemplatePayloadObject asset) {
                TemplatePayloadArray usedBy = asset.array("used_by_components");
                if (usedBy != null && !usedBy.isEmpty()) {
                    result.add(asset);
                }
            }
        }
        return result.isEmpty() ? assets : result;
    }

    /**
     * 清洗模板组件，保留可复用组件并合并重复原型。
     *
     * @param components 原始组件列表
     * @return 可复用组件列表
     */
    private TemplatePayloadArray curateTemplateComponentsForReuse(TemplatePayloadArray components) {
        TemplatePayloadArray normalized = new TemplatePayloadArray();
        if (components == null || components.isEmpty()) {
            return normalized;
        }
        for (Object value : components) {
            if (!(value instanceof TemplatePayloadObject component)) {
                continue;
            }
            String componentType = text(component.get("component_type"));
            if (!TEMPLATE_INSERTABLE_COMPONENT_TYPES.contains(componentType)) {
                continue;
            }
            if (!shouldKeepTemplateComponent(component)) {
                continue;
            }
            TemplatePayloadObject next = new TemplatePayloadObject(component);
            next.put("component_origin", "template");
            next.put("insertable", !"page_container".equals(componentType));
            if (text(next.get("component_role")).isBlank()) {
                next.put("component_role", componentReuseRole(componentType));
            }
            normalized.add(next);
        }
        TemplatePayloadArray pageComponents = new TemplatePayloadArray();
        TemplatePayloadArray otherComponents = new TemplatePayloadArray();
        for (Object value : normalized) {
            if (!(value instanceof TemplatePayloadObject component)) {
                continue;
            }
            if ("page_container".equals(text(component.get("component_type")))) {
                pageComponents.add(component);
            } else {
                otherComponents.add(component);
            }
        }
        otherComponents.sort(this::compareTemplateComponentPriority);
        TemplatePayloadArray result = new TemplatePayloadArray();
        if (!pageComponents.isEmpty()) {
            pageComponents.sort(this::compareTemplateComponentPriority);
            result.add(pageComponents.object(0));
        }
        Map<String, TemplatePayloadObject> seen = new LinkedHashMap<>();
        for (Object value : otherComponents) {
            if (!(value instanceof TemplatePayloadObject component)) {
                continue;
            }
            String signature = templateComponentReuseSignature(component);
            component.put("prototype_signature", signature);
            if (seen.containsKey(signature)) {
                TemplatePayloadObject existing = seen.get(signature);
                existing.put("prototype_usage_count", Math.max(1, intValue(existing.get("prototype_usage_count"))) + 1);
                TemplatePayloadArray occurrences = existing.array("prototype_occurrences");
                if (occurrences == null) {
                    occurrences = new TemplatePayloadArray();
                    existing.put("prototype_occurrences", occurrences);
                }
                occurrences.add(templateComponentOccurrence(component));
                continue;
            }
            component.put("prototype_usage_count", 1);
            component.put("prototype_occurrences", TemplatePayloadArray.of(templateComponentOccurrence(component)));
            seen.put(signature, component);
            result.add(component);
        }
        return result;
    }

    /**
     * 判断模板组件是否值得保留为可复用组件。
     *
     * @param component 组件对象
     * @return 值得保留时返回 true
     */
    private boolean shouldKeepTemplateComponent(TemplatePayloadObject component) {
        String componentType = text(component.get("component_type"));
        if ("page_container".equals(componentType)) {
            return true;
        }
        String html = firstNonBlank(text(component.get("raw_html")), text(component.get("normalized_html")));
        String lowered = html.toLowerCase();
        String compactText = visibleTextFromHtml(html).replaceAll("\\s+", "");
        boolean hasDistinctiveVisual = lowered.contains("linear-gradient")
                || lowered.contains("border-left")
                || lowered.contains("box-shadow")
                || lowered.contains("<svg")
                || lowered.contains("<img")
                || lowered.contains("grid-template-columns");
        if (Set.of("section_card", "intro", "process", "list_card", "warning").contains(componentType)
                && html.length() < 220
                && !hasDistinctiveVisual) {
            return false;
        }
        if (Set.of("section_card", "process", "list_card", "warning").contains(componentType)
                && html.length() < 700
                && !hasDistinctiveVisual) {
            return false;
        }
        return !"warning".equals(componentType) || compactText.length() >= 12 || lowered.contains("linear-gradient");
    }

    /**
     * 构造模板组件复用签名。
     *
     * @param component 组件对象
     * @return 复用签名
     */
    private String templateComponentReuseSignature(TemplatePayloadObject component) {
        String componentType = text(component.get("component_type"));
        String html = firstNonBlank(text(component.get("normalized_html")), text(component.get("raw_html")));
        String normalized = html
                .replaceAll("(?is)>\\s*[^<{}][^<]*\\s*<", ">{{text}}<")
                .replaceAll("\\{\\{[^{}]+}}", "{{slot}}")
                .replaceAll("(?i)#[0-9a-f]{3,8}\\b|rgba?\\([^)]*\\)", "COLOR")
                .replaceAll("(?i)\\bid\\s*=\\s*(['\"]).*?\\1", "")
                .replaceAll("\\s+", " ")
                .trim()
                .toLowerCase();
        return sha1(componentType + "|" + normalized, 20);
    }

    /**
     * 构造模板组件出现记录。
     *
     * @param component 组件对象
     * @return 出现记录
     */
    private TemplatePayloadObject templateComponentOccurrence(TemplatePayloadObject component) {
        TemplatePayloadObject occurrence = new TemplatePayloadObject();
        occurrence.put("component_id", text(component.get("component_id")));
        occurrence.put("dom_order", component.get("dom_order"));
        occurrence.put("component_type", text(component.get("component_type")));
        occurrence.put("text_excerpt", clipText(firstNonBlank(text(component.get("source_text_excerpt")), visibleTextFromHtml(firstNonBlank(text(component.get("raw_html")), text(component.get("normalized_html"))))), 180));
        return occurrence;
    }

    /**
     * 从 HTML 中提取可见文本。
     *
     * @param html HTML 文本
     * @return 可见文本
     */
    private String visibleTextFromHtml(String html) {
        return TAG_PATTERN.matcher(TemplatePayloads.valueOrEmpty(html)).replaceAll(" ").replaceAll("\\s+", " ").trim();
    }

    /**
     * 在模型 HTML 和本地切片之间选择更能保留模板视觉的版本。
     *
     * @param localHtml 本地从源模板切出的 HTML
     * @param aiHtml    模型返回的 HTML
     * @return 更适合落盘的组件 HTML
     */
    private String preferStylePreservingHtml(String localHtml, String aiHtml) {
        String local = sanitizeTemplateFragmentHtml(localHtml);
        String ai = sanitizeTemplateFragmentHtml(aiHtml);
        if (ai.isBlank()) {
            return local;
        }
        if (local.isBlank()) {
            return ai;
        }
        String localLower = local.toLowerCase(Locale.ROOT);
        String aiLower = ai.toLowerCase(Locale.ROOT);
        int localScore = templateFragmentStyleScore(local);
        int aiScore = templateFragmentStyleScore(ai);
        if (aiLower.contains("class=") && !aiLower.contains("style=") && localLower.contains("style=")) {
            return local;
        }
        if (localScore >= Math.max(6, aiScore + 4)) {
            return local;
        }
        return ai;
    }

    /**
     * 清理组件片段中的噪声并还原常见转义 HTML。
     *
     * @param html 原始片段
     * @return 清理后的片段
     */
    private String sanitizeTemplateFragmentHtml(String html) {
        String cleaned = stripNoise(TemplatePayloads.valueOrEmpty(html)).strip();
        if (cleaned.contains("&lt;") && cleaned.contains("&gt;")) {
            String unescaped = cleaned
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&quot;", "\"")
                    .replace("&#39;", "'")
                    .replace("&amp;", "&");
            if (unescaped.contains("<") && unescaped.contains(">")) {
                cleaned = stripNoise(unescaped).strip();
            }
        }
        return cleaned.replaceAll("\\n{3,}", "\n\n").strip();
    }

    /**
     * 估算组件片段保留视觉样式的强度。
     *
     * @param html 组件 HTML
     * @return 样式强度分数
     */
    private int templateFragmentStyleScore(String html) {
        String value = TemplatePayloads.valueOrEmpty(html);
        if (value.isBlank()) {
            return 0;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        int score = 0;
        score += countRegex(value, "(?is)\\sstyle\\s*=") * 4;
        score += countRegex(lower, "linear-gradient|radial-gradient") * 5;
        score += countRegex(lower, "box-shadow") * 3;
        score += countRegex(lower, "border-radius") * 2;
        score += countRegex(lower, "border-left") * 2;
        score += countRegex(lower, "<svg\\b") * 3;
        score += countRegex(lower, "<img\\b") * 2;
        score += countRegex(lower, "<animate\\b|animation\\s*:") * 3;
        if (lower.contains("class=") && !lower.contains("style=")) {
            score -= 4;
        }
        return Math.max(0, score);
    }

    /**
     * 比较模板组件优先级。
     *
     * @param left  左组件
     * @param right 右组件
     * @return 排序结果
     */
    private int compareTemplateComponentPriority(Object left, Object right) {
        TemplatePayloadObject leftComponent = left instanceof TemplatePayloadObject object ? object : new TemplatePayloadObject();
        TemplatePayloadObject rightComponent = right instanceof TemplatePayloadObject object ? object : new TemplatePayloadObject();
        int leftOrder = intValue(leftComponent.get("dom_order"));
        int rightOrder = intValue(rightComponent.get("dom_order"));
        int orderCompare = Integer.compare(leftOrder <= 0 ? 999 : leftOrder, rightOrder <= 0 ? 999 : rightOrder);
        if (orderCompare != 0) {
            return orderCompare;
        }
        int typeCompare = Integer.compare(componentPriorityRank(text(leftComponent.get("component_type"))), componentPriorityRank(text(rightComponent.get("component_type"))));
        if (typeCompare != 0) {
            return typeCompare;
        }
        return Integer.compare(
                firstNonBlank(text(rightComponent.get("normalized_html")), text(rightComponent.get("raw_html"))).length(),
                firstNonBlank(text(leftComponent.get("normalized_html")), text(leftComponent.get("raw_html"))).length()
        );
    }

    /**
     * 查询组件类型排序权重。
     *
     * @param componentType 组件类型
     * @return 排序权重
     */
    private int componentPriorityRank(String componentType) {
        return switch (componentType) {
            case "page_container" -> 0;
            case "cover" -> 1;
            case "intro" -> 2;
            case "section_header", "section_card" -> 3;
            case "subsection_header", "process" -> 4;
            case "list_card" -> 5;
            case "key_point" -> 6;
            case "quote" -> 7;
            case "warning" -> 8;
            case "data_card" -> 9;
            case "comparison" -> 10;
            case "timeline" -> 11;
            case "image_grid" -> 12;
            case "chart" -> 13;
            case "conclusion" -> 14;
            case "footer" -> 15;
            case "paragraph_block" -> 16;
            default -> 99;
        };
    }

    /**
     * 构造组件复用角色说明。
     *
     * @param componentType 组件类型
     * @return 中文角色说明
     */
    private String componentReuseRole(String componentType) {
        return switch (componentType) {
            case "cover" -> "适用于文章开篇主标题和主题引入。";
            case "intro" -> "适用于正文开头的背景交代、问题引入或摘要说明。";
            case "section_card" -> "适用于承载一个完整章节的解释、分析或方法论主体。";
            case "process" -> "适用于步骤、流程、方法清单或连续策略拆解。";
            case "list_card" -> "适用于并列要点、清单、资源或分类信息。";
            case "key_point" -> "适用于强调一句核心判断、结论或提醒。";
            case "quote" -> "适用于引用、金句、外部观点或需要凸显的原话。";
            case "warning" -> "适用于误区、风险、障碍、注意事项或问题对策说明。";
            case "data_card" -> "适用于数据指标、数值对比、表格和事实快照。";
            case "comparison" -> "适用于两个对象、方案、前后状态的并列比较。";
            case "timeline" -> "适用于时间线、阶段推进或事件脉络。";
            case "conclusion" -> "适用于文章结尾的收束、总结或行动提示。";
            case "tags" -> "适用于关键词、标签或分类信息。";
            default -> "适用于保留模板视觉结构并替换插槽内容。";
        };
    }

    /**
     * 补齐组件包层级关系。
     *
     * @param components 组件列表
     * @return 带父子关系的组件列表
     */
    private TemplatePayloadArray attachComponentHierarchy(TemplatePayloadArray components) {
        if (components == null || components.isEmpty()) {
            return new TemplatePayloadArray();
        }
        TemplatePayloadObject page = firstComponentByType(components, "page_container");
        if (page == null) {
            return components;
        }
        TemplatePayloadObject sectionParent = firstComponentByType(components, "section_card");
        Set<String> nestedTypes = Set.of(
                "section_header", "subsection_header", "paragraph_block", "key_point", "quote",
                "image_card", "image_grid", "list_card", "data_card", "chart", "comparison",
                "timeline", "hot_list", "trend_list", "process", "warning"
        );
        TemplatePayloadArray pageChildren = new TemplatePayloadArray();
        TemplatePayloadArray sectionChildren = new TemplatePayloadArray();
        TemplatePayloadArray sectionContains = new TemplatePayloadArray();
        String pageId = text(page.get("component_id"));
        String sectionParentId = sectionParent == null ? "" : text(sectionParent.get("component_id"));
        for (Object value : components) {
            if (!(value instanceof TemplatePayloadObject component)) {
                continue;
            }
            String componentId = text(component.get("component_id"));
            String componentType = text(component.get("component_type"));
            if ("page_container".equals(componentType)) {
                component.put("component_level", 0);
                component.put("parent_component_id", "");
                continue;
            }
            if (sectionParent != null && !componentId.equals(sectionParentId) && nestedTypes.contains(componentType)) {
                component.put("component_level", 2);
                component.put("parent_component_id", sectionParentId);
                addUniqueText(sectionChildren, componentId);
                addUniqueText(sectionContains, componentType);
                TemplatePayloadArray compatibleWith = normalizeStringArray(component.get("compatible_with"), "");
                addUniqueText(compatibleWith, "section_card");
                component.put("compatible_with", compatibleWith);
                continue;
            }
            component.put("component_level", 1);
            component.put("parent_component_id", pageId);
            addUniqueText(pageChildren, componentId);
        }
        if (sectionParent != null) {
            sectionParent.put("component_level", 1);
            sectionParent.put("parent_component_id", pageId);
            addUniqueText(pageChildren, sectionParentId);
            sectionParent.put("child_component_ids", sectionChildren);
            sectionParent.put("contains_component_types", sectionContains);
        }
        for (Object value : components) {
            if (!(value instanceof TemplatePayloadObject component)) {
                continue;
            }
            boolean isPage = "page_container".equals(text(component.get("component_type")));
            boolean isSectionParent = sectionParent != null && text(component.get("component_id")).equals(sectionParentId);
            if (!isPage && !isSectionParent) {
                component.put("child_component_ids", component.array("child_component_ids") == null ? new TemplatePayloadArray() : component.array("child_component_ids"));
                component.put("contains_component_types", component.array("contains_component_types") == null ? new TemplatePayloadArray() : component.array("contains_component_types"));
            }
        }
        page.put("child_component_ids", pageChildren);
        page.put("contains_component_types", componentTypesByIds(components, pageChildren));
        TemplatePayloadArray ordered = new TemplatePayloadArray();
        addOrderedComponent(ordered, page);
        TemplatePayloadArray topLevel = componentsByMaxLevel(components, 1);
        topLevel.sort(Comparator.comparingInt(item -> intValue(((TemplatePayloadObject) item).get("dom_order")) <= 0 ? 999 : intValue(((TemplatePayloadObject) item).get("dom_order"))));
        for (Object value : topLevel) {
            if (!(value instanceof TemplatePayloadObject component) || "page_container".equals(text(component.get("component_type")))) {
                continue;
            }
            addOrderedComponent(ordered, component);
            TemplatePayloadArray children = childrenOfComponent(components, text(component.get("component_id")));
            children.sort(Comparator.comparingInt(item -> intValue(((TemplatePayloadObject) item).get("dom_order")) <= 0 ? 999 : intValue(((TemplatePayloadObject) item).get("dom_order"))));
            for (Object childValue : children) {
                if (childValue instanceof TemplatePayloadObject child) {
                    addOrderedComponent(ordered, child);
                }
            }
        }
        for (Object value : components) {
            if (value instanceof TemplatePayloadObject component) {
                addOrderedComponent(ordered, component);
            }
        }
        return ordered;
    }

    /**
     * 按组件类型查询首个组件。
     *
     * @param components    组件列表
     * @param componentType 组件类型
     * @return 组件对象
     */
    private TemplatePayloadObject firstComponentByType(TemplatePayloadArray components, String componentType) {
        for (Object value : components == null ? new TemplatePayloadArray() : components) {
            if (value instanceof TemplatePayloadObject component && componentType.equals(text(component.get("component_type")))) {
                return component;
            }
        }
        return null;
    }

    /**
     * 向数组添加唯一文本。
     *
     * @param values 数组
     * @param value  文本
     */
    private void addUniqueText(TemplatePayloadArray values, String value) {
        String text = text(value);
        if (!text.isBlank() && !values.contains(text)) {
            values.add(text);
        }
    }

    /**
     * 根据组件 ID 读取组件类型。
     *
     * @param components 组件列表
     * @param ids        组件 ID 数组
     * @return 组件类型数组
     */
    private TemplatePayloadArray componentTypesByIds(TemplatePayloadArray components, TemplatePayloadArray ids) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        for (Object idValue : ids == null ? new TemplatePayloadArray() : ids) {
            String id = text(idValue);
            for (Object componentValue : components == null ? new TemplatePayloadArray() : components) {
                if (componentValue instanceof TemplatePayloadObject component && id.equals(text(component.get("component_id")))) {
                    addUniqueText(result, text(component.get("component_type")));
                    break;
                }
            }
        }
        return result;
    }

    /**
     * 查询指定层级以内的组件。
     *
     * @param components 组件列表
     * @param maxLevel   最大层级
     * @return 组件数组
     */
    private TemplatePayloadArray componentsByMaxLevel(TemplatePayloadArray components, int maxLevel) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        for (Object value : components == null ? new TemplatePayloadArray() : components) {
            if (value instanceof TemplatePayloadObject component && intValue(component.get("component_level")) <= maxLevel) {
                result.add(component);
            }
        }
        return result;
    }

    /**
     * 查询指定父组件下的子组件。
     *
     * @param components 组件列表
     * @param parentId   父组件 ID
     * @return 子组件数组
     */
    private TemplatePayloadArray childrenOfComponent(TemplatePayloadArray components, String parentId) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        for (Object value : components == null ? new TemplatePayloadArray() : components) {
            if (value instanceof TemplatePayloadObject component
                    && parentId.equals(text(component.get("parent_component_id")))
                    && intValue(component.get("component_level")) > 1) {
                result.add(component);
            }
        }
        return result;
    }

    /**
     * 按组件 ID 向排序结果添加组件。
     *
     * @param ordered   排序结果
     * @param component 组件对象
     */
    private void addOrderedComponent(TemplatePayloadArray ordered, TemplatePayloadObject component) {
        if (component == null) {
            return;
        }
        String componentId = text(component.get("component_id"));
        for (Object value : ordered) {
            if (value instanceof TemplatePayloadObject item && text(item.get("component_id")).equals(componentId)) {
                return;
            }
        }
        ordered.add(component);
    }

    /**
     * 归一化 AI 返回组件列表。
     *
     * @param rawComponents 模型组件
     * @param templateId    模板 ID
     * @param category      模板分类
     * @param assets        资产数组
     * @return 组件数组
     */
    private TemplatePayloadArray normalizeAiComponents(TemplatePayloadArray rawComponents, String templateId, String category, TemplatePayloadArray assets) {
        TemplatePayloadArray components = new TemplatePayloadArray();
        TemplatePayloadArray source = rawComponents;
        if ((source == null || source.isEmpty())) {
            source = new TemplatePayloadArray();
        }
        int sequence = 1;
        Set<String> seen = new HashSet<>();
        for (Object value : source) {
            if (!(value instanceof TemplatePayloadObject raw) || sequence > 80) {
                continue;
            }
            String rawHtml = firstNonBlank(text(raw.get("raw_html")), text(raw.get("html")), text(raw.get("wechat_safe_html")), text(raw.get("normalized_html")));
            String normalizedHtml = firstNonBlank(text(raw.get("normalized_html")), text(raw.get("html")), text(raw.get("wechat_safe_html")));
            String html = preferStylePreservingHtml(rawHtml, normalizedHtml);
            if (html.isBlank()) {
                continue;
            }
            String signature = sha1(html.replaceAll("\\{\\{[^}]+}}", "{}"), 16);
            if (!seen.add(signature)) {
                continue;
            }
            String componentType = normalizeAiComponentType(firstNonBlank(text(raw.get("component_type")), text(raw.get("module_type"))), html);
            TemplatePayloadObject component = componentPayload(templateId, componentType, sequence, category, html, assets);
            component.put("component_id", TemplatePayloads.blankDefault(raw.get("component_id"), "%s_%s_%03d".formatted(templateId, componentType, sequence)));
            String componentName = firstNonBlank(text(raw.get("component_name")), text(raw.get("module_name")));
            String componentRole = firstNonBlank(text(raw.get("component_role")), text(raw.get("module_role")));
            component.put("display_name", TemplatePayloads.blankDefault(componentName, componentDisplayName(componentType)));
            component.put("component_name", TemplatePayloads.blankDefault(componentName, component.string("display_name")));
            component.put("component_role", TemplatePayloads.blankDefault(componentRole, componentUsageRules(componentType).string("content_policy")));
            component.put("raw_html", firstNonBlank(rawHtml, html));
            component.put("normalized_html", html);
            component.put("wechat_safe_html", html);
            component.put("slots", normalizeAiSlots(raw.get("slots"), componentType, html));
            TemplatePayloadArray assetIds = assetIdsForComponent(firstNonBlank(rawHtml, html), assets, aiAssetRefs(raw));
            component.put("assets_used", assetIds);
            component.put("asset_ids", assetIds);
            component.put("notes", TemplatePayloads.valueOrEmpty(raw.get("notes")));
            applyComponentMetadata(component, componentType, sequence, raw);
            sequence++;
            components.add(component);
        }
        return components;
    }

    /**
     * 归一化 AI 返回组件类型。
     *
     * @param value 模型返回类型
     * @param html  组件 HTML
     * @return 组件类型
     */
    private String normalizeAiComponentType(Object value, String html) {
        String type = safeToken(text(value), "");
        if (AI_COMPONENT_TYPES.contains(type)) {
            return type;
        }
        return componentType(html);
    }

    /**
     * 归一化 AI 返回插槽定义。
     *
     * @param value         模型插槽
     * @param componentType 组件类型
     * @return 插槽定义
     */
    private TemplatePayloadObject normalizeAiSlots(Object value, String componentType, String html) {
        return normalizeAiSlots(value, componentType, html, true);
    }

    /**
     * 归一化 AI 返回插槽定义。
     *
     * @param value         模型插槽
     * @param componentType 组件类型
     * @param html          组件 HTML
     * @param useDefaults   没有显式插槽时是否使用组件默认槽位
     * @return 插槽定义
     */
    private TemplatePayloadObject normalizeAiSlots(Object value, String componentType, String html, boolean useDefaults) {
        TemplatePayloadObject slots = new TemplatePayloadObject();
        if (value instanceof TemplatePayloadObject rawSlots && !rawSlots.isEmpty()) {
            for (String key : rawSlots.keySet()) {
                String slotKey = safeToken(key, "");
                if (!slotKey.isBlank()) {
                    Object slotValue = rawSlots.get(key);
                    slots.put(slotKey, normalizeAiSlotValue(slotValue, slotKey));
                }
            }
        } else if (value instanceof TemplatePayloadArray rawSlots) {
            for (Object item : rawSlots) {
                String slotKey;
                Object slotValue;
                if (item instanceof TemplatePayloadObject slotObject) {
                    slotKey = safeToken(firstNonBlank(text(slotObject.get("name")), text(slotObject.get("slot")), text(slotObject.get("slot_name"))), "");
                    slotValue = slotObject;
                } else {
                    slotKey = safeToken(text(item), "");
                    slotValue = slotKey;
                }
                if (!slotKey.isBlank()) {
                    slots.put(slotKey, normalizeAiSlotValue(slotValue, slotKey));
                }
            }
        }
        for (String placeholder : extractSlotPlaceholders(html)) {
            if (!slots.containsKey(placeholder)) {
                slots.put(placeholder, placeholder);
            }
        }
        if (!slots.isEmpty()) {
            return slots;
        }
        return useDefaults ? componentSlots(componentType) : new TemplatePayloadObject();
    }

    /**
     * 归一化单个 AI 插槽描述。
     *
     * @param value   模型插槽描述
     * @param slotKey 插槽标识
     * @return 插槽描述
     */
    private Object normalizeAiSlotValue(Object value, String slotKey) {
        if (value instanceof TemplatePayloadObject object) {
            return object;
        }
        String text = text(value);
        return text.isBlank() ? slotKey : text;
    }

    /**
     * 从 HTML 占位符中提取槽位 key。
     *
     * @param html HTML 片段
     * @return 槽位 key 列表
     */
    private List<String> extractSlotPlaceholders(String html) {
        List<String> placeholders = new ArrayList<>();
        Matcher matcher = SLOT_PLACEHOLDER_PATTERN.matcher(TemplatePayloads.valueOrEmpty(html));
        while (matcher.find()) {
            String slotKey = safeToken(matcher.group(1), "");
            if (!slotKey.isBlank() && !placeholders.contains(slotKey)) {
                placeholders.add(slotKey);
            }
        }
        return placeholders;
    }

    /**
     * 归一化字符串数组。
     *
     * @param value    原始值
     * @param fallback 默认值
     * @return 字符串数组
     */
    private TemplatePayloadArray normalizeStringArray(Object value, String fallback) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        if (value instanceof TemplatePayloadArray array) {
            for (Object item : array) {
                String text = text(item);
                if (!text.isBlank() && !result.contains(text)) {
                    result.add(text);
                }
            }
        } else {
            String text = text(value);
            if (!text.isBlank()) {
                for (String part : text.split("[,，、/|\\s]+")) {
                    if (!part.isBlank() && !result.contains(part)) {
                        result.add(part);
                    }
                }
            }
        }
        String fallbackText = text(fallback);
        if (result.isEmpty() && !fallbackText.isBlank()) {
            result.add(fallbackText);
        }
        return result;
    }

    /**
     * 归一化枚举文本。
     *
     * @param value        原始值
     * @param allowed      允许值
     * @param defaultValue 默认值
     * @return 枚举文本
     */
    private String normalizeChoice(Object value, Set<String> allowed, String defaultValue) {
        String normalized = text(value).toLowerCase();
        return allowed.contains(normalized) ? normalized : defaultValue;
    }

    /**
     * 提取 HTML 片段第一个标签名。
     *
     * @param html HTML 片段
     * @return 标签名
     */
    private String firstTagName(String html) {
        Matcher matcher = Pattern.compile("(?is)<\\s*([a-z0-9-]+)").matcher(TemplatePayloads.valueOrEmpty(html));
        return matcher.find() ? matcher.group(1).toLowerCase() : "";
    }

    /**
     * 压缩 HTML 中多余空白。
     *
     * @param html HTML 文本
     * @return 压缩后的 HTML
     */
    private String compactHtml(String html) {
        return TemplatePayloads.valueOrEmpty(html).replaceAll(">\\s+<", "><").replaceAll("\\s{2,}", " ").trim();
    }

    /**
     * 截取文本。
     *
     * @param value 文本
     * @param limit 最大长度
     * @return 截取后的文本
     */
    private String clipText(String value, int limit) {
        String text = TemplatePayloads.valueOrEmpty(value);
        return text.length() <= limit ? text : text.substring(0, limit);
    }

    /**
     * 转换为安全标识。
     *
     * @param value    原始值
     * @param fallback 默认值
     * @return 安全标识
     */
    private String safeToken(String value, String fallback) {
        String normalized = TemplatePayloads.valueOrEmpty(value).toLowerCase().replaceAll("[^a-z0-9_]+", "_");
        normalized = normalized.replaceAll("^_+", "").replaceAll("_+$", "");
        return normalized.isBlank() ? fallback : normalized;
    }

    /**
     * 保存全部组件包索引和注册表。
     *
     * @param packs 组件包列表
     * @return 注册表 manifest
     */
    private TemplatePayloadObject saveAssetRegistry(List<TemplatePayloadObject> packs) {
        TemplatePayloadArray summaries = new TemplatePayloadArray();
        TemplatePayloadArray components = new TemplatePayloadArray();
        TemplatePayloadArray assets = new TemplatePayloadArray();
        TemplatePayloadArray reports = new TemplatePayloadArray();
        TemplatePayloadArray savedPaths = new TemplatePayloadArray();
        for (TemplatePayloadObject pack : packs) {
            TemplatePayloadObject summary = stylePackSummary(pack);
            savedPaths.add(text(summary.get("style_pack_path")));
            summaries.add(summary);
            TemplatePayloadArray packComponents = pack.array("components") == null ? new TemplatePayloadArray() : pack.array("components");
            TemplatePayloadArray packAssets = pack.array("assets") == null ? new TemplatePayloadArray() : pack.array("assets");
            components.addAll(packComponents);
            assets.addAll(packAssets);
            TemplatePayloadObject report = new TemplatePayloadObject();
            TemplatePayloadObject meta = pack.object("template_meta") == null ? new TemplatePayloadObject() : pack.object("template_meta");
            report.put("template_id", meta.get("template_id"));
            report.put("source_file", meta.get("source_file"));
            report.put("quality_score", pack.object("quality_score") == null ? new TemplatePayloadObject() : pack.object("quality_score"));
            report.put("extraction_validation", pack.object("extraction_validation") == null ? new TemplatePayloadObject() : pack.object("extraction_validation"));
            report.put("extraction_report", pack.object("extraction_report") == null ? new TemplatePayloadObject() : pack.object("extraction_report"));
            reports.add(report);
        }
        TemplatePayloadObject manifest = new TemplatePayloadObject();
        manifest.put("generated_at", Instant.now().toString());
        manifest.put("engine_version", registryEngineVersion(packs));
        manifest.put("style_pack_count", summaries.size());
        manifest.put("component_count", components.size());
        manifest.put("asset_count", assets.size());
        TemplatePayloadObject paths = new TemplatePayloadObject();
        paths.put("style_packs", "design_asset_registry/style_packs.json");
        paths.put("components", "design_asset_registry/components.json");
        paths.put("assets", "design_asset_registry/assets.json");
        paths.put("reports", "design_asset_registry/template_extraction_reports.json");
        manifest.put("paths", paths);
        manifest.put("saved_style_pack_paths", savedPaths);
        return manifest;
    }

    /**
     * 构造组件包索引摘要。
     *
     * @param pack 组件包
     * @return 索引摘要
     */
    private TemplatePayloadObject stylePackSummary(TemplatePayloadObject pack) {
        TemplatePayloadObject meta = pack.object("template_meta") == null ? new TemplatePayloadObject() : pack.object("template_meta");
        TemplatePayloadObject summary = new TemplatePayloadObject();
        summary.put("template_id", meta.get("template_id"));
        summary.put("template_name", meta.get("template_name"));
        summary.put("source_file", meta.get("source_file"));
        summary.put("source_kind", meta.get("source_kind"));
        summary.put("source_hash", meta.get("source_hash"));
        summary.put("style_pack_path", "style_packs/" + text(meta.get("template_id")) + ".json");
        summary.put("template_meta", meta);
        summary.put("design_dna", pack.object("design_dna") == null ? new TemplatePayloadObject() : pack.object("design_dna"));
        summary.put("slots", pack.object("slots") == null ? new TemplatePayloadObject() : pack.object("slots"));
        summary.put("usage_rules", pack.object("usage_rules") == null ? new TemplatePayloadObject() : pack.object("usage_rules"));
        summary.put("composition_blueprint", pack.array("composition_blueprint") == null ? new TemplatePayloadArray() : pack.array("composition_blueprint"));
        summary.put("quality_score", pack.object("quality_score") == null ? new TemplatePayloadObject() : pack.object("quality_score"));
        summary.put("extraction_report", pack.object("extraction_report") == null ? new TemplatePayloadObject() : pack.object("extraction_report"));
        summary.put("extraction_validation", pack.object("extraction_validation") == null ? new TemplatePayloadObject() : pack.object("extraction_validation"));
        return summary;
    }

    /**
     * 抽取模板的设计特征。
     *
     * @param html     模板 HTML
     * @param category 模板分类
     * @return 设计特征
     */
    private TemplatePayloadObject extractDesignDna(String html, String category) {
        TemplatePayloadArray colors = uniqueMatches(COLOR_PATTERN, html, 24);
        TemplatePayloadArray gradients = uniqueMatches(GRADIENT_PATTERN, html, 12);
        TemplatePayloadArray fonts = uniqueMatches(FONT_FAMILY_PATTERN, html, 8);
        TemplatePayloadArray styles = uniqueMatches(STYLE_ATTRIBUTE_PATTERN, html, 80);
        TemplatePayloadObject fontScale = new TemplatePayloadObject();
        fontScale.put("h1", firstCssValue(html, "font-size", "28px"));
        fontScale.put("h2", firstCssValue(html, "font-size", "22px"));
        fontScale.put("h3", firstCssValue(html, "font-size", "18px"));
        fontScale.put("body", "15px");
        fontScale.put("caption", "13px");
        TemplatePayloadObject fontWeight = new TemplatePayloadObject();
        fontWeight.put("title", firstCssValue(html, "font-weight", "700"));
        fontWeight.put("subtitle", "600");
        fontWeight.put("section_title", "600");
        fontWeight.put("body", "400");
        fontWeight.put("strong", "700");
        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("primary_colors", firstItems(colors, 3));
        result.put("secondary_colors", firstItems(colors, 3));
        result.put("accent_colors", firstItems(colors, 8));
        result.put("background_colors", firstItems(colors, 12));
        result.put("text_colors", firstItems(colors, 8));
        result.put("gradients", gradients);
        result.put("font_families", fonts);
        result.put("font_scale", fontScale);
        result.put("font_weight_scale", fontWeight);
        result.put("radius_scale", cssValues(styles, "border-radius", 12));
        result.put("shadow_styles", cssValues(styles, "box-shadow", 12));
        result.put("spacing_scale", spacingValues(styles, 32));
        result.put("border_styles", cssValues(styles, "border", 20));
        result.put("card_styles", cssValues(styles, "background", 20));
        result.put("paragraph_styles", cssValues(styles, "line-height", 12));
        result.put("layout_category", TemplatePayloads.blankDefault(category, "其他模板"));
        return result;
    }

    /**
     * 抽取模板资产清单。
     *
     * @param html       模板 HTML
     * @param templateId 模板 ID
     * @return 资产清单
     */
    private TemplatePayloadArray extractAssets(String html, String templateId) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        appendAssetMatches(result, html, templateId, "svg", "(?is)<svg\\b[^>]*>.*?</svg>");
        appendAssetMatches(result, html, templateId, "image", "(?is)<img\\b[^>]*>");
        appendAssetMatches(result, html, templateId, "animation", "(?is)<animate\\b[^>]*>.*?</animate>");
        return result;
    }

    /**
     * 抽取模板组件清单。
     *
     * @param html       模板 HTML
     * @param templateId 模板 ID
     * @param category   模板分类
     * @param assets     资产清单
     * @return 组件清单
     */
    private TemplatePayloadArray buildComponents(String html, String templateId, String category, TemplatePayloadArray assets) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        result.add(pageContainerComponent(html, templateId, assets));
        Matcher matcher = TEMPLATE_BLOCK_PATTERN.matcher(stripNoise(html));
        int sequence = 1;
        Set<String> seen = new HashSet<>();
        while (matcher.find() && sequence <= 80) {
            String fragment = matcher.group();
            String plain = plainText(fragment);
            if (plain.length() < 4 && !containsAny(fragment.toLowerCase(), "<svg", "<img", "<table")) {
                continue;
            }
            String signature = sha1(fragment, 12);
            if (!seen.add(signature)) {
                continue;
            }
            String componentType = componentType(fragment);
            result.add(componentPayload(templateId, componentType, sequence, category, fragment, assets));
            sequence++;
        }
        if (result.size() == 1) {
            result.add(componentPayload(templateId, "paragraph_block", 1, category, "<p>{{text}}</p>", assets));
        }
        return result;
    }

    /**
     * 构造页面容器组件。
     *
     * @param html       模板 HTML
     * @param templateId 模板 ID
     * @param assets     资产清单
     * @return 页面容器组件
     */
    private TemplatePayloadObject pageContainerComponent(String html, String templateId, TemplatePayloadArray assets) {
        TemplatePayloadObject component = componentPayload(templateId, "page_container", 1, "页面容器", stripNoise(html), assets);
        component.put("component_id", templateId + "_page_container_001");
        component.put("display_name", "页面容器");
        return component;
    }

    /**
     * 构造单个组件对象。
     *
     * @param templateId    模板 ID
     * @param componentType 组件类型
     * @param sequence      组件序号
     * @param category      模板分类
     * @param fragment      组件 HTML
     * @param assets        资产清单
     * @return 组件对象
     */
    private TemplatePayloadObject componentPayload(String templateId, String componentType, int sequence, String category, String fragment, TemplatePayloadArray assets) {
        TemplatePayloadObject component = new TemplatePayloadObject();
        String componentId = "%s_%s_%03d".formatted(templateId, componentType, sequence);
        component.put("component_id", componentId);
        component.put("template_id", templateId);
        component.put("component_type", componentType);
        component.put("display_name", componentDisplayName(componentType));
        component.put("category", TemplatePayloads.blankDefault(category, "其他模板"));
        component.put("raw_html", fragment);
        component.put("normalized_html", fragment);
        component.put("wechat_safe_html", fragment);
        component.put("plain_text", plainText(fragment));
        TemplatePayloadObject slots = componentSlots(componentType);
        TemplatePayloadArray assetIds = assetIdsForComponent(fragment, assets);
        component.put("component_name", componentDisplayName(componentType));
        component.put("component_role", componentUsageRules(componentType).string("content_policy"));
        component.put("slots", slots);
        component.put("asset_ids", assetIds);
        component.put("assets_used", assetIds);
        component.put("quality_score", componentQuality(fragment));
        applyComponentMetadata(component, componentType, sequence, new TemplatePayloadObject());
        return component;
    }

    /**
     * 补齐组件装配和使用元数据。
     *
     * @param component     组件对象
     * @param componentType 组件类型
     * @param sequence      组件序号
     * @param raw           模型原始组件对象
     */
    private void applyComponentMetadata(TemplatePayloadObject component, String componentType, int sequence, TemplatePayloadObject raw) {
        TemplatePayloadObject source = raw == null ? new TemplatePayloadObject() : raw;
        boolean repeatable = source.booleanObject("repeatable") == null ? defaultRepeatable(componentType) : source.booleanValue("repeatable");
        TemplatePayloadArray allowedPositions = normalizeStringArray(source.get("allowed_positions"), "");
        if (allowedPositions.isEmpty()) {
            allowedPositions = usagePositions(componentType);
        }
        String requiredPosition = firstNonBlank(text(source.get("required_position")), requiredPosition(componentType));
        if (!requiredPosition.isBlank() && !allowedPositions.contains(requiredPosition)) {
            TemplatePayloadArray merged = new TemplatePayloadArray();
            merged.add(requiredPosition);
            for (Object value : allowedPositions) {
                if (!merged.contains(value)) {
                    merged.add(value);
                }
            }
            allowedPositions = merged;
        }
        TemplatePayloadObject slots = component.object("slots") == null ? new TemplatePayloadObject() : component.object("slots");
        TemplatePayloadObject usageRules = normalizeComponentUsageRules(source.object("usage_rules"), componentType, repeatable, source.get("max_usage_per_article"), allowedPositions);
        component.put("component_key", safeToken(text(source.get("component_key")), ""));
        component.put("visual_weight", normalizeChoice(firstNonBlank(text(source.get("visual_weight")), component.string("visual_weight")), Set.of("high", "medium", "normal"), defaultVisualWeight(componentType, component.string("raw_html"))));
        component.put("content_density", normalizeChoice(source.get("content_density"), Set.of("low", "medium", "high"), "medium"));
        component.put("repeatable", repeatable);
        component.put("max_usage_per_article", usageRules.get("max_usage_per_article"));
        component.put("allowed_positions", allowedPositions);
        component.put("required_position", requiredPosition);
        component.put("slot_keys", slotKeys(slots));
        component.put("item_template", normalizeItemTemplate(source.object("item_template")));
        component.put("style_tokens", source.object("style_tokens") == null ? new TemplatePayloadObject() : source.object("style_tokens"));
        component.put("suitable_for_sections", normalizeStringArray(source.get("suitable_for_sections"), ""));
        component.put("not_suitable_for_sections", normalizeStringArray(source.get("not_suitable_for_sections"), ""));
        component.put("compatible_with", normalizeStringArray(source.get("compatible_with"), ""));
        component.put("incompatible_with", normalizeStringArray(source.get("incompatible_with"), ""));
        component.put("lock_rules", normalizeLockRules(source.object("lock_rules")));
        component.put("usage_rules", usageRules);
        component.put("mock_data", normalizeMockData(source.object("mock_data"), slots));
        component.put("wechat_compatibility", "high");
        component.put("compatibility_warnings", new TemplatePayloadArray());
        component.put("dedupe_reason", TemplatePayloads.valueOrEmpty(source.get("dedupe_reason")));
        int domOrder = intValue(source.get("dom_order"));
        if (domOrder <= 0) {
            domOrder = intValue(source.get("position"));
        }
        component.put("dom_order", domOrder > 0 ? domOrder : sequence);
        component.put("component_level", "page_container".equals(componentType) ? 0 : 1);
        component.put("parent_component_id", TemplatePayloads.valueOrEmpty(source.get("parent_component_id")));
        component.put("child_component_ids", source.array("child_component_ids") == null ? new TemplatePayloadArray() : source.array("child_component_ids"));
        component.put("contains_component_types", source.array("contains_component_types") == null ? new TemplatePayloadArray() : source.array("contains_component_types"));
    }

    /**
     * 归一化组件使用规则。
     *
     * @param rawRules         原始使用规则
     * @param componentType    组件类型
     * @param repeatable       是否可重复
     * @param rawMaxUsage      原始最大使用次数
     * @param allowedPositions 允许位置
     * @return 使用规则
     */
    private TemplatePayloadObject normalizeComponentUsageRules(TemplatePayloadObject rawRules, String componentType, boolean repeatable, Object rawMaxUsage, TemplatePayloadArray allowedPositions) {
        TemplatePayloadObject defaults = componentUsageRules(componentType, repeatable);
        TemplatePayloadObject result = new TemplatePayloadObject();
        result.putAll(defaults);
        if (rawRules != null && !rawRules.isEmpty()) {
            if (rawRules.get("max_usage_per_article") != null) {
                rawMaxUsage = rawRules.get("max_usage_per_article");
            }
            if (rawRules.get("allowed_positions") != null) {
                allowedPositions = normalizeStringArray(rawRules.get("allowed_positions"), "");
            }
            result.put("required_before", normalizeStringArray(rawRules.get("required_before"), ""));
            result.put("required_after", normalizeStringArray(rawRules.get("required_after"), ""));
            if (rawRules.booleanObject("avoid_adjacent_same_type") != null) {
                result.put("avoid_adjacent_same_type", rawRules.booleanValue("avoid_adjacent_same_type"));
            }
            if (rawRules.get("min_text_length") != null) {
                result.put("min_text_length", Math.max(0, intValue(rawRules.get("min_text_length"))));
            }
            if (rawRules.get("max_text_length") != null) {
                result.put("max_text_length", Math.max(0, intValue(rawRules.get("max_text_length"))));
            }
        }
        int maxUsage = intValue(rawMaxUsage);
        result.put("max_usage_per_article", maxUsage > 0 ? maxUsage : defaultMaxUsage(componentType, repeatable));
        result.put("allowed_positions", allowedPositions == null || allowedPositions.isEmpty() ? usagePositions(componentType) : allowedPositions);
        return result;
    }

    /**
     * 归一化组件子项模板。
     *
     * @param raw 原始子项模板
     * @return 子项模板
     */
    private Object normalizeItemTemplate(TemplatePayloadObject raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("repeatable", raw.booleanObject("repeatable") == null ? Boolean.TRUE : raw.booleanObject("repeatable"));
        String itemType = safeToken(text(raw.get("item_type")), "");
        if (!itemType.isBlank()) {
            result.put("item_type", itemType);
        }
        String html = firstNonBlank(text(raw.get("normalized_html")), text(raw.get("html")));
        if (!html.isBlank()) {
            result.put("normalized_html", html);
        }
        TemplatePayloadObject slots = normalizeAiSlots(raw.get("slots"), "", html, false);
        if (!slots.isEmpty()) {
            result.put("slots", slots);
        }
        TemplatePayloadObject mockData = raw.object("mock_data");
        if (mockData != null && !mockData.isEmpty()) {
            result.put("mock_data", mockData);
        }
        return result.size() > 1 ? result : null;
    }

    /**
     * 归一化组件锁定规则。
     *
     * @param raw 原始锁定规则
     * @return 锁定规则
     */
    private TemplatePayloadObject normalizeLockRules(TemplatePayloadObject raw) {
        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("locked", mergeStringArrays(raw == null ? null : raw.get("locked"), toJsonArray(List.of("style", "svg", "layout", "animation", "decoration", "structure")), 16));
        result.put("editable", mergeStringArrays(raw == null ? null : raw.get("editable"), toJsonArray(List.of("text", "image_url", "alt", "date", "data_value", "tags", "list_items")), 16));
        return result;
    }

    /**
     * 归一化组件模拟数据。
     *
     * @param raw   原始模拟数据
     * @param slots 槽位定义
     * @return 模拟数据
     */
    private TemplatePayloadObject normalizeMockData(TemplatePayloadObject raw, TemplatePayloadObject slots) {
        if (raw != null && !raw.isEmpty()) {
            return raw;
        }
        TemplatePayloadObject result = new TemplatePayloadObject();
        if (slots == null || slots.isEmpty()) {
            return result;
        }
        for (String slotKey : slots.keySet()) {
            result.put(slotKey, mockValueForSlot(slotKey));
        }
        return result;
    }

    /**
     * 根据槽位生成模拟值。
     *
     * @param slotKey 槽位 key
     * @return 模拟值
     */
    private String mockValueForSlot(String slotKey) {
        String key = TemplatePayloads.valueOrEmpty(slotKey).toLowerCase();
        if (key.contains("image") || key.endsWith("_url")) {
            return "https://picsum.photos/800/420";
        }
        if (key.contains("date")) {
            return "2026-05-06";
        }
        if (key.contains("quote")) {
            return "这里是一句需要重点强调的观点。";
        }
        if (key.contains("title")) {
            return "这里是一个可复用标题";
        }
        if (key.contains("tag") || key.contains("label")) {
            return "标签";
        }
        if (key.contains("icon") || key.contains("logo")) {
            return "svg_icon";
        }
        return "这里是一段可替换内容。";
    }

    /**
     * 合并两个字符串数组。
     *
     * @param first  第一组
     * @param second 第二组
     * @param limit  最大数量
     * @return 合并结果
     */
    private TemplatePayloadArray mergeStringArrays(Object first, Object second, int limit) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        List<Object> sources = new ArrayList<>();
        sources.add(first == null ? new TemplatePayloadArray() : first);
        sources.add(second == null ? new TemplatePayloadArray() : second);
        for (Object source : sources) {
            TemplatePayloadArray array = normalizeStringArray(source, "");
            for (Object value : array) {
                String text = text(value);
                if (!text.isBlank() && !result.contains(text)) {
                    result.add(text);
                    if (result.size() >= limit) {
                        return result;
                    }
                }
            }
        }
        return result;
    }

    /**
     * 提取槽位 key 数组。
     *
     * @param slots 槽位定义
     * @return 槽位 key 数组
     */
    private TemplatePayloadArray slotKeys(TemplatePayloadObject slots) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        if (slots == null || slots.isEmpty()) {
            return result;
        }
        for (String key : slots.keySet()) {
            if (!text(key).isBlank() && !result.contains(key)) {
                result.add(key);
            }
        }
        return result;
    }

    /**
     * 判断组件默认是否可重复。
     *
     * @param componentType 组件类型
     * @return 是否可重复
     */
    private boolean defaultRepeatable(String componentType) {
        return Set.of(
                "section_card", "paragraph_block", "key_point", "quote", "image_card", "list_card",
                "data_card", "chart", "comparison", "timeline", "hot_list", "trend_list",
                "process", "warning", "tags"
        ).contains(TemplatePayloads.valueOrEmpty(componentType));
    }

    /**
     * 返回组件可用位置。
     *
     * @param componentType 组件类型
     * @return 位置数组
     */
    private TemplatePayloadArray usagePositions(String componentType) {
        String type = TemplatePayloads.valueOrEmpty(componentType);
        if ("cover".equals(type) || "intro".equals(type) || "page_container".equals(type)) {
            return toJsonArray(List.of("start"));
        }
        if ("footer".equals(type) || "conclusion".equals(type)) {
            return toJsonArray(List.of("end"));
        }
        return toJsonArray(List.of("middle"));
    }

    /**
     * 返回组件必需位置。
     *
     * @param componentType 组件类型
     * @return 必需位置
     */
    private String requiredPosition(String componentType) {
        String type = TemplatePayloads.valueOrEmpty(componentType);
        if ("cover".equals(type) || "page_container".equals(type)) {
            return "start";
        }
        if ("footer".equals(type) || "conclusion".equals(type)) {
            return "end";
        }
        return "";
    }

    /**
     * 返回组件默认最大使用次数。
     *
     * @param componentType 组件类型
     * @param repeatable    是否可重复
     * @return 最大使用次数
     */
    private int defaultMaxUsage(String componentType, boolean repeatable) {
        if (!repeatable) {
            return 1;
        }
        String type = TemplatePayloads.valueOrEmpty(componentType);
        if ("paragraph_block".equals(type) || "section_card".equals(type)) {
            return 8;
        }
        if (Set.of("quote", "key_point", "data_card", "image_card").contains(type)) {
            return 3;
        }
        return 3;
    }

    /**
     * 返回组件默认视觉权重。
     *
     * @param componentType 组件类型
     * @param rawHtml       原始 HTML
     * @return 视觉权重
     */
    private String defaultVisualWeight(String componentType, String rawHtml) {
        String type = TemplatePayloads.valueOrEmpty(componentType);
        String html = TemplatePayloads.valueOrEmpty(rawHtml).toLowerCase();
        if (Set.of("cover", "image_card", "image_grid", "data_card", "chart", "animation").contains(type)
                || html.contains("linear-gradient") || html.contains("<svg")) {
            return "high";
        }
        if (Set.of("section_card", "key_point", "quote", "list_card", "conclusion", "warning").contains(type)) {
            return "medium";
        }
        return "normal";
    }

    /**
     * 聚合组件插槽。
     *
     * @param components 组件列表
     * @return 插槽聚合信息
     */
    private TemplatePayloadObject aggregateSlots(TemplatePayloadArray components) {
        TemplatePayloadObject slots = new TemplatePayloadObject();
        for (Object value : components) {
            TemplatePayloadObject component = (TemplatePayloadObject) value;
            TemplatePayloadObject componentSlots = component.object("slots") == null ? new TemplatePayloadObject() : component.object("slots");
            for (String key : componentSlots.keySet()) {
                TemplatePayloadObject slot = slots.object(key);
                if (slot == null) {
                    slot = new TemplatePayloadObject();
                    slot.put("name", key);
                    slot.put("component_ids", new TemplatePayloadArray());
                    slot.put("count", 0);
                    slots.put(key, slot);
                }
                slot.array("component_ids").add(component.string("component_id"));
                slot.put("count", intValue(slot.get("count")) + 1);
            }
        }
        return slots;
    }

    /**
     * 构造组件包使用规则。
     *
     * @param components 组件列表
     * @return 使用规则
     */
    private TemplatePayloadObject usageRules(TemplatePayloadArray components) {
        TemplatePayloadObject rules = new TemplatePayloadObject();
        rules.put("preferred_component_order", componentTypes(components));
        rules.put("repeatable_component_types", toJsonArray(List.of("section_header", "paragraph_block", "section_card", "quote", "key_point", "image_card", "list_card", "data_card")));
        rules.put("selection_strategy", "优先复用当前模板组件，保持视觉结构一致。");
        return rules;
    }

    /**
     * 归一化 AI 返回的组合蓝图。
     *
     * @param extracted  模型返回对象
     * @param components 组件列表
     * @return 组合蓝图
     */
    private TemplatePayloadArray normalizeAiCompositionBlueprint(TemplatePayloadObject extracted, TemplatePayloadArray components) {
        Object rawBlueprint = extracted.get("composition_blueprint");
        if (!(rawBlueprint instanceof TemplatePayloadArray blueprint) || blueprint.isEmpty()) {
            rawBlueprint = extracted.get("blueprint_hint");
        }
        if (!(rawBlueprint instanceof TemplatePayloadArray blueprint) || blueprint.isEmpty()) {
            return compositionBlueprint(components);
        }
        Map<String, TemplatePayloadObject> byId = new LinkedHashMap<>();
        Map<String, TemplatePayloadObject> byType = new LinkedHashMap<>();
        for (Object value : components) {
            if (!(value instanceof TemplatePayloadObject component)) {
                continue;
            }
            String componentId = TemplatePayloads.valueOrEmpty(component.get("component_id"));
            String componentType = TemplatePayloads.valueOrEmpty(component.get("component_type"));
            if (!componentId.isBlank()) {
                byId.put(componentId, component);
            }
            if (!componentType.isBlank() && !byType.containsKey(componentType)) {
                byType.put(componentType, component);
            }
        }
        TemplatePayloadArray result = new TemplatePayloadArray();
        int order = 1;
        Set<String> usedComponentIds = new HashSet<>();
        for (Object value : blueprint) {
            if (!(value instanceof TemplatePayloadObject raw)) {
                continue;
            }
            TemplatePayloadObject component = byId.get(TemplatePayloads.valueOrEmpty(raw.get("component_id")));
            if (component == null) {
                component = byId.get(TemplatePayloads.valueOrEmpty(raw.get("family_id")));
            }
            if (component == null) {
                component = byType.get(TemplatePayloads.valueOrEmpty(raw.get("component_type")));
            }
            if (component == null || "page_container".equals(component.string("component_type"))) {
                continue;
            }
            String componentId = component.string("component_id");
            if (!usedComponentIds.add(componentId)) {
                continue;
            }
            TemplatePayloadObject item = new TemplatePayloadObject();
            item.put("order", order++);
            item.put("component_id", componentId);
            item.put("component_type", component.string("component_type"));
            item.put("display_name", component.string("display_name"));
            item.put("required", raw.booleanObject("required") == null ? Boolean.FALSE : raw.booleanObject("required"));
            item.put("repeatable", raw.booleanObject("repeatable") == null ? component.booleanObject("repeatable") : raw.booleanObject("repeatable"));
            result.add(item);
        }
        return result.isEmpty() ? compositionBlueprint(components) : result;
    }

    /**
     * 构造组件组合蓝图。
     *
     * @param components 组件列表
     * @return 组合蓝图
     */
    private TemplatePayloadArray compositionBlueprint(TemplatePayloadArray components) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        int order = 1;
        for (Object value : components) {
            TemplatePayloadObject component = (TemplatePayloadObject) value;
            if ("page_container".equals(component.string("component_type"))) {
                continue;
            }
            TemplatePayloadObject item = new TemplatePayloadObject();
            item.put("order", order++);
            item.put("component_id", component.string("component_id"));
            item.put("component_type", component.string("component_type"));
            item.put("display_name", component.string("display_name"));
            result.add(item);
        }
        return result;
    }

    /**
     * 构造组件包装配索引，供正文规划阶段选择组件。
     *
     * @param pack 组件包
     * @return 装配索引
     */
    private TemplatePayloadObject assemblyIndex(TemplatePayloadObject pack) {
        TemplatePayloadObject meta = pack.object("template_meta") == null ? new TemplatePayloadObject() : pack.object("template_meta");
        TemplatePayloadArray components = pack.array("components") == null ? new TemplatePayloadArray() : pack.array("components");
        TemplatePayloadArray blueprint = pack.array("composition_blueprint") == null ? new TemplatePayloadArray() : pack.array("composition_blueprint");
        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("template_id", meta.get("template_id"));
        result.put("suitable_for", meta.array("suitable_for") == null ? new TemplatePayloadArray() : meta.array("suitable_for"));
        result.put("avoid_for", meta.array("avoid_for") == null ? new TemplatePayloadArray() : meta.array("avoid_for"));
        result.put("recommended_flow", assemblyRecommendedFlow(blueprint));
        result.put("components", assemblyComponentEntries(components));
        return result;
    }

    /**
     * 构造推荐组件流。
     *
     * @param blueprint 组合蓝图
     * @return 推荐组件流
     */
    private TemplatePayloadArray assemblyRecommendedFlow(TemplatePayloadArray blueprint) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        for (Object value : blueprint) {
            if (!(value instanceof TemplatePayloadObject item)) {
                continue;
            }
            TemplatePayloadObject flow = new TemplatePayloadObject();
            flow.put("position", intValue(firstNonBlank(text(item.get("position")), text(item.get("order")))));
            flow.put("component_type", item.string("component_type"));
            flow.put("component_id", item.string("component_id"));
            flow.put("required", item.booleanObject("required") == null ? Boolean.FALSE : item.booleanObject("required"));
            flow.put("repeatable", item.booleanObject("repeatable") == null ? Boolean.FALSE : item.booleanObject("repeatable"));
            result.add(flow);
        }
        return result;
    }

    /**
     * 构造组件装配条目。
     *
     * @param components 组件列表
     * @return 装配组件条目
     */
    private TemplatePayloadArray assemblyComponentEntries(TemplatePayloadArray components) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        for (Object value : components) {
            if (!(value instanceof TemplatePayloadObject component)) {
                continue;
            }
            TemplatePayloadObject aiSchema = component.object("ai_schema") == null ? new TemplatePayloadObject() : component.object("ai_schema");
            String componentType = firstNonBlank(text(aiSchema.get("component_type")), component.string("component_type"));
            TemplatePayloadObject entry = new TemplatePayloadObject();
            entry.put("component_id", firstNonBlank(text(aiSchema.get("component_id")), component.string("component_id")));
            entry.put("component_type", componentType);
            entry.put("component_name", firstNonBlank(text(aiSchema.get("component_name")), component.string("component_name"), component.string("display_name")));
            entry.put("content_shape", firstNonBlank(text(aiSchema.get("content_shape")), assemblyContentShape(componentType)));
            entry.put("use_when", firstNonBlank(text(aiSchema.get("use_when")), assemblyUseWhen(componentType)));
            entry.put("avoid_when", firstNonBlank(text(aiSchema.get("avoid_when")), assemblyAvoidWhen(componentType)));
            entry.put("allowed_positions", aiSchema.array("allowed_positions") == null
                    ? (component.array("allowed_positions") == null ? new TemplatePayloadArray() : component.array("allowed_positions"))
                    : aiSchema.array("allowed_positions"));
            entry.put("repeatable", aiSchema.booleanObject("repeatable") == null ? assemblyRepeatable(component) : aiSchema.booleanObject("repeatable"));
            entry.put("visual_weight", firstNonBlank(text(aiSchema.get("visual_weight")), component.string("visual_weight"), "normal"));
            entry.put("slot_schema", aiSchema.array("slot_schema") == null ? assemblySlotSchema(component.object("slots")) : aiSchema.array("slot_schema"));
            entry.put("compatible_with", component.array("compatible_with") == null ? new TemplatePayloadArray() : component.array("compatible_with"));
            entry.put("incompatible_with", component.array("incompatible_with") == null ? new TemplatePayloadArray() : component.array("incompatible_with"));
            entry.put("parent_component_id", TemplatePayloads.valueOrEmpty(component.get("parent_component_id")));
            entry.put("child_component_ids", component.array("child_component_ids") == null ? new TemplatePayloadArray() : component.array("child_component_ids"));
            result.add(entry);
        }
        return result;
    }

    /**
     * 构造组件槽位摘要。
     *
     * @param slots 组件槽位
     * @return 槽位摘要
     */
    private TemplatePayloadArray assemblySlotSchema(TemplatePayloadObject slots) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        if (slots == null || slots.isEmpty()) {
            return result;
        }
        for (String slotKey : slots.keySet()) {
            Object value = slots.get(slotKey);
            TemplatePayloadObject slot = value instanceof TemplatePayloadObject object ? object : new TemplatePayloadObject();
            TemplatePayloadObject item = new TemplatePayloadObject();
            item.put("slot_key", slotKey);
            item.put("label", TemplatePayloads.blankDefault(firstNonBlank(text(slot.get("label")), text(slot.get("description")), text(value)), slotKey));
            result.add(item);
        }
        return result;
    }

    /**
     * 判断装配索引中的组件是否可重复。
     *
     * @param component 组件
     * @return 是否可重复
     */
    private boolean assemblyRepeatable(TemplatePayloadObject component) {
        if (component.booleanObject("repeatable") != null) {
            return component.booleanValue("repeatable");
        }
        return !"page_container".equals(component.string("component_type"));
    }

    /**
     * 返回组件适用场景。
     *
     * @param componentType 组件类型
     * @return 适用场景
     */
    private String assemblyUseWhen(String componentType) {
        return switch (TemplatePayloads.valueOrEmpty(componentType)) {
            case "cover" -> "主题开篇、主视觉强调";
            case "intro" -> "背景交代、问题引入";
            case "section_card" -> "大章节拆解、方法论主体";
            case "section_header" -> "章节切换、提出新问题";
            case "subsection_header" -> "正文内部次级分割";
            case "paragraph_block" -> "分析解释、承上启下、展开细节";
            case "process" -> "步骤、方法清单、流程拆解";
            case "key_point" -> "重点结论、单点强调";
            case "quote" -> "金句、引用、外部观点";
            case "image_card" -> "配图说明、案例插图、单张视觉";
            case "image_grid" -> "工具清单、分类网格、资源列表";
            case "list_card" -> "清单、枚举、步骤概览";
            case "data_card" -> "数据指标、对比数字、表格信息";
            case "comparison" -> "方案对比、前后变化、优劣拆解";
            case "timeline" -> "时间线、阶段推进、事件脉络";
            case "warning" -> "误区提醒、风险提示、注意事项";
            case "conclusion" -> "总结升华、行动号召、结尾";
            case "footer" -> "尾部收束、账号引导、版权说明";
            case "tags" -> "标签、关键词、分类提示";
            default -> "通用内容块";
        };
    }

    /**
     * 返回组件避用场景。
     *
     * @param componentType 组件类型
     * @return 避用场景
     */
    private String assemblyAvoidWhen(String componentType) {
        return switch (TemplatePayloads.valueOrEmpty(componentType)) {
            case "cover" -> "短讯快报、极简无封面场景";
            case "intro" -> "纯列表快讯";
            case "section_card" -> "一句话提示";
            case "section_header" -> "连续长段正文中间";
            case "subsection_header" -> "开启大章节";
            case "paragraph_block" -> "封面主视觉";
            case "process" -> "纯观点抒情";
            case "key_point" -> "长段落铺陈";
            case "quote" -> "无观点来源的说明段";
            case "image_card" -> "纯文本总结";
            case "image_grid" -> "线性叙事段落";
            case "list_card" -> "需要完整论证的长段";
            case "data_card" -> "纯抒情段落";
            case "comparison" -> "单点提醒";
            case "timeline" -> "随机散点观点";
            case "warning" -> "轻松故事文";
            case "conclusion" -> "中部正文";
            case "footer" -> "正文主体";
            case "tags" -> "长段分析";
            default -> "";
        };
    }

    /**
     * 返回组件内容形态。
     *
     * @param componentType 组件类型
     * @return 内容形态
     */
    private String assemblyContentShape(String componentType) {
        return switch (TemplatePayloads.valueOrEmpty(componentType)) {
            case "cover" -> "hero";
            case "intro" -> "intro_paragraphs";
            case "section_card" -> "section_body";
            case "section_header" -> "heading";
            case "subsection_header" -> "subheading";
            case "paragraph_block" -> "body_paragraph";
            case "process" -> "step_sequence";
            case "key_point" -> "single_highlight";
            case "quote" -> "quote_callout";
            case "image_card" -> "image_card";
            case "image_grid" -> "grid_list";
            case "list_card" -> "bullet_list";
            case "data_card" -> "data_snapshot";
            case "comparison" -> "comparison";
            case "timeline" -> "timeline";
            case "warning" -> "warning_callout";
            case "conclusion" -> "closing";
            case "footer" -> "footer";
            case "tags" -> "tag_group";
            default -> "generic";
        };
    }

    /**
     * 构造整体质量分。
     *
     * @param components 组件列表
     * @param assets     资产列表
     * @param warnings   告警列表
     * @return 质量分
     */
    private TemplatePayloadObject qualityScore(TemplatePayloadArray components, TemplatePayloadArray assets, TemplatePayloadArray warnings) {
        int score = 70 + Math.min(20, components.size() * 2) + Math.min(10, assets.size());
        score -= warnings.size() * 6;
        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("overall", Math.max(30, Math.min(98, score)));
        result.put("component_reusability", Math.min(95, 60 + components.size() * 3));
        result.put("asset_richness", Math.min(95, 50 + assets.size() * 5));
        result.put("wechat_compatibility", warnings.isEmpty() ? 92 : 72);
        return result;
    }

    /**
     * 构造提取校验结果。
     *
     * @param templateId  模板 ID
     * @param components  组件列表
     * @param warnings    告警列表
     * @return 校验结果
     */
    private TemplatePayloadObject extractionValidation(String templateId, TemplatePayloadArray components, TemplatePayloadArray warnings) {
        TemplatePayloadObject checks = new TemplatePayloadObject();
        checks.put("unique_template_id", !text(templateId).isBlank());
        checks.put("has_page_container", components.stream().anyMatch(item -> "page_container".equals(((TemplatePayloadObject) item).string("component_type"))));
        checks.put("has_reusable_components", components.size() > 1);
        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("passed", Boolean.TRUE.equals(checks.booleanObject("unique_template_id")) && Boolean.TRUE.equals(checks.booleanObject("has_page_container")));
        result.put("warnings", warnings);
        result.put("checks", checks);
        return result;
    }

    /**
     * 构造提取报告。
     *
     * @param components 组件列表
     * @param assets     资产列表
     * @param slots      插槽信息
     * @param warnings   告警列表
     * @return 提取报告
     */
    private TemplatePayloadObject extractionReport(TemplatePayloadArray components, TemplatePayloadArray assets, TemplatePayloadObject slots, TemplatePayloadArray warnings) {
        TemplatePayloadObject componentCounts = new TemplatePayloadObject();
        for (Object value : components) {
            TemplatePayloadObject component = (TemplatePayloadObject) value;
            String type = TemplatePayloads.blankDefault(component.string("component_type"), "unknown");
            componentCounts.put(type, intValue(componentCounts.get(type)) + 1);
        }
        TemplatePayloadObject assetCounts = new TemplatePayloadObject();
        for (Object value : assets) {
            TemplatePayloadObject asset = (TemplatePayloadObject) value;
            String type = TemplatePayloads.blankDefault(asset.string("asset_type"), "unknown");
            assetCounts.put(type, intValue(assetCounts.get(type)) + 1);
        }
        TemplatePayloadObject report = new TemplatePayloadObject();
        report.put("component_count", components.size());
        report.put("asset_count", assets.size());
        report.put("svg_count", intValue(assetCounts.get("svg")));
        report.put("animation_count", intValue(assetCounts.get("animation")));
        report.put("gradient_count", 0);
        report.put("image_module_count", intValue(componentCounts.get("image_card")) + intValue(componentCounts.get("image_grid")));
        report.put("data_card_count", intValue(componentCounts.get("data_card")));
        report.put("chart_count", intValue(componentCounts.get("chart")));
        report.put("slot_count", slots.size());
        report.put("component_type_counts", componentCounts);
        report.put("asset_type_counts", assetCounts);
        report.put("warnings", warnings);
        return report;
    }

    /**
     * 追加指定类型的资产。
     *
     * @param result     资产结果
     * @param html       模板 HTML
     * @param templateId 模板 ID
     * @param assetType  资产类型
     * @param regex      匹配表达式
     */
    private void appendAssetMatches(TemplatePayloadArray result, String html, String templateId, String assetType, String regex) {
        Matcher matcher = Pattern.compile(regex).matcher(html == null ? "" : html);
        int sequence = 1;
        while (matcher.find() && sequence <= 100) {
            String raw = matcher.group();
            String assetKey = "%s_%03d".formatted(safeToken(assetType, "asset"), sequence);
            TemplatePayloadObject asset = new TemplatePayloadObject();
            asset.put("asset_id", "%s_%s".formatted(templateId, assetKey));
            asset.put("template_id", templateId);
            asset.put("asset_key", assetKey);
            asset.put("candidate_key", assetKey);
            asset.put("asset_type", assetType);
            asset.put("asset_name", assetDisplayName(assetType, sequence));
            asset.put("description", assetDescription(assetType));
            asset.put("raw_code", raw);
            asset.put("raw_html", raw);
            asset.put("usage_rules", toJsonArray(List.of("只能在当前 template_id 内复用", "保留原始结构和 inline style")));
            asset.put("used_by_components", new TemplatePayloadArray());
            result.add(asset);
            sequence++;
        }
    }

    /**
     * 构造资产展示名称。
     *
     * @param assetType 资产类型
     * @param sequence  序号
     * @return 展示名称
     */
    private String assetDisplayName(String assetType, int sequence) {
        return switch (assetType) {
            case "svg" -> "SVG 视觉资产 " + sequence;
            case "image" -> "图片资产 " + sequence;
            case "animation" -> "动画资产 " + sequence;
            default -> "模板资产 " + sequence;
        };
    }

    /**
     * 构造资产描述。
     *
     * @param assetType 资产类型
     * @return 资产描述
     */
    private String assetDescription(String assetType) {
        return switch (assetType) {
            case "svg" -> "模板内 SVG 视觉资产。";
            case "image" -> "模板内图片占位资产。";
            case "animation" -> "模板内动画视觉资产。";
            default -> "模板内可复用视觉资产。";
        };
    }

    /**
     * 构造组件插槽定义。
     *
     * @param componentType 组件类型
     * @return 插槽定义
     */
    private TemplatePayloadObject componentSlots(String componentType) {
        TemplatePayloadObject slots = new TemplatePayloadObject();
        if ("section_header".equals(componentType) || "subsection_header".equals(componentType) || "key_point".equals(componentType)) {
            slots.put("title", slotSpec("标题", "text"));
            slots.put("text", slotSpec("正文", "text"));
            return slots;
        }
        if ("quote".equals(componentType)) {
            slots.put("quote", slotSpec("引用", "text"));
            return slots;
        }
        if ("image_card".equals(componentType) || "image_grid".equals(componentType)) {
            slots.put("image", slotSpec("图片", "image"));
            slots.put("caption", slotSpec("图片说明", "text"));
            return slots;
        }
        if ("data_card".equals(componentType) || "chart".equals(componentType)) {
            slots.put("label", slotSpec("标签", "text"));
            slots.put("value", slotSpec("数值", "text"));
            slots.put("text", slotSpec("说明", "text"));
            return slots;
        }
        if ("page_container".equals(componentType)) {
            slots.put("content", slotSpec("页面内容", "rich_text"));
            return slots;
        }
        if (!"page_container".equals(componentType)) {
            slots.put("text", slotSpec("正文", "text"));
        }
        return slots;
    }

    /**
     * 构造单个插槽描述。
     *
     * @param label 插槽名称
     * @param type  插槽类型
     * @return 插槽描述
     */
    private TemplatePayloadObject slotSpec(String label, String type) {
        TemplatePayloadObject slot = new TemplatePayloadObject();
        slot.put("label", label);
        slot.put("type", type);
        slot.put("required", true);
        return slot;
    }

    /**
     * 构造组件质量信息。
     *
     * @param fragment 组件 HTML
     * @return 组件质量信息
     */
    private TemplatePayloadObject componentQuality(String fragment) {
        String lower = TemplatePayloads.valueOrEmpty(fragment).toLowerCase();
        TemplatePayloadObject score = new TemplatePayloadObject();
        score.put("style_score", (lower.contains("style=") ? 40 : 10) + (lower.contains("linear-gradient") ? 20 : 0) + (lower.contains("box-shadow") ? 12 : 0));
        score.put("semantic_score", plainText(fragment).length() > 20 ? 70 : 45);
        return score;
    }

    /**
     * 构造组件使用规则。
     *
     * @param componentType 组件类型
     * @return 使用规则
     */
    private TemplatePayloadObject componentUsageRules(String componentType) {
        return componentUsageRules(componentType, defaultRepeatable(componentType));
    }

    /**
     * 构造组件使用规则。
     *
     * @param componentType 组件类型
     * @param repeatable    是否可重复
     * @return 使用规则
     */
    private TemplatePayloadObject componentUsageRules(String componentType, boolean repeatable) {
        TemplatePayloadObject rules = new TemplatePayloadObject();
        rules.put("repeatable", repeatable);
        rules.put("max_usage_per_article", defaultMaxUsage(componentType, repeatable));
        rules.put("allowed_positions", usagePositions(componentType));
        rules.put("required_before", new TemplatePayloadArray());
        rules.put("required_after", new TemplatePayloadArray());
        rules.put("avoid_adjacent_same_type", !"paragraph_block".equals(componentType) && !"section_card".equals(componentType));
        rules.put("min_text_length", 0);
        rules.put("max_text_length", Set.of("key_point", "quote", "list_card").contains(TemplatePayloads.valueOrEmpty(componentType)) ? 300 : 900);
        rules.put("recommended_position", "footer".equals(componentType) ? "ending" : "body");
        rules.put("content_policy", "保留模板视觉结构，替换插槽内容。");
        return rules;
    }

    /**
     * 查找组件引用到的资产 ID。
     *
     * @param fragment 组件 HTML
     * @param assets   资产列表
     * @return 资产 ID 列表
     */
    private TemplatePayloadArray assetIdsForComponent(String fragment, TemplatePayloadArray assets) {
        return assetIdsForComponent(fragment, assets, new TemplatePayloadArray());
    }

    /**
     * 查找组件引用到的资产 ID。
     *
     * @param fragment 组件 HTML
     * @param assets   资产列表
     * @param refs     资产引用别名
     * @return 资产 ID 列表
     */
    private TemplatePayloadArray assetIdsForComponent(String fragment, TemplatePayloadArray assets, TemplatePayloadArray refs) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        String html = TemplatePayloads.valueOrEmpty(fragment);
        Map<String, String> aliasToAssetId = assetAliasToIdMap(assets);
        if (refs != null) {
            for (Object ref : refs) {
                String assetId = aliasToAssetId.get(assetAliasKey(ref));
                if (!text(assetId).isBlank() && !result.contains(assetId)) {
                    result.add(assetId);
                }
            }
        }
        for (Object value : assets) {
            TemplatePayloadObject asset = (TemplatePayloadObject) value;
            String raw = text(asset.get("raw_code"));
            String assetId = asset.string("asset_id");
            if (!raw.isBlank() && html.contains(raw) && !result.contains(assetId)) {
                result.add(assetId);
            }
        }
        return result;
    }

    /**
     * 构造资产别名到资产 ID 的映射。
     *
     * @param assets 资产列表
     * @return 别名到资产 ID 的映射
     */
    private Map<String, String> assetAliasToIdMap(TemplatePayloadArray assets) {
        Map<String, String> result = new LinkedHashMap<>();
        if (assets == null || assets.isEmpty()) {
            return result;
        }
        for (Object value : assets) {
            if (!(value instanceof TemplatePayloadObject asset)) {
                continue;
            }
            String assetId = text(asset.get("asset_id"));
            if (assetId.isBlank()) {
                continue;
            }
            putAssetIdAlias(result, asset.get("asset_id"), assetId);
            putAssetIdAlias(result, asset.get("asset_key"), assetId);
            putAssetIdAlias(result, asset.get("candidate_key"), assetId);
            putAssetIdAlias(result, asset.get("asset_family_id"), assetId);
            putAssetIdAlias(result, asset.get("asset_name"), assetId);
        }
        return result;
    }

    /**
     * 写入资产对象别名。
     *
     * @param aliases 别名索引
     * @param alias   别名
     * @param asset   资产对象
     */
    private void putAssetAlias(Map<String, TemplatePayloadObject> aliases, Object alias, TemplatePayloadObject asset) {
        String key = assetAliasKey(alias);
        if (!key.isBlank()) {
            aliases.putIfAbsent(key, asset);
        }
    }

    /**
     * 写入资产 ID 别名。
     *
     * @param aliases 别名索引
     * @param alias   别名
     * @param assetId 资产 ID
     */
    private void putAssetIdAlias(Map<String, String> aliases, Object alias, String assetId) {
        String key = assetAliasKey(alias);
        if (!key.isBlank()) {
            aliases.putIfAbsent(key, assetId);
        }
    }

    /**
     * 归一化资产别名。
     *
     * @param value 原始别名
     * @return 归一化别名
     */
    private String assetAliasKey(Object value) {
        return safeToken(text(value), "");
    }

    /**
     * 提取组件类型列表。
     *
     * @param components 组件列表
     * @return 组件类型列表
     */
    private TemplatePayloadArray componentTypes(TemplatePayloadArray components) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        for (Object value : components) {
            String type = ((TemplatePayloadObject) value).string("component_type");
            if (!text(type).isBlank() && !result.contains(type)) {
                result.add(type);
            }
        }
        return result;
    }

    /**
     * 根据来源文件生成模板 ID。
     *
     * @param sourceFile 来源文件
     * @return 模板 ID
     */
    private String templateIdForSource(String sourceFile) {
        return "tpl_" + sha1(sourceFile, 12);
    }

    /**
     * 从模板相对路径提取分类。
     *
     * @param relativePath 模板相对路径
     * @return 模板分类
     */
    private String templateCategory(String relativePath) {
        String normalized = text(relativePath).replace('\\', '/');
        int slash = normalized.indexOf('/');
        String category = slash > 0 ? normalized.substring(0, slash) : "其他模板";
        return "尚未适配".equals(category) ? "其他模板" : TemplatePayloads.blankDefault(category, "其他模板");
    }

    /**
     * 汇总注册表引擎版本。
     *
     * @param packs 组件包列表
     * @return 引擎版本
     */
    private String registryEngineVersion(List<TemplatePayloadObject> packs) {
        Set<String> versions = new HashSet<>();
        for (TemplatePayloadObject pack : packs) {
            TemplatePayloadObject meta = pack.object("template_meta") == null ? new TemplatePayloadObject() : pack.object("template_meta");
            String version = text(meta.get("engine_version"));
            if (!version.isBlank()) {
                versions.add(version);
            }
        }
        if (versions.isEmpty()) {
            return ENGINE_VERSION;
        }
        return versions.size() == 1 ? versions.iterator().next() : "mixed";
    }

    /**
     * 提取唯一正则命中值。
     *
     * @param pattern 正则
     * @param text    文本
     * @param limit   最大数量
     * @return 唯一值列表
     */
    private TemplatePayloadArray uniqueMatches(Pattern pattern, String text, int limit) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        Matcher matcher = pattern.matcher(text == null ? "" : text);
        while (matcher.find() && result.size() < limit) {
            String value = matcher.groupCount() >= 2 ? matcher.group(2) : matcher.groupCount() >= 1 ? matcher.group(1) : matcher.group();
            value = TemplatePayloads.valueOrEmpty(value).trim();
            if (!value.isBlank() && !result.contains(value)) {
                result.add(value);
            }
        }
        return result;
    }

    /**
     * 截取数组前几项。
     *
     * @param values 原数组
     * @param limit  最大数量
     * @return 新数组
     */
    private TemplatePayloadArray firstItems(TemplatePayloadArray values, int limit) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        for (int i = 0; i < values.size() && i < limit; i++) {
            result.add(values.get(i));
        }
        return result;
    }

    /**
     * 提取指定 CSS 属性值。
     *
     * @param styles   style 属性列表
     * @param property CSS 属性
     * @param limit    最大数量
     * @return 属性值列表
     */
    private TemplatePayloadArray cssValues(TemplatePayloadArray styles, String property, int limit) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        Pattern pattern = Pattern.compile("(?i)" + Pattern.quote(property) + "\\s*:\\s*([^;]+)");
        for (Object value : styles) {
            Matcher matcher = pattern.matcher(text(value));
            while (matcher.find() && result.size() < limit) {
                String item = matcher.group(1).trim();
                if (!item.isBlank() && !result.contains(item)) {
                    result.add(item);
                }
            }
        }
        return result;
    }

    /**
     * 提取间距相关 CSS 声明。
     *
     * @param styles style 属性列表
     * @param limit  最大数量
     * @return 间距声明列表
     */
    private TemplatePayloadArray spacingValues(TemplatePayloadArray styles, int limit) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        Pattern pattern = Pattern.compile("(?i)((?:margin|padding|gap)[^:]*\\s*:\\s*[^;]+)");
        for (Object value : styles) {
            Matcher matcher = pattern.matcher(text(value));
            while (matcher.find() && result.size() < limit) {
                String item = matcher.group(1).trim();
                if (!item.isBlank() && !result.contains(item)) {
                    result.add(item);
                }
            }
        }
        return result;
    }

    /**
     * 提取第一个 CSS 属性值。
     *
     * @param html         模板 HTML
     * @param property     CSS 属性
     * @param defaultValue 默认值
     * @return CSS 属性值
     */
    private String firstCssValue(String html, String property, String defaultValue) {
        Matcher matcher = Pattern.compile("(?i)" + Pattern.quote(property) + "\\s*:\\s*([^;\"}]+)").matcher(html == null ? "" : html);
        return matcher.find() ? matcher.group(1).trim() : defaultValue;
    }

    /**
     * 构造视觉摘要。
     *
     * @param designDna 设计特征
     * @param html      模板 HTML
     * @return 视觉摘要
     */
    private String visualSummary(TemplatePayloadObject designDna, String html) {
        TemplatePayloadArray colors = designDna.array("primary_colors") == null ? new TemplatePayloadArray() : designDna.array("primary_colors");
        List<String> parts = new ArrayList<>();
        if (!colors.isEmpty()) {
            parts.add("主色 " + String.join(", ", colors.stream().map(String::valueOf).toList()));
        }
        if (!designDna.array("gradients").isEmpty()) {
            parts.add("包含渐变背景");
        }
        String lower = TemplatePayloads.valueOrEmpty(html).toLowerCase();
        if (lower.contains("box-shadow")) {
            parts.add("有卡片阴影");
        }
        if (lower.contains("border-radius")) {
            parts.add("圆角组件明显");
        }
        parts.add("版式为 " + layoutType(html));
        return String.join("，", parts);
    }

    /**
     * 判断内容密度。
     *
     * @param html 模板 HTML
     * @return 内容密度
     */
    private String contentDensity(String html) {
        int paragraphs = countRegex(html, "(?is)<p\\b");
        int headings = countRegex(html, "(?is)<h[1-4]\\b");
        if (paragraphs + headings >= 16) {
            return "high";
        }
        return paragraphs + headings >= 8 ? "medium" : "low";
    }

    /**
     * 判断版式类型。
     *
     * @param html 模板 HTML
     * @return 版式类型
     */
    private String layoutType(String html) {
        String lower = TemplatePayloads.valueOrEmpty(html).toLowerCase();
        if (lower.contains("<img") || lower.contains("background-image")) {
            return "image_story";
        }
        if (lower.contains("<table")) {
            return "data_card";
        }
        if (lower.contains("display:grid") || lower.contains("grid-template-columns")) {
            return "grid";
        }
        if (lower.contains("box-shadow") || lower.contains("border-radius")) {
            return "card_stack";
        }
        return "article_flow";
    }

    /**
     * 提取公众号兼容性告警。
     *
     * @param html 模板 HTML
     * @return 告警列表
     */
    private TemplatePayloadArray wechatWarnings(String html) {
        TemplatePayloadArray warnings = new TemplatePayloadArray();
        String lower = TemplatePayloads.valueOrEmpty(html).toLowerCase();
        if (lower.contains("position: fixed")) {
            warnings.add("存在 position: fixed，微信公众号兼容性较弱。");
        }
        if (lower.contains("backdrop-filter")) {
            warnings.add("存在 backdrop-filter，部分微信环境可能不稳定。");
        }
        if (lower.contains("filter:")) {
            warnings.add("存在 CSS filter，部分微信环境可能不稳定。");
        }
        if (lower.contains("@font-face")) {
            warnings.add("存在外部字体声明，微信公众号正文环境不可依赖字体文件。");
        }
        return warnings;
    }

    /**
     * 移除脚本和样式噪声。
     *
     * @param html 模板 HTML
     * @return 清理后的 HTML
     */
    private String stripNoise(String html) {
        return SCRIPT_STYLE_PATTERN.matcher(TemplatePayloads.valueOrEmpty(html)).replaceAll(" ");
    }

    /**
     * 判断组件类型。
     *
     * @param fragment 组件 HTML
     * @return 组件类型
     */
    private String componentType(String fragment) {
        String lower = TemplatePayloads.valueOrEmpty(fragment).toLowerCase();
        if (lower.startsWith("<h2") || lower.startsWith("<h1")) {
            return "section_header";
        }
        if (lower.startsWith("<h3") || lower.startsWith("<h4")) {
            return "subsection_header";
        }
        if (lower.startsWith("<blockquote") || lower.contains("border-left")) {
            return "quote";
        }
        if (lower.contains("<img")) {
            return lower.contains("<figure") ? "image_card" : "image_grid";
        }
        if (lower.startsWith("<ul") || lower.startsWith("<ol")) {
            return "list_card";
        }
        if (lower.startsWith("<table")) {
            return "data_card";
        }
        if (lower.contains("<svg")) {
            return "chart";
        }
        if (lower.startsWith("<section") || lower.startsWith("<article") || lower.startsWith("<div")) {
            return "section_card";
        }
        return "paragraph_block";
    }

    /**
     * 返回组件展示名称。
     *
     * @param componentType 组件类型
     * @return 展示名称
     */
    private String componentDisplayName(String componentType) {
        return switch (componentType) {
            case "page_container" -> "页面容器";
            case "section_header" -> "章节标题";
            case "subsection_header" -> "小节标题";
            case "section_card" -> "内容卡片";
            case "paragraph_block" -> "正文段落";
            case "key_point" -> "重点提示";
            case "quote" -> "引用模块";
            case "image_card" -> "图片卡片";
            case "image_grid" -> "图片组";
            case "list_card" -> "列表卡片";
            case "data_card" -> "数据卡片";
            case "chart" -> "图表模块";
            default -> "模板组件";
        };
    }

    /**
     * 生成安全主题 key。
     *
     * @param name 模板名称
     * @param seed 兜底种子
     * @return 安全 key
     */
    private String safeThemeKey(String name, String seed) {
        String normalized = TemplatePayloads.valueOrEmpty(name).trim().toLowerCase()
                .replaceAll("[^\\w\\u4e00-\\u9fff-]+", "-")
                .replaceAll("-{2,}", "-")
                .replaceAll("^-|-$", "");
        String asciiOnly = normalized.replaceAll("[^a-z0-9_-]+", "-")
                .replaceAll("-{2,}", "-")
                .replaceAll("^-+|-+$", "")
                .replaceAll("^_+|_+$", "");
        if (!asciiOnly.isBlank()) {
            return asciiOnly;
        }
        return "learned-" + sha1(TemplatePayloads.blankDefault(seed, TemplatePayloads.blankDefault(name, "learned-template")), 12);
    }

    /**
     * 截取左侧字符串。
     *
     * @param value  原始字符串
     * @param length 最大长度
     * @return 截取后的字符串
     */
    private String left(String value, int length) {
        String text = TemplatePayloads.valueOrEmpty(value);
        return text.substring(0, Math.min(Math.max(length, 0), text.length()));
    }

    /**
     * 组合模板库原始数据和统计信息。
     *
     * @param workspaceId 工作空间 ID
     * @param accountId 当前账号 ID
     * @return 模板库原始数据
     */
    private TemplatePayloadObject rawTemplateLibraryPayload(Long workspaceId, Long accountId) {
        TemplatePayloadArray themes = listBuiltInThemeLibrary();
        TemplatePayloadArray learnedStyles = enrichLearnedStyles(styleLibraryService.listStyles(workspaceId, accountId));
        TemplatePayloadObject articleTemplates = listArticleTemplateLibrary(workspaceId);
        TemplatePayloadObject assetRegistry = workspaceAssetRegistry(workspaceId, loadJsonObject(REGISTRY_MANIFEST));
        TemplatePayloadObject stats = new TemplatePayloadObject();
        stats.put("built_in_theme_count", themes.size());
        stats.put("learned_style_count", learnedStyles.size());
        stats.put("article_template_count", articleTemplates.array("items").size());
        stats.put("article_template_category_count", articleTemplates.array("categories").size());
        stats.put("template_asset_pack_count", intValue(assetRegistry.get("style_pack_count")));
        stats.put("template_asset_component_count", intValue(assetRegistry.get("component_count")));
        stats.put("template_asset_raw_asset_count", intValue(assetRegistry.get("asset_count")));

        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("built_in_themes", themes);
        result.put("learned_styles", learnedStyles);
        result.put("article_templates", articleTemplates);
        result.put("asset_registry", assetRegistry);
        result.put("stats", stats);
        return result;
    }

    /**
     * 组合内置静态组件包注册表和工作空间导入模板组件包统计。
     *
     * @param workspaceId 工作空间 ID
     * @param base        静态注册表
     * @return 合并后的注册表
     */
    private TemplatePayloadObject workspaceAssetRegistry(Long workspaceId, TemplatePayloadObject base) {
        TemplatePayloadObject registry = base == null ? new TemplatePayloadObject() : new TemplatePayloadObject(base);
        if (templateAssetService == null || workspaceId == null) {
            return registry;
        }
        int packCount = intValue(registry.get("style_pack_count"));
        int componentCount = intValue(registry.get("component_count"));
        int assetCount = intValue(registry.get("asset_count"));
        TemplatePayloadArray savedPaths = registry.array("saved_style_pack_paths");
        for (TemplateAssetSnapshotDTO asset : templateAssetService.listWorkspaceAssets(workspaceId)) {
            TemplatePayloadObject summary = parseObjectOrEmpty(asset.getSummaryJson());
            if (summary.isEmpty()) {
                continue;
            }
            packCount++;
            TemplatePayloadObject report = summary.object("extraction_report");
            componentCount += intValue(report.get("component_count"));
            assetCount += intValue(report.get("asset_count"));
            savedPaths.add("db:tb_template_asset/" + asset.getTemplateId());
        }
        registry.put("style_pack_count", packCount);
        registry.put("component_count", componentCount);
        registry.put("asset_count", assetCount);
        registry.put("saved_style_pack_paths", savedPaths);
        return registry;
    }

    /**
     * 安全解析 JSON 对象。
     *
     * @param value JSON 文本
     * @return JSON 对象
     */
    private TemplatePayloadObject parseObjectOrEmpty(String value) {
        try {
            String text = text(value);
            return text.isBlank() ? new TemplatePayloadObject() : TemplatePayloadObject.parse(text);
        } catch (Exception ignored) {
            return new TemplatePayloadObject();
        }
    }

    /**
     * 查询当前激活账号；账号不存在时返回 null。
     *
     * @param user 当前用户
     * @return 激活账号快照
     */
    private PlatformAccountShellDTO activeAccountOrNull(UserRefDTO user) {
        if (platformAccountService == null || user == null) {
            return null;
        }
        try {
            return platformAccountService.activeShell(user.userId());
        } catch (Exception ignored) {
            return null;
        }
    }

    private Long workspaceId(WorkspaceRequestContext context, PlatformAccountShellDTO account) {
        if (context != null && context.getWorkspaceId() != null) {
            return context.getWorkspaceId();
        }
        if (account != null && account.getWorkspaceId() != null) {
            return account.getWorkspaceId();
        }
        Long userId = context == null ? null : context.getOperatorUserId();
        if (userId == null || workspaceApplicationService == null) {
            return null;
        }
        return workspaceApplicationService.ensureDefaultWorkspaceId(userId, null);
    }

    private Long workspaceId(WorkspaceRequestContext context, UserRefDTO user, PlatformAccountShellDTO account) {
        Long resolved = workspaceId(context, account);
        if (resolved != null || user == null || workspaceApplicationService == null) {
            return resolved;
        }
        return workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name());
    }

    /**
     * 读取系统 YAML 主题列表。
     *
     * @return 系统主题列表
     */
    private TemplatePayloadArray listBuiltInThemeLibrary() {
        TemplatePayloadArray result = new TemplatePayloadArray();
        if (templateAssetResourceService == null) {
            return result;
        }
        for (TemplateResourceFile resource : templateAssetResourceService.listThemeResources()) {
            result.add(themeItemFromFile(resource));
        }
        return result;
    }

    /**
     * 根据主题资源构造主题条目。
     *
     * @param resource 主题资源快照
     * @return 主题条目
     */
    private TemplatePayloadObject themeItemFromFile(TemplateResourceFile resource) {
        String themeName = text(resource.fileStem());
        try {
            ThemeConfigSnapshot theme = templateAssetResourceService.themeConfig(themeName);
            String name = TemplatePayloads.blankDefault(theme.nameValue(), themeName);
            String description = TemplatePayloads.valueOrEmpty(theme.descriptionValue()).trim();
            String label = themeOptionLabel(name, description);
            TemplatePayloadObject colors = TemplatePayloadObject.parse(TemplatePayloads.toJsonString(theme.getColors()));
            TemplatePayloadObject item = baseTemplateItem("wewrite:" + name, "system", "yaml_theme", name, label);
            item.put("description", description);
            item.put("category", "系统内置");
            item.put("status", "ready");
            item.put("usage", "适合直接生成标准公众号排版效果。");
            item.put("template_type", "style_only");
            item.put("path", "classpath:" + TemplateAssetResourceService.THEME_ROOT + "/" + resource.relativePath());
            item.put("updated_at", resource.updatedAt());
            item.put("preview_kind", "system_theme");
            item.put("preview_key", name);
            item.put("manifest", buildThemeTemplateManifest(name, label, description));
            TemplatePayloadObject meta = new TemplatePayloadObject();
            meta.put("color_count", colors.size());
            meta.put("theme_colors", colors);
            item.put("meta", meta);
            return item;
        } catch (Exception ex) {
            TemplatePayloadObject item = baseTemplateItem("wewrite:" + themeName, "system", "yaml_theme", themeName, themeName);
            item.put("description", "主题读取失败：" + ex.getMessage());
            item.put("category", "系统内置");
            item.put("status", "broken");
            item.put("usage", "当前模板文件读取失败，需要检查配置。");
            item.put("template_type", "style_only");
            item.put("path", "classpath:" + TemplateAssetResourceService.THEME_ROOT + "/" + resource.relativePath());
            item.put("updated_at", resource.updatedAt());
            item.put("preview_kind", "system_theme");
            item.put("preview_key", themeName);
            item.put("manifest", buildThemeTemplateManifest(themeName, themeName, ""));
            item.put("meta", new TemplatePayloadObject());
            return item;
        }
    }

    /**
     * 读取本地文章模板列表。
     *
     * @return 文章模板分组和条目
     */
    private TemplatePayloadObject listArticleTemplateLibrary(Long workspaceId) {
        TemplatePayloadObject result = new TemplatePayloadObject();
        TemplatePayloadArray categories = new TemplatePayloadArray();
        TemplatePayloadArray items = new TemplatePayloadArray();
        result.put("root", "classpath:/" + TemplateAssetResourceService.HTML_TEMPLATE_ROOT);
        List<TemplateResourceFile> resources = templateAssetResourceService == null
                ? List.of()
                : templateAssetResourceService.listArticleTemplateResources(TEMPLATE_SOURCE_SUFFIXES, Set.of("components", "__pycache__", ".git"));
        if (resources.isEmpty()) {
            appendWorkspaceArticleTemplates(workspaceId, categories, items);
            result.put("available", !items.isEmpty());
            result.put("categories", categories);
            result.put("items", items);
            return result;
        }
        TemplatePayloadArray stylePackIndex = loadJsonArray(STYLE_PACK_INDEX);
        appendArticleTemplateCategories(resources, categories, items, stylePackIndex);
        disambiguateArticleTemplateLabels(items);
        appendWorkspaceArticleTemplates(workspaceId, categories, items);
        result.put("available", true);
        result.put("categories", categories);
        result.put("items", items);
        return result;
    }

    /**
     * 按模板分类追加模板条目。
     *
     * @param resources      模板资源快照列表
     * @param categories     分类响应数组
     * @param items          模板条目响应数组
     * @param stylePackIndex 组件包索引
     */
    private void appendArticleTemplateCategories(List<TemplateResourceFile> resources, TemplatePayloadArray categories, TemplatePayloadArray items, TemplatePayloadArray stylePackIndex) {
        Map<String, List<TemplateResourceFile>> grouped = new LinkedHashMap<>();
        for (TemplateResourceFile resource : resources) {
            String categoryName = TemplatePayloads.blankDefault(resource.category(), "其他模板");
            String displayCategory = "尚未适配".equals(categoryName) ? "其他模板" : categoryName;
            grouped.computeIfAbsent(displayCategory, ignored -> new ArrayList<>()).add(resource);
        }
        for (Map.Entry<String, List<TemplateResourceFile>> entry : grouped.entrySet()) {
            appendArticleTemplateCategory(entry.getKey(), entry.getValue(), categories, items, stylePackIndex);
        }
    }

    /**
     * 追加一个分类下的模板条目。
     *
     * @param displayCategory 展示分类
     * @param resources       模板资源快照列表
     * @param categories      分类响应数组
     * @param items           模板条目响应数组
     * @param stylePackIndex  组件包索引
     */
    private void appendArticleTemplateCategory(String displayCategory, List<TemplateResourceFile> resources, TemplatePayloadArray categories, TemplatePayloadArray items, TemplatePayloadArray stylePackIndex) {
        TemplatePayloadObject category = new TemplatePayloadObject();
        category.put("name", displayCategory);
        category.put("count", resources.size());
        category.put("hidden_duplicate_count", 0);
        category.put("status", "ready");
        categories.add(category);
        for (TemplateResourceFile resource : resources) {
            items.add(articleTemplateItem(resource, displayCategory, stylePackIndex));
        }
    }

    /**
     * 追加工作空间导入模板。
     *
     * @param workspaceId 工作空间 ID
     * @param categories  分类响应数组
     * @param items       模板条目响应数组
     */
    private void appendWorkspaceArticleTemplates(Long workspaceId, TemplatePayloadArray categories, TemplatePayloadArray items) {
        if (templateAssetService == null || workspaceId == null) {
            return;
        }
        List<TemplateAssetSnapshotDTO> assets = templateAssetService.listWorkspaceAssets(workspaceId);
        if (assets.isEmpty()) {
            return;
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (TemplateAssetSnapshotDTO asset : assets) {
            String category = TemplatePayloads.blankDefault(asset.getCategory(), "用户上传");
            counts.put(category, counts.getOrDefault(category, 0) + 1);
            items.add(workspaceArticleTemplateItem(asset));
        }
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            TemplatePayloadObject category = new TemplatePayloadObject();
            category.put("name", entry.getKey());
            category.put("count", entry.getValue());
            category.put("hidden_duplicate_count", 0);
            category.put("status", "ready");
            category.put("source", "workspace");
            categories.add(category);
        }
    }

    /**
     * 构造工作空间导入模板条目。
     *
     * @param asset 模板资产快照
     * @return 模板条目
     */
    private TemplatePayloadObject workspaceArticleTemplateItem(TemplateAssetSnapshotDTO asset) {
        TemplatePayloadObject meta = articleTemplateExcerpt(asset);
        String displayName = TemplatePayloads.blankDefault(meta.string("title"), asset.getTemplateName());
        TemplatePayloadObject summary = parseObjectOrEmpty(asset.getSummaryJson());
        TemplatePayloadObject assetStatus = templateAssetStatus(asset, summary);
        TemplatePayloadObject manifest = buildHtmlTemplateManifest(asset.getTemplateId(), displayName, asset.getCategory(), meta);
        manifest.put("template_asset_mode", "style_pack");
        manifest.put("source_kind", "markdown".equals(asset.getSourceFormat()) ? "markdown_template" : "imported_html");
        manifest.put("asset_pack_status", assetStatus.string("status"));
        TemplatePayloadObject assetPack = new TemplatePayloadObject();
        assetPack.put("status", TemplatePayloads.blankDefault(assetStatus.string("status"), "missing"));
        assetPack.put("template_id", TemplatePayloads.valueOrEmpty(assetStatus.string("template_id")));
        assetPack.put("component_count", intValue(assetStatus.get("component_count")));
        assetPack.put("asset_count", intValue(assetStatus.get("asset_count")));
        assetPack.put("slot_count", intValue(assetStatus.get("slot_count")));
        assetPack.put("quality_overall", assetStatus.get("quality_overall"));
        assetPack.put("validation_passed", Boolean.TRUE.equals(assetStatus.booleanObject("validation_passed")));
        manifest.put("asset_pack", assetPack);

        TemplatePayloadObject item = baseTemplateItem("article-template:" + asset.getTemplateId(), "workspace",
                "markdown".equals(asset.getSourceFormat()) ? "markdown_template" : "html_template",
                asset.getTemplateId(), displayName);
        item.put("description", TemplatePayloads.blankDefault(meta.string("excerpt"), "工作空间导入模板，可直接预览和选用。"));
        item.put("category", TemplatePayloads.blankDefault(asset.getCategory(), "用户上传"));
        item.put("status", "ready".equals(asset.getStatus()) ? "ready" : "source_saved");
        item.put("usage", "适合用导入模板结构来呈现公众号内容。");
        item.put("template_type", "structured");
        item.put("path", "db:tb_template_asset/" + asset.getTemplateId());
        item.put("relative_path", asset.getTemplateId());
        item.put("updated_at", "");
        item.put("preview_kind", "markdown".equals(asset.getSourceFormat()) ? "markdown_template" : "html_template");
        item.put("preview_key", asset.getTemplateId());
        item.put("manifest", manifest);
        TemplatePayloadObject responseMeta = new TemplatePayloadObject();
        responseMeta.put("section_count", intValue(meta.get("section_count")));
        responseMeta.put("image_count", intValue(meta.get("image_count")));
        responseMeta.put("paragraph_count", intValue(meta.get("paragraph_count")));
        responseMeta.put("duplicate_file_count", 0);
        responseMeta.put("duplicate_files", new TemplatePayloadArray());
        responseMeta.put("asset_pack", assetStatus);
        responseMeta.put("source_kind", "markdown".equals(asset.getSourceFormat()) ? "markdown_template" : "imported_html");
        item.put("meta", responseMeta);
        return item;
    }

    /**
     * 构造单个文章模板条目。
     *
     * @param resource       模板资源快照
     * @param category       展示分类
     * @param stylePackIndex 组件包索引
     * @return 模板条目
     */
    private TemplatePayloadObject articleTemplateItem(TemplateResourceFile resource, String category, TemplatePayloadArray stylePackIndex) {
        String relativePath = text(resource.relativePath());
        TemplatePayloadObject meta = articleTemplateExcerpt(resource);
        String displayName = TemplatePayloads.blankDefault(meta.string("title"), resource.fileStem());
        TemplatePayloadObject assetStatus = templateAssetStatus(resource, stylePackIndex);
        TemplatePayloadObject manifest = buildHtmlTemplateManifest(relativePath, displayName, category, meta);
        manifest.put("template_asset_mode", "style_pack");
        manifest.put("source_kind", MARKDOWN_SUFFIXES.contains(resource.suffix()) ? "markdown_template" : "local_html");
        manifest.put("asset_pack_status", assetStatus.string("status"));
        TemplatePayloadObject assetPack = new TemplatePayloadObject();
        assetPack.put("status", TemplatePayloads.blankDefault(assetStatus.string("status"), "missing"));
        assetPack.put("template_id", TemplatePayloads.valueOrEmpty(assetStatus.string("template_id")));
        assetPack.put("component_count", intValue(assetStatus.get("component_count")));
        assetPack.put("asset_count", intValue(assetStatus.get("asset_count")));
        assetPack.put("slot_count", intValue(assetStatus.get("slot_count")));
        assetPack.put("quality_overall", assetStatus.get("quality_overall"));
        assetPack.put("validation_passed", Boolean.TRUE.equals(assetStatus.booleanObject("validation_passed")));
        manifest.put("asset_pack", assetPack);

        TemplatePayloadObject item = baseTemplateItem("article-template:" + relativePath, "local",
                MARKDOWN_SUFFIXES.contains(resource.suffix()) ? "markdown_template" : "html_template",
                resource.fileStem(), displayName);
        item.put("description", TemplatePayloads.blankDefault(meta.string("excerpt"), "本地模板，可直接作为公众号模板预览和选用。"));
        item.put("category", category);
        item.put("status", "ready");
        item.put("usage", "适合用更强视觉结构来呈现公众号内容。");
        item.put("template_type", "structured");
        item.put("path", "classpath:" + TemplateAssetResourceService.HTML_TEMPLATE_ROOT + "/" + relativePath);
        item.put("relative_path", relativePath);
        item.put("updated_at", resource.updatedAt());
        item.put("preview_kind", MARKDOWN_SUFFIXES.contains(resource.suffix()) ? "markdown_template" : "html_template");
        item.put("preview_key", relativePath);
        item.put("manifest", manifest);
        TemplatePayloadObject responseMeta = new TemplatePayloadObject();
        responseMeta.put("section_count", intValue(meta.get("section_count")));
        responseMeta.put("image_count", intValue(meta.get("image_count")));
        responseMeta.put("paragraph_count", intValue(meta.get("paragraph_count")));
        responseMeta.put("duplicate_file_count", 0);
        responseMeta.put("duplicate_files", new TemplatePayloadArray());
        responseMeta.put("asset_pack", assetStatus);
        responseMeta.put("source_kind", MARKDOWN_SUFFIXES.contains(resource.suffix()) ? "markdown_template" : "local_html");
        item.put("meta", responseMeta);
        return item;
    }

    /**
     * 增强用户风格模板的预览字段。
     *
     * @param styles 风格库条目列表
     * @return 增强后的风格列表
     */
    private TemplatePayloadArray enrichLearnedStyles(Collection<StyleLibraryItemDTO> styles) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        if (styles == null) {
            return result;
        }
        for (StyleLibraryItemDTO style : styles) {
            if (style == null) {
                continue;
            }
            String themeKey = text(style.getThemeKey());
            TemplatePayloadObject item = stylePayload(style);
            item.put("source", "learned");
            item.put("engine", "learned_theme");
            if (!themeKey.isBlank()) {
                item.put("preview_kind", "learned_theme");
                item.put("preview_key", themeKey);
            }
            item.put("template_type", "style_only");
            item.put("manifest", buildLearnedStyleManifest(item));
            item.put("description", TemplatePayloads.blankDefault(item.string("notes"), "已学习参考链接的样式气质，当前还没有提取出可复用骨架。"));
            result.add(item);
        }
        return result;
    }

    private TemplatePayloadObject stylePayload(StyleLibraryItemDTO style) {
        TemplatePayloadObject item = new TemplatePayloadObject();
        item.put("id", style.getId());
        item.put("name", TemplatePayloads.valueOrEmpty(style.getName()));
        item.put("status", TemplatePayloads.valueOrEmpty(style.getStatus()));
        item.put("status_label", TemplatePayloads.valueOrEmpty(style.getStatusLabel()));
        item.put("source_type_label", TemplatePayloads.valueOrEmpty(style.getSourceTypeLabel()));
        item.put("theme_key", TemplatePayloads.valueOrEmpty(style.getThemeKey()));
        item.put("notes", TemplatePayloads.valueOrEmpty(style.getNotes()));
        item.put("source_value", TemplatePayloads.valueOrEmpty(style.getSourceValue()));
        item.put("updated_at", TemplatePayloads.valueOrEmpty(style.getUpdatedAt()));
        item.put("preview_kind", TemplatePayloads.valueOrEmpty(style.getPreviewKind()));
        item.put("preview_key", TemplatePayloads.valueOrEmpty(style.getPreviewKey()));
        item.put("description", TemplatePayloads.valueOrEmpty(style.getDescription()));
        item.put("template_type", TemplatePayloads.valueOrEmpty(style.getTemplateType()));
        item.put("manifest", new TemplatePayloadObject());
        item.put("source_type", TemplatePayloads.valueOrEmpty(style.getSourceType()));
        return item;
    }

    /**
     * 构造模板条目的通用字段。
     *
     * @param id     模板 ID
     * @param source 来源类型
     * @param engine 模板引擎
     * @param name   模板名称
     * @param label  展示名称
     * @return 模板条目
     */
    private TemplatePayloadObject baseTemplateItem(String id, String source, String engine, String name, String label) {
        TemplatePayloadObject item = new TemplatePayloadObject();
        item.put("id", id);
        item.put("source", source);
        item.put("engine", engine);
        item.put("name", name);
        item.put("label", label);
        return item;
    }

    /**
     * 构造系统主题的写作模板描述。
     *
     * @param themeName   主题标识
     * @param label       展示名称
     * @param description 主题描述
     * @return 模板描述
     */
    private TemplatePayloadObject buildThemeTemplateManifest(String themeName, String label, String description) {
        String lower = (themeName + " " + label + " " + description).toLowerCase();
        String preferredTone;
        String preferredParagraphStyle;
        List<String> optionalBlocks;
        int preferredSectionCount;
        List<String> wordCountFit;
        String layoutSummary;
        if (containsAny(lower, "newspaper", "editorial", "ink", "warm")) {
            preferredTone = "像主笔评论，判断明确，节奏稳，适合杂志感长文。";
            preferredParagraphStyle = "偏长段叙述，中间穿插一句拔高判断，少碎句。";
            optionalBlocks = List.of("lead", "summary", "quote", "cta");
            preferredSectionCount = 4;
            wordCountFit = List.of("3000-4000", "4000-5000");
            layoutSummary = "偏编辑评论与杂志长文结构，适合趋势分析和深度判断。";
        } else if (containsAny(lower, "tech", "sspai", "bytedance", "bold", "focus")) {
            preferredTone = "信息密度高、判断直接，适合科技、产品、行业拆解。";
            preferredParagraphStyle = "段落节奏偏快，但仍以完整自然段为主，可插对比块。";
            optionalBlocks = List.of("lead", "summary", "quote", "compare", "cta");
            preferredSectionCount = 4;
            wordCountFit = List.of("2000-3000", "3000-4000");
            layoutSummary = "偏科技和信息流写法，适合行业拆解、产品分析、热点快评。";
        } else {
            preferredTone = "克制、清晰、信息优先，适合标准公众号分析稿。";
            preferredParagraphStyle = "自然段清楚，结构稳定，以 3 个 H2 左右展开最稳。";
            optionalBlocks = List.of("summary", "quote", "cards", "cta");
            preferredSectionCount = 3;
            wordCountFit = List.of("2000-3000", "3000-4000");
            layoutSummary = "偏样式型模板，适合标准公众号长文和多数行业分析内容。";
        }
        return buildTemplateManifest(themeName, TemplatePayloads.blankDefault(label, themeName), "style_only",
                TemplatePayloads.blankDefault(description, layoutSummary), List.of("cta"), optionalBlocks,
                preferredSectionCount, preferredTone, preferredParagraphStyle, wordCountFit, layoutSummary);
    }

    /**
     * 构造 HTML 模板的写作模板描述。
     *
     * @param relativePath 模板相对路径
     * @param label        展示名称
     * @param category     模板分类
     * @param meta         文件元信息
     * @return 模板描述
     */
    private TemplatePayloadObject buildHtmlTemplateManifest(String relativePath, String label, String category, TemplatePayloadObject meta) {
        int sectionCount = intValue(meta.get("section_count"));
        int paragraphCount = intValue(meta.get("paragraph_count"));
        int preferredSectionCount = Math.max(3, Math.min(sectionCount == 0 ? 4 : sectionCount, 5));
        String preferredTone;
        String preferredParagraphStyle;
        List<String> optionalBlocks;
        String layoutSummary;
        switch (TemplatePayloads.blankDefault(category, "其他模板")) {
            case "科技数码" -> {
                preferredTone = "科技主笔感，判断直接，适合产品和行业分析。";
                preferredParagraphStyle = "开头先下判断，中段适合插入对比块或摘要块。";
                optionalBlocks = new ArrayList<>(List.of("lead", "summary", "quote", "compare", "cta"));
                layoutSummary = "科技和数码类强结构模板，适合行业判断、产品拆解和热点快评。";
            }
            case "财经投资" -> {
                preferredTone = "理性克制，但要有鲜明判断，适合市场、产业、估值讨论。";
                preferredParagraphStyle = "适合用摘要块和对比块先交代结论，再展开论证。";
                optionalBlocks = new ArrayList<>(List.of("lead", "summary", "quote", "compare", "cards", "cta"));
                layoutSummary = "财经类强结构模板，适合成本、市场、产业趋势和投资相关内容。";
            }
            case "情感心理" -> {
                preferredTone = "有人味、有共情，但不要鸡汤腔。";
                preferredParagraphStyle = "适合导语、金句块和卡片块，段落可以更柔和。";
                optionalBlocks = new ArrayList<>(List.of("lead", "quote", "cards", "cta"));
                layoutSummary = "情感与心理类模板，适合共情叙事、关系判断和心理观察。";
            }
            case "健康养生" -> {
                preferredTone = "稳、可信、少吓人，适合把复杂信息讲得明白。";
                preferredParagraphStyle = "适合摘要块和卡片块，强调可执行建议。";
                optionalBlocks = new ArrayList<>(List.of("lead", "summary", "cards", "cta"));
                layoutSummary = "健康科普类模板，适合知识解释、误区澄清和建议整合。";
            }
            case "美食旅行" -> {
                preferredTone = "有画面感，但信息要实用，适合场景化表达。";
                preferredParagraphStyle = "适合卡片块、图片说明和轻松自然段。";
                optionalBlocks = new ArrayList<>(List.of("lead", "cards", "cta"));
                layoutSummary = "美食旅行类模板，适合体验记录、攻略推荐和场景化内容。";
            }
            default -> {
                preferredTone = "清楚、自然、有节奏，适合多数公众号内容。";
                preferredParagraphStyle = "适合导语、摘要、正文和结尾行动块。";
                optionalBlocks = new ArrayList<>(List.of("lead", "summary", "quote", "cards", "cta"));
                layoutSummary = "通用强结构模板，适合多数公众号内容。";
            }
        }
        if (paragraphCount >= 10 && !optionalBlocks.contains("summary")) {
            optionalBlocks.add("summary");
        }
        if (paragraphCount >= 12 && !optionalBlocks.contains("quote")) {
            optionalBlocks.add("quote");
        }
        return buildTemplateManifest(relativePath, label, "structured", layoutSummary, List.of("lead", "cta"),
                optionalBlocks, preferredSectionCount, preferredTone, preferredParagraphStyle,
                templateWordCountFit(preferredSectionCount, "structured"), layoutSummary);
    }

    /**
     * 构造用户风格模板的写作模板描述。
     *
     * @param item 风格条目
     * @return 模板描述
     */
    private TemplatePayloadObject buildLearnedStyleManifest(TemplatePayloadObject item) {
        String name = TemplatePayloads.blankDefault(item.string("name"), TemplatePayloads.blankDefault(item.string("theme_key"), "用户学习模板"));
        String notes = text(item.get("notes"));
        String description = notes.isBlank() ? "从参考公众号学习出的私有风格模板，优先保留样式气质，再逐步补结构。" : notes;
        return buildTemplateManifest(TemplatePayloads.blankDefault(item.string("theme_key"), name), name, "style_only",
                description, List.of("cta"), List.of("lead", "summary", "quote", "cards", "cta"), 3,
                "优先贴近参考公众号的气质、节奏和段落风格。",
                "先稳住开头和段落节奏，尽量避免模型默认写法。",
                List.of("2000-3000", "3000-4000"), "用户学习模板，当前优先继承样式和气质，后续可继续补强结构规则。");
    }

    /**
     * 构造统一的模板 manifest。
     *
     * @param templateId              模板 ID
     * @param name                    模板名称
     * @param templateType            模板类型
     * @param description             模板说明
     * @param requiredBlocks          必需区块
     * @param optionalBlocks          可选区块
     * @param preferredSectionCount   推荐章节数量
     * @param preferredTone           推荐语气
     * @param preferredParagraphStyle 推荐段落风格
     * @param wordCountFit            适合字数区间
     * @param layoutSummary           版式摘要
     * @return 模板 manifest
     */
    private TemplatePayloadObject buildTemplateManifest(
            String templateId,
            String name,
            String templateType,
            String description,
            List<String> requiredBlocks,
            List<String> optionalBlocks,
            int preferredSectionCount,
            String preferredTone,
            String preferredParagraphStyle,
            List<String> wordCountFit,
            String layoutSummary
    ) {
        TemplatePayloadArray required = toJsonArray(requiredBlocks);
        TemplatePayloadArray optional = toJsonArray(optionalBlocks.stream().filter(item -> !requiredBlocks.contains(item)).distinct().toList());
        TemplatePayloadObject writingRules = new TemplatePayloadObject();
        writingRules.put("required_blocks", required);
        writingRules.put("optional_blocks", optional);
        writingRules.put("preferred_section_count", preferredSectionCount);
        writingRules.put("preferred_tone", preferredTone);
        writingRules.put("preferred_paragraph_style", preferredParagraphStyle);
        writingRules.put("word_count_fit", toJsonArray(wordCountFit));
        TemplatePayloadObject sectionRule = new TemplatePayloadObject();
        sectionRule.put("min_count", Math.max(3, preferredSectionCount - 1));
        sectionRule.put("max_count", Math.max(4, preferredSectionCount + 1));
        TemplatePayloadObject slotRules = new TemplatePayloadObject();
        slotRules.put("section", sectionRule);
        TemplatePayloadObject renderMap = new TemplatePayloadObject();
        renderMap.put("lead", "#slot-lead");
        renderMap.put("summary", "#slot-summary");
        renderMap.put("sections", "#slot-sections");
        renderMap.put("quote", "#slot-quote");
        renderMap.put("compare", "#slot-compare");
        renderMap.put("cards", "#slot-cards");
        renderMap.put("cta", "#slot-cta");
        TemplatePayloadObject manifest = new TemplatePayloadObject();
        manifest.put("id", templateId);
        manifest.put("name", name);
        manifest.put("template_type", templateType);
        manifest.put("description", description);
        manifest.put("writing_rules", writingRules);
        manifest.put("slot_rules", slotRules);
        manifest.put("render_map", renderMap);
        manifest.put("layout_summary", layoutSummary);
        return manifest;
    }

    /**
     * 读取模板资源的摘要信息。
     *
     * @param resource 模板资源快照
     * @return 摘要信息
     */
    private TemplatePayloadObject articleTemplateExcerpt(TemplateResourceFile resource) {
        String raw = text(resource.content());
        TemplatePayloadObject meta = new TemplatePayloadObject();
        if (MARKDOWN_SUFFIXES.contains(resource.suffix())) {
            String title = markdownTitle(raw, resource.fileStem());
            meta.put("title", title);
            meta.put("section_count", countRegex(raw, "(?m)^##\\s+"));
            meta.put("image_count", countRegex(raw, "!\\[[^]]*]\\([^)]*\\)"));
            meta.put("paragraph_count", countMarkdownParagraphs(raw));
            meta.put("excerpt", plainText(raw).substring(0, Math.min(160, plainText(raw).length())));
            return meta;
        }
        String clean = SCRIPT_STYLE_PATTERN.matcher(raw).replaceAll(" ");
        String title = firstHtmlText(clean, "h1");
        if (title.isBlank()) {
            title = firstHtmlText(clean, "title");
        }
        if (title.isBlank()) {
            title = firstHtmlText(clean, "h2");
        }
        String plain = plainText(clean);
        meta.put("title", title);
        meta.put("section_count", countRegex(clean, "(?is)<section\\b"));
        meta.put("image_count", countRegex(clean, "(?is)<img\\b"));
        meta.put("paragraph_count", countRegex(clean, "(?is)<p\\b"));
        meta.put("excerpt", plain.substring(0, Math.min(160, plain.length())));
        return meta;
    }

    /**
     * 读取工作空间导入模板摘要信息。
     *
     * @param asset 模板资产快照
     * @return 摘要信息
     */
    private TemplatePayloadObject articleTemplateExcerpt(TemplateAssetSnapshotDTO asset) {
        String raw = text(asset == null ? "" : asset.getSourceContent());
        TemplatePayloadObject meta = new TemplatePayloadObject();
        if (asset != null && "markdown".equals(asset.getSourceFormat())) {
            String title = markdownTitle(raw, asset.getTemplateName());
            meta.put("title", title);
            meta.put("section_count", countRegex(raw, "(?m)^##\\s+"));
            meta.put("image_count", countRegex(raw, "!\\[[^]]*]\\([^)]*\\)"));
            meta.put("paragraph_count", countMarkdownParagraphs(raw));
            String plain = plainText(raw);
            meta.put("excerpt", plain.substring(0, Math.min(160, plain.length())));
            return meta;
        }
        String clean = SCRIPT_STYLE_PATTERN.matcher(raw).replaceAll(" ");
        String title = firstHtmlText(clean, "h1");
        if (title.isBlank()) {
            title = firstHtmlText(clean, "title");
        }
        if (title.isBlank()) {
            title = firstHtmlText(clean, "h2");
        }
        String plain = plainText(clean);
        meta.put("title", title);
        meta.put("section_count", countRegex(clean, "(?is)<section\\b"));
        meta.put("image_count", countRegex(clean, "(?is)<img\\b"));
        meta.put("paragraph_count", countRegex(clean, "(?is)<p\\b"));
        meta.put("excerpt", plain.substring(0, Math.min(160, plain.length())));
        return meta;
    }

    /**
     * 查询工作空间模板资产组件包状态。
     *
     * @param asset   模板资产快照
     * @param summary 组件包摘要
     * @return 组件包状态
     */
    private TemplatePayloadObject templateAssetStatus(TemplateAssetSnapshotDTO asset, TemplatePayloadObject summary) {
        if (asset == null || summary == null || summary.isEmpty()) {
            TemplatePayloadObject missing = new TemplatePayloadObject();
            missing.put("status", "missing");
            missing.put("message", "尚未提取组件包。");
            return missing;
        }
        TemplatePayloadObject templateMeta = summary.object("template_meta") == null ? new TemplatePayloadObject() : summary.object("template_meta");
        String engineVersion = text(templateMeta.get("engine_version"));
        String extractionMode = text(templateMeta.get("extraction_mode")).toLowerCase();
        boolean needsAiRebuild = !"ai".equals(extractionMode) && !engineVersion.startsWith("template-asset-ai");
        String status = text(asset.getStylePackJson()).isBlank() ? "missing" : "ready";
        String message = "ready".equals(status) ? "组件包已就绪。" : "组件包不存在，需要重新提取组件包。";
        if ("ready".equals(status) && !text(asset.getSourceHash()).equals(text(summary.get("source_hash")))) {
            status = "outdated";
            message = "源模板已变化，需要重新提取组件包。";
        }
        if ("ready".equals(status) && needsAiRebuild) {
            status = "outdated";
            message = "当前组件包建议执行 AI 提取。";
        }
        TemplatePayloadObject report = summary.object("extraction_report") == null ? new TemplatePayloadObject() : summary.object("extraction_report");
        TemplatePayloadObject quality = summary.object("quality_score") == null ? new TemplatePayloadObject() : summary.object("quality_score");
        TemplatePayloadObject validation = summary.object("extraction_validation") == null ? new TemplatePayloadObject() : summary.object("extraction_validation");
        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("status", status);
        result.put("message", message);
        result.put("template_id", asset.getTemplateId());
        result.put("engine_version", engineVersion);
        result.put("extraction_mode", extractionMode);
        result.put("needs_ai_rebuild", needsAiRebuild);
        result.put("style_pack_path", "db:tb_template_asset/" + asset.getTemplateId());
        result.put("component_count", intValue(report.get("component_count")));
        result.put("asset_count", intValue(report.get("asset_count")));
        result.put("slot_count", intValue(report.get("slot_count")));
        result.put("quality_overall", quality.get("overall"));
        result.put("validation_passed", Boolean.TRUE.equals(validation.booleanObject("passed")));
        return result;
    }

    /**
     * 查询模板组件包状态。
     *
     * @param resource       模板资源快照
     * @param stylePackIndex 组件包索引
     * @return 组件包状态
     */
    private TemplatePayloadObject templateAssetStatus(TemplateResourceFile resource, TemplatePayloadArray stylePackIndex) {
        TemplatePayloadObject summary = findStylePackSummaryInIndex(resource.relativePath(), stylePackIndex);
        if (summary == null) {
            TemplatePayloadObject missing = new TemplatePayloadObject();
            missing.put("status", "missing");
            missing.put("message", "尚未提取组件包。");
            return missing;
        }
        String packResource = resolveStylePackResource(summary);
        boolean packExists = packResource != null
                && templateAssetResourceService != null
                && !templateAssetResourceService.templateAssetText(packResource).isBlank();
        TemplatePayloadObject templateMeta = summary.object("template_meta") == null ? new TemplatePayloadObject() : summary.object("template_meta");
        String engineVersion = text(templateMeta.get("engine_version"));
        String extractionMode = text(templateMeta.get("extraction_mode")).toLowerCase();
        boolean needsAiRebuild = !"ai".equals(extractionMode) && !engineVersion.startsWith("template-asset-ai");
        String status = packExists ? "ready" : "missing";
        String message = packExists ? "组件包已就绪。" : "组件包文件不存在，需要重新提取组件包。";
        if ("ready".equals(status)) {
            String currentHash = sha1(resource.content(), 40);
            if (!currentHash.equals(text(summary.get("source_hash")))) {
                status = "outdated";
                message = "源模板已变化，需要重新提取组件包。";
            }
        }
        if ("ready".equals(status) && needsAiRebuild) {
            status = "outdated";
            message = "当前组件包建议执行 AI 提取。";
        }
        TemplatePayloadObject report = summary.object("extraction_report") == null ? new TemplatePayloadObject() : summary.object("extraction_report");
        TemplatePayloadObject quality = summary.object("quality_score") == null ? new TemplatePayloadObject() : summary.object("quality_score");
        TemplatePayloadObject validation = summary.object("extraction_validation") == null ? new TemplatePayloadObject() : summary.object("extraction_validation");
        TemplatePayloadObject result = new TemplatePayloadObject();
        result.put("status", status);
        result.put("message", message);
        result.put("template_id", summary.string("template_id"));
        result.put("engine_version", engineVersion);
        result.put("extraction_mode", extractionMode);
        result.put("needs_ai_rebuild", needsAiRebuild);
        result.put("style_pack_path", packResource == null ? text(summary.get("style_pack_path")) : packResource);
        result.put("component_count", intValue(report.get("component_count")));
        result.put("asset_count", intValue(report.get("asset_count")));
        result.put("slot_count", intValue(report.get("slot_count")));
        result.put("quality_overall", quality.get("overall"));
        result.put("validation_passed", Boolean.TRUE.equals(validation.booleanObject("passed")));
        return result;
    }

    /**
     * 查找组件包摘要。
     *
     * @param key 模板 key
     * @return 组件包摘要
     */
    private TemplatePayloadObject findStylePackSummary(String key) {
        return findStylePackSummaryInIndex(key, loadJsonArray(STYLE_PACK_INDEX));
    }

    /**
     * 从工作空间模板资产读取组件包。
     *
     * @param workspaceId 工作空间 ID
     * @param key         模板 key
     * @return 组件包；不存在时返回空对象
     */
    private TemplatePayloadObject loadWorkspaceStylePack(Long workspaceId, String key) {
        if (templateAssetService == null || workspaceId == null) {
            return new TemplatePayloadObject();
        }
        TemplateAssetSnapshotDTO asset = templateAssetService.findWorkspaceAsset(workspaceId, key);
        if (asset == null || text(asset.getStylePackJson()).isBlank()) {
            return new TemplatePayloadObject();
        }
        return parseObjectOrEmpty(asset.getStylePackJson());
    }

    /**
     * 在组件包索引中查找摘要。
     *
     * @param key   模板 key
     * @param index 组件包索引
     * @return 组件包摘要
     */
    private TemplatePayloadObject findStylePackSummaryInIndex(String key, TemplatePayloadArray index) {
        String normalized = text(key);
        for (Object value : index) {
            TemplatePayloadObject item = value instanceof TemplatePayloadObject jsonObject ? jsonObject : TemplatePayloadObject.parse(TemplatePayloadObject.toJSONString(value));
            TemplatePayloadObject meta = item.object("template_meta") == null ? new TemplatePayloadObject() : item.object("template_meta");
            if (normalized.equals(text(item.get("source_file")))
                    || normalized.equals(text(meta.get("source_file")))
                    || normalized.equals(text(item.get("template_id")))
                    || normalized.equals(text(meta.get("template_id")))) {
                return item;
            }
        }
        return null;
    }

    /**
     * 根据组件包摘要读取组件包文件。
     *
     * @param summary 组件包摘要
     * @return 组件包 JSON
     */
    private TemplatePayloadObject loadStylePack(TemplatePayloadObject summary) {
        String stylePackJson = templateAssetResourceService == null ? "" : templateAssetResourceService.templateAssetText(resolveStylePackResource(summary));
        if (stylePackJson.isBlank()) {
            return null;
        }
        try {
            return TemplatePayloadObject.parse(stylePackJson);
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * 解析组件包资源相对路径。
     *
     * @param summary 组件包摘要
     * @return 组件包资源相对路径
     */
    private String resolveStylePackResource(TemplatePayloadObject summary) {
        String stylePackPath = text(summary.get("style_pack_path"));
        if (stylePackPath.isBlank()) {
            String templateId = text(summary.get("template_id"));
            stylePackPath = templateId.isBlank() ? "" : "style_packs/" + templateId + ".json";
        }
        if (stylePackPath.isBlank()) {
            return null;
        }
        String normalized = stylePackPath.replace('\\', '/');
        return isAbsoluteResourcePath(normalized) ? null : normalized;
    }

    /**
     * 判断资源路径是否带有本地绝对路径语义。
     *
     * @param path 资源路径
     * @return true 表示绝对路径
     */
    private boolean isAbsoluteResourcePath(String path) {
        String value = text(path);
        return value.startsWith("/") || value.matches("^[A-Za-z]:/.*");
    }

    /**
     * 补齐组件包运行时可消费字段。
     *
     * @param pack 组件包
     * @return 组件包
     */
    private TemplatePayloadObject enrichTemplateStylePack(TemplatePayloadObject pack) {
        if (pack == null || pack.isEmpty()) {
            return pack;
        }
        TemplatePayloadArray components = pack.array("components");
        if (components == null || components.isEmpty()) {
            return pack;
        }
        for (Object value : components) {
            if (value instanceof TemplatePayloadObject component) {
                enrichTemplateComponent(component);
            }
        }
        return pack;
    }

    /**
     * 补齐单个组件的安全 HTML 和 AI 选择摘要。
     *
     * @param component 组件对象
     */
    private void enrichTemplateComponent(TemplatePayloadObject component) {
        if (text(component.get("wechat_safe_html")).isBlank()) {
            String html = componentWechatSafeHtml(component);
            if (!html.isBlank()) {
                component.put("wechat_safe_html", html);
            }
        }
        TemplatePayloadObject defaultAiSchema = componentAiSchema(component);
        Object aiSchema = component.get("ai_schema");
        component.put("ai_schema", aiSchema instanceof TemplatePayloadObject schema ? mergeJsonObjects(defaultAiSchema, schema) : defaultAiSchema);
        Object itemTemplateValue = component.get("item_template");
        if (itemTemplateValue instanceof TemplatePayloadObject itemTemplate) {
            String itemHtml = componentWechatSafeHtml(itemTemplate);
            if (!itemHtml.isBlank() && text(itemTemplate.get("wechat_safe_html")).isBlank()) {
                itemTemplate.put("wechat_safe_html", itemHtml);
            }
        }
    }

    /**
     * 读取组件可用于微信预览和落盘的 HTML。
     *
     * @param component 组件或子项模板
     * @return HTML 片段
     */
    private String componentWechatSafeHtml(TemplatePayloadObject component) {
        return firstNonBlank(text(component.get("normalized_html")), text(component.get("raw_html")), text(component.get("html")));
    }

    /**
     * 构造组件供写作阶段选择使用的 AI 摘要。
     *
     * @param component 组件对象
     * @return AI 摘要
     */
    private TemplatePayloadObject componentAiSchema(TemplatePayloadObject component) {
        String componentType = text(component.get("component_type"));
        TemplatePayloadObject schema = new TemplatePayloadObject();
        schema.put("component_id", text(component.get("component_id")));
        schema.put("component_type", componentType);
        schema.put("component_name", firstNonBlank(text(component.get("component_name")), componentType));
        schema.put("content_shape", assemblyContentShape(componentType));
        schema.put("use_when", firstNonBlank(text(component.get("component_role")), assemblyUseWhen(componentType)));
        schema.put("avoid_when", assemblyAvoidWhen(componentType));
        schema.put("allowed_positions", limitStringArray(normalizeStringArray(component.get("allowed_positions"), ""), 6));
        schema.put("repeatable", component.booleanValue("repeatable"));
        schema.put("visual_weight", firstNonBlank(text(component.get("visual_weight")), "normal"));
        schema.put("slot_schema", componentSlotSchema(component));
        schema.put("wechat_safe", !firstNonBlank(text(component.get("wechat_safe_html")), text(component.get("normalized_html")), text(component.get("raw_html"))).isBlank());
        schema.put("compatibility_warnings", limitStringArray(normalizeStringArray(component.get("compatibility_warnings"), ""), 3));
        return schema;
    }

    /**
     * 构造组件槽位摘要。
     *
     * @param component 组件对象
     * @return 槽位摘要
     */
    private TemplatePayloadArray componentSlotSchema(TemplatePayloadObject component) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        Object slotsValue = component.get("slots");
        if (!(slotsValue instanceof TemplatePayloadObject slots) || slots.isEmpty()) {
            return result;
        }
        for (String slotKey : slots.keySet()) {
            String key = text(slotKey);
            if (key.isBlank()) {
                continue;
            }
            Object value = slots.get(slotKey);
            TemplatePayloadObject slot = value instanceof TemplatePayloadObject object ? object : new TemplatePayloadObject();
            TemplatePayloadObject item = new TemplatePayloadObject();
            item.put("slot_key", key);
            item.put("kind", firstNonBlank(text(slot.get("kind")), text(slot.get("type")), "text"));
            item.put("type", firstNonBlank(text(slot.get("type")), "string"));
            String example = text(slot.get("original"));
            if (!example.isBlank()) {
                item.put("example", clipText(example, 80));
            }
            result.add(item);
            if (result.size() >= 12) {
                return result;
            }
        }
        return result;
    }

    /**
     * 限制字符串数组长度并去除空值。
     *
     * @param values 原始数组
     * @param limit  最大数量
     * @return 截断后的数组
     */
    private TemplatePayloadArray limitStringArray(TemplatePayloadArray values, int limit) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        if (values == null || limit <= 0) {
            return result;
        }
        for (Object value : values) {
            String text = text(value);
            if (!text.isBlank() && !result.contains(text)) {
                result.add(text);
                if (result.size() >= limit) {
                    return result;
                }
            }
        }
        return result;
    }

    /**
     * 补齐组件包预览 HTML。
     *
     * @param pack 组件包
     * @return 组件包
     */
    private TemplatePayloadObject ensurePackPreviewHtml(TemplatePayloadObject pack) {
        enrichTemplateStylePack(pack);
        if (!text(pack.get("asset_preview_html")).isBlank()) {
            return pack;
        }
        pack.put("asset_preview_html", buildAssetPreviewHtml(pack));
        return pack;
    }

    /**
     * 构造组件包预览 HTML。
     *
     * @param pack 组件包
     * @return 预览 HTML
     */
    private String buildAssetPreviewHtml(TemplatePayloadObject pack) {
        TemplatePayloadObject templateMeta = pack.object("template_meta") == null ? new TemplatePayloadObject() : pack.object("template_meta");
        String title = TemplatePayloads.blankDefault(templateMeta.string("template_name"), "模板组件包");
        String summary = TemplatePayloads.blankDefault(templateMeta.string("visual_summary"), "组件包已就绪，可在编辑器中选择模板组件。");
        TemplatePayloadArray components = pack.array("components") == null ? new TemplatePayloadArray() : pack.array("components");
        StringBuilder blocks = new StringBuilder();
        int max = Math.min(8, components.size());
        for (int i = 0; i < max; i++) {
            TemplatePayloadObject component = components.object(i);
            String label = TemplatePayloads.blankDefault(component.string("display_name"), TemplatePayloads.blankDefault(component.string("component_type"), "模板组件"));
            String html = firstNonBlank(component.string("wechat_safe_html"), component.string("normalized_html"), component.string("raw_html"));
            blocks.append("<section style=\"margin:14px 0;padding:16px;background:white;border-radius:14px;border:1px solid #e5e7eb;\">")
                    .append("<p style=\"margin:0 0 10px;color:#64748b;font-size:13px;\">")
                    .append(escapeHtml(label))
                    .append("</p>")
                    .append(html.isBlank() ? "<p style=\"margin:0;color:#475569;\">组件预览</p>" : html)
                    .append("</section>");
        }
        if (blocks.isEmpty()) {
            blocks.append("<section style=\"margin:14px 0;padding:16px;background:white;border-radius:14px;border:1px solid #e5e7eb;color:#475569;\">组件清单暂时为空。</section>");
        }
        return """
                <!doctype html>
                <html lang="zh-CN">
                <head>
                  <meta charset="utf-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1" />
                  <title>%s</title>
                </head>
                <body style="margin:0;background:#eef0fb;font-family:'PingFang SC','Microsoft YaHei',sans-serif;">
                  <section style="max-width:760px;margin:0 auto;padding:24px 14px 50px;">
                    <section style="margin-bottom:24px;padding:18px 16px;background:white;border-radius:18px;box-shadow:0 8px 24px rgba(0,0,0,0.08);">
                      <h1 style="margin:0 0 8px;font-size:24px;color:#333;">%s</h1>
                      <p style="margin:0;color:#666;line-height:1.7;">%s</p>
                    </section>
                    %s
                  </section>
                </body>
                </html>
                """.formatted(escapeHtml(title), escapeHtml(title), escapeHtml(summary), blocks);
    }

    /**
     * 构造系统主题预览文档。
     *
     * @param themeName 主题标识
     * @return 预览 HTML
     */
    private String buildThemePreviewDoc(String themeName) {
        return buildThemePreviewDoc(null, themeName);
    }

    /**
     * 构造系统主题预览文档。
     *
     * @param context   Workspace-first 请求上下文
     * @param themeName 主题标识
     * @return 预览 HTML
     */
    private String buildThemePreviewDoc(WorkspaceRequestContext context, String themeName) {
        ThemeConfigSnapshot theme = learnedThemeConfig(context, themeName);
        if (theme == null || !theme.presentValue()) {
            theme = templateAssetResourceService.themeConfig(themeName);
        }
        if (theme == null || !theme.presentValue()) {
            throw templateException("模板不存在");
        }
        String baseCss = theme.baseCssValue();
        return """
                <!doctype html>
                <html lang="zh-CN">
                  <head>
                    <meta charset="utf-8" />
                    <meta name="viewport" content="width=device-width, initial-scale=1" />
                    <style>%s</style>
                  </head>
                  <body>
                    <h1>标题示例：这套公众号模板适合什么内容</h1>
                    <p>开头这一段用来感受封面区、标题区和正文起笔的节奏。它不用讲完整内容，只需要让你一眼看出这套模板更偏理性、偏杂志感，还是偏内容社区。</p>
                    <h2>第一部分：信息密度</h2>
                    <p>这里放一段中等长度正文，用来看段落留白、字号、行距和阅读压力。系统内置模板会按当前公众号渲染链路生成预览，所以你看到的风格和最终排版会更接近。</p>
                    <blockquote>好的模板不只是好看，更重要的是它会反过来约束文章怎么展开。</blockquote>
                    <h2>第二部分：结构层次</h2>
                    <ul>
                      <li>先看导语块有没有气质</li>
                      <li>再看标题和正文的呼应关系</li>
                      <li>最后看强调块、卡片块和结尾收束是不是顺手</li>
                    </ul>
                    <p>如果你想长期把内容做成一个稳定系列，模板最好不只是“换皮”，还要能帮你稳定结构和节奏。</p>
                  </body>
                </html>
                """.formatted(baseCss);
    }

    /**
     * 读取 HTML 模板预览文档。
     *
     * @param relativePath 模板相对路径
     * @return HTML 文档
     */
    private String buildHtmlTemplatePreviewDoc(WorkspaceRequestContext context, String relativePath) {
        String dbHtml = workspaceTemplateSource(context == null ? null : context.getWorkspaceId(), relativePath);
        if (!dbHtml.isBlank()) {
            return dbHtml;
        }
        String html = templateAssetResourceService.htmlTemplate(relativePath);
        if (html.isBlank()) {
            throw templateException("模板不存在");
        }
        return html;
    }

    /**
     * 读取 Markdown 模板并构造预览文档。
     *
     * @param relativePath 模板相对路径
     * @return HTML 文档
     */
    private String buildMarkdownTemplatePreviewDoc(WorkspaceRequestContext context, String relativePath) {
        String dbMarkdown = workspaceTemplateSource(context == null ? null : context.getWorkspaceId(), relativePath);
        if (!dbMarkdown.isBlank()) {
            return markdownPreviewDoc(dbMarkdown);
        }
        String markdown = templateAssetResourceService.markdownTemplate(relativePath);
        if (markdown.isBlank()) {
            throw templateException("Markdown 模板不存在");
        }
        return markdownPreviewDoc(markdown);
    }

    /**
     * 构造 Markdown 模板预览 HTML。
     *
     * @param markdown Markdown 内容
     * @return HTML 文档
     */
    private String markdownPreviewDoc(String markdown) {
        return """
                <!doctype html>
                <html lang="zh-CN">
                  <head>
                    <meta charset="utf-8" />
                    <meta name="viewport" content="width=device-width, initial-scale=1" />
                    <style>body{font-family:-apple-system,BlinkMacSystemFont,"PingFang SC","Microsoft YaHei",sans-serif;max-width:720px;margin:0 auto;padding:24px;line-height:1.8;color:#1f2937;} h1{font-size:26px;} h2{font-size:22px;border-left:4px solid #2563eb;padding-left:12px;} p{margin:12px 0;}</style>
                  </head>
                  <body>%s</body>
                </html>
                """.formatted(simpleMarkdownToHtml(markdown));
    }

    /**
     * 从模板资产表读取导入模板源码。
     *
     * @param workspaceId 工作空间 ID
     * @param templateKey 模板 key
     * @return 模板源码；不存在时返回空字符串
     */
    private String workspaceTemplateSource(Long workspaceId, String templateKey) {
        if (templateAssetService == null) {
            return "";
        }
        TemplateAssetSnapshotDTO asset = templateAssetService.findWorkspaceAsset(workspaceId, templateKey);
        return asset == null ? "" : text(asset.getSourceContent());
    }

    /**
     * 读取用户学习模板骨架预览文档。
     *
     * @param themeKey 学习主题 key
     * @return HTML 文档
     */
    private String buildLearnedHtmlTemplatePreviewDoc(String themeKey) {
        return buildLearnedHtmlTemplatePreviewDoc(null, themeKey);
    }

    /**
     * 读取用户学习模板骨架预览文档。
     *
     * @param context  Workspace-first 请求上下文
     * @param themeKey 学习主题 key
     * @return HTML 文档
     */
    private String buildLearnedHtmlTemplatePreviewDoc(WorkspaceRequestContext context, String themeKey) {
        String html = learnedTemplateSnapshot(context, themeKey);
        if (html.isBlank()) {
            html = templateAssetResourceService.learnedTemplateSnapshot(themeKey);
        }
        if (html.isBlank()) {
            throw templateException("学习模板骨架不存在");
        }
        return html;
    }

    /**
     * 查询数据库中沉淀的学习主题配置。
     *
     * @param themeKey 学习主题 key
     * @return 主题配置快照；不存在时返回空配置
     */
    private ThemeConfigSnapshot learnedThemeConfig(String themeKey) {
        return learnedThemeConfig(null, themeKey);
    }

    /**
     * 查询数据库中沉淀的学习主题配置。
     *
     * @param context  Workspace-first 请求上下文
     * @param themeKey 学习主题 key
     * @return 主题配置快照；不存在时返回空配置
     */
    private ThemeConfigSnapshot learnedThemeConfig(WorkspaceRequestContext context, String themeKey) {
        if (styleLibraryService == null) {
            return ThemeConfigSnapshot.builder().present(false).baseCss("").build();
        }
        StyleLibraryItemDTO style = styleLibraryService.findActiveTheme(context == null ? null : context.getWorkspaceId(), themeKey);
        String css = style == null ? "" : text(style.getThemeCss());
        return ThemeConfigSnapshot.builder()
                .present(!css.isBlank())
                .baseCss(css)
                .build();
    }

    /**
     * 查询数据库中沉淀的学习模板骨架。
     *
     * @param themeKey 学习主题 key
     * @return 学习模板骨架 HTML
     */
    private String learnedTemplateSnapshot(String themeKey) {
        return learnedTemplateSnapshot(null, themeKey);
    }

    /**
     * 查询数据库中沉淀的学习模板骨架。
     *
     * @param context  Workspace-first 请求上下文
     * @param themeKey 学习主题 key
     * @return 学习模板骨架 HTML
     */
    private String learnedTemplateSnapshot(WorkspaceRequestContext context, String themeKey) {
        if (styleLibraryService == null) {
            return "";
        }
        StyleLibraryItemDTO style = styleLibraryService.findActiveTheme(context == null ? null : context.getWorkspaceId(), themeKey);
        return style == null ? "" : text(style.getSnapshotHtml());
    }

    /**
     * 清理已经没有风格记录引用的学习模板文件。
     *
     * @param themeKeys 受影响的主题 key
     */
    private void cleanupUnusedLearnedTemplateFiles(List<String> themeKeys) {
        for (String value : themeKeys) {
            String themeKey = text(value);
            if (themeKey.isBlank() || styleLibraryService.countActiveThemeReferences(themeKey) > 0) {
                continue;
            }
            if (templateAssetResourceService != null) {
                templateAssetResourceService.deleteLegacyLearnedTemplateFiles(themeKey);
            }
        }
    }

    /**
     * 读取 classpath JSON 对象资源。
     *
     * @param path classpath 资源路径
     * @return JSON 对象
     */
    private TemplatePayloadObject loadJsonObject(String path) {
        try {
            String content = classpathText(path);
            if (content.isBlank()) {
                return new TemplatePayloadObject();
            }
            return TemplatePayloadObject.parse(content);
        } catch (Exception ignored) {
            return new TemplatePayloadObject();
        }
    }

    /**
     * 读取 classpath JSON 数组资源。
     *
     * @param path classpath 资源路径
     * @return JSON 数组
     */
    private TemplatePayloadArray loadJsonArray(String path) {
        try {
            String content = classpathText(path);
            if (content.isBlank()) {
                return new TemplatePayloadArray();
            }
            return TemplatePayloadArray.parse(content);
        } catch (Exception ignored) {
            return new TemplatePayloadArray();
        }
    }

    /**
     * 读取受控 classpath 文本资源。
     *
     * @param path classpath 资源路径
     * @return 文件内容；不存在时返回空文本
     */
    private String classpathText(String path) {
        String value = text(path);
        if (value.startsWith(TemplateAssetResourceService.TEMPLATE_ASSET_ROOT + "/")) {
            return templateAssetResourceService == null
                    ? ""
                    : templateAssetResourceService.templateAssetText(value.substring((TemplateAssetResourceService.TEMPLATE_ASSET_ROOT + "/").length()));
        }
        return "";
    }

    /**
     * 按章节数量推断适合字数范围。
     *
     * @param preferredSectionCount 推荐章节数
     * @param templateType          模板类型
     * @return 字数范围
     */
    private List<String> templateWordCountFit(int preferredSectionCount, String templateType) {
        int count = Math.max(3, Math.min(preferredSectionCount, 5));
        if ("structured".equals(templateType)) {
            if (count >= 5) {
                return List.of("3000-4000", "4000-5000");
            }
            if (count == 4) {
                return List.of("2000-3000", "3000-4000");
            }
            return List.of("2000-3000");
        }
        return count >= 4 ? List.of("2000-3000", "3000-4000") : List.of("2000-3000", "1000-2000");
    }

    /**
     * 去重同名模板的展示名称。
     *
     * @param items 模板条目数组
     */
    private void disambiguateArticleTemplateLabels(TemplatePayloadArray items) {
        Map<String, List<TemplatePayloadObject>> groups = new LinkedHashMap<>();
        for (Object value : items) {
            TemplatePayloadObject item = (TemplatePayloadObject) value;
            String label = text(item.get("label"));
            if (!label.isBlank()) {
                groups.computeIfAbsent(label, ignored -> new ArrayList<>()).add(item);
            }
        }
        for (Map.Entry<String, List<TemplatePayloadObject>> entry : groups.entrySet()) {
            if (entry.getValue().size() <= 1) {
                continue;
            }
            for (TemplatePayloadObject item : entry.getValue()) {
                String category = TemplatePayloads.blankDefault(item.string("category"), "未分类");
                item.put("base_label", entry.getKey());
                item.put("label", entry.getKey() + " · " + category);
            }
        }
    }

    /**
     * 提取主题展示名称。
     *
     * @param themeName   主题名称
     * @param description 主题描述
     * @return 展示名称
     */
    private String themeOptionLabel(String themeName, String description) {
        String text = TemplatePayloads.valueOrEmpty(description).trim();
        if (text.isBlank()) {
            return themeName;
        }
        int colon = text.indexOf('：');
        int comma = text.indexOf('，');
        int split = colon >= 0 ? colon : comma;
        return split >= 0 ? text.substring(0, split).trim() : text;
    }

    /**
     * 简单转换 Markdown 为预览 HTML。
     *
     * @param markdown Markdown 文本
     * @return HTML 片段
     */
    private String simpleMarkdownToHtml(String markdown) {
        StringBuilder html = new StringBuilder();
        for (String line : markdown.split("\\R")) {
            String text = line.trim();
            if (text.isBlank()) {
                continue;
            }
            if (text.startsWith("# ")) {
                html.append("<h1>").append(escapeHtml(text.substring(2).trim())).append("</h1>");
            } else if (text.startsWith("## ")) {
                html.append("<h2>").append(escapeHtml(text.substring(3).trim())).append("</h2>");
            } else if (text.startsWith("- ")) {
                html.append("<p>• ").append(escapeHtml(text.substring(2).trim())).append("</p>");
            } else {
                html.append("<p>").append(escapeHtml(text)).append("</p>");
            }
        }
        return html.toString();
    }

    /**
     * 提取 Markdown 标题。
     *
     * @param markdown Markdown 文本
     * @param fallback 兜底标题
     * @return 标题
     */
    private String markdownTitle(String markdown, String fallback) {
        for (String line : markdown.split("\\R")) {
            String text = line.trim();
            if (text.startsWith("# ")) {
                return text.substring(2).trim();
            }
        }
        return fallback;
    }

    /**
     * 提取 HTML 中首个指定标签文本。
     *
     * @param html HTML 文本
     * @param tag  标签名
     * @return 标签文本
     */
    private String firstHtmlText(String html, String tag) {
        Matcher matcher = Pattern.compile("(?is)<" + Pattern.quote(tag) + "[^>]*>(.*?)</" + Pattern.quote(tag) + ">").matcher(html);
        return matcher.find() ? plainText(matcher.group(1)) : "";
    }

    /**
     * 将 HTML 或 Markdown 文本转为普通文本。
     *
     * @param value 原始文本
     * @return 普通文本
     */
    private String plainText(String value) {
        String text = TAG_PATTERN.matcher(value == null ? "" : value).replaceAll(" ");
        text = text.replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'");
        return text.replaceAll("\\s+", " ").trim();
    }

    /**
     * 统计正则命中次数。
     *
     * @param text    文本
     * @param pattern 正则
     * @return 命中次数
     */
    private int countRegex(String text, String pattern) {
        Matcher matcher = Pattern.compile(pattern).matcher(text == null ? "" : text);
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    /**
     * 统计 Markdown 普通段落数量。
     *
     * @param markdown Markdown 文本
     * @return 段落数量
     */
    private int countMarkdownParagraphs(String markdown) {
        int count = 0;
        for (String line : markdown.split("\\R")) {
            String text = line.trim();
            if (!text.isBlank() && !text.startsWith("#") && !text.startsWith("-") && !text.startsWith(":::")) {
                count++;
            }
        }
        return count;
    }

    /**
     * 计算文本 SHA-1。
     *
     * @param text   文本
     * @param length 返回长度
     * @return 摘要
     */
    private String sha1(String text, int length) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] bytes = digest.digest(TemplatePayloads.valueOrEmpty(text).getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder();
            for (byte item : bytes) {
                builder.append(String.format("%02x", item));
            }
            String value = builder.toString();
            return value.substring(0, Math.min(length, value.length()));
        } catch (Exception ignored) {
            return "";
        }
    }

    /**
     * 转换组件包路径为模板资产相对路径。
     *
     * @param path 组件包路径
     * @return 相对路径
     */
    /**
     * 提取文件名主干。
     *
     * @param filename 文件名
     * @return 文件名主干
     */
    private String fileStem(String filename) {
        String text = TemplatePayloads.valueOrEmpty(filename);
        int index = text.lastIndexOf('.');
        return index <= 0 ? text : text.substring(0, index);
    }

    /**
     * 提取文件后缀。
     *
     * @param filename 文件名
     * @return 小写后缀
     */
    private String fileSuffix(String filename) {
        String text = TemplatePayloads.valueOrEmpty(filename);
        int index = text.lastIndexOf('.');
        return index < 0 ? "" : text.substring(index).toLowerCase();
    }

    /**
     * 转换为整数。
     *
     * @param value 原始值
     * @return 整数
     */
    private int intValue(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(text(value));
        } catch (Exception ignored) {
            return 0;
        }
    }

    /**
     * 转换字符串列表为 JSON 数组。
     *
     * @param values 字符串列表
     * @return JSON 数组
     */
    private TemplatePayloadArray toJsonArray(List<String> values) {
        TemplatePayloadArray array = new TemplatePayloadArray();
        array.addValues(values);
        return array;
    }

    /**
     * 判断文本是否包含任意关键字。
     *
     * @param text     文本
     * @param keywords 关键字
     * @return 是否包含
     */
    private boolean containsAny(String text, String... keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 返回第一个非空文本。
     *
     * @param values 候选文本
     * @return 非空文本
     */
    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (!text(value).isBlank()) {
                return value;
            }
        }
        return "";
    }

    /**
     * HTML 转义。
     *
     * @param value 原始文本
     * @return 转义后文本
     */
    private String escapeHtml(String value) {
        return TemplatePayloads.valueOrEmpty(value)
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    /**
     * 统一字符串 trim。
     *
     * @param value 原始值
     * @return 字符串
     */
    private String text(Object value) {
        return TemplatePayloads.text(value);
    }

    /**
     * 返回第一个非负索引。
     *
     * @param values 候选索引
     * @return 非负索引；都不存在时返回 -1
     */
    private int firstPositive(int... values) {
        int result = -1;
        for (int value : values) {
            if (value >= 0 && (result < 0 || value < result)) {
                result = value;
            }
        }
        return result;
    }

    /**
     * 按正则提取第一个 HTML 文本。
     *
     * @param html    HTML 文本
     * @param pattern 正则表达式
     * @return 普通文本
     */
    private String firstRegexPlainText(String html, String pattern) {
        Matcher matcher = Pattern.compile(pattern).matcher(html == null ? "" : html);
        return matcher.find() ? plainText(matcher.group(1)) : "";
    }

    /**
     * 提取首个有效颜色。
     *
     * @param values       候选颜色
     * @param defaultValue 默认颜色
     * @param excluded     需要排除的颜色
     * @return 颜色值
     */
    private String firstColor(TemplatePayloadArray values, String defaultValue, String... excluded) {
        Set<String> excludedSet = new HashSet<>();
        for (String value : excluded) {
            excludedSet.add(text(value).toLowerCase());
        }
        if (values != null) {
            for (Object value : values) {
                String color = text(value);
                if (color.matches("(?i)#(?:[0-9a-f]{3}|[0-9a-f]{6}|[0-9a-f]{8})") && !excludedSet.contains(color.toLowerCase())) {
                    return color;
                }
            }
        }
        return defaultValue;
    }

    /**
     * 提取数组首个非空文本。
     *
     * @param values       数组
     * @param defaultValue 默认值
     * @return 文本
     */
    private String firstJsonArrayValue(TemplatePayloadArray values, String defaultValue) {
        if (values != null) {
            for (Object value : values) {
                String text = text(value);
                if (!text.isBlank()) {
                    return text;
                }
            }
        }
        return defaultValue;
    }

    /**
     * YAML 双引号内容转义。
     *
     * @param value 原始文本
     * @return 转义后文本
     */
    private String yamlEscape(String value) {
        return TemplatePayloads.valueOrEmpty(value).replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /**
     * 缩进 YAML 块文本。
     *
     * @param value 原始块文本
     * @return 缩进后的文本
     */
    private String indentYamlBlock(String value) {
        String[] lines = TemplatePayloads.valueOrEmpty(value).split("\\R", -1);
        List<String> result = new ArrayList<>();
        for (String line : lines) {
            result.add("  " + line);
        }
        return String.join("\n", result);
    }

    /**
     * 提取首个 style 属性。
     *
     * @param html HTML 片段
     * @return style 文本
     */
    private String firstStyleAttribute(String html) {
        Matcher matcher = STYLE_ATTRIBUTE_PATTERN.matcher(html == null ? "" : html);
        return matcher.find() ? matcher.group(2).trim() : "";
    }

    /**
     * 清理不可见样式声明。
     *
     * @param style 样式文本
     * @return 可见样式文本
     */
    private String sanitizeInlineStyle(String style) {
        List<String> declarations = new ArrayList<>();
        for (String item : TemplatePayloads.valueOrEmpty(style).split(";")) {
            String declaration = item.trim();
            int colon = declaration.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String name = declaration.substring(0, colon).trim().toLowerCase();
            String value = declaration.substring(colon + 1).trim().toLowerCase().replace(" ", "");
            if (("visibility".equals(name) && "hidden".equals(value))
                    || ("display".equals(name) && "none".equals(value))
                    || ("opacity".equals(name) && value.matches("0(?:\\.0+)?"))) {
                continue;
            }
            declarations.add(declaration);
        }
        return String.join("; ", declarations);
    }

}
