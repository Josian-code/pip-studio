package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 内容资产草稿保存请求。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(name = "ContentItemSaveDraftForm", description = "内容资产草稿保存请求")
public class ContentItemSaveDraftForm extends ArticleEditorSaveForm {

    @Schema(description = "内容资产 ID，新建草稿为空，编辑已有草稿必填")
    private Long contentItemId;
}
