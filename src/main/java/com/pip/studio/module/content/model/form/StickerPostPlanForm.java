package com.pip.studio.module.content.model.form;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 贴图内容规划请求。
 */
@Data
@Schema(name = "StickerPostPlanForm", description = "贴图内容规划请求")
public class StickerPostPlanForm {

    private String sourceType;
    private String hotspotId;
    private String hotspotTitle;
    private String hotspotSummary;
    private JsonNode tags;
    private String sourceUrl;
    private String linkTitle;
    private String linkSummary;
    private String imageTitle;
    private String imagePoints;
    private String uploadTitle;
    private String uploadText;
    private String keyPoints;
    private String ratio;
    private String sizeLabel;
    private Integer captionWords;
    private Integer imageCount;
    private Integer imageWidth;
    private Integer imageHeight;
    private Boolean autoGenerateImages;
    private Boolean pendingPlan;
    private Long commandId;
    private Long contentItemId;
    private Long publishPackageId;
    private Long sourceContentItemId;
    private JsonNode uploadedImages;
}
