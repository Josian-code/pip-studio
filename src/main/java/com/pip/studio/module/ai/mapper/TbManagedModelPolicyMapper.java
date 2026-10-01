package com.pip.studio.module.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.ai.entity.TbManagedModelPolicy;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 托管模型策略持久化；业务默认归 AI Owner，不复用账号或系统通用配置表。 */
@Mapper
public interface TbManagedModelPolicyMapper extends BaseMapper<TbManagedModelPolicy> {
    /** 数据库事务锁串行化策略创建或同角色默认切换，不依赖单机状态。 */
    void lockControl(@Param("lockKey") String lockKey);
    /** 只修改控制字段，显式维护 CAS；不可变条件不出现在此 UPDATE。 */
    int updateControl(@Param("row") TbManagedModelPolicy row, @Param("expectedVersion") Long expectedVersion);
}
