package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 平台中立的冻结包审阅数据；字段按文字展示，HTML 不作为可执行内容返回。 */
public record PublishPackageReviewVO(
        @Schema(description = "冻结包版本 ID") String packageVersionId,
        @Schema(description = "计划目标 ID") String planTargetId,
        @Schema(description = "最终载荷摘要") String payloadHash,
        @Schema(description = "ready 或 needsInput") String status,
        @Schema(description = "真实平台身份") String platformKey,
        @Schema(description = "目标账号 ID") String accountId,
        @Schema(description = "账号展示名称") String accountName,
        @Schema(description = "账号身份依据") String identityBinding,
        @Schema(description = "发布场景") String sceneKey,
        @Schema(description = "实际交付通道") String deliveryMode,
        @Schema(description = "实际交付动作") String deliveryAction,
        @Schema(description = "冻结规则版本 ID") String ruleBundleId,
        @Schema(description = "字段结构是否被接受") boolean fieldsAccepted,
        @Schema(description = "缺少的必填字段") List<String> missingRequiredFields,
        @Schema(description = "服务端投影的实际对外字段，仅作文本显示") List<FieldVO> fields,
        @Schema(description = "当前规则与投影器均允许用户补充的文本或枚举字段") List<EditableFieldVO> editableFields,
        @Schema(description = "冻结素材证据及角色内顺序，不含对象地址") List<ImageVO> images,
        @Schema(description = "投影器声明标准 HTML 正文审阅时才返回；否则不可按图文预览确认")
        ArticleHtmlPreviewVO articleHtmlPreview,
        @Schema(description = "本次审阅的独立原执行摘要；fixed 历史可空") String executionContractHash) {
    public record FieldVO(String key, String value) {}
    public record EditableFieldVO(String key, String label, int maxLength, boolean required,
            List<String> options) {}
    public record ImageVO(String role, int position, String assetId, String checksum,
            String contentType, long sizeBytes, int width, int height) {}
    public record ArticleHtmlPreviewVO(String title, String contentHtml) {}
}
