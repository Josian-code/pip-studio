package com.pip.studio.module.execution.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 创建 Command 请求。
 */
@Data
@Schema(name = "CommandCreateForm", description = "创建 Command 请求")
public class CommandCreateForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @Schema(description = "当前平台账号 ID")
    private Long activePlatformAccountId;

    @NotBlank
    @Size(max = 128)
    @Schema(description = "Command 类型，例如 content.generateArticle", requiredMode = Schema.RequiredMode.REQUIRED)
    private String commandType;

    @Size(max = 64)
    @Schema(description = "历史来源标注；实际执行来源以服务端入口为准，不能取得定时任务等特权")
    private String commandSource;

    @Size(max = 128)
    @Schema(description = "幂等键")
    private String idempotencyKey;

    @Size(max = 32)
    @Schema(description = "风险等级，默认 normal")
    private String riskLevel;

    @Schema(description = "是否需要人工确认")
    private Boolean requiresConfirmation;

    @Schema(description = "请求 JSON 字符串，默认 {}")
    private String requestJson;

    @Schema(description = "运营上下文快照 ID，不传时按当前账号自动生成")
    private Long operatingBriefSnapshotId;

    @Schema(description = "策略快照 JSON 字符串，默认 {}")
    private String policySnapshotJson;

    @Schema(description = "扩展元数据 JSON 字符串，默认 {}")
    private String metaJson;
}
