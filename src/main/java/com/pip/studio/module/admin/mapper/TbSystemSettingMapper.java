package com.pip.studio.module.admin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.admin.entity.TbSystemSetting;
import org.apache.ibatis.annotations.Mapper;

/**
 * 系统配置表 Mapper，提供配置读取和写入能力。
 */
@Mapper
public interface TbSystemSettingMapper extends BaseMapper<TbSystemSetting> {
}
