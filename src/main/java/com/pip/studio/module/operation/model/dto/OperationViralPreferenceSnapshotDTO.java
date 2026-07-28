package com.pip.studio.module.operation.model.dto;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 跨模块使用的爆款内容表现偏好快照。
 */
@Value
@Builder
public class OperationViralPreferenceSnapshotDTO {

    Long workspaceId;

    Long accountId;

    Integer sampleCount;

    List<PreferenceCount> sourceTypePreferences;

    List<PreferenceCount> metricSignalPreferences;

    List<RecentViralSample> recentViralSamples;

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
     * 最近爆款样本。
     */
    @Value
    @Builder
    public static class RecentViralSample {
        Long metricSourceId;
        Long contentItemId;
        Long topicIdeaId;
        Long platformAccountId;
        String sourceType;
        String metricScope;
        String primaryMetricName;
        Long primaryMetricValue;
        String metricJson;
        String evidenceJson;
    }
}
