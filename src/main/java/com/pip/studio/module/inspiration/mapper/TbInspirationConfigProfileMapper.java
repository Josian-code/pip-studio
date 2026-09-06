package com.pip.studio.module.inspiration.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.inspiration.entity.TbInspirationConfigProfile;
import org.apache.ibatis.annotations.Mapper;

/**
 * 灵感管理基础配置版本 Mapper。
 */
@Mapper
public interface TbInspirationConfigProfileMapper extends BaseMapper<TbInspirationConfigProfile> {
    /** 串行化同类型全局策略保存，包括尚无配置行的首次保存。 */
    void lockGlobalPolicy(@org.apache.ibatis.annotations.Param("configType") String configType);
}
