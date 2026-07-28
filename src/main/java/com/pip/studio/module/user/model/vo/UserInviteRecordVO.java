package com.pip.studio.module.user.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 我的邀请记录响应。
 */
@Value
@Builder
@Schema(name = "UserInviteRecordVO", description = "我的邀请记录响应")
public class UserInviteRecordVO {

    @Schema(description = "邀请记录 ID")
    Long id;

    @Schema(description = "工作空间 ID")
    Long workspaceId;

    @Schema(description = "被邀请用户 ID")
    Long inviteeUserId;

    @Schema(description = "被邀请人展示名")
    String inviteeName;

    @Schema(description = "邀请状态")
    String status;

    @Schema(description = "加入时间")
    String joinedAt;

    @Schema(description = "创建时间")
    String createdAt;
}
