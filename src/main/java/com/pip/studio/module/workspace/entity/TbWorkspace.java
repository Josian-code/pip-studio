package com.pip.studio.module.workspace.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 工作空间表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_workspace")
@Schema(name = "TbWorkspace", description = "工作空间表")
public class TbWorkspace extends BaseEntity {

    @Schema(description = "工作空间名称")
    @TableField("f_name")
    private String name;

    @Schema(description = "工作空间所有者用户 ID")
    @TableField("f_owner_user_id")
    private Long ownerUserId;

    @Schema(description = "默认时区")
    @TableField("f_default_timezone")
    private String defaultTimezone;

    @Schema(description = "工作空间状态")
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
