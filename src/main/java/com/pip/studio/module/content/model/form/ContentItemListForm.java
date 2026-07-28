package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 内容资产列表查询。
 */
@Data
@Schema(name = "ContentItemListForm", description = "内容资产列表查询")
public class ContentItemListForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @Schema(description = "内容类型")
    private String contentType;

    @Schema(description = "内容状态")
    private String status;

    @Schema(description = "最大返回数量")
    private Integer limit;
}
