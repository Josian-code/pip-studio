package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.content.model.dto.CreativeReplicaAnalysisCandidateDTO;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** 仅校验 AI 候选结构及引文位置；语义、版权与事实真假仍须用户审阅。 */
@Component
public class CreativeReplicaAnalysisResultParser {
    /** 限制模型回复内存与数据库候选体积，单位字符。 */
    private static final int MAX_REPLY_CHARS = 24_000;
    /** 事实线索/观点单栏最多条数。 */
    private static final int MAX_CLAIMS = 8;
    /** 不确定项最多条数。 */
    private static final int MAX_UNCERTAINTIES = 12;
    /** 单个标题、建议或推断字段字符上限。 */
    private static final int MAX_FIELD_CHARS = 1_000;
    /** 来源精确引文字符上限，不存大段原文副本。 */
    private static final int MAX_EXCERPT_CHARS = 160;
    /** 固定提示不以模型判断代替事实核验或权利许可。 */
    private static final String REVIEW_WARNING = "仅依据已读片段分析；来源声称、方法推断和素材权利仍需人工核对";

    /**
     * 校验冻结输入对应的一次 AI 输出，锚点只可引用本次实际读到的文字。
     *
     * @param reply 原模型回复，可能含一层 Markdown JSON 围栏
     * @param frozenUserPrompt 原步骤的冻结 JSON 数据，不读取后来变化的来源或 Brief
     * @return 独立事实线索、观点、方法及待核验项；解析失败不重发模型
     */
    public CreativeReplicaAnalysisCandidateDTO parse(String reply, String frozenUserPrompt) {
        String text = reply == null ? "" : reply.strip();
        if (text.length() > MAX_REPLY_CHARS) throw invalid();
        if (text.startsWith("```") && text.endsWith("```")) {
            int newline = text.indexOf('\n');
            if (newline < 0) throw invalid();
            text = text.substring(newline + 1, text.length() - 3).strip();
        }
        var input = JsonPayloads.parseJson(frozenUserPrompt);
        var root = JsonPayloads.parseJson(text);
        if (input == null || !input.isObject() || !input.path("extractedText").isTextual()
                || input.path("extractedText").asText().isBlank() || root == null || !root.isObject()) {
            throw invalid();
        }
        String source = input.path("extractedText").asText();
        var facts = claims(root.path("sourceFacts"), source);
        var opinions = claims(root.path("sourceOpinions"), source);
        var method = root.path("method");
        if (!method.isObject()) throw invalid();
        String angle = scalar(method, "angle", true);
        String structure = scalar(method, "structure", true);
        String rhythm = scalar(method, "rhythm", false);
        String expression = scalar(method, "expression", false);
        String originalBrief = scalar(root, "originalBrief", true);
        var uncertainties = values(root.path("uncertainties"), MAX_UNCERTAINTIES);
        var risks = new ArrayList<>(uncertainties);
        risks.add(REVIEW_WARNING);
        return new CreativeReplicaAnalysisCandidateDTO(facts, opinions,
                new CreativeReplicaAnalysisCandidateDTO.Method(angle, structure, rhythm, expression),
                originalBrief, List.copyOf(risks));
    }

    private List<CreativeReplicaAnalysisCandidateDTO.SourceClaim> claims(JsonNode node, String source) {
        if (!node.isArray() || node.size() > MAX_CLAIMS) throw invalid();
        var result = new ArrayList<CreativeReplicaAnalysisCandidateDTO.SourceClaim>();
        for (var item : node) {
            String claim = scalar(item, "claim", true);
            String excerpt = scalar(item, "evidenceExcerpt", true);
            if (excerpt.length() > MAX_EXCERPT_CHARS || !source.contains(excerpt)) throw invalid();
            result.add(new CreativeReplicaAnalysisCandidateDTO.SourceClaim(claim, excerpt));
        }
        return List.copyOf(result);
    }

    private List<String> values(JsonNode node, int max) {
        if (!node.isArray() || node.size() > max) throw invalid();
        var result = new LinkedHashSet<String>();
        for (var item : node) {
            if (!item.isTextual() || item.asText().isBlank() || item.asText().length() > MAX_FIELD_CHARS) {
                throw invalid();
            }
            result.add(item.asText().strip());
        }
        return List.copyOf(result);
    }

    private String scalar(JsonNode node, String key, boolean required) {
        var value = node.path(key);
        if (!value.isTextual() || value.asText().length() > MAX_FIELD_CHARS
                || required && value.asText().isBlank()) throw invalid();
        return value.asText().strip();
    }

    private BusinessException invalid() {
        return new BusinessException(Code.TEXT_MODEL_NO_CONTENT);
    }
}
