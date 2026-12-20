package com.pip.studio.module.agent.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.agent.entity.TbAgentTurn;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

/**
 * Agent 回合事实表 Mapper。
 */
@Mapper
public interface TbAgentTurnMapper extends BaseMapper<TbAgentTurn> {
    /** 空轮询不申请会话写锁。 */
    boolean hasWaitingTurn(@Param("workspaceId") Long workspaceId, @Param("userId") Long userId,
                           @Param("deviceId") String deviceId);

    /** 被清除的轮次仍占用请求键，查询不读取正文。 */
    boolean clearedRequest(@Param("workspaceId") Long workspaceId, @Param("userId") Long userId,
                           @Param("requestId") String requestId);

    /** 用户清除对话后，只确认同一设备已经持有的回执，禁止读取历史。 */
    boolean clearedReceipt(@Param("workspaceId") Long workspaceId, @Param("userId") Long userId,
                           @Param("deviceId") String deviceId, @Param("requestId") String requestId,
                           @Param("receiptHash") String receiptHash);

    /** 仅从指定成员和设备的待执行轮次领取一次。 */
    Long nextDeviceTurn(@Param("workspaceId") Long workspaceId, @Param("userId") Long userId,
                        @Param("deviceId") String deviceId);

    /** 本人指定绑定下全部活动请求。 */
    List<Long> deviceTurns(@Param("workspaceId") Long workspaceId, @Param("userId") Long userId,
                           @Param("deviceId") String deviceId);

    /** 超时或绑定撤销时回收对应任务，只返回标识。 */
    List<Long> expiredTurns(@Param("now") long now);

    /** 旧版被清空或不能核验归属的兼容轮次不可重新展示。 */
    List<TbAgentTurn> visibleTurns(@Param("workspaceId") Long workspaceId, @Param("userId") Long userId,
            @Param("sessionId") Long sessionId, @Param("beforeSeq") Long beforeSeq, @Param("limit") int limit);
}
