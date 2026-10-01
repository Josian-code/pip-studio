package com.pip.studio.module.billing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.billing.entity.TbUsageRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 用量记录表 Mapper。
 */
@Mapper
public interface TbUsageRecordMapper extends BaseMapper<TbUsageRecord> {
    /** 在钱包和预算锁之后回查并锁定最新步骤，不能复用加锁前的会话缓存。 */
    TbUsageRecord lockStep(@Param("workspaceId") Long workspaceId, @Param("stepId") Long stepId);

    /** 所属预算已上锁后，按 CAS 写步骤进度或真实回执，不改步骤身份。 */
    int updateStep(@Param("row") TbUsageRecord row, @Param("expectedVersion") Long expectedVersion);
}
