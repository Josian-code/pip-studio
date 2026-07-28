package com.pip.studio.module.material.model.dto;

import lombok.Builder;
import lombok.Value;

import java.util.List;
import java.util.Map;

/**
 * 模板选项快照，用于跨模块传递主题和写作人格选项。
 */
@Value
@Builder
public class TemplateOptionDTO {

    String name;

    String label;

    String value;

    String description;

    String summary;

    Map<String, String> colors;

    String voiceLabel;

    String boundaryLabel;

    String openingLabel;

    String dataLabel;

    String rhythmLabel;

    String closingLabel;

    List<String> avoid;
}
