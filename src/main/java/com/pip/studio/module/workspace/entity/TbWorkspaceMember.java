package com.pip.studio.module.workspace.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 工作空间成员表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_workspace_member")
@Schema(name = "TbWorkspaceMember", description = "工作空间成员表")
public class TbWorkspaceMember extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "成员用户 ID")
    @TableField("f_user_id")
    private Long userId;

    @Schema(description = "成员角色")
    @TableField("f_role")
    private String role;

    @Schema(description = "成员状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "邀请人用户 ID")
    @TableField("f_invited_by_user_id")
    private Long invitedByUserId;

    @Schema(description = "加入时间")
    @TableField("f_joined_time")
    private LocalDateTime joinedTime;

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
