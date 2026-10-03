package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.account.entity.TbPlatformApplication;
import org.apache.ibatis.annotations.Mapper;

/** 平台接入应用持久化入口。 */
@Mapper
public interface TbPlatformApplicationMapper extends BaseMapper<TbPlatformApplication> {
}
