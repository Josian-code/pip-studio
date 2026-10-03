package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.account.entity.TbPlatformDictionarySnapshot;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/** 平台动态字典快照持久化入口。 */
@Mapper
public interface TbPlatformDictionarySnapshotMapper extends BaseMapper<TbPlatformDictionarySnapshot> {
    /** 读取已过期或即将过期且近期未尝试刷新的最新快照。 */
    List<TbPlatformDictionarySnapshot> selectRefreshCandidates(
            @Param("before") LocalDateTime before,
            @Param("retryAfter") LocalDateTime retryAfter,
            @Param("limit") int limit);
}
