package com.pip.studio.module.publish.mapper;

import com.pip.studio.module.publish.model.dto.PublishProviderQueryRequestDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 已受理投稿只读查询的数据库资格与多实例限频。 */
@Mapper
public interface TbPublishProviderQueryMapper {
    /** 仅返回当前 Claim 对应、回执与 Attempt 均一致的已受理投稿。 */
    PublishProviderQueryRequestDTO accepted(@Param("workspaceId") Long workspaceId,
            @Param("attemptId") Long attemptId);

    /** 原子占用一次查询配额；未到时间、过期或并发输家返回零。 */
    int reserve(@Param("workspaceId") Long workspaceId, @Param("attemptId") Long attemptId);
}
