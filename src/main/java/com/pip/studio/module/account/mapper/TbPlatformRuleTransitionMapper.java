package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.account.entity.TbPlatformRuleTransition;
import org.apache.ibatis.annotations.Mapper;

/** 永久请求键与规则审核转移的追加式索引。 */
@Mapper
public interface TbPlatformRuleTransitionMapper extends BaseMapper<TbPlatformRuleTransition> {}
