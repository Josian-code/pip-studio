package com.pip.studio.module.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.user.entity.TbUser;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户表 Mapper，提供用户数据访问能力。
 */
@Mapper
public interface TbUserMapper extends BaseMapper<TbUser> {
}
