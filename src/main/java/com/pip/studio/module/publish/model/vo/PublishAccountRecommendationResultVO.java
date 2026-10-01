package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

/** 本次只读推荐与扫描范围；空建议或未检查不表示整个平台无发布能力。 */
public record PublishAccountRecommendationResultVO(List<PublishAccountRecommendationVO> records, ScanVO scan) {
    public PublishAccountRecommendationResultVO {
        records = List.copyOf(records);
    }

    /** 不持久化的预算和观察事实；每次准备/确认仍须重新核查权限及真实资格。 */
    public record ScanVO(
            @Schema(description = "最多召回账号数") int candidateLimit,
            @Schema(description = "最多实时核查账号数") int capabilityCheckLimit,
            @Schema(description = "最多建议平台数") int platformLimit,
            @Schema(description = "每页场景数") int scenePageSize,
            @Schema(description = "每账号最多场景页数") int scenePageLimit,
            @Schema(description = "实际核查的不同账号数") int checkedAccounts,
            @Schema(description = "实际核查的账号/场景组合数，含受阻场景") int checkedScenes,
            @Schema(description = "召回账号超出候选预算") boolean candidateTruncated,
            @Schema(description = "账号核查预算耗尽且还有未核查候选") boolean capabilityTruncated,
            @Schema(description = "平台建议达到上限而提前停止") boolean platformTruncated,
            @Schema(description = "至少一个账号的场景页预算耗尽") boolean sceneTruncated,
            @Schema(description = "分页身份重复或账号/平台/正文事实版本发生漂移") boolean snapshotChanged,
            @Schema(description = "本次扫描开始时刻，UTC，不保证跨表快照一致") Instant evaluatedAt) {}
}
