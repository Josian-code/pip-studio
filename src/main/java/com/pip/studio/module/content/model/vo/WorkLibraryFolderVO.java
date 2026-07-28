package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 作品库文件夹响应项。
 */
@Value
@Builder
@Schema(name = "WorkLibraryFolderVO", description = "作品库文件夹响应项")
public class WorkLibraryFolderVO {

    @Schema(description = "前端稳定文件夹标识")
    String id;

    @Schema(description = "文件夹名称")
    String name;

    @Schema(description = "父文件夹标识")
    String parentId;

    @Schema(description = "是否置顶")
    Boolean pinned;

    @Schema(description = "创建时间展示值")
    String createdAt;

    @Schema(description = "更新时间展示值")
    String updatedAt;
}
