package com.pip.studio.module.content.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 内容关系表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_content_relation")
@Schema(name = "TbContentRelation", description = "内容关系表")
public class TbContentRelation extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "源内容资产 ID")
    @TableField("f_source_content_item_id")
    private Long sourceContentItemId;

    @Schema(description = "目标内容资产 ID")
    @TableField("f_target_content_item_id")
    private Long targetContentItemId;

    @Schema(description = "关系类型")
    @TableField("f_relation_type")
    private String relationType;

    @Schema(description = "关系 JSON")
    @TableField("f_relation_json")
    private String relationJson;

    @Schema(description = "记录状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "扩展元数据 JSON")
    @TableField("f_meta_json")
    private String metaJson;

    @Schema(description = "创建用户 ID")
    @TableField("f_create_user_id")
    private Long createUserId;

    @Schema(description = "更新用户 ID")
    @TableField("f_update_user_id")
    private Long updateUserId;
}
