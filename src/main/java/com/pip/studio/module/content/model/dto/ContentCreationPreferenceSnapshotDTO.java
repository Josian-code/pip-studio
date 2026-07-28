package com.pip.studio.module.content.model.dto;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 跨模块使用的内容创作历史偏好快照。
 */
@Value
@Builder
public class ContentCreationPreferenceSnapshotDTO {

    Long workspaceId;

    Long accountId;

    Integer sampleCount;

    List<PreferenceCount> sourceTypePreferences;

    List<PreferenceCount> themePreferences;

    List<PreferenceCount> qualityLabelPreferences;

    List<RecentContent> recentContents;

    /**
     * 偏好值计数。
     */
    @Value
    @Builder
    public static class PreferenceCount {
        String value;
        Integer count;
    }

    /**
     * 最近内容样本。
     */
    @Value
    @Builder
    public static class RecentContent {
        Long articleId;
        String title;
        String summary;
        String sourceType;
        String themeName;
        String qualityLabel;
    }
}
