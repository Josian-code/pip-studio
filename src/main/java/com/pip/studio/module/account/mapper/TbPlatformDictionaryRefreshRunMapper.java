package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.account.entity.TbPlatformDictionaryRefreshRun;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 平台动态字典刷新事实持久化入口。 */
@Mapper
public interface TbPlatformDictionaryRefreshRunMapper extends BaseMapper<TbPlatformDictionaryRefreshRun> {
    /** 按原请求键读取刷新事实，供幂等恢复。 */
    TbPlatformDictionaryRefreshRun findByRequestId(@Param("requestId") String requestId);
}
