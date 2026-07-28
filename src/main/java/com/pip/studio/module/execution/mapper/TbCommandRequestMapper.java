package com.pip.studio.module.execution.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import org.apache.ibatis.annotations.Mapper;

/**
 * Command 请求表 Mapper。
 */
@Mapper
public interface TbCommandRequestMapper extends BaseMapper<TbCommandRequest> {
}
