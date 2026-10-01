package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.account.entity.TbPlatformConfigImport;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 持久化幂等占位与提交回执，同一事务成功或全部回滚。 */
@Mapper
public interface TbPlatformConfigImportMapper extends BaseMapper<TbPlatformConfigImport> {
    /** 原管理员与原键冲突时等待原事务；不删除或复用旧键。 */
    int reserve(@Param("row") TbPlatformConfigImport row);

    /** 完成仅限原占位且没有结果的行；不能覆盖已提交回执。 */
    int complete(@Param("id") Long id, @Param("actorId") Long actorId,
                 @Param("requestHash") String requestHash, @Param("resultJson") String resultJson);

    /** 永久范围查询，不以逻辑删除释放或隐藏已经使用的幂等键。 */
    TbPlatformConfigImport findRequest(@Param("actorId") Long actorId, @Param("requestId") String requestId);
}
