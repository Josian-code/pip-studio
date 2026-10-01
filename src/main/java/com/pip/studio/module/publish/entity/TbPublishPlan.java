package com.pip.studio.module.publish.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 一次明确的目标集合，单发也使用批次；不是 Job 或发送授权。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_publish_plan")
public class TbPublishPlan extends BaseEntity {
    @TableField("f_workspace_id") @Schema(description = "所属空间")
    private Long workspaceId;
    @TableField("f_request_id") @Schema(description = "空间内永久创建请求键")
    private String requestId;
    @TableField("f_request_hash") @Schema(description = "原冻结正文、目标与操作者的请求摘要")
    private String requestHash;
    @TableField("f_content_item_id") @Schema(description = "原中立作品")
    private Long contentItemId;
    @TableField("f_content_body_id") @Schema(description = "明确冻结正文，不随作品头推进")
    private Long contentBodyId;
    @TableField("f_body_hash") @Schema(description = "原冻结正文摘要")
    private String bodyHash;
    @TableField("f_distribution_identity") @Schema(description = "原作品分发身份，不以新批次生成新身份")
    private Long distributionIdentity;
    @TableField("f_target_count") @Schema(description = "当前有效目标数；移出的目标保留历史")
    private Integer targetCount;
    @TableField("f_status") @Schema(description = "批次聚合状态，不是平台公开状态")
    private String status;
    @TableField("f_create_user_id") @Schema(description = "原创建操作者")
    private Long createUserId;
    @TableField("f_update_user_id") @Schema(description = "最近更新操作者")
    private Long updateUserId;
}
