package com.pip.studio.module.publish.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** 真实发布包及尝试统计；结果分类按每个包的最新尝试与正式回执，重试不重复计算作品。 */
public record PublishStatisticsDTO(
        @Schema(description = "未删除发布包数量，单位：个，包含尚未投递的包") long packageCount,
        @Schema(description = "这些包的未删除实际投递尝试数量，单位：次，包含历史重试") long attemptCount,
        @Schema(description = "最新事实为平台草稿已保存的包数量，单位：个，不代表公开") long draftSavedCount,
        @Schema(description = "最新事实仅为平台已受理的包数量，单位：个，不包含审核中或已公开") long acceptedCount,
        @Schema(description = "最新正式平台回执为审核中的包数量，单位：个") long underReviewCount,
        @Schema(description = "最新正式平台审核回执明确已公开的包数量，单位：个，草稿及人工核对不计入") long publicCount,
        @Schema(description = "最新实际尝试失败的包数量，单位：个，平台审核拒绝与结果未知分别表达") long failedCount,
        @Schema(description = "最新事实明确为结果未知的包数量，单位：个，不将未知计为失败") long unknownCount,
        @Schema(description = "最近一次实际尝试的开始时间；没有尝试时为空，沿用发布事实的时间口径") LocalDateTime lastAttemptTime
) {
    /** 无发布事实时返回完整零统计，不触发发布或外部查询。 */
    public static PublishStatisticsDTO empty() {
        return new PublishStatisticsDTO(0, 0, 0, 0, 0, 0, 0, 0, null);
    }
}
