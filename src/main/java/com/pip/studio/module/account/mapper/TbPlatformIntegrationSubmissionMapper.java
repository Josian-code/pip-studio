package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.account.entity.TbPlatformIntegrationSubmission;
import org.apache.ibatis.annotations.Mapper;

/** 联调材料追加式持久化；分页使用数据库物理分页。 */
@Mapper
public interface TbPlatformIntegrationSubmissionMapper extends BaseMapper<TbPlatformIntegrationSubmission> {}
