package com.pip.studio.module.operation.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 从选题创建 Command 请求。
 */
@Data
@Schema(name = "TopicIdeaCommandCreateForm", description = "从选题创建 Command 请求")
public class TopicIdeaCommandCreateForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @Schema(description = "平台账号 ID")
    private Long platformAccountId;

    @NotNull
    @Schema(description = "选题 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long topicIdeaId;

    @Size(max = 64)
    @Schema(description = "计划内容类型，article/stickerPost；不传时使用选题自身 plannedContentType")
    private String plannedContentType;

    @Size(max = 64)
    @Schema(description = "Command 来源，默认 web")
    private String commandSource;

    @Size(max = 128)
    @Schema(description = "幂等键，不传时按 topicIdeaId + commandType 生成")
    private String idempotencyKey;

    @Size(max = 32)
    @Schema(description = "风险等级，默认 normal")
    private String riskLevel;

    @Schema(description = "是否需要人工确认")
    private Boolean requiresConfirmation;

    @Schema(description = "扩展元数据 JSON 字符串，默认 {}")
    private String metaJson;
}
