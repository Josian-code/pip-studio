package com.pip.studio.module.material.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.material.entity.TbPersonaPreset;
import org.apache.ibatis.annotations.Mapper;

/**
 * 写作人格预设表 Mapper，提供写作人格预设数据访问能力。
 */
@Mapper
public interface TbPersonaPresetMapper extends BaseMapper<TbPersonaPreset> {
}
