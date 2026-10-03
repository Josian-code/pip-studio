package com.pip.studio.module.publish.model.vo;

import com.pip.studio.module.publish.model.dto.PublishAttemptMonitorRowDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 发布运行监控脱敏行；不向管理员返回第三方请求/响应原文。 */
@Schema(name = "PublishAttemptMonitorVO", description = "发布运行监控脱敏行")
public record PublishAttemptMonitorVO(
        @Schema(description = "工作空间 ID") String workspaceId,
        @Schema(description = "Attempt ID") String attemptId,
        @Schema(description = "发布包 ID") String publishPackageId,
        @Schema(description = "发布包版本 ID") String packageVersionId,
        @Schema(description = "平台账号 ID") String platformAccountId,
        @Schema(description = "平台键") String platformKey,
        @Schema(description = "场景键") String sceneKey,
        @Schema(description = "规则版本 ID") String ruleBundleId,
        @Schema(description = "规则业务版本") Integer ruleVersionNo,
        @Schema(description = "规则摘要") String ruleHash,
        @Schema(description = "适配器键") String adapterKey,
        @Schema(description = "适配器版本") Integer adapterVersion,
        @Schema(description = "动作") String actionType,
        @Schema(description = "最后协议步骤") String step,
        @Schema(description = "Attempt 状态") String status,
        @Schema(description = "失败分类") String failureCategory,
        @Schema(description = "错误码") String errorCode,
        @Schema(description = "脱敏错误说明") String errorMessage,
        @Schema(description = "外部引用是否存在") boolean externalRefPresent,
        @Schema(description = "发布计划 ID") String planId,
        @Schema(description = "发布计划目标 ID") String planTargetId,
        @Schema(description = "Claim 代次") String claimVersion,
        @Schema(description = "开始时间") String startedTime,
        @Schema(description = "完成时间") String finishedTime
) {
    /** 将数据库 bigint 与时间统一转换为无损前端字符串。 */
    public static PublishAttemptMonitorVO from(PublishAttemptMonitorRowDTO value) {
        return new PublishAttemptMonitorVO(
                text(value.workspaceId()), text(value.attemptId()), text(value.publishPackageId()),
                text(value.packageVersionId()), text(value.platformAccountId()), value.platformKey(), value.sceneKey(),
                text(value.ruleBundleId()), value.ruleVersionNo(), value.ruleHash(), value.adapterKey(),
                value.adapterVersion(), value.actionType(), value.step(), value.status(), value.failureCategory(),
                value.errorCode(), value.errorMessage(), value.externalRefPresent(),
                text(value.planId()), text(value.planTargetId()), text(value.claimVersion()),
                value.startedTime() == null ? null : value.startedTime().toString(),
                value.finishedTime() == null ? null : value.finishedTime().toString());
    }

    private static String text(Long value) {
        return value == null ? null : String.valueOf(value);
    }
}
