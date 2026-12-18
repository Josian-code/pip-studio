package com.pip.studio.module.execution.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.model.dto.CreativeGenerationRecordRefDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * Job 执行事实 Mapper，提供执行状态数据访问能力。
 */
@Mapper
public interface TbJobMapper extends BaseMapper<TbJob> {
    /** 按每份作品最近一次生成任务分页，包含失败/取消任务，不包含只准备了报价的命令。 */
    List<CreativeGenerationRecordRefDTO> listCreativeGenerationRecords(
            @Param("workspaceId") Long workspaceId, @Param("operatorId") Long operatorId,
            @Param("jobTypes") List<String> jobTypes,
            @Param("beforeCreatedAt") LocalDateTime beforeCreatedAt,
            @Param("beforeRecordId") Long beforeRecordId, @Param("limit") int limit);
    /** 只查执行模块自有的任务/命令引用，供内容删除前阻止活动生成、编辑和来源读取。 */
    boolean hasActiveCreativeRecordJobs(@Param("workspaceId") Long workspaceId, @Param("briefId") Long briefId,
            @Param("contentItemId") Long contentItemId);

    /** 按原操作者读取单个旧图文创作 Job 的最小状态，包括历史软删除行。 */
    TbJob findLegacyCreationJob(@Param("workspaceId") Long workspaceId,
            @Param("operatorId") Long operatorId, @Param("jobId") Long jobId);
    /** 有界读取原 Command 的旧图文生成 Job，按新到旧排序。 */
    List<TbJob> listLegacyCreationJobs(@Param("workspaceId") Long workspaceId,
            @Param("operatorId") Long operatorId, @Param("commandId") Long commandId,
            @Param("limit") int limit);

    /** 在 Owner 短事务内锁定明确空间中的任务，随后校验本次执行令牌。 */
    TbJob lockExecutionJob(@Param("workspaceId") Long workspaceId, @Param("jobId") Long jobId);
    /** 明确空间内分页盘点旧发布任务，包含软删除，不能用删除抹掉已执行线索。 */
    List<TbJob> listLegacyPublishJobs(@Param("workspaceId") Long workspaceId,
            @Param("afterId") Long afterId, @Param("limit") int limit);
    /** 历史原任务只读定位，包含软删除；返回值仅供 Owner 生成脱敏 DTO。 */
    TbJob findLegacyPublishJob(@Param("workspaceId") Long workspaceId, @Param("jobId") Long jobId);

    /**
     * 批量插入排队 Job，幂等冲突由数据库唯一约束忽略。
     */
    int insertBatchIgnoreDuplicate(@Param("jobs") Collection<TbJob> jobs);

    /**
     * 对热点渠道 Job 创建加事务级锁，避免多实例同时穿透活跃任务检查。
     *
     * @param lockKey 渠道 Job 锁 key
     * @return 固定值
     */
    Integer lockHotspotChannelJob(@Param("lockKey") String lockKey);

    /**
     * 批量查询排队或执行中的热点采集渠道，避免调度扫描对每个渠道执行一次 count 查询。
     *
     * @param channelKeys 候选渠道 key
     * @return 已有活跃热点采集 Job 的渠道 key
     */
    List<String> selectActiveHotspotChannelKeys(@Param("channelKeys") Collection<String> channelKeys);

    /**
     * 查询一个渠道最新的排队或执行中热点采集 Job。
     *
     * @param channelKey 渠道 key
     * @return 活跃 Job，不存在时返回 null
     */
    TbJob selectActiveHotspotChannelJob(@Param("channelKey") String channelKey);

    /**
     * 统计整个集群当前排队或执行中的热点刷新 Job 数量。
     *
     * @return 活跃热点刷新 Job 数量
     */
    Long countActiveHotspotJobs();

    /**
     * 取消指定热点渠道尚未执行的 Job。Redis 残留唤醒消息会因状态非 queued 自动失效。
     *
     * @param channelKey 渠道 key
     * @param finishedAt UTC 完成时间
     * @param message    取消原因
     * @return 更新数量
     */
    int cancelQueuedHotspotChannelJobs(
            @Param("channelKey") String channelKey,
            @Param("finishedAt") String finishedAt,
            @Param("message") String message
    );

    /**
     * 仅允许当前 Worker 持有的同一执行令牌把热点 Job 收敛到终态。
     */
    int finishRunningHotspotJob(
            @Param("jobId") Long jobId,
            @Param("workerId") String workerId,
            @Param("executionToken") String executionToken,
            @Param("status") String status,
            @Param("outputJson") String outputJson,
            @Param("message") String message,
            @Param("finishedAt") String finishedAt
    );
}
