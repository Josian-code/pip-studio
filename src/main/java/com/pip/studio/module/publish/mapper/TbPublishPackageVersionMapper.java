package com.pip.studio.module.publish.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.publish.entity.TbPublishPackageVersion;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 发布包版本只插入，版本序号由包头行锁定后分配。 */
@Mapper
public interface TbPublishPackageVersionMapper extends BaseMapper<TbPublishPackageVersion> {
    /** 按空间、目标和原请求键读取已提交的不可变包版本。 */
    TbPublishPackageVersion findRequest(@Param("workspaceId") Long workspaceId,
            @Param("planTargetId") Long planTargetId, @Param("requestId") String requestId);

    /** 锁定包头，避免并发请求分配相同业务版本。 */
    TbPublishPackageVersion lockLatest(@Param("workspaceId") Long workspaceId,
            @Param("publishPackageId") Long publishPackageId);
    /** 按目标锁定明确包版本，确认不能接受其他目标或已删除版本。 */
    TbPublishPackageVersion lockByTarget(@Param("workspaceId") Long workspaceId,
            @Param("planTargetId") Long planTargetId, @Param("packageVersionId") Long packageVersionId);
}
