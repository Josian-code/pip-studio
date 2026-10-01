package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.account.entity.TbPlatformValidationRun;
import org.apache.ibatis.annotations.Mapper;

/** 全局规则验证事实持久化；分页与单条读取使用 MyBatis-Plus 的物理查询。 */
@Mapper
public interface TbPlatformValidationRunMapper extends BaseMapper<TbPlatformValidationRun> {}
