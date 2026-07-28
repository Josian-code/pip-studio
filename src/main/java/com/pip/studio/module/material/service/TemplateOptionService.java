package com.pip.studio.module.material.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.material.entity.TbPersonaPreset;
import com.pip.studio.module.material.mapper.TbPersonaPresetMapper;
import com.pip.studio.module.material.model.dto.ThemeConfigSnapshot;
import com.pip.studio.module.material.model.dto.TemplateOptionDTO;
import com.pip.studio.module.material.service.TemplateAssetResourceService.TemplateResourceFile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.pip.studio.common.util.TextValues.blankDefault;

/**
 * 模板选项服务，提供主题和写作人格的客户端可选项。
 */
@Service
@RequiredArgsConstructor
public class TemplateOptionService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final TbPersonaPresetMapper personaPresetMapper;
    private final TemplateAssetResourceService templateAssetResourceService;

    private static final List<String> FALLBACK_THEME_NAMES = List.of(
            "bauhaus",
            "bold-green",
            "bold-navy",
            "bytedance",
            "elegant-rose",
            "focus-red",
            "github",
            "ink",
            "midnight",
            "minimal",
            "minimal-gold",
            "newspaper",
            "professional-clean",
            "sspai",
            "tech-modern",
            "warm-editorial"
    );

    private static final Map<String, String> THEME_LABELS = Map.ofEntries(
            Map.entry("bauhaus", "包豪斯设计风格"),
            Map.entry("bold-green", "大胆森林绿风格"),
            Map.entry("bold-navy", "大胆藏青风格"),
            Map.entry("bytedance", "字节跳动风"),
            Map.entry("elegant-rose", "优雅玫瑰风格"),
            Map.entry("focus-red", "聚焦红风格"),
            Map.entry("github", "GitHub风格"),
            Map.entry("ink", "水墨中国风"),
            Map.entry("midnight", "午夜深色主题"),
            Map.entry("minimal", "极简黑白灰风格"),
            Map.entry("minimal-gold", "极简金色风格"),
            Map.entry("newspaper", "经典报纸风格"),
            Map.entry("professional-clean", "干净专业的企业公众号风格"),
            Map.entry("sspai", "少数派风格"),
            Map.entry("tech-modern", "科技感蓝紫渐变风格"),
            Map.entry("warm-editorial", "暖色编辑风格")
    );

    /**
     * 返回默认主题选项。
     *
     * @return 主题选项列表
     */
    public List<TemplateOptionDTO> themeOptions() {
        List<TemplateOptionDTO> items = new ArrayList<>();
        List<TemplateResourceFile> resources = templateAssetResourceService.listThemeResources();
        if (resources.isEmpty()) {
            for (String themeName : FALLBACK_THEME_NAMES) {
                items.add(themeOption(themeName));
            }
            return items;
        }
        for (TemplateResourceFile resource : resources) {
            items.add(themeOption(resource.fileStem()));
        }
        return items;
    }

    /**
     * 返回默认写作人格选项。
     *
     * @return 写作人格选项列表
     */
    public List<TemplateOptionDTO> personaOptions() {
        List<TbPersonaPreset> presets = personaPresetMapper.selectList(new LambdaQueryWrapper<TbPersonaPreset>()
                .eq(TbPersonaPreset::getEnabled, true)
                .orderByAsc(TbPersonaPreset::getSortOrder)
                .orderByAsc(TbPersonaPreset::getId));
        if (!presets.isEmpty()) {
            List<TemplateOptionDTO> result = new ArrayList<>();
            for (TbPersonaPreset preset : presets) {
                result.add(personaFromPreset(preset));
            }
            return result;
        }
        return fallbackPersonaOptions();
    }

    /**
     * 返回内置兜底写作人格选项。
     *
     * @return 写作人格选项列表
     */
    private List<TemplateOptionDTO> fallbackPersonaOptions() {
        List<TemplateOptionDTO> items = new ArrayList<>();
        items.add(persona("cold-analyst", "冷静研究员", "冷静研究员——严谨措辞，数据为主，专业表达不确定性"));
        items.add(persona("founder-note", "创始人手记", "创始人手记——业务视角强，重判断与取舍，像在复盘决策"));
        items.add(persona("industry-observer", "行业观察者", "行业观察者——克制的专业分析，事实锚点密集，引用谨慎，偶尔锐利"));
        items.add(persona("market-commentator", "市场评论员", "市场评论员——反应快，判断清楚，擅长拆热点背后的利益关系"));
        items.add(persona("midnight-friend", "深夜好友", "深夜好友——像在跟朋友发微信，极度口语化，大量自我质疑"));
        items.add(persona("practical-operator", "实战操盘手", "实战操盘手——强调落地动作、流程细节和结果复盘"));
        items.add(persona("product-explainer", "产品讲解官", "产品讲解官——结构清楚，擅长把复杂功能讲明白"));
        items.add(persona("sharp-journalist", "锐评记者", "锐评记者——短句利落，数据驱动，观点鲜明，偶尔辛辣"));
        items.add(persona("teacher-mentor", "老师型讲解员", "老师型讲解员——耐心清楚，层层递进，适合把复杂问题讲给新手"));
        items.add(persona("warm-editor", "温暖编辑", "温暖编辑——故事驱动，温柔共情，比喻丰富，追求共鸣"));
        return items;
    }

    /**
     * 本地化主题名称。
     *
     * @param name 主题标识
     * @return 展示名称
     */
    public String localizeThemeName(String name) {
        String text = text(name);
        for (TemplateOptionDTO option : themeOptions()) {
            if (text.equals(option.getName())) {
                return option.getLabel();
            }
        }
        return text;
    }

    /**
     * 本地化写作人格名称。
     *
     * @param name 人格标识
     * @return 展示名称
     */
    public String localizePersonaName(String name) {
        String text = text(name);
        for (TemplateOptionDTO option : personaOptions()) {
            if (text.equals(option.getName())) {
                return option.getLabel();
            }
        }
        return text;
    }

    /**
     * 构造基础选项。
     *
     * @param name  选项标识
     * @param label 选项名称
     * @return 选项对象
     */
    private TemplateOptionDTO themeOption(String name) {
        ThemeConfigSnapshot config = templateAssetResourceService.themeConfig(name);
        String description = text(config.descriptionValue());
        return TemplateOptionDTO.builder()
                .name(name)
                .label(themeLabel(name, config))
                .value("")
                .description(description)
                .summary(description)
                .colors(themeColors(config.getColors()))
                .avoid(List.of())
                .build();
    }

    private String themeLabel(String name, ThemeConfigSnapshot config) {
        String label = text(THEME_LABELS.get(text(name)));
        if (!label.isBlank()) {
            return label;
        }
        String description = text(config.descriptionValue());
        if (!description.isBlank()) {
            return shortThemeDescription(description);
        }
        return text(name);
    }

    private String shortThemeDescription(String value) {
        String text = text(value);
        for (String separator : List.of("：", "，", ",")) {
            if (text.contains(separator)) {
                return text(text.substring(0, text.indexOf(separator)));
            }
        }
        return text;
    }

    private Map<String, String> themeColors(Map<String, String> colors) {
        if (colors == null || colors.isEmpty()) {
            return Map.of();
        }
        return Map.of(
                "primary", text(colors.get("primary")),
                "secondary", text(colors.get("secondary")),
                "text", text(colors.get("text")),
                "textLight", text(colors.get("text_light")),
                "background", text(colors.get("background")),
                "quoteBg", text(colors.get("quote_bg")),
                "quoteBorder", text(colors.get("quote_border"))
        );
    }

    /**
     * 构造写作人格详情选项。
     *
     * @param name        人格标识
     * @param label       人格名称
     * @param description 人格描述
     * @return 人格选项对象
     */
    private TemplateOptionDTO persona(String name, String label, String description) {
        return TemplateOptionDTO.builder()
                .name(name)
                .label(label)
                .value("")
                .description(description)
                .summary(personaSummary(description, label))
                .colors(Map.of())
                .voiceLabel("个人在场感适中，分析里会露出作者立场。")
                .boundaryLabel("有边界感，关键判断会留一点余地。")
                .openingLabel("开头会根据内容选择新闻、场景或问题切入。")
                .dataLabel("数据服务观点，不裸摆数字。")
                .rhythmLabel("以中短段为主，节奏干脆。")
                .closingLabel("结尾自然收束，不写口号式总结。")
                .avoid(List.of())
                .build();
    }

    /**
     * 根据数据库预设构造写作人格选项。
     *
     * @param preset 人格预设
     * @return 写作人格选项对象
     */
    private TemplateOptionDTO personaFromPreset(TbPersonaPreset preset) {
        JsonNode profile = parseObject(preset.getProfileJson());
        String name = text(preset.getName());
        String label = text(preset.getLabel());
        String description = blankDefault(text(profile, "description"), preset.getDescription());
        return TemplateOptionDTO.builder()
                .name(name)
                .label(label)
                .value("")
                .description(description)
                .summary(personaSummary(description, label))
                .colors(Map.of())
                .voiceLabel(personaVoiceLabel(profile))
                .boundaryLabel(personaBoundaryLabel(profile))
                .openingLabel(personaOpeningLabel(text(profile, "opening_style")))
                .dataLabel(personaDataLabel(profile))
                .rhythmLabel(personaRhythmLabel(profile))
                .closingLabel(personaClosingLabel(text(profile, "closing_tendency")))
                .avoid(personaAvoids(profile.get("avoid")))
                .build();
    }

    /**
     * 提取写作人格摘要。
     *
     * @param description 人格描述
     * @param fallback    默认文案
     * @return 摘要文本
     */
    private String personaSummary(String description, String fallback) {
        String text = text(description);
        if (text.contains("——")) {
            return text(text.substring(text.indexOf("——") + 2));
        }
        if (text.contains("—")) {
            return text(text.substring(text.indexOf("—") + 1));
        }
        return text.isBlank() ? fallback : text;
    }

    /**
     * 生成人格个人在场感标签。
     *
     * @param profile 人格配置
     * @return 展示标签
     */
    private String personaVoiceLabel(JsonNode profile) {
        double voiceDensity = doubleValue(profile.get("voice_density"));
        if (voiceDensity >= 0.85) {
            return "个人在场感很强，像本人直接下场在写。";
        }
        if (voiceDensity >= 0.65) {
            return "个人在场感明显，会经常带出自己的判断和体感。";
        }
        if (voiceDensity >= 0.45) {
            return "个人在场感适中，分析里会露出作者立场。";
        }
        if (voiceDensity > 0) {
            return "个人在场感偏克制，更多靠事实和分析推进。";
        }
        return "默认按内容自然浮现作者存在感。";
    }

    /**
     * 生成人格边界感标签。
     *
     * @param profile 人格配置
     * @return 展示标签
     */
    private String personaBoundaryLabel(JsonNode profile) {
        double uncertaintyRate = doubleValue(profile.get("uncertainty_rate"));
        if (uncertaintyRate >= 0.12) {
            return "边界感明显，会保留迟疑、自我修正和不说满的分寸。";
        }
        if (uncertaintyRate >= 0.08) {
            return "有边界感，关键判断会留一点余地。";
        }
        if (uncertaintyRate > 0) {
            return "整体判断更利落，但重要结论仍会保留分寸。";
        }
        return "判断偏直接，默认少写迟疑。";
    }

    /**
     * 生成人格开头方式标签。
     *
     * @param openingStyle 开头方式
     * @return 展示标签
     */
    private String personaOpeningLabel(String openingStyle) {
        return switch (text(openingStyle)) {
            case "personal_moment" -> "常从私人时刻、即时反应或具体场景切入。";
            case "news_hook" -> "常用行业事件、数字或新闻钩子直接起笔。";
            case "scene" -> "先给一个画面或场景，再把判断带出来。";
            case "cold_open" -> "直接切核心矛盾，不做长铺垫。";
            case "thesis" -> "开头先亮核心论点，再展开。";
            case "market_signal" -> "先抛市场异动、价格或信号变化。";
            case "problem_scene" -> "先落到现实问题场景，再开始分析。";
            case "decision_scene" -> "先写决策瞬间、成本压力或取舍点。";
            case "reader_question" -> "从读者正在问的问题切入，但会很快给判断。";
            case "simple_question" -> "先抛一个朴素问题，再迅速回到现实处境。";
            case "" -> "";
            default -> "开头更偏“" + openingStyle + "”这种进入方式。";
        };
    }

    /**
     * 生成人格数据表达标签。
     *
     * @param profile 人格配置
     * @return 展示标签
     */
    private String personaDataLabel(JsonNode profile) {
        String dataReactionStyle = text(profile, "data_reaction_style");
        String label = switch (dataReactionStyle) {
            case "personal_first" -> "先写人的反应，再把数据和解释落下来。";
            case "analysis_first" -> "先给判断框架，再把数据嵌进论证。";
            case "framework_first" -> "先搭分析框架，再用数据填充。";
            case "story_wrapped" -> "把数据包进故事或场景里，不裸摆数字。";
            case "evidence_chain" -> "把数据当证据链，服务明确观点。";
            case "signal_first" -> "先抛信号变化，再解释这组数据说明什么。";
            case "action_first" -> "先讲动作和执行，再落结果数据。";
            case "decision_first" -> "先讲决策和代价，再用数字说明为什么。";
            case "explain_then_example" -> "先讲机制，再用例子或数据让它落地。";
            case "concept_first" -> "先讲概念，再给例子或数据解释清楚。";
            default -> "";
        };
        if (!label.isBlank()) {
            return label;
        }
        String pattern = text(profile, "data_intro_pattern");
        return pattern.isBlank() ? "" : "数据铺陈更接近“" + pattern + "”这条顺序。";
    }

    /**
     * 生成人格节奏标签。
     *
     * @param profile 人格配置
     * @return 展示标签
     */
    private String personaRhythmLabel(JsonNode profile) {
        int paragraphMaxLength = intValue(profile.get("paragraph_max_length"));
        double singleSentenceRate = doubleValue(profile.get("single_sentence_paragraph_rate"));
        String base;
        if (paragraphMaxLength > 0 && paragraphMaxLength <= 70) {
            base = "整体偏短段，停顿明显。";
        } else if (paragraphMaxLength > 0 && paragraphMaxLength <= 95) {
            base = "以中短段为主，节奏干脆。";
        } else if (paragraphMaxLength > 0) {
            base = "允许完整分析段，整体更稳。";
        } else {
            base = "段落长度按内容自然变化。";
        }
        if (singleSentenceRate >= 0.2) {
            return base.substring(0, base.length() - 1) + "，会比较频繁用单句落锤。";
        }
        if (singleSentenceRate >= 0.1) {
            return base.substring(0, base.length() - 1) + "，关键处会用短句切一下。";
        }
        return base;
    }

    /**
     * 生成人格结尾方式标签。
     *
     * @param closingTendency 结尾方式
     * @return 展示标签
     */
    private String personaClosingLabel(String closingTendency) {
        return switch (text(closingTendency)) {
            case "trailing_off" -> "结尾允许自然留白，像聊天停住，不硬总结。";
            case "open_question" -> "更适合停在一个还没彻底回答完的问题上。";
            case "sharp_statement" -> "更适合用一句定性判断收住，但不喊口号。";
            case "image" -> "更适合回到一个画面或体感，把余味留下。";
            case "implications" -> "更适合落在这件事接下来意味着什么，以及影响会传导到哪。";
            case "next_action" -> "更适合落到下一步动作、取舍或观察点。";
            case "hard_learned_takeaway" -> "更像吃过亏后留下的经验判断，要有代价感。";
            case "practical_summary" -> "可以收成一条实操判断，但不写成 PPT 总结页。";
            case "encouraging_clarity" -> "更适合给清晰边界和温和提醒，不制造压力。";
            case "positioning_judgment" -> "更适合落在站位、节奏和现在该怎么看。";
            case "" -> "";
            default -> "结尾更偏“" + closingTendency + "”这种收束方式。";
        };
    }

    /**
     * 提取人格规避项。
     *
     * @param value 原始规避项
     * @return 规避项数组
     */
    private List<String> personaAvoids(JsonNode value) {
        List<String> result = new ArrayList<>();
        if (value != null && value.isArray()) {
            for (JsonNode item : value) {
                if (result.size() >= 4) {
                    break;
                }
                String text = text(item);
                if (!text.isBlank()) {
                    result.add(text);
                }
            }
        }
        return result;
    }

    /**
     * 将对象转换为整数。
     *
     * @param value 原始值
     * @return 整数，失败时返回 0
     */
    private int intValue(JsonNode value) {
        if (value == null || value.isNull()) {
            return 0;
        }
        if (value.isNumber()) {
            return value.asInt();
        }
        try {
            return Integer.parseInt(value.asText());
        } catch (Exception ignored) {
            return 0;
        }
    }

    /**
     * 将对象转换为浮点数。
     *
     * @param value 原始值
     * @return 浮点数，失败时返回 0
     */
    private double doubleValue(JsonNode value) {
        if (value == null || value.isNull()) {
            return 0;
        }
        if (value.isNumber()) {
            return value.asDouble();
        }
        try {
            return Double.parseDouble(value.asText());
        } catch (Exception ignored) {
            return 0;
        }
    }

    private JsonNode parseObject(String value) {
        try {
            JsonNode parsed = OBJECT_MAPPER.readTree(blankDefault(value, "{}"));
            return parsed != null && parsed.isObject() ? parsed : OBJECT_MAPPER.createObjectNode();
        } catch (Exception ignored) {
            return OBJECT_MAPPER.createObjectNode();
        }
    }

    private String text(JsonNode profile, String key) {
        return profile == null ? "" : text(profile.get(key));
    }

    private String text(JsonNode value) {
        return value == null || value.isNull() ? "" : value.asText("");
    }

    /**
     * 统一文本 trim 规则。
     *
     * @param value 原始文本
     * @return 去掉前后空白后的文本
     */
    private String text(String value) {
        return value == null ? "" : value.trim();
    }

}
