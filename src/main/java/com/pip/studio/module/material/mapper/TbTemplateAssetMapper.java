package com.pip.studio.module.material.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.material.entity.TbTemplateAsset;
import org.apache.ibatis.annotations.Mapper;

/**
 * 模板资产 Mapper，提供导入模板和组件包持久化访问能力。
 */
@Mapper
public interface TbTemplateAssetMapper extends BaseMapper<TbTemplateAsset> {
}
