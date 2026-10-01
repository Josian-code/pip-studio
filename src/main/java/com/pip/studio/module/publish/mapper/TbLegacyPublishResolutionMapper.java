package com.pip.studio.module.publish.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.publish.entity.TbLegacyPublishResolution;
import com.pip.studio.module.publish.model.dto.LegacyPublishSourceDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 历史核对的显式空间查询；调用方取得分发身份锁后才锁原行。 */
@Mapper
public interface TbLegacyPublishResolutionMapper extends BaseMapper<TbLegacyPublishResolution> {
    LegacyPublishSourceDTO source(@Param("workspaceId") Long workspaceId,
            @Param("recordKind") String recordKind, @Param("recordId") Long recordId, @Param("lock") boolean lock);
    TbLegacyPublishResolution latest(@Param("workspaceId") Long workspaceId,
            @Param("recordKind") String recordKind, @Param("recordId") Long recordId);
    TbLegacyPublishResolution byCommand(@Param("workspaceId") Long workspaceId, @Param("commandId") Long commandId);
    boolean hasResolution(@Param("workspaceId") Long workspaceId,
            @Param("recordKind") String recordKind, @Param("recordId") Long recordId);
    boolean hasReportedEffect(@Param("workspaceId") Long workspaceId,
            @Param("contentItemId") Long contentItemId, @Param("platformKey") String platformKey);
}
