package com.pip.studio.module.content.mapper;

import com.pip.studio.module.content.entity.TbContentEditCandidate;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 编辑候选与原任务一对一，采用时锁候选防止重复改稿。 */
@Mapper
public interface TbContentEditCandidateMapper {
    /** 同输入或 Job 重放不可插入第二份候选。 */
    int insertIfAbsent(@Param("row") TbContentEditCandidate row);

    /** Worker 只按原输入读取原候选。 */
    TbContentEditCandidate findInput(@Param("workspaceId") Long workspaceId, @Param("inputId") Long inputId);

    /** 审阅或采用精确候选；采用事务独占行锁。 */
    TbContentEditCandidate find(@Param("workspaceId") Long workspaceId,
            @Param("candidateId") Long candidateId, @Param("lock") boolean lock);

    /** 按当前成员批量核实历史卡片已采用的候选，仅返回标识。 */
    java.util.List<Long> adoptedIds(@Param("workspaceId") Long workspaceId, @Param("userId") Long userId,
                                    @Param("ids") java.util.List<Long> ids);

    /** 在同一采用事务中保存不可更换的采用结果。 */
    int markAdopted(@Param("workspaceId") Long workspaceId, @Param("candidateId") Long candidateId,
            @Param("bodyId") Long bodyId);
}
