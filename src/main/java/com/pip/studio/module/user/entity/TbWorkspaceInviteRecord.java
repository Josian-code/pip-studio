package com.pip.studio.module.user.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 工作空间邀请记录表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_workspace_invite_record")
@Schema(name = "TbWorkspaceInviteRecord", description = "工作空间邀请记录表")
public class TbWorkspaceInviteRecord extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "邀请人用户 ID")
    @TableField("f_inviter_user_id")
    private Long inviterUserId;

    @Schema(description = "被邀请用户 ID")
    @TableField("f_invitee_user_id")
    private Long inviteeUserId;

    @Schema(description = "被邀请人展示名")
    @TableField("f_invitee_name")
    private String inviteeName;

    @Schema(description = "邀请码")
    @TableField("f_invite_code")
    private String inviteCode;

    @Schema(description = "邀请链接")
    @TableField("f_invite_link")
    private String inviteLink;

    @Schema(description = "邀请状态")
    @TableField("f_status")
    private String status;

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
