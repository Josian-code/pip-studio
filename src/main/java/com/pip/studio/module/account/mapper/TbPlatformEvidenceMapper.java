package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.account.entity.TbPlatformEvidence;
import org.apache.ibatis.annotations.Mapper;

/** 资料证据持久化入口，规则治理只通过公开服务读取。 */
@Mapper
public interface TbPlatformEvidenceMapper extends BaseMapper<TbPlatformEvidence> {
}
