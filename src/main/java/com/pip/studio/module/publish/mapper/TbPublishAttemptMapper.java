package com.pip.studio.module.publish.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.publish.model.dto.PublishAttemptMonitorRowDTO;
import com.pip.studio.module.publish.model.dto.PublishAdapterAttemptMetricsDTO;
import com.pip.studio.module.publish.entity.TbPublishAttempt;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 发布尝试表 Mapper。
 */
@Mapper
public interface TbPublishAttemptMapper extends BaseMapper<TbPublishAttempt> {
    /** 按空间和筛选条件读取后台脱敏监控行；SQL 在数据库内完成分页。 */
    List<PublishAttemptMonitorRowDTO> selectMonitorPage(
            @Param("workspaceId") Long workspaceId,
            @Param("platformKey") String platformKey,
            @Param("sceneKey") String sceneKey,
            @Param("adapterKey") String adapterKey,
            @Param("status") String status,
            @Param("failureCategory") String failureCategory,
            @Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime,
            @Param("offset") int offset,
            @Param("limit") int limit);

    /** 统计后台脱敏监控行总数；不读取载荷正文。 */
    long countMonitor(
            @Param("workspaceId") Long workspaceId,
            @Param("platformKey") String platformKey,
            @Param("sceneKey") String sceneKey,
            @Param("adapterKey") String adapterKey,
            @Param("status") String status,
            @Param("failureCategory") String failureCategory,
            @Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime);

    /** 读取适配器最近窗口的脱敏指标；只统计已结束的 succeeded/failed/unknown Attempt。 */
    PublishAdapterAttemptMetricsDTO recentAdapterMetrics(
            @Param("adapterKey") String adapterKey,
            @Param("since") LocalDateTime since);

    /** 锁定明确 Attempt，人工核对不能操作其他空间或软删除历史。 */
    TbPublishAttempt lockById(@org.apache.ibatis.annotations.Param("workspaceId") Long workspaceId,
            @org.apache.ibatis.annotations.Param("attemptId") Long attemptId);
    /** 只列 Claim 当前仍为 unknown 的待办，历史 unknown Attempt 不等于当前仍待核对。 */
    java.util.List<TbPublishAttempt> listUnknown(@org.apache.ibatis.annotations.Param("workspaceId") Long workspaceId,
            @org.apache.ibatis.annotations.Param("afterId") Long afterId,
            @org.apache.ibatis.annotations.Param("limit") int limit);
    /** 包含所有状态和删除行；最多两行用于检测异常重复，不能把无 running 误判成未执行。 */
    java.util.List<TbPublishAttempt> lockByJob(@org.apache.ibatis.annotations.Param("workspaceId") Long workspaceId,
            @org.apache.ibatis.annotations.Param("jobId") Long jobId);
    /** 包含删除行的代次尝试检查；调用方已锁 Claim，不以软删除解除发送限制。 */
    boolean existsForClaim(@org.apache.ibatis.annotations.Param("workspaceId") Long workspaceId,
            @org.apache.ibatis.annotations.Param("claimId") Long claimId,
            @org.apache.ibatis.annotations.Param("claimVersion") Long claimVersion);

    /** 每次可能产生外部效果前，Worker 短事务记录刚通过的资格复核，未开始执行器不得补记。 */
    int markTestGrantEffectChecked(@org.apache.ibatis.annotations.Param("workspaceId") Long workspaceId,
            @org.apache.ibatis.annotations.Param("attemptId") Long attemptId,
            @org.apache.ibatis.annotations.Param("jobId") Long jobId,
            @org.apache.ibatis.annotations.Param("grantId") Long grantId);
}
