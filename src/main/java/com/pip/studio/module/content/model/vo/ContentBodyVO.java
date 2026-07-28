package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 内容正文响应。
 */
@Value
@Builder
@Schema(name = "ContentBodyVO", description = "内容正文响应")
public class ContentBodyVO {

    @Schema(description = "正文 ID")
    Long contentBodyId;

    @Schema(description = "内容资产 ID")
    Long contentItemId;

    @Schema(description = "正文类型")
    String bodyType;

    @Schema(description = "内容格式")
    String contentFormat;

    @Schema(description = "标题")
    String title;

    @Schema(description = "摘要")
    String summary;

    @Schema(description = "Markdown 正文")
    String markdownContent;

    @Schema(description = "HTML 正文")
    String htmlContent;

    @Schema(description = "贴图配文")
    String caption;

    @Schema(description = "标签 JSON")
    String tagsJson;

    @Schema(description = "规划 JSON")
    String planJson;

    @Schema(description = "Payload JSON")
    String payloadJson;

    @Schema(description = "正文版本号")
    Integer versionNo;

    @Schema(description = "记录状态")
    String status;

    @Schema(description = "更新时间")
    LocalDateTime updateTime;
}
