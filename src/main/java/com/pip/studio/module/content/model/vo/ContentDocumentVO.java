package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** 原样作品的 HTTP 投影；富文本或图片组证据不能直接当平台载荷。 */
public record ContentDocumentVO(
        @Schema(description = "封装版本：1 Markdown，2 纯文字富文本，3 图文插图，4 图片组原件") int schemaVersion,
        @Schema(description = "目标形式：article 或 image") String contentType,
        @Schema(description = "表现子型，可空、richArticle 或 imageGallery") String presentationSubtype,
        @Schema(description = "原样标题，工作稿允许空字符串") String title,
        @Schema(description = "原样摘要，不等于平台摘要") String summary,
        @Schema(description = "版本 1 的原样 Markdown，其他版本为空；不保证旧稿媒体已经固定") String markdown,
        @Schema(description = "版本 3 的插图/封面，或版本 4 按成品顺序排列的原图片证据") List<MediaRef> media,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "版本 2/3 的结构化正文；不可当作 HTML，版本 1/4 不返回此字段") JsonNode richText,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "独立规划阶段的真实持久化结果，随工作稿版本保留") JsonNode contentPlan) {
    public ContentDocumentVO(int schemaVersion, String contentType, String presentationSubtype, String title,
            String summary, String markdown, List<MediaRef> media, JsonNode richText) {
        this(schemaVersion, contentType, presentationSubtype, title, summary, markdown, media, richText, null);
    }
    /** 转换安全字段，媒体 Long ID 不进入 JavaScript number。 */
    public static ContentDocumentVO from(ContentDocumentDTO dto) {
        return new ContentDocumentVO(dto.schemaVersion(), dto.contentType().getValue(), dto.presentationSubtype(),
                dto.title(), dto.summary(), dto.markdown(), dto.media().stream()
                    .map(media -> new MediaRef(media.assetId().toString(), media.role().getValue(), ImageEvidence.from(media.image())))
                    .toList(), dto.richText(), dto.contentPlan());
    }

    public record MediaRef(
            @Schema(description = "素材 ID，十进制字符串") String assetId,
            @Schema(description = "媒体角色") String role,
            @Schema(description = "原图片字节证据") ImageEvidence image) {
    }

    /** 有界字节数作为 number 返回；不得受全局 Long ID 序列化策略影响。 */
    public record ImageEvidence(
            @Schema(description = "独立图片证据版本，当前 1") int schemaVersion,
            @Schema(description = "原图实际 MIME，JPEG 或 PNG") String contentType,
            @Schema(description = "原图字节数，上限 10000000") int sizeBytes,
            @Schema(description = "首帧宽度，像素") int width,
            @Schema(description = "首帧高度，像素") int height,
            @Schema(description = "原图字节 SHA-256") String checksum) {
        public static ImageEvidence from(ContentDocumentDTO.ImageEvidence image) {
            return new ImageEvidence(image.schemaVersion(), image.contentType(), Math.toIntExact(image.sizeBytes()),
                    image.width(), image.height(), image.checksum());
        }
    }
}
