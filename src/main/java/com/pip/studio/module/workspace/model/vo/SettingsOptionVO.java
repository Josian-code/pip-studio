package com.pip.studio.module.workspace.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.Map;

/**
 * 设置页基础选项。
 */
@Value
@Builder
@Schema(name = "SettingsOptionVO", description = "设置页基础选项")
public class SettingsOptionVO {

    @Schema(description = "选项标识")
    String name;

    @Schema(description = "选项展示名称")
    String label;

    @Schema(description = "选项值")
    String value;

    @Schema(description = "选项说明")
    String description;

    @Schema(description = "选项摘要")
    String summary;

    @Schema(description = "主题颜色")
    Map<String, String> colors;
}
