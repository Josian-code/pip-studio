package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.publish.model.dto.PublishAccountRecordDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** 显式账号管理权限下的发布历史；ID 无损输出，不含正文、原始载荷、外部标识或秘密。 */
public record PlatformAccountPublishRecordVO(
        @Schema(description = "真实归属空间 ID") String workspaceId,
        @Schema(description = "真实归属账号 ID") String accountId,
        @Schema(description = "发布包 ID") String publishPackageId,
        @Schema(description = "冻结发布包版本 ID，可空") String packageVersionId,
        @Schema(description = "关联作品 ID，可空") String contentItemId,
        @Schema(description = "发布计划 ID，可空") String planId,
        @Schema(description = "发布计划目标 ID，可空") String planTargetId,
        @Schema(description = "实际尝试 ID，可空") String attemptId,
        @Schema(description = "交付或人工核对回执 ID，可空") String receiptId,
        @Schema(description = "正式平台审核回执 ID，可空") String providerReceiptId,
        @Schema(description = "发布事实冻结的平台键") String platformKey,
        @Schema(description = "发布事实冻结的场景键，历史记录可空") String sceneKey,
        @Schema(description = "发布包的内容形式") String contentType,
        @Schema(description = "发布包标题，不读取正文") String title,
        @Schema(description = "发布包原始状态，不代表公开结果") String packageStatus,
        @Schema(description = "实际尝试原始状态，没有尝试时为空") String attemptStatus,
        @Schema(description = "实际交付动作，可空") String actionType,
        @Schema(description = "有证据的交付状态；public 仅来自正式平台回执") String deliveryStatus,
        @Schema(description = "匹配的回执类型，可空") String receiptType,
        @Schema(description = "匹配的回执原始状态，可空") String receiptStatus,
        @Schema(description = "正式平台审核状态，可空") String providerStatus,
        @Schema(description = "尝试失败分类，不含供应商原文") String failureCategory,
        @Schema(description = "尝试错误码，不含完整错误文本") String errorCode,
        @Schema(description = "有外部结果引用，只返回是否存在") boolean externalRefPresent,
        @Schema(description = "发布包或实际尝试的创建时间") LocalDateTime createdTime,
        @Schema(description = "实际尝试开始时间，可空") LocalDateTime startedTime,
        @Schema(description = "实际尝试结束时间，可空") LocalDateTime finishedTime,
        @Schema(description = "展示的正式回执接收时间，可空") LocalDateTime receivedTime,
        @Schema(description = "原冻结创作模式，历史缺失为空") String creationMode,
        @Schema(description = "原冻结创作方式，历史缺失为空") String creationMethod) {
    /** 转换发布公共 DTO，禁止把 Long ID 转为 JavaScript 浮点数。 */
    public static PlatformAccountPublishRecordVO from(PublishAccountRecordDTO value) {
        return new PlatformAccountPublishRecordVO(id(value.workspaceId()), id(value.accountId()), id(value.publishPackageId()),
                id(value.packageVersionId()), id(value.contentItemId()), id(value.planId()), id(value.planTargetId()),
                id(value.attemptId()), id(value.receiptId()), id(value.providerReceiptId()), value.platformKey(),
                value.sceneKey(), value.contentType(), value.title(), value.packageStatus(), value.attemptStatus(),
                value.actionType(), value.deliveryStatus(), value.receiptType(), value.receiptStatus(), value.providerStatus(),
                value.failureCategory(), value.errorCode(), value.externalRefPresent(), value.createdTime(),
                value.startedTime(), value.finishedTime(), value.receivedTime(), value.creationMode(), value.creationMethod());
    }

    private static String id(Long value) { return value == null ? null : value.toString(); }
}
