package com.pip.studio.module.ai.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 文本模型连通性测试请求。
 */
@Data
@Schema(name = "ModelConnectionTestForm", description = "文本模型连通性测试请求")
public class ModelConnectionTestForm {
    private Long workspaceId;

    @Schema(description = "模型类型")
    private String type;

    @Schema(description = "模型配置 ID")
    private String profileId;

    @Schema(description = "模型角色")
    private String role;

    @Schema(description = "本次测试使用的模型配置")
    private ModelProfileTestForm profile;
}
