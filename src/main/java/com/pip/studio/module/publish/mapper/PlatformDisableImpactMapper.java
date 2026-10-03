package com.pip.studio.module.publish.mapper;

import com.pip.studio.module.publish.model.dto.PlatformDisableImpactRowDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 平台停用影响的跨业务只读聚合查询。 */
@Mapper
public interface PlatformDisableImpactMapper {
    /** 按平台聚合账号、连接、待执行包和运行状态，不返回租户明细。 */
    PlatformDisableImpactRowDTO selectImpact(@Param("platformKey") String platformKey);
}
