package com.pip.studio.module.operation.model.dto;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 跨模块使用的运营复盘偏好快照。
 */
@Value
@Builder
public class OperationReviewPreferenceSnapshotDTO {

    Long workspaceId;

    Integer sampleCount;

    List<PreferenceCount> reviewTypePreferences;

    List<PreferenceCount> confidencePreferences;

    List<RecentReviewInsight> recentInsights;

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
     * 最近复盘洞察样本。
     */
    @Value
    @Builder
    public static class RecentReviewInsight {
        Long reviewInsightId;
        String reviewType;
        String confidenceLevel;
        String insightText;
        String nextActionJson;
        String evidenceJson;
    }
}
