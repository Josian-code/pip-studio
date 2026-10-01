package com.pip.studio.module.content.model.dto;

import java.util.List;

/** 已保存中立图文的只读文字提示；不包含评分、AI 检测概率或修改候选。 */
public record ContentQualityReportDTO(
        Long workspaceId, Long contentItemId, Long contentBodyId,
        Long itemVersion, Long bodyVersion, String bodyHash,
        int analyzedCharacters, boolean truncated, List<Finding> findings) {
    /** 原规则案例库中的文字问题与建议，用户必须自行核实。 */
    public record Finding(String issue, String action) {
    }
}
