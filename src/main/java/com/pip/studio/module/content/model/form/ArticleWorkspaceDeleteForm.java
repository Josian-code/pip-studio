package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 文章工作区删除动作请求。
 */
@Data
@Schema(name = "ArticleWorkspaceDeleteForm", description = "文章工作区删除动作请求")
public class ArticleWorkspaceDeleteForm {

    @Schema(description = "已确认 Command ID")
    private Long commandId;

    @Schema(description = "发布记录类型")
    private String kind;
}
