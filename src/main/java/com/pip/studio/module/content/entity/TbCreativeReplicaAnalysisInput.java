package com.pip.studio.module.content.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 只插入的收费分析输入；原文和提示词只能由 content Owner 受控读取。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_creative_replica_analysis_input")
public class TbCreativeReplicaAnalysisInput extends BaseEntity {
    @TableField("f_workspace_id") private Long workspaceId;
    @TableField("f_create_user_id") private Long createUserId;
    @TableField("f_request_id") private String requestId;
    @TableField("f_request_hash") private String requestHash;
    @TableField("f_brief_id") private Long briefId;
    @TableField("f_brief_head_version") private Long briefHeadVersion;
    @TableField("f_source_snapshot_id") private Long sourceSnapshotId;
    @TableField("f_source_snapshot_hash") private String sourceSnapshotHash;
    @TableField("f_context_hash") private String contextHash;
    @TableField("f_text_input_hash") private String textInputHash;
    @TableField("f_input_hash") private String inputHash;
    @TableField("f_input_json") private String inputJson;

    @Override public String toString() {
        return "TbCreativeReplicaAnalysisInput[id=" + getId() + "]";
    }
}
