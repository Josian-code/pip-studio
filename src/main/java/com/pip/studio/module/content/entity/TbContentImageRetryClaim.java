package com.pip.studio.module.content.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 一次终态图片任务只能有一个下一步补生成意图；历史行不随任务结果删除。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_content_image_retry_claim")
public class TbContentImageRetryClaim extends BaseEntity {
    @TableField("f_workspace_id")
    private Long workspaceId;
    @TableField("f_parent_command_id")
    private Long parentCommandId;
    @TableField("f_child_command_id")
    private Long childCommandId;
    @TableField("f_original_step_key")
    private String originalStepKey;
    @TableField("f_status")
    private String status;
    @TableField("f_create_user_id")
    private Long createUserId;
    @TableField("f_update_user_id")
    private Long updateUserId;
}
