package com.pip.studio.module.agent.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.agent.entity.TbAgentSession;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * Agent 会话事实表 Mapper。
 */
@Mapper
public interface TbAgentSessionMapper extends BaseMapper<TbAgentSession> {
    /** PostgreSQL 事务锁，对齐同一空间与操作者的创建、清除及请求去重。 */
    void lockOwner(@Param("workspaceId") Long workspaceId, @Param("userId") Long userId);
}
