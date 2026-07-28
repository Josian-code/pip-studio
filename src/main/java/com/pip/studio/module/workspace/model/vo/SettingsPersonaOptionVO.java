package com.pip.studio.module.workspace.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 设置页写作人格选项。
 */
@Value
@Builder
@Schema(name = "SettingsPersonaOptionVO", description = "设置页写作人格选项")
public class SettingsPersonaOptionVO {

    @Schema(description = "人格标识")
    String name;

    @Schema(description = "人格展示名称")
    String label;

    @Schema(description = "选项值")
    String value;

    @Schema(description = "人格描述")
    String description;

    @Schema(description = "人格摘要")
    String summary;

    @Schema(description = "声音标签")
    String voiceLabel;

    @Schema(description = "边界标签")
    String boundaryLabel;

    @Schema(description = "开头标签")
    String openingLabel;

    @Schema(description = "数据标签")
    String dataLabel;

    @Schema(description = "节奏标签")
    String rhythmLabel;

    @Schema(description = "收尾标签")
    String closingLabel;

    @Schema(description = "避免事项")
    List<String> avoid;
}
