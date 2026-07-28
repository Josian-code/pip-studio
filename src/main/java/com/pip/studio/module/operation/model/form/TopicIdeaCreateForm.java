package com.pip.studio.module.operation.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 创建选题请求。
 */
@Data
@Schema(name = "TopicIdeaCreateForm", description = "创建选题请求")
public class TopicIdeaCreateForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @Schema(description = "平台账号 ID")
    private Long platformAccountId;

    @Schema(description = "增长目标 ID")
    private Long growthGoalId;

    @Size(max = 64)
    @Schema(description = "来源类型，hotspot/manual/review 等")
    private String sourceType;

    @Schema(description = "来源引用 ID")
    private Long sourceRefId;

    @Size(max = 64)
    @Schema(description = "选题类型")
    private String topicType;

    @NotBlank
    @Size(max = 255)
    @Schema(description = "标题", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;

    @Schema(description = "摘要")
    private String summary;

    @Size(max = 64)
    @Schema(description = "计划内容类型，article/stickerPost 等")
    private String plannedContentType;

    @Schema(description = "Command ID")
    private Long commandId;

    @Schema(description = "内容资产 ID")
    private Long contentItemId;

    @Schema(description = "扩展元数据 JSON 字符串，默认 {}")
    private String metaJson;
}
