package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 作品库文件夹保存请求项。
 */
@Data
@Schema(name = "WorkLibraryFolderForm", description = "作品库文件夹保存请求项")
public class WorkLibraryFolderForm {

    @Schema(description = "前端稳定文件夹标识，必填")
    private String id;

    @Schema(description = "文件夹名称，必填")
    private String name;

    @Schema(description = "父文件夹标识，可为空")
    private String parentId;

    @Schema(description = "是否置顶")
    private Boolean pinned;

    @Schema(description = "创建时间展示值")
    private String createdAt;

    @Schema(description = "更新时间展示值")
    private String updatedAt;
}
