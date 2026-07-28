package com.pip.studio.module.agent.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.agent.entity.TbAgentSession;
import org.apache.ibatis.annotations.Mapper;

/**
 * Agent 会话事实表 Mapper。
 */
@Mapper
public interface TbAgentSessionMapper extends BaseMapper<TbAgentSession> {
}
