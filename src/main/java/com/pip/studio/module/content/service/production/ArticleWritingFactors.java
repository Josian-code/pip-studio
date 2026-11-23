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
