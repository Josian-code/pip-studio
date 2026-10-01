package com.pip.studio.module.inspiration.service.subscription;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.model.dto.InspirationSourceContentDTO;
import com.pip.studio.module.inspiration.model.dto.SubscriptionExpansionCandidateDTO;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.stereotype.Component;

/** 校验少量订阅方向；模型建议不授予新的来源 URL、平台能力或输出形式白名单。 */
@Component
public class SubscriptionExpansionResultParser {
    /** 本轮方向数量下限。 */
    private static final int MIN_CANDIDATES = 3;
    /** 单轮最多五个，防止扩散成正文/无限候选。 */
    private static final int MAX_CANDIDATES = 5;
    /** 输出节点字符上限。 */
    private static final int TEXT_LIMIT = 500;
    /** 每个方向结构与风险上限。 */
    private static final int LIST_LIMIT = 6;

    /** 对合法 JSON 输出逐项校验，只保留服务端原来源引用。 */
    public List<SubscriptionExpansionCandidateDTO> parse(String reply, InspirationSourceContentDTO source) {
        String text = reply == null ? "" : reply.strip();
        if (text.startsWith("```") && text.endsWith("```")) {
            int newline = text.indexOf('\n');
            if (newline < 0) throw new BusinessException(Code.TEXT_MODEL_NO_CONTENT);
            text = text.substring(newline + 1, text.length() - 3).strip();
        }
        var root = JsonPayloads.parseJson(text);
        if (root == null || !root.isObject() || !root.path("items").isArray()
                || root.path("items").size() > MAX_CANDIDATES) {
            throw new BusinessException(Code.TEXT_MODEL_NO_CONTENT);
        }
        var result = new ArrayList<SubscriptionExpansionCandidateDTO>();
        var titles = new LinkedHashSet<String>();
        for (var item : root.path("items")) {
            String title = scalar(item, "angleTitle");
            String viewpoint = scalar(item, "coreViewpoint");
            var outline = list(item.path("outline"));
            if (title.isBlank() || viewpoint.isBlank() || outline.isEmpty() || !titles.add(title)) {
                throw new BusinessException(Code.TEXT_MODEL_NO_CONTENT);
            }
            var risks = new ArrayList<>(list(item.path("riskNotes")));
            risks.add("AI 创作方向不是已核实事实，使用前请核对来源和素材授权");
            if (source.scope() != com.pip.studio.common.enums.CreativeSourceScopeEnum.EXTRACTED_TEXT
                    || source.truncated() || source.bodyUnavailable()) {
                risks.add("当前仅依据可读材料提出方向，不能认定已阅读完整原文或转写原媒体");
            }
            result.add(new SubscriptionExpansionCandidateDTO((long) result.size() + 1, title, viewpoint,
                    scalar(item, "audienceHint"), scalar(item, "approach"), outline,
                    source.sourceUrl() == null || source.sourceUrl().isBlank() ? List.of() : List.of(source.sourceUrl()),
                    List.copyOf(risks)));
        }
        if (result.size() < MIN_CANDIDATES) throw new BusinessException(Code.TEXT_MODEL_NO_CONTENT);
        return List.copyOf(result);
    }

    private String scalar(JsonNode node, String field) {
        var value = node.path(field);
        if (!value.isTextual() || value.asText().length() > TEXT_LIMIT) return "";
        return value.asText().strip();
    }

    private List<String> list(JsonNode node) {
        if (!node.isArray() || node.size() > LIST_LIMIT) return List.of();
        var values = new LinkedHashSet<String>();
        for (var value : node) {
            if (!value.isTextual() || value.asText().isBlank() || value.asText().length() > TEXT_LIMIT) {
                return List.of();
            }
            values.add(value.asText().strip());
        }
        return List.copyOf(values);
    }
}
