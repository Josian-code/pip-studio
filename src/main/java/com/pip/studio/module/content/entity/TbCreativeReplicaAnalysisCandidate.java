package com.pip.studio.module.content.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 一次已确认分析的待审阅结果；只插入，不替代 Brief 上的用户采用事实。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_creative_replica_analysis_candidate")
public class TbCreativeReplicaAnalysisCandidate extends BaseEntity {
    @TableField("f_workspace_id") private Long workspaceId;
    @TableField("f_analysis_input_id") private Long analysisInputId;
    @TableField("f_job_id") private Long jobId;
    @TableField("f_candidate_json") private String candidateJson;
    @TableField("f_create_user_id") private Long createUserId;

    @Override public String toString() {
        return "TbCreativeReplicaAnalysisCandidate[id=" + getId() + "]";
    }
}
