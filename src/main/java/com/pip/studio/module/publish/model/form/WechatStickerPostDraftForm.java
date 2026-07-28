package com.pip.studio.module.publish.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

/**
 * 公众号贴图草稿提交请求。
 */
@Data
@Schema(name = "WechatStickerPostDraftForm", description = "公众号贴图草稿提交请求")
public class WechatStickerPostDraftForm {

    @Schema(description = "已批准的 Command ID")
    private Long commandId;

    @Schema(description = "内容资产 ID")
    private Long contentItemId;

    @NotBlank
    @Schema(description = "贴图标题", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;

    @Schema(description = "贴图正文")
    private String content;

    @Schema(description = "贴图文案")
    private String caption;

    @Schema(description = "来源类型")
    private String sourceType;

    @Schema(description = "热点 ID")
    private String hotspotId;

    @Schema(description = "热点标题")
    private String hotspotTitle;

    @Schema(description = "热点摘要")
    private String hotspotSummary;

    @Schema(description = "来源链接")
    private String sourceUrl;

    @Schema(description = "来源内容资产 ID")
    private Long sourceContentItemId;

    @Schema(description = "链接标题")
    private String linkTitle;

    @Schema(description = "链接摘要")
    private String linkSummary;

    @Schema(description = "标题创作输入")
    private String imageTitle;

    @Schema(description = "图片要点")
    private String imagePoints;

    @Schema(description = "上传标题")
    private String uploadTitle;

    @Schema(description = "上传正文")
    private String uploadText;

    @Schema(description = "关键要点")
    private String keyPoints;

    @Valid
    @Schema(description = "贴图图片")
    private List<WechatStickerPostDraftImageForm> images;
}
