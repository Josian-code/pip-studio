package com.pip.studio.module.content.service.production;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** 仅用于新版本图文调用的数据投影；冻结快照中的原值保持不变。 */
final class ArticleWritingFactors {
    private static final Pattern TAIL = Pattern.compile("^\\s*(自动追加关注提示|文末关注提示|关注提示文案|文末关注文案|自动追加风险提示|文末风险提示|风险提示文案|文末风险文案)\\s*[:：=]\\s*(.*?)\\s*$");
    private static final Set<String> LENGTH_PRESETS = Set.of("简明扼要", "适度展开", "深入分析");
    private static final Set<String> ON = Set.of("开", "开启", "是", "显示", "保留", "1", "true", "on", "yes");
    private static final Set<String> OFF = Set.of("关", "关闭", "否", "隐藏", "去掉", "0", "false", "off", "no");
    private ArticleWritingFactors() { }

    /** 仅输出受控的取材建议。自定义原文仍只在任务数据中出现一次。 */
    static String approach(String style) {
        return switch (style) {
            case "观点解读" -> "回应一个值得讨论的问题，给出有依据的判断。说清依据、反例或不适用的范围，区分事实与推断。";
            case "案例讲解" -> "选资料里一个具体案例，沿处境、选择、可见结果解释关键一步。缺少结果时说明未知，不补造成功故事。";
            case "实用指南" -> "先回答读者现在能不能做，再按行动顺序交代条件、步骤与例外。把容易混淆的门槛放到对应动作旁。";
            case "故事叙述" -> "从有记录的动作或变化切入，按有据可查的时间线推进。没有真实人物时以事件为主，不编对白、心理和亲历。";
            case "对比评测" -> "按同一时间、对象和口径逐项比较，再按使用情境给选择建议。缺测项留空，只有一方资料时不排名、不声称实测。";
            case "" -> "从读者最需要知道的一件事出发，按证据密度决定结构。短通知直接说清变化和边界，不套多节模板。";
            default -> "尊重用户提供的写法、大纲顺序和取舍。缺少证据的段落缩小范围或留待核实，不为补齐结构编造材料。";
        };
    }

    static void project(ObjectNode task) {
        ObjectNode effective = (ObjectNode) task.path("effectiveRequirements");
        ObjectNode background = task.putObject("accountBackground");
        for (String key : List.of("positioning", "domain", "topics")) move(effective, background, key);
        ObjectNode image = task.putObject("imagePlanning");
        move(effective, image, "visualStyle");
        move(effective, image, "articleImageCount");
        JsonNode text = task.path("accountMediaPreferences").path("text");
        var writing = new LinkedHashSet<String>();
        for (String value : List.of(effective.path("writingStyle").asText(""), text.path("structure").asText(""))) {
            if (!value.isBlank()) writing.add(value.trim());
        }
        effective.remove("writingStyle");
        if (!writing.isEmpty()) effective.put("writingStyle", String.join("；", writing));
        // 写法决定怎样取材。历史结构仍留在用户数据里，不能把预设误判为自由大纲。
        task.put("writingApproach", approach(writing.isEmpty() ? "" : writing.getFirst()));
        String rhythm = text.path("lengthPreference").asText("").trim();
        if (!rhythm.isEmpty() && !(effective.hasNonNull("targetWords") && LENGTH_PRESETS.contains(rhythm))) {
            effective.put("organizationNotes", rhythm);
        }
        if (!text.path("referenceStyle").asText("").isBlank()) effective.set("sourcePresentation", text.get("referenceStyle"));
        task.remove("accountMediaPreferences");
        effective.remove(List.of("mediaPreferences", "requestTranscript", "widthPx", "heightPx", "imageCount"));
        boolean explicitParagraphs = effective.hasNonNull("paragraphCount");
        if (effective.path("paragraphCount").asInt(0) == 0) effective.remove("paragraphCount");
        ObjectNode tail = task.putObject("tailInstructions");
        var body = new ArrayList<String>();
        for (String line : effective.path("notes").asText("").split("\n")) {
            var match = TAIL.matcher(line);
            if (match.matches()) {
                String key = match.group(1), value = match.group(2).trim();
                if (key.endsWith("文案")) {
                    tail.put(key.contains("关注") ? "followText" : "riskText", value);
                    continue;
                }
                String normalized = value.toLowerCase(java.util.Locale.ROOT);
                String mode = ON.contains(normalized) ? "on" : OFF.contains(normalized) ? "off"
                        : Set.of("自动", "默认", "auto").contains(normalized) ? "auto" : null;
                if (mode != null) {
                    tail.put(key.contains("关注") ? "followMode" : "riskMode", mode);
                    continue;
                }
            }
            // 只剔除已被结构化值替代的旧数字指令，无法识别的自由要求原样保留。
            if (line.startsWith("创作设置：")) {
                var remaining = new ArrayList<String>();
                for (String part : line.substring(5).split("；")) {
                    boolean length = effective.hasNonNull("targetWords") && part.matches("字数：(?:约\\s*)?\\d+\\s*字?");
                    boolean paragraphs = explicitParagraphs && part.matches("段落：(?:约\\s*)?\\d+\\s*段?");
                    if (!length && !paragraphs) remaining.add(part);
                }
                if (!remaining.isEmpty()) body.add("创作设置：" + String.join("；", remaining));
            } else body.add(line);
        }
        if ("on".equals(tail.path("followMode").asText()) && tail.path("followText").asText("").isBlank()) {
            tail.put("followText", "欢迎关注，获取更多相关内容。");
        }
        effective.remove("notes");
        String notes = String.join("\n", body).trim();
        if (!notes.isEmpty()) effective.put("notes", notes);
    }

    private static void move(ObjectNode from, ObjectNode to, String key) {
        JsonNode value = from.remove(key);
        if (value != null && !value.isNull()) to.set(key, value);
    }
}
