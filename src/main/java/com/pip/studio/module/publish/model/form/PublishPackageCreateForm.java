package com.pip.studio.module.publish.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 创建发布包请求。
 */
@Data
@Schema(name = "PublishPackageCreateForm", description = "创建发布包请求")
public class PublishPackageCreateForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @Schema(description = "内容资产 ID")
    private Long contentItemId;

    @Schema(description = "平台账号 ID")
    private Long platformAccountId;

    @Schema(description = "Command ID")
    private Long commandId;

    @Schema(description = "Job ID")
    private Long jobId;

    @NotBlank
    @Schema(description = "发布包类型", requiredMode = Schema.RequiredMode.REQUIRED)
    private String packageType;

    @NotBlank
    @Schema(description = "平台标识", requiredMode = Schema.RequiredMode.REQUIRED)
    private String platformKey;

    @NotBlank
    @Schema(description = "内容类型", requiredMode = Schema.RequiredMode.REQUIRED)
    private String contentType;

    @Schema(description = "发布包标题")
    private String title;

    @Schema(description = "幂等键")
    private String idempotencyKey;

    @Schema(description = "发布包 Payload JSON")
    private String packageJson;

    @Schema(description = "策略快照 JSON")
    private String policySnapshotJson;

    @Schema(description = "扩展元数据 JSON")
    private String metaJson;
}
