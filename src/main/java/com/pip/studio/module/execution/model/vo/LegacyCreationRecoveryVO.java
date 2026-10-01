package com.pip.studio.module.execution.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** 旧创作任务的只读定位；不包含原请求、模型输入或结果正文。 */
@Schema(name = "LegacyCreationRecoveryVO", description = "旧创作 Command 和 Job 的脱敏状态")
public record LegacyCreationRecoveryVO(
        @Schema(description = "原 Command ID，可空") String commandId,
        @Schema(description = "原 Command 类型，可空") String commandType,
        @Schema(description = "原 Command 状态，可空") String commandStatus,
        @Schema(description = "原 Job 状态列表，按新到旧") List<JobSummary> jobs,
        @Schema(description = "关联 Job 超出本页上限，必须继续人工核对") boolean hasMoreJobs,
        @Schema(description = "贴图同步规划的只读证据；其他类型为空") StickerPlanSummary stickerPlan,
        @Schema(description = "贴图单张生图的只读证据；其他类型为空") StickerImageSummary stickerImage) {

    /** 旧图文生成 Job 的无正文状态。 */
    public record JobSummary(
            @Schema(description = "原 Job ID") String jobId,
            @Schema(description = "原 Job 状态") String status,
            @Schema(description = "原文章 ID，可空，不是新作品 ID") String legacyArticleId) {
    }

    /** 旧贴图作品与用量的有界定位；零条不证明没有执行或费用。 */
    public record StickerPlanSummary(
            @Schema(description = "唯一且有旧正文的原作品 ID；否则为空") String contentItemId,
            @Schema(description = "原作品候选数量，2 表示至少两条") int contentCandidatesAtLeast,
            @Schema(description = "规划用量记录数量，2 表示至少两条") int usageRecordsAtLeast,
            @Schema(description = "新占用协议状态：executing/completed/untracked") String executionPhase) {
    }

    /** 单张贴图生图只读用量与执行标记；不证明素材完整或供应商费用已结清。 */
    public record StickerImageSummary(
            @Schema(description = "生图用量记录数量，2 表示至少两条") int usageRecordsAtLeast,
            @Schema(description = "原生图占用协议状态：executing/completed/untracked") String executionPhase) {
    }
}
