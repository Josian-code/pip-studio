package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/** 发布包版本摘要，载荷正文仅在明确的发布预览接口中读取。 */
public record PublishPackageVersionVO(
        @Schema(description = "包版本 ID") String packageVersionId,
        @Schema(description = "发布包头 ID") String publishPackageId,
        @Schema(description = "计划目标 ID") String planTargetId,
        @Schema(description = "业务版本号") Integer versionNo,
        @Schema(description = "发布包准备请求键") String packageRequestId,
        @Schema(description = "发布包准备请求摘要") String requestHash,
        @Schema(description = "prepare/reprepare") String requestType,
        @Schema(description = "平台键") String platformKey,
        @Schema(description = "场景键") String sceneKey,
        @Schema(description = "规则版本 ID") String ruleBundleId,
        @Schema(description = "规则摘要") String ruleHash,
        @Schema(description = "适配器键") String adapterKey,
        @Schema(description = "受限联调资格 ID；普通发布为空") String testGrantId,
        @Schema(description = "包版本状态") String status,
        @Schema(description = "最终载荷摘要") String payloadHash,
        @Schema(description = "独立原执行摘要；fixed 历史可空") String executionContractHash) { }
