package com.pip.studio.module.tool.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.tool.entity.TbToolExecution;
import org.apache.ibatis.annotations.Mapper;

/**
 * 工具执行事实表 Mapper。
 */
@Mapper
public interface TbToolExecutionMapper extends BaseMapper<TbToolExecution> {
}
