package com.pip.studio.module.material.model.dto;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Builder;
import lombok.Value;

/**
 * 模板组件包只读快照。
 */
@Value
@Builder
public class TemplateAssetPackSnapshot {

    /**
     * 组件包原始协议快照。
     */
    JsonNode pack;
}
