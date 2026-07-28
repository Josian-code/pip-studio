package com.pip.studio.module.content.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 作品库作品视图状态实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_work_library_item_state")
@Schema(name = "TbWorkLibraryItemState", description = "作品库作品视图状态表")
public class TbWorkLibraryItemState extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "作品稳定标识")
    @TableField("f_work_key")
    private String workKey;

    @Schema(description = "所在文件夹标识")
    @TableField("f_folder_key")
    private String folderKey;

    @Schema(description = "是否收藏")
    @TableField("f_favorite")
    private Boolean favorite;

    @Schema(description = "自定义排序值")
    @TableField("f_sort_order")
    private Integer sortOrder;

    @Schema(description = "是否归档")
    @TableField("f_archived")
    private Boolean archived;

    @Schema(description = "创建用户 ID")
    @TableField("f_create_user_id")
    private Long createUserId;

    @Schema(description = "更新用户 ID")
    @TableField("f_update_user_id")
    private Long updateUserId;
}
