package com.pip.studio.module.content.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 单图编辑的独立候选正文；仅采用回执允许从空写入一次。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_content_image_edit_candidate")
public class TbContentImageEditCandidate extends BaseEntity {
    @TableField("f_workspace_id") private Long workspaceId;
    @TableField("f_edit_input_id") private Long editInputId;
    @TableField("f_job_id") private Long jobId;
    @TableField("f_generated_asset_id") private Long generatedAssetId;
    @TableField("f_document_hash") private String documentHash;
    @TableField("f_document_json") private String documentJson;
    @TableField("f_adopted_body_id") private Long adoptedBodyId;
    @TableField("f_create_user_id") private Long createUserId;

    @Override public String toString() {
        return "TbContentImageEditCandidate[id=" + getId() + "]";
    }
}
