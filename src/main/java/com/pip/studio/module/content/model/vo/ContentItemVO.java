package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 内容资产响应。
 */
@Value
@Builder
@Schema(name = "ContentItemVO", description = "内容资产响应")
public class ContentItemVO {

    @Schema(description = "内容资产 ID")
    Long contentItemId;

    @Schema(description = "工作空间 ID")
    Long workspaceId;

    @Schema(description = "平台账号 ID")
    Long platformAccountId;

    @Schema(description = "内容类型")
    String contentType;

    @Schema(description = "内容标题")
    String title;

    @Schema(description = "内容摘要")
    String summary;

    @Schema(description = "内容状态")
    String status;

    @Schema(description = "来源类型")
    String sourceType;

    @Schema(description = "来源 JSON")
    String sourceJson;

    @Schema(description = "最近 Job ID")
    Long lastJobId;

    @Schema(description = "扩展元数据 JSON")
    String metaJson;

    @Schema(description = "创建时间")
    LocalDateTime createTime;

    @Schema(description = "更新时间")
    LocalDateTime updateTime;
}
