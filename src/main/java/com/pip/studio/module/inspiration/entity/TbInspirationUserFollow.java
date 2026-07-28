package com.pip.studio.module.inspiration.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 用户对热榜平台、热榜渠道和订阅渠道的关注及阅读状态实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_inspiration_user_follow")
@Schema(name = "TbInspirationUserFollow", description = "用户灵感渠道关注表")
public class TbInspirationUserFollow extends BaseEntity {

    @TableField("f_workspace_id")
    private Long workspaceId;

    @TableField("f_user_id")
    private Long userId;

    @TableField("f_follow_scene")
    private String followScene;

    @TableField("f_target_type")
    private String targetType;

    @TableField("f_target_id")
    private Long targetId;

    @TableField("f_inspiration_type")
    private String inspirationType;

    @TableField("f_follow_status")
    private String followStatus;

    @TableField("f_activation_plan_id")
    private String activationPlanId;

    @TableField("f_followed_time")
    private LocalDateTime followedTime;

    @TableField("f_unfollowed_time")
    private LocalDateTime unfollowedTime;

    @TableField("f_pinned")
    private Boolean pinned;

    @TableField("f_sort_weight")
    private Integer sortWeight;

    @TableField("f_last_read_channel_item_id")
    private Long lastReadChannelItemId;

    @TableField("f_last_read_feed_time")
    private LocalDateTime lastReadFeedTime;

}
