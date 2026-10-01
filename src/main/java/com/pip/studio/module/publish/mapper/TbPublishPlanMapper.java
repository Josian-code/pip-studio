package com.pip.studio.module.publish.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.publish.entity.TbPublishPlan;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 批次创建键永久保留，冲突不覆盖已提交事实。 */
@Mapper
public interface TbPublishPlanMapper extends BaseMapper<TbPublishPlan> {
    /** 包含软删除行，避免相同请求重新获得创建资格。 */
    TbPublishPlan findRequest(@Param("workspaceId") Long workspaceId, @Param("requestId") String requestId);
    /** 最终确认锁定计划行，避免同一计划并发确认或状态回退。 */
    TbPublishPlan lockById(@Param("workspaceId") Long workspaceId, @Param("planId") Long planId);
    /** READ COMMITTED 事务中插入，冲突返回 0 后由服务重新读取原请求。 */
    int insertIfAbsent(@Param("row") TbPublishPlan row);
    /** 原计划未确认且 CAS 不变时递减有效目标数，不覆盖原请求摘要。 */
    int shrinkPreparing(@Param("workspaceId") Long workspaceId, @Param("planId") Long planId,
            @Param("expectedVersion") Long expectedVersion, @Param("operatorUserId") Long operatorUserId);
}
