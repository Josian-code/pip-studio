package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.account.entity.TbPlatformRuleCanary;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 持久灰度受众与独立批准事实。 */
@Mapper
public interface TbPlatformRuleCanaryMapper extends BaseMapper<TbPlatformRuleCanary> {
    /** 按场景唯一当前灰度记录读取；任何调用方不得按最新版本猜测受众。 */
    TbPlatformRuleCanary activeForScene(@Param("sceneKey") String sceneKey);

    /** Worker 外部动作检查事务锁定明确受众，阻止撤销在检查提交之前生效。 */
    Long lockForEffect(@Param("sceneKey") String sceneKey, @Param("workspaceId") Long workspaceId,
            @Param("accountId") Long accountId);

    /** 规则正式生效后关闭对应灰度事实，保留历史记录。 */
    int markPromoted(@Param("id") Long id, @Param("sceneKey") String sceneKey,
            @Param("ruleBundleId") Long ruleBundleId, @Param("expectedVersion") Long expectedVersion,
            @Param("operatorId") Long operatorId);
}
