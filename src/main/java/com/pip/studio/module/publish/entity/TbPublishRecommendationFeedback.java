package com.pip.studio.module.publish.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 单个操作者对一份精确定稿的账号匹配意见，不是账号画像或平台资格。 */
@Data
@TableName("tb_publish_recommendation_feedback")
public class TbPublishRecommendationFeedback {
    @TableId("f_id")
    private Long id;
    @TableField("f_workspace_id")
    private Long workspaceId;
    @TableField("f_operator_user_id")
    private Long operatorUserId;
    @TableField("f_content_body_id")
    private Long contentBodyId;
    @TableField("f_platform_account_id")
    private Long platformAccountId;
    @TableField("f_reason")
    private String reason;
    @TableField("f_active")
    private Boolean active;
}
