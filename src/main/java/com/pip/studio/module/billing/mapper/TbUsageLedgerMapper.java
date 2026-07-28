package com.pip.studio.module.billing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.billing.entity.TbUsageLedger;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用量账本表 Mapper。
 */
@Mapper
public interface TbUsageLedgerMapper extends BaseMapper<TbUsageLedger> {
}
