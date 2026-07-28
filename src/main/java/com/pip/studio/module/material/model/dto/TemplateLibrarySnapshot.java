package com.pip.studio.module.material.model.dto;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Builder;
import lombok.Value;

/**
 * 模板库跨服务只读快照。
 */
@Value
@Builder
public class TemplateLibrarySnapshot {

    /**
     * 系统模板列表快照。
     */
    JsonNode systemTemplates;

    /**
     * 用户学习模板列表快照。
     */
    JsonNode learnedTemplates;
}
