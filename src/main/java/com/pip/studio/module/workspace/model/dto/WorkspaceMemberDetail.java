package com.pip.studio.module.workspace.model.dto;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 工作空间成员详情。
 */
@Value
@Builder
public class WorkspaceMemberDetail {

    Long memberId;

    Long workspaceId;

    Long userId;

    String userName;

    String role;

    String status;

    LocalDateTime joinedTime;

    LocalDateTime createTime;

    LocalDateTime updateTime;
}
