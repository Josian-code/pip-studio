package com.pip.studio.module.execution.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.execution.entity.TbJobEvent;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;

/**
 * Job 执行事件表 Mapper。
 */
@Mapper
public interface TbJobEventMapper extends BaseMapper<TbJobEvent> {

    /**
     * 批量写入 Job 初始事件。
     */
    int insertBatch(@Param("events") Collection<TbJobEvent> events);
}
