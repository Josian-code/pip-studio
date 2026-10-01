package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.account.entity.TbPlatformRuleTestGrant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 受限联调资格持久化；唯一请求键和未撤销目标由数据库约束。 */
@Mapper
public interface TbPlatformRuleTestGrantMapper extends BaseMapper<TbPlatformRuleTestGrant> {
    /** 外部副作用资格复核短事务内锁住明确资格；撤销须等该检查落库。 */
    Long lockForEffect(@Param("workspaceId") Long workspaceId, @Param("grantId") Long grantId);

    /** 只在原资格版本和状态未变化时撤销，保留历史和原请求键。 */
    int revoke(@Param("workspaceId") Long workspaceId, @Param("grantId") Long grantId,
            @Param("expectedVersion") Long expectedVersion, @Param("operatorId") Long operatorId,
            @Param("issuedStatus") String issuedStatus, @Param("revokedStatus") String revokedStatus);
}
