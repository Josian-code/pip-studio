package com.pip.studio.module.material.model.dto;

import lombok.Builder;
import lombok.Value;

/**
 * 模板资产快照，供模板服务读取导入模板源码和组件包事实。
 */
@Value
@Builder
public class TemplateAssetSnapshotDTO {

    /**
     * 工作空间 ID。
     */
    Long workspaceId;

    /**
     * 模板 ID。
     */
    String templateId;

    /**
     * 模板名称。
     */
    String templateName;

    /**
     * 模板分类。
     */
    String category;

    /**
     * 来源类型。
     */
    String sourceType;

    /**
     * 来源值。
     */
    String sourceValue;

    /**
     * 来源格式。
     */
    String sourceFormat;

    /**
     * 来源摘要。
     */
    String sourceHash;

    /**
     * 模板源码。
     */
    String sourceContent;

    /**
     * 组件包 JSON。
     */
    String stylePackJson;

    /**
     * 组件包摘要 JSON。
     */
    String summaryJson;

    /**
     * 预览 HTML。
     */
    String previewHtml;

    /**
     * 提取模式。
     */
    String extractionMode;

    /**
     * 引擎版本。
     */
    String engineVersion;

    /**
     * 状态。
     */
    String status;
}
