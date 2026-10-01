package com.pip.studio.module.content.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.content.entity.TbContentBody;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 内容正文表 Mapper。
 */
@Mapper
public interface TbContentBodyMapper extends BaseMapper<TbContentBody> {
    /** 迁移时锁定精确旧正文，避免旧编辑在核验后修改同一行。 */
    TbContentBody lockLegacyBody(@Param("workspaceId") Long workspaceId, @Param("contentItemId") Long contentItemId,
                                @Param("bodyId") Long bodyId);

    /** 新工作行/未来候选行只插入，版本号由作品头分配。 */
    int insertRevision(@Param("row") TbContentBody row);

    /** 仅允许工作副本 CAS 替换，不改业务版本号或来源身份。 */
    int updateWorkingRevision(@Param("row") TbContentBody row, @Param("expectedVersion") Long expectedVersion,
                              @Param("workingStatus") String workingStatus);

    /** 将精确工作稿冻结，不改原载荷和摘要；后续不能再次写入。 */
    int freezeRevision(@Param("workspaceId") Long workspaceId, @Param("contentItemId") Long contentItemId,
                       @Param("contentBodyId") Long contentBodyId, @Param("expectedVersion") Long expectedVersion,
                       @Param("itemVersion") Long itemVersion, @Param("bodyHash") String bodyHash,
                       @Param("operatorUserId") Long operatorUserId, @Param("workingStatus") String workingStatus,
                       @Param("frozenStatus") String frozenStatus);

    /** 采用候选时保留旧工作稿载荷，退为只读历史，不冒充可发布冻结稿。 */
    int retireWorkingRevision(@Param("row") TbContentBody row, @Param("workingStatus") String workingStatus,
                              @Param("supersededStatus") String supersededStatus);
}
