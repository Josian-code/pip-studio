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

    @Schema(description = "当前 Workspace ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "当前用户 ID")
    @TableField("f_user_id")
    private Long userId;

    @Schema(description = "关注场景：hotlist、subscription")
    @TableField("f_follow_scene")
    private String followScene;

    @Schema(description = "关注目标类型：platform、channel")
    @TableField("f_target_type")
    private String targetType;

    @Schema(description = "平台或渠道 ID")
    @TableField("f_target_id")
    private Long targetId;

    @Schema(description = "用户菜单分类：hotlist、article、social、image、video、audio")
    @TableField("f_inspiration_type")
    private String inspirationType;

    @TableField("f_custom_title")
    private String customTitle;

    @TableField("f_category")
    private String category;

    @TableField("f_is_private")
    private Boolean isPrivate;

    @TableField("f_hide_from_timeline")
    private Boolean hideFromTimeline;

    @Schema(description = "关注状态：active、inactive")
    @TableField("f_follow_status")
    private String followStatus;

    @Schema(description = "首次订阅激活计划 ID；非批量激活为 none")
    @TableField("f_activation_plan_id")
    private String activationPlanId;

    @Schema(description = "本次关注或重新关注时间")
    @TableField("f_followed_time")
    private LocalDateTime followedTime;

    @Schema(description = "最近一次取消关注时间，active 时为空")
    @TableField("f_unfollowed_time")
    private LocalDateTime unfollowedTime;

    @Schema(description = "是否置顶")
    @TableField("f_pinned")
    private Boolean pinned;

    @Schema(description = "用户手工排序权重")
    @TableField("f_sort_weight")
    private Integer sortWeight;

    @Schema(description = "订阅频道最近已读渠道条目 ID")
    @TableField("f_last_read_channel_item_id")
    private Long lastReadChannelItemId;

    @Schema(description = "订阅频道最近已读稳定 feed_time")
    @TableField("f_last_read_feed_time")
    private LocalDateTime lastReadFeedTime;

}
