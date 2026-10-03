package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/** 发布计划目标级结果投影；只返回状态和受控引用，不返回正文、媒体或第三方原始响应。 */
public record PublishPlanResultVO(
        @Schema(description = "计划 ID") String planId,
        @Schema(description = "计划状态") String planStatus,
        @Schema(description = "目标数量") int targetCount,
        @Schema(description = "目标结果") List<TargetResultVO> targets) {

    public record TargetResultVO(
            @Schema(description = "目标 ID") String targetId,
            @Schema(description = "平台键") String platformKey,
            @Schema(description = "平台展示名称") String platformName,
            @Schema(description = "账号 ID") String accountId,
            @Schema(description = "账号展示名称") String accountName,
            @Schema(description = "场景键") String sceneKey,
            @Schema(description = "交付动作") String deliveryAction,
            @Schema(description = "该动作成功能证明的真实事实") String successMeaning,
            @Schema(description = "目标结果 pending/handoffReady/draftSaved/accepted/underReview/public/rejected/withdrawn/handedOff/exported/effectConfirmed/failed/unknown/needsAttention") String resultStatus,
            @Schema(description = "结果未知时用于人工核对的当前占用代次") String claimVersion,
            @Schema(description = "Job ID") String jobId,
            @Schema(description = "Job 状态") String jobStatus,
            @Schema(description = "Attempt ID") String attemptId,
            @Schema(description = "Attempt 步骤") String attemptStep,
            @Schema(description = "Receipt ID") String receiptId,
            @Schema(description = "Receipt 类型") String receiptType,
            @Schema(description = "最新已验证的平台审核事件回执 ID，可空") String providerReceiptId,
            @Schema(description = "外部引用") String externalRefId,
            @Schema(description = "开始时间") LocalDateTime startedTime,
            @Schema(description = "完成时间") LocalDateTime finishedTime) {
    }
}
