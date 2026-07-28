package com.pip.studio.module.inspiration.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.inspiration.entity.TbInspirationUserFollow;
import com.pip.studio.module.inspiration.model.dto.InspirationActivationPlanRow;
import com.pip.studio.module.inspiration.model.dto.InspirationUnreadCountRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 用户灵感关注 Mapper。
 */
@Mapper
public interface TbInspirationUserFollowMapper extends BaseMapper<TbInspirationUserFollow> {

    /**
     * 对关注目标加事务级数据库锁，避免多实例重复创建同一关注关系。
     *
     * @param lockKey 关注目标锁 key
     * @return 固定值
     */
    Integer lockFollowTarget(@Param("lockKey") String lockKey);

    /**
     * 查询系统订阅频道当前 active Workspace 数量。
     *
     * @param channelId 渠道 ID
     * @return 去重后的 Workspace 数量
     */
    Long countActiveSubscriptionWorkspaces(@Param("channelId") Long channelId);

    /**
     * 查询当前用户一个首次激活计划中的订阅及最新采集状态。
     *
     * @param workspaceId Workspace ID
     * @param userId 用户 ID
     * @param activationPlanId 激活计划 ID
     * @return 激活计划行
     */
    List<InspirationActivationPlanRow> listActivationPlanRows(
            @Param("workspaceId") Long workspaceId,
            @Param("userId") Long userId,
            @Param("activationPlanId") String activationPlanId
    );

    /**
     * 批量查询当前用户各订阅频道未读数量。
     *
     * @param workspaceId Workspace ID
     * @param userId 用户 ID
     * @return 频道未读数量
     */
    List<InspirationUnreadCountRow> listUnreadCounts(
            @Param("workspaceId") Long workspaceId,
            @Param("userId") Long userId
    );
}
