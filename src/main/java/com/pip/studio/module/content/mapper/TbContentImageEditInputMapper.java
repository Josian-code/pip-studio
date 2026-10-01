package com.pip.studio.module.content.mapper;

import com.pip.studio.module.content.entity.TbContentImageEditInput;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 编辑输入由内容 Owner 只插入，不按最新工作稿重建历史快照。 */
@Mapper
public interface TbContentImageEditInputMapper {
    /** 当前连接的 Schema 必须同时具备编辑事实表和幂等唯一索引。 */
    Boolean schemaReady();

    /** 同键插入冲突时交由服务核对原请求摘要。 */
    int insertIfAbsent(@Param("row") TbContentImageEditInput row);

    /** 按原操作者及永久请求键读取原始冻结输入。 */
    TbContentImageEditInput findRequest(@Param("workspaceId") Long workspaceId,
            @Param("operatorId") Long operatorId, @Param("requestId") String requestId);

    /** 保留键包含逻辑删除墓碑，不允许清理记录后复活同一收费意图。 */
    TbContentImageEditInput findRetainedRequest(@Param("workspaceId") Long workspaceId,
            @Param("operatorId") Long operatorId, @Param("requestId") String requestId);

    /** 按精确空间和输入 ID 读取，不允许按最新作品版本替换。 */
    TbContentImageEditInput find(@Param("workspaceId") Long workspaceId, @Param("inputId") Long inputId);

    /** 在准备事务内一次性绑定真实 Command；重放须核对原值。 */
    int bindCommand(@Param("workspaceId") Long workspaceId, @Param("inputId") Long inputId,
            @Param("commandId") Long commandId);
}
