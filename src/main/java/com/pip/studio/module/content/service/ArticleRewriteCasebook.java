package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;

import java.util.ArrayList;
import java.util.List;

/**
 * 文章改写案例库，负责解析结构化规则并渲染模型提示词文本。
 */
final class ArticleRewriteCasebook {
    private ArticleRewriteCasebook() {
    }

    /**
     * 从 JSON 文本解析结构化案例库。
     *
     * @param resourceText 案例库 JSON 文本
     * @return 案例条目列表
     */
    static List<Entry> parseEntries(String resourceText) {
        PayloadArray source;
        try {
            source = PayloadArray.parse(resourceText);
        } catch (RuntimeException ex) {
            throw new BusinessException(Code.AIGC_DETECTION_FAILED, ex);
        }
        List<Entry> entries = new ArrayList<>();
        for (Object value : source) {
            PayloadObject item = value instanceof PayloadObject object ? object : new PayloadObject(value);
            String caseId = text(item.get("case_id"));
            String label = text(item.get("label"));
            String problem = text(item.get("problem"));
            String repair = text(item.get("repair"));
            String badExample = text(item.get("bad_example"));
            String betterExample = text(item.get("better_example"));
            List<String> patterns = textList(item.array("patterns"));
            if (!caseId.isBlank() && !label.isBlank()) {
                entries.add(new Entry(caseId, label, patterns, problem, repair, badExample, betterExample));
            }
        }
        if (entries.isEmpty()) {
            throw new BusinessException(Code.AIGC_DETECTION_FAILED);
        }
        return List.copyOf(entries);
    }

    /**
     * 把结构化案例条目渲染为给模型阅读的提示词文本。
     *
     * @param entries 案例条目
     * @return 提示词文本
     */
    static String renderPromptReference(List<Entry> entries) {
        List<String> lines = new ArrayList<>();
        lines.add("首稿写作避错案例库（系统级负面样本，不是范文素材）：");
        lines.add("定位：案例库只用于建立检测器视角和主笔自检能力；里面的错误示范不是可复用句子，不能照抄、换词复用、转述复用，也不能把示例句式当成写作素材。");
        lines.add("判断方式：不要做字面硬匹配。重点判断正文是否出现同类写作问题、同类推进方式或同类读感风险，例如空泛判断、模板转场、过度总结、结构太工整、对象不具体、解释链太顺、真实锚点不足、结尾升华过度。");
        lines.add("执行方式：写作前先用完整案例库建立避错意识；输出前静默逐项自检。命中哪类风险，就按对应避免方式直接改正文，不输出检查过程。");
        lines.add("修订动作：删空连接，具体化对象，补事实锚点，收窄判断，打散工整结构，改写转场，调整段落节奏，让结尾自然停住；不得为了规避某个案例牺牲事实准确、信息密度、文章判断或原有主题。");
        lines.add("完整风险目录：");
        for (Entry entry : entries) {
            lines.add("- " + entry.label() + "（" + entry.caseId() + "）");
            appendLine(lines, "  错误示范：", entry.badExample());
            appendLine(lines, "  问题读感：", entry.problem());
            appendLine(lines, "  避免方式：", entry.repair());
        }
        lines.add("最终要求：案例库只提供错误识别和避错方法；正文必须重新根据本篇素材、账号语气和事实边界自然生成。");
        return String.join("\n", lines).strip();
    }

    /**
     * 追加非空提示词行。
     *
     * @param lines  行集合
     * @param prefix 行前缀
     * @param value  文本值
     */
    private static void appendLine(List<String> lines, String prefix, String value) {
        String text = text(value);
        if (!text.isBlank()) {
            lines.add(prefix + text);
        }
    }

    /**
     * 把 JSON 数组转为字符串列表。
     *
     * @param values JSON 数组
     * @return 字符串列表
     */
    private static List<String> textList(PayloadArray values) {
        List<String> result = new ArrayList<>();
        if (values == null) {
            return result;
        }
        for (Object value : values) {
            String item = text(value);
            if (!item.isBlank()) {
                result.add(item);
            }
        }
        return result;
    }

    /**
     * 返回安全文本。
     *
     * @param value 原始值
     * @return 去空文本
     */
    private static String text(Object value) {
        return ContentPayloads.text(value);
    }

    /**
     * 文章改写案例库条目。
     *
     * @param caseId        案例标识
     * @param label         风险标签
     * @param patterns      匹配规则
     * @param problem       问题说明
     * @param repair        修订方式
     * @param badExample    风险样例
     * @param betterExample 改写样例
     */
    record Entry(String caseId, String label, List<String> patterns, String problem, String repair, String badExample, String betterExample) {
    }
}
