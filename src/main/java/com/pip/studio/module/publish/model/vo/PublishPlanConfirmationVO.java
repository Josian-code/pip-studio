package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 最终确认结果；只返回执行引用，不返回正文、媒体或凭据。 */
public record PublishPlanConfirmationVO(
        @Schema(description = "发布计划") String planId,
        @Schema(description = "计划状态") String planStatus,
        @Schema(description = "发布 Command") String commandId,
        @Schema(description = "确认状态") String commandStatus,
        @Schema(description = "目标执行任务") List<TargetJobVO> jobs
) {
    public record TargetJobVO(
            @Schema(description = "计划目标") String targetId,
            @Schema(description = "平台") String platformKey,
            @Schema(description = "账号") String accountId,
            @Schema(description = "发布包版本") String packageVersionId,
            @Schema(description = "Claim") String claimId,
            @Schema(description = "Job") String jobId,
            @Schema(description = "任务状态") String jobStatus
    ) {
    }
}
