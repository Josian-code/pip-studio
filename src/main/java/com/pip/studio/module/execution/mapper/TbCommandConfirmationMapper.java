package com.pip.studio.module.execution.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.execution.entity.TbCommandConfirmation;
import org.apache.ibatis.annotations.Mapper;

/**
 * Command 确认表 Mapper。
 */
@Mapper
public interface TbCommandConfirmationMapper extends BaseMapper<TbCommandConfirmation> {
    /** 与原命令及权限变更同事务落确认决定，时间来自数据库 UTC 时钟。 */
    int finishPermissionConfirmation(@org.apache.ibatis.annotations.Param("workspaceId") Long workspaceId,
            @org.apache.ibatis.annotations.Param("commandId") Long commandId,
            @org.apache.ibatis.annotations.Param("operatorId") Long operatorId,
            @org.apache.ibatis.annotations.Param("confirmationType") String confirmationType,
            @org.apache.ibatis.annotations.Param("pendingStatus") String pendingStatus,
            @org.apache.ibatis.annotations.Param("decision") String decision,
            @org.apache.ibatis.annotations.Param("decisionJson") String decisionJson);
}
