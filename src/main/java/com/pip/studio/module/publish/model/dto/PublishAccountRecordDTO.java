package com.pip.studio.module.publish.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** 账号发布作品/投递历史的列白名单；不含正文、载荷、原始响应、秘密、外部标识或 URL。 */
@lombok.With
public record PublishAccountRecordDTO(
        @Schema(description = "真实归属工作空间 ID") Long workspaceId,
        @Schema(description = "真实归属平台账号 ID") Long accountId,
        @Schema(description = "真实发布包 ID") Long publishPackageId,
        @Schema(description = "尝试使用的不可变发布包版本 ID；历史旧链或未准备版本时为空") Long packageVersionId,
        @Schema(description = "发布包关联的内容资产 ID；历史无关联时为空") Long contentItemId,
        @Schema(description = "真实发布计划 ID；历史旧链为空") Long planId,
        @Schema(description = "真实发布计划目标 ID；历史旧链为空") Long planTargetId,
        @Schema(description = "实际投递尝试 ID；尚未投递的包为空") Long attemptId,
        @Schema(description = "正式交付或人工核对回执 ID；没有匹配回执时为空") Long receiptId,
        @Schema(description = "最新正式平台审核回执 ID；草稿/无审核回执时为空") Long providerReceiptId,
        @Schema(description = "发布事实冻结的平台键") String platformKey,
        @Schema(description = "发布事实冻结的场景键；历史旧链可能为空") String sceneKey,
        @Schema(description = "发布包的内容形式") String contentType,
        @Schema(description = "发布包标题，不读取作品正文") String title,
        @Schema(description = "发布包原始业务状态，不代表公开结果") String packageStatus,
        @Schema(description = "实际投递尝试原始状态；没有尝试时为空") String attemptStatus,
        @Schema(description = "实际尝试交付动作；未投递时使用计划目标冻结动作") String actionType,
        @Schema(description = "有证据的交付状态，值见 PublishRecordStatusEnum；public 仅来自正式平台审核回执") String deliveryStatus,
        @Schema(description = "匹配的正式交付/人工核对回执类型；无回执为空") String receiptType,
        @Schema(description = "匹配回执的原始状态；人工核对与供应商验证独立") String receiptStatus,
        @Schema(description = "最新正式平台审核状态：underReview/public/rejected/withdrawn；没有审核回执为空") String providerStatus,
        @Schema(description = "实际尝试失败分类，不返回供应商原始错误文本") String failureCategory,
        @Schema(description = "实际尝试错误码，不返回完整错误消息或请求响应") String errorCode,
        @Schema(description = "是否有外部结果引用，只返回有无而不返回标识值") boolean externalRefPresent,
        @Schema(description = "作品页为包创建时间，投递历史页为尝试创建时间") LocalDateTime createdTime,
        @Schema(description = "实际尝试开始时间；无尝试为空") LocalDateTime startedTime,
        @Schema(description = "实际尝试结束时间；未结束为空") LocalDateTime finishedTime,
        @Schema(description = "最近展示的正式回执接收时间；无回执为空") LocalDateTime receivedTime,
        @Schema(description = "发布所用冻结正文 ID，历史无引用时为空") Long contentBodyId,
        @Schema(description = "原冻结创作模式 social/general，历史缺失为空") String creationMode,
        @Schema(description = "原冻结创作方式，历史缺失为空") String creationMethod
) {
}
