package com.pip.studio.module.material.model.dto;

import lombok.Builder;
import lombok.Value;

/**
 * 风格库展示条目快照。
 */
@Value
@Builder
public class StyleLibraryItemDTO {

    Long id;

    String name;

    String status;

    String statusLabel;

    String sourceTypeLabel;

    String themeKey;

    String notes;

    String sourceValue;

    String updatedAt;

    String previewKind;

    String previewKey;

    String description;

    String templateType;

    String sourceType;

    String themeCss;

    String snapshotHtml;
}
