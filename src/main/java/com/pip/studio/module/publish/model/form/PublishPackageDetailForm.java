package com.pip.studio.module.publish.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 发布包详情查询。
 */
@Data
@Schema(name = "PublishPackageDetailForm", description = "发布包详情查询")
public class PublishPackageDetailForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @NotNull
    @Schema(description = "发布包 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long publishPackageId;
}
