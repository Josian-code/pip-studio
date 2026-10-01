package com.pip.studio.module.content.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 单图编辑的原样冻结输入；只插入。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_content_image_edit_input")
public class TbContentImageEditInput extends BaseEntity {
    @TableField("f_workspace_id") private Long workspaceId;
    @TableField("f_create_user_id") private Long createUserId;
    @TableField("f_request_id") private String requestId;
    @TableField("f_request_hash") private String requestHash;
    @TableField("f_content_item_id") private Long contentItemId;
    @TableField("f_base_body_id") private Long baseBodyId;
    @TableField("f_base_item_version") private Long baseItemVersion;
    @TableField("f_base_body_version") private Long baseBodyVersion;
    @TableField("f_base_body_hash") private String baseBodyHash;
    @TableField("f_command_id") private Long commandId;
    @TableField("f_input_hash") private String inputHash;
    @TableField("f_input_json") private String inputJson;

    @Override public String toString() {
        return "TbContentImageEditInput[id=" + getId() + "]";
    }
}
