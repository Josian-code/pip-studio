package com.pip.studio.module.content.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 作品库文件夹实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_work_library_folder")
@Schema(name = "TbWorkLibraryFolder", description = "作品库文件夹表")
public class TbWorkLibraryFolder extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "前端稳定文件夹标识")
    @TableField("f_folder_key")
    private String folderKey;

    @Schema(description = "文件夹名称")
    @TableField("f_name")
    private String name;

    @Schema(description = "父文件夹标识")
    @TableField("f_parent_key")
    private String parentKey;

    @Schema(description = "是否置顶")
    @TableField("f_pinned")
    private Boolean pinned;

    @Schema(description = "排序值")
    @TableField("f_sort_order")
    private Integer sortOrder;

    @Schema(description = "创建用户 ID")
    @TableField("f_create_user_id")
    private Long createUserId;

    @Schema(description = "更新用户 ID")
    @TableField("f_update_user_id")
    private Long updateUserId;
}
