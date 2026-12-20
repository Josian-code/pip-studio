package com.pip.studio.module.content.model.dto;

/** 工作台与助手共用的新版作品摘要。仅含目录字段，不装载正文、创作条件或素材。 */
public record WorkspaceWorkSummaryDTO(String contentItemId, String title, String summary,
        String contentKind, String sourceTypeLabel, String statusLabel, String updatedAt) {}
