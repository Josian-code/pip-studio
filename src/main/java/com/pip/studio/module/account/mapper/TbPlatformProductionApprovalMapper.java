package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.account.entity.TbPlatformProductionApproval;
import org.apache.ibatis.annotations.Mapper;

/** 正式上线批准永久请求索引；仅追加，不覆盖历史批准。 */
@Mapper
public interface TbPlatformProductionApprovalMapper extends BaseMapper<TbPlatformProductionApproval> {}
