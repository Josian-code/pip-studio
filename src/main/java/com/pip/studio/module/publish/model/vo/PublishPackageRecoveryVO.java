package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/** 按原发布包准备请求键只读恢复；未观察到不代表原事务已经回滚。 */
public record PublishPackageRecoveryVO(
        @Schema(description = "是否观察到原请求") boolean observed,
        @Schema(description = "原请求键") String packageRequestId,
        @Schema(description = "服务端请求摘要") String requestHash,
        @Schema(description = "prepare/reprepare") String requestType,
        @Schema(description = "原请求目标 CAS") String expectedTargetVersion,
        @Schema(description = "原 reprepare 请求当前包版本 CAS") String expectedCurrentVersionId,
        @Schema(description = "计划目标 ID") String planTargetId,
        @Schema(description = "包版本 ID") String packageVersionId,
        @Schema(description = "包业务版本号") Integer packageVersionNo,
        @Schema(description = "包版本状态") String status,
        @Schema(description = "是否为当前目标包版本") boolean current,
        @Schema(description = "是否允许在未观察到时重新发起") boolean retryAllowed,
        @Schema(description = "前端下一步") String nextAction,
        @Schema(description = "已观察到的包版本摘要") PublishPackageVersionVO version) {
}
