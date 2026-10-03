package com.pip.studio.module.publish.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.publish.entity.TbPublishAdapterRuntimeStatus;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 适配器运行心跳和状态持久化入口。 */
@Mapper
public interface TbPublishAdapterRuntimeStatusMapper extends BaseMapper<TbPublishAdapterRuntimeStatus> {
    int upsertHeartbeat(@Param("row") TbPublishAdapterRuntimeStatus row);
}
