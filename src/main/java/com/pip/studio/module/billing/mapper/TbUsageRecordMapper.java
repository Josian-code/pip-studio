package com.pip.studio.module.billing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.billing.entity.TbUsageRecord;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用量记录表 Mapper。
 */
@Mapper
public interface TbUsageRecordMapper extends BaseMapper<TbUsageRecord> {
}
