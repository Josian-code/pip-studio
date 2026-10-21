package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.publish.model.dto.PublishStatisticsDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** 发布 Owner 的真实事实统计；按包的最新结果分类，尝试次数单独累计。 */
public record PlatformAccountPublishStatisticsVO(
        @Schema(description = "未删除发布包数量，包含未投递的包，单位：个") long packageCount,
        @Schema(description = "实际投递尝试总次数，包含历史重试，单位：次") long attemptCount,
        @Schema(description = "最新事实为草稿已保存的包数量，不等于公开，单位：个") long draftSavedCount,
        @Schema(description = "最新事实为已受理的包数量，单位：个") long acceptedCount,
        @Schema(description = "正式平台回执为审核中的包数量，单位：个") long underReviewCount,
        @Schema(description = "正式平台回执证明已公开的包数量，单位：个") long publicCount,
        @Schema(description = "最新实际尝试失败的包数量，单位：个") long failedCount,
        @Schema(description = "最新事实为结果未知的包数量，单位：个") long unknownCount,
        @Schema(description = "最近一次实际尝试开始时间，没有尝试时为空") LocalDateTime lastAttemptTime) {
    /** 仅转换公开统计，不访问发布表或第三方平台。 */
    public static PlatformAccountPublishStatisticsVO from(PublishStatisticsDTO value) {
        return value == null ? null : new PlatformAccountPublishStatisticsVO(value.packageCount(), value.attemptCount(),
                value.draftSavedCount(), value.acceptedCount(), value.underReviewCount(), value.publicCount(),
                value.failedCount(), value.unknownCount(), value.lastAttemptTime());
    }
}
