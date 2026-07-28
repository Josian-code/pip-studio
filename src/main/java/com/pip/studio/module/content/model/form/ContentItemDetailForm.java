package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 内容资产详情查询。
 */
@Data
@Schema(name = "ContentItemDetailForm", description = "内容资产详情查询")
public class ContentItemDetailForm {

    @NotNull
    @Schema(description = "内容资产 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long contentItemId;
}
