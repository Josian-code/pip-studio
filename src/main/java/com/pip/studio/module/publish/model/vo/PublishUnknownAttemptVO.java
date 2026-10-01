package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** 结果未知的发布尝试摘要；不包含请求正文、媒体、凭据或平台原始响应。 */
public record PublishUnknownAttemptVO(
        @Schema(description = "发布尝试 ID") String publishAttemptId,
        @Schema(description = "发布包 ID") String publishPackageId,
        @Schema(description = "平台账号 ID") String platformAccountId,
        @Schema(description = "当前未知占用的代次；准备人工核对时原样回传") String expectedClaimVersion,
        @Schema(description = "适配器") String adapterKey,
        @Schema(description = "协议步骤") String step,
        @Schema(description = "外部引用 ID") String externalRefId,
        @Schema(description = "目标级幂等键") String idempotencyKey,
        @Schema(description = "开始时间") LocalDateTime startedTime,
        @Schema(description = "完成时间") LocalDateTime finishedTime) {
}
