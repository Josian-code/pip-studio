package com.pip.studio.module.material.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.material.entity.TbStyleLibrary;
import org.apache.ibatis.annotations.Mapper;

/**
 * 风格库表 Mapper，提供排版风格数据访问能力。
 */
@Mapper
public interface TbStyleLibraryMapper extends BaseMapper<TbStyleLibrary> {
}
