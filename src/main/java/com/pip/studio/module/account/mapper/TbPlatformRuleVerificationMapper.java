package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.account.entity.TbPlatformRuleVerification;
import org.apache.ibatis.annotations.Mapper;

/** 原规则证据正式核对决议的追加式持久化入口。 */
@Mapper
public interface TbPlatformRuleVerificationMapper extends BaseMapper<TbPlatformRuleVerification> {}
