package com.pip.studio.module.content.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 文章工作区列表项响应。
 */
@Value
@Builder
@Schema(name = "ArticleWorkspaceItemVO", description = "文章工作区列表项响应")
public class ArticleWorkspaceItemVO {

    @Schema(description = "记录 ID")
    Long id;

    @Schema(description = "文章 ID")
    Long articleId;

    @Schema(description = "标题")
    String title;

    @Schema(description = "状态")
    String status;

    @Schema(description = "状态展示名")
    String statusLabel;

    @Schema(description = "更新时间")
    String updatedAt;

    @Schema(description = "摘要")
    String summary;

    @Schema(description = "内容类型")
    String contentKind;

    @Schema(description = "内容来源类型")
    String sourceType;

    @Schema(description = "内容来源类型展示名")
    String sourceTypeLabel;

    @Schema(description = "主题名称")
    String themeName;

    @Schema(description = "最近任务 ID")
    Long lastTaskId;

    @Schema(description = "已发布媒体 ID")
    String publishedMediaId;

    @Schema(description = "质量展示标签")
    String qualityLabel;

    @Schema(description = "质量综合分")
    JsonNode compositeScore;

    @Schema(description = "人味优化摘要")
    String qualityHumanizerSummary;

    @Schema(description = "人味优化标签")
    List<String> qualityHumanizerLabels;

    @Schema(description = "封面 URL")
    String coverUrl;

    @Schema(description = "草稿 ID")
    Long draftId;

    @Schema(description = "贴图草稿 ID")
    Long stickerDraftId;

    @Schema(description = "详情路径")
    String detailUrl;

    @Schema(description = "发布路径")
    String publishUrl;

    @Schema(description = "记录类型")
    String recordKind;

    @Schema(description = "记录路径")
    String recordUrl;
}
