package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 微信图集冻结包的只读最终预览；图片字节仍须由 material 的鉴权接口读取。 */
public record PublishGalleryPackagePreviewVO(
        @Schema(description = "冻结包版本 ID") String packageVersionId,
        @Schema(description = "计划目标 ID") String planTargetId,
        @Schema(description = "确认时原样提交的最终载荷摘要") String payloadHash,
        @Schema(description = "ready 或 needsInput；needsInput 不可确认") String status,
        @Schema(description = "真实平台身份") String platformKey,
        @Schema(description = "实际账号 ID") String accountId,
        @Schema(description = "实际账号名称") String accountName,
        @Schema(description = "用户报告或平台核实的身份依据") String identityBinding,
        @Schema(description = "图集场景键") String sceneKey,
        @Schema(description = "实际交付动作，本场景为 saveDraft") String deliveryAction,
        @Schema(description = "规则包 ID") String ruleBundleId,
        @Schema(description = "冻结标题") String title,
        @Schema(description = "冻结配文") String content,
        @Schema(description = "字段是否通过当前规则结构校验") boolean fieldsAccepted,
        @Schema(description = "按冻结原稿顺序排列的原图；首图在微信图集场景中承担封面")
        List<ImageVO> images,
        @Schema(description = "独立原执行摘要；fixed 历史可空") String executionContractHash) {
    /** 每次出现均有独立序号；重复图片不被去重。 */
    public record ImageVO(
            @Schema(description = "零起始图片顺序") int position,
            @Schema(description = "当前空间不可变原图 ID") String assetId,
            @Schema(description = "原图片字节 SHA-256") String checksum,
            @Schema(description = "原图 MIME") String contentType,
            @Schema(description = "原图字节数") long sizeBytes,
            @Schema(description = "首帧像素宽度") int width,
            @Schema(description = "首帧像素高度") int height) {
    }
}
