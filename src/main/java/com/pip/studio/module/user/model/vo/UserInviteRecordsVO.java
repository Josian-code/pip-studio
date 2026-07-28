package com.pip.studio.module.user.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 我的邀请记录列表响应。
 */
@Value
@Builder
@Schema(name = "UserInviteRecordsVO", description = "我的邀请记录列表响应")
public class UserInviteRecordsVO {

    @Schema(description = "邀请链接")
    String inviteLink;

    @Schema(description = "邀请记录列表")
    List<UserInviteRecordVO> records;
}
