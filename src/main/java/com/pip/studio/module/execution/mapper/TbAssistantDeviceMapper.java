package com.pip.studio.module.execution.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.execution.entity.TbAssistantDevice;
import org.apache.ibatis.annotations.Mapper;

/** 工作空间成员个人设备。 */
@Mapper
public interface TbAssistantDeviceMapper extends BaseMapper<TbAssistantDevice> {
    boolean installed();
}
