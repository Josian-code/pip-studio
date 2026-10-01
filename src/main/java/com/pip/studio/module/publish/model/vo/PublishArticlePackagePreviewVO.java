package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 微信图文发布包的服务端最终预览；HTML 是受限平台投影，前端仍需在隔离预览区展示。 */
public record PublishArticlePackagePreviewVO(
        @Schema(description = "包版本 ID") String packageVersionId,
        @Schema(description = "计划目标 ID") String planTargetId,
        @Schema(description = "最终载荷摘要，确认时必须原样提交") String payloadHash,
        @Schema(description = "包状态；needsInput 不可确认") String status,
        @Schema(description = "目标平台键") String platformKey,
        @Schema(description = "目标账号 ID") String accountId,
        @Schema(description = "目标账号名称") String accountName,
        @Schema(description = "身份依据，未核实身份不宣称平台已确认") String identityBinding,
        @Schema(description = "目标场景键") String sceneKey,
        @Schema(description = "实际交付动作，例如 saveDraft") String deliveryAction,
        @Schema(description = "规则包版本 ID") String ruleBundleId,
        @Schema(description = "服务端投影的标题") String title,
        @Schema(description = "服务端投影的 HTML 正文，仅用于隔离预览") String contentHtml,
        @Schema(description = "服务端投影的摘要，可空") String digest,
        @Schema(description = "署名，可空") String author,
        @Schema(description = "规则校验是否接受字段，不代表真实平台已验收") boolean fieldsAccepted,
        @Schema(description = "冻结图片及顺序，字节须经 material/image/file 按 checksum 受控读取")
        List<ImageVO> images,
        @Schema(description = "独立原执行摘要；fixed 历史可空") String executionContractHash) {
    /** 同一资产在正文多次出现时，每次出现保留独立顺序。 */
    public record ImageVO(
            @Schema(description = "cover 或 inlineImages") String role,
            @Schema(description = "角色内从零开始的出现顺序") int position,
            @Schema(description = "当前空间的不可变图片 ID") String assetId,
            @Schema(description = "原图 SHA-256") String checksum,
            @Schema(description = "原图实际 MIME") String contentType,
            @Schema(description = "原图字节数") long sizeBytes,
            @Schema(description = "原图首帧像素宽度") int width,
            @Schema(description = "原图首帧像素高度") int height) {
    }
}
