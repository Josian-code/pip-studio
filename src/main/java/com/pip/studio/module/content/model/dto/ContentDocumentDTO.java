package com.pip.studio.module.content.model.dto;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 平台中立作品封装；图文正文和图片组原件各有独立 Schema，不承载平台 HTML 或发送声明。 */
public record ContentDocumentDTO(
        @NotNull @Min(1) @Max(6) @Schema(description = "作品封装：1 Markdown；2 纯文字富文本；3 富文本和插图；4 图片组原件；5 视频成品；6 音频成品") Integer schemaVersion,
        @NotNull @Schema(description = "作品形式：article、image、video 或 audio") CreationContentTypeEnum contentType,
        @Pattern(regexp = "[a-zA-Z][a-zA-Z0-9_.-]{0,63}")
        @Schema(description = "表现子型；article 接受空或 richArticle，image 接受空或 imageGallery") String presentationSubtype,
        @NotNull @Size(max = 1000) @Schema(description = "中立标题，工作稿允许空；冻结不可空") String title,
        @NotNull @Size(max = 8000) @Schema(description = "中立摘要，可空字符串，不自动当作平台摘要") String summary,
        @NotNull @Size(max = 200000) @Schema(description = "版本 1 为原样 Markdown；版本 2/3 必须为空字符串") String markdown,
        @NotNull @Size(max = 20) @Schema(description = "版本 3 的插图/封面或版本 4 的有序图片组原件；写入时核对素材 Owner")
        List<@NotNull @Valid MediaRef> media,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "版本 2/3 的唯一正文树，根为 doc；版本 1/4 必须为空")
        JsonNode richText,
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        @Size(max = 20)
        @Schema(description = "视频/音频成品的不可变媒体资产证据；图文和图片组必须为空")
        List<@NotNull @Valid MediaAssetRef> mediaAssets,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "独立规划阶段产生的本篇创作思路、正文节、组件和配图计划；不代表媒体已生成")
        JsonNode contentPlan) {

    /** 原 Markdown 调用仍使用版本 1 的原编码；新增空字段不改变原请求摘要。 */
    public ContentDocumentDTO(Integer schemaVersion, CreationContentTypeEnum contentType, String presentationSubtype,
                              String title, String summary, String markdown, List<MediaRef> media) {
        this(schemaVersion, contentType, presentationSubtype, title, summary, markdown, media, null, null, null);
    }

    /** 保持旧富文本构造调用的二进制兼容；新媒体证据通过完整构造器传入。 */
    public ContentDocumentDTO(Integer schemaVersion, CreationContentTypeEnum contentType, String presentationSubtype,
                              String title, String summary, String markdown, List<MediaRef> media, JsonNode richText) {
        this(schemaVersion, contentType, presentationSubtype, title, summary, markdown, media, richText, null, null);
    }

    /** 历史媒体调用不需要规划字段，原序列化结果保持不变。 */
    public ContentDocumentDTO(Integer schemaVersion, CreationContentTypeEnum contentType, String presentationSubtype,
                              String title, String summary, String markdown, List<MediaRef> media, JsonNode richText,
                              List<MediaAssetRef> mediaAssets) {
        this(schemaVersion, contentType, presentationSubtype, title, summary, markdown, media, richText, mediaAssets, null);
    }

    public ContentDocumentDTO {
        media = media == null ? null : List.copyOf(media);
        richText = richText == null ? null : richText.deepCopy();
        mediaAssets = mediaAssets == null ? List.of() : List.copyOf(mediaAssets);
        contentPlan = contentPlan == null ? null : contentPlan.deepCopy();
    }

    @Override
    public JsonNode richText() {
        return richText == null ? null : richText.deepCopy();
    }

    @Override
    public JsonNode contentPlan() {
        return contentPlan == null ? null : contentPlan.deepCopy();
    }

    /** 角色归 content 管理；证据在写入/冻结前必须与 material Owner 的原记录完全相符。 */
    public record MediaRef(
            @NotNull @Positive @Schema(description = "当前空间素材 ID") Long assetId,
            @NotNull @Schema(description = "媒体角色：inline 正文插图，cover 封面，gallery 图片组原件") ContentMediaRoleEnum role,
            @NotNull @Valid @Schema(description = "不可变图片证据，不含 URL 或对象 Key") ImageEvidence image) {
    }

    /** 证据版本独立于正文版本，首帧尺寸不表示已完成平台规格或动画验证。 */
    public record ImageEvidence(
            @NotNull @Min(1) @Max(1) @Schema(description = "独立图片证据版本，必须为 1") Integer schemaVersion,
            @NotNull @Pattern(regexp = "image/jpeg|image/png") @Schema(description = "原图实际 MIME") String contentType,
            @NotNull @Min(1) @Max(10000000) @Schema(description = "原图字节数，上限 10000000") Long sizeBytes,
            @NotNull @Min(1) @Max(16000000) @Schema(description = "解码首帧宽度，像素；宽高乘积最多 16000000") Integer width,
            @NotNull @Min(1) @Max(16000000) @Schema(description = "解码首帧高度，像素；不包含 EXIF 方向修正") Integer height,
            @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "原图字节小写 SHA-256") String checksum) {
    }

    /** 视频或音频成品证据；不暴露对象 Key，冻结时由 material Owner 重新核对。 */
    public record MediaAssetRef(
            @NotNull @Positive @Schema(description = "当前空间媒体资产 ID") Long assetId,
            @NotNull @Pattern(regexp = "video|audio")
            @Schema(description = "媒体成品类型") String contentType,
            @NotNull @Pattern(regexp = "[a-zA-Z][a-zA-Z0-9_.-]{0,63}")
            @Schema(description = "媒体在作品中的角色") String role,
            @NotNull @Min(1) @Max(5000000000L)
            @Schema(description = "媒体文件字节数") Long sizeBytes,
            @NotNull @Min(1) @Max(86400000)
            @Schema(description = "媒体时长，毫秒") Long durationMillis,
            @Min(0) @Max(100000) @Schema(description = "视频宽度；音频为 0") Integer width,
            @Min(0) @Max(100000) @Schema(description = "视频高度；音频为 0") Integer height,
            @NotNull @Pattern(regexp = "[a-f0-9]{64}")
            @Schema(description = "媒体文件 SHA-256") String checksum,
            @NotNull @Size(max = 128)
            @Schema(description = "容器或编码摘要") String codec) {
    }

    @Override
    public String toString() {
        return "ContentDocumentDTO[contentType=" + contentType + "]";
    }
}
