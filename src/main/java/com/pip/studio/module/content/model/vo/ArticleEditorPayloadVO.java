package com.pip.studio.module.content.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 文章编辑器响应。
 */
@Value
@Builder
@Schema(name = "ArticleEditorPayloadVO", description = "文章编辑器响应")
public class ArticleEditorPayloadVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "提示文案")
    String message;

    @Schema(description = "会话摘要")
    JsonNode session;

    @Schema(description = "当前账号")
    JsonNode account;

    @Schema(description = "账号列表")
    JsonNode accounts;

    @Schema(description = "文章")
    JsonNode article;

    @Schema(description = "预览 HTML")
    String previewDoc;

    @Schema(description = "系统模板列表")
    JsonNode systemTemplates;

    @Schema(description = "已学习模板列表")
    JsonNode learnedTemplates;

    @Schema(description = "版本列表")
    JsonNode versions;

    @Schema(description = "文章关联任务")
    JsonNode articleTasks;

    @Schema(description = "热点列表")
    JsonNode hotspots;

    @Schema(description = "热点渠道")
    JsonNode hotspotChannels;

    @Schema(description = "热点分页")
    JsonNode hotspotPagination;

    @Schema(description = "主题列表")
    JsonNode themes;

    @Schema(description = "风格列表")
    JsonNode styles;

    @Schema(description = "草稿额度")
    JsonNode draftQuota;

    @Schema(description = "预填来源类型")
    String prefillSourceType;

    @Schema(description = "预填热点 ID")
    String prefillHotspotId;

    @Schema(description = "预填热点标题")
    String prefillHotspot;
}
