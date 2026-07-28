package com.pip.studio.module.operation.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 创建选题评分请求。
 */
@Data
@Schema(name = "TopicScoreCreateForm", description = "创建选题评分请求")
public class TopicScoreCreateForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @NotNull
    @Schema(description = "选题 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long topicIdeaId;

    @NotBlank
    @Size(max = 64)
    @Schema(description = "评分类型", requiredMode = Schema.RequiredMode.REQUIRED)
    private String scoreType;

    @Schema(description = "评分值")
    private BigDecimal scoreValue;

    @Schema(description = "评分 JSON 字符串，默认 {}")
    private String scoreJson;

    @Schema(description = "证据 JSON 字符串，默认 {}")
    private String evidenceJson;

    @Schema(description = "扩展元数据 JSON 字符串，默认 {}")
    private String metaJson;
}
