package com.pip.studio.module.content.mapper;

import com.pip.studio.module.content.entity.TbCreativeReplicaAnalysisCandidate;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 不可变 AI 分析候选，使用实际输入/Job 的唯一约束阻止重复效果。 */
@Mapper
public interface TbCreativeReplicaAnalysisCandidateMapper {
    /** 同一冻结输入及任务只保存一次。 */
    int insertIfAbsent(@Param("row") TbCreativeReplicaAnalysisCandidate row);

    /** 只按空间、输入、Job 与原操作者读取候选。 */
    TbCreativeReplicaAnalysisCandidate find(@Param("workspaceId") Long workspaceId,
            @Param("inputId") Long inputId, @Param("jobId") Long jobId, @Param("operatorId") Long operatorId);
}
