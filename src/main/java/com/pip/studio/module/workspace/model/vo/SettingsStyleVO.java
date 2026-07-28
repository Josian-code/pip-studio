package com.pip.studio.module.workspace.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 设置页风格库选项。
 */
@Value
@Builder
@Schema(name = "SettingsStyleVO", description = "设置页风格库选项")
public class SettingsStyleVO {

    @Schema(description = "风格记录 ID")
    Long id;

    @Schema(description = "风格名称")
    String name;

    @Schema(description = "状态")
    String status;

    @Schema(description = "状态展示名称")
    String statusLabel;

    @Schema(description = "来源类型展示名称")
    String sourceTypeLabel;

    @Schema(description = "主题 key")
    String themeKey;

    @Schema(description = "备注")
    String notes;

    @Schema(description = "来源值")
    String sourceValue;

    @Schema(description = "更新时间")
    String updatedAt;

    @Schema(description = "预览类型")
    String previewKind;

    @Schema(description = "预览 key")
    String previewKey;

    @Schema(description = "描述")
    String description;

    @Schema(description = "模板类型")
    String templateType;

    @Schema(description = "风格清单")
    SettingsStyleManifestVO manifest;

    @Schema(description = "来源类型")
    String sourceType;
}
