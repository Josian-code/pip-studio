package com.pip.studio.module.execution.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * Command 请求表 Mapper。
 */
@Mapper
public interface TbCommandRequestMapper extends BaseMapper<TbCommandRequest> {
    /** 参数 Owner 失败收尾锁；只读取原空间中明确的 account.parameters.save 命令。 */
    TbCommandRequest lockAccountParametersCommand(@Param("workspaceId") Long workspaceId,
            @Param("commandId") Long commandId);

    /** 锁定指定贴图同步命令，限制命令类型后再核对操作者、账号和冻结输入。 */
    TbCommandRequest lockLegacyStickerCommand(@Param("workspaceId") Long workspaceId,
            @Param("commandId") Long commandId, @Param("commandType") String commandType);

    /** 按原操作者读取旧创作 Command 的最小状态，包括历史软删除行。 */
    TbCommandRequest findLegacyCreationCommand(@Param("workspaceId") Long workspaceId,
            @Param("operatorId") Long operatorId, @Param("commandId") Long commandId);

    /** 有界查找目标 Job 均已终结、Command 尚未收敛的发布计划；只返回定位字段。 */
    java.util.List<TbCommandRequest> listUnsettledPublishCommands(
            @org.apache.ibatis.annotations.Param("commandType") String commandType,
            @org.apache.ibatis.annotations.Param("jobType") String jobType,
            @org.apache.ibatis.annotations.Param("afterId") Long afterId,
            @org.apache.ibatis.annotations.Param("limit") int limit);

    /** 发布 Owner 收尾锁，只读取指定空间中的发布计划命令，不复用全局权限命令查询。 */
    TbCommandRequest lockPublishPlanCommand(
            @org.apache.ibatis.annotations.Param("workspaceId") Long workspaceId,
            @org.apache.ibatis.annotations.Param("commandId") Long commandId,
            @org.apache.ibatis.annotations.Param("commandType") String commandType);

    /** 全局授权命令永久预占，任何唯一冲突都不覆盖已有行。 */
    int reservePermissionCommand(@org.apache.ibatis.annotations.Param("row") TbCommandRequest row);

    /** 原操作者的精确命令查询，包含删除行以保护永久幂等键。 */
    TbCommandRequest findPermissionCommand(
            @org.apache.ibatis.annotations.Param("workspaceId") Long workspaceId,
            @org.apache.ibatis.annotations.Param("operatorId") Long operatorId,
            @org.apache.ibatis.annotations.Param("commandType") String commandType,
            @org.apache.ibatis.annotations.Param("commandId") Long commandId,
            @org.apache.ibatis.annotations.Param("requestKey") String requestKey,
            @org.apache.ibatis.annotations.Param("lock") boolean lock);

    /** 在原命令锁内完成或取消；确认期限使用数据库 UTC 时钟，不能因排队等待延长。 */
    int finishPermissionCommand(@org.apache.ibatis.annotations.Param("row") TbCommandRequest row,
            @org.apache.ibatis.annotations.Param("pendingStatus") String pendingStatus,
            @org.apache.ibatis.annotations.Param("nextStatus") String nextStatus,
            @org.apache.ibatis.annotations.Param("confirmed") boolean confirmed,
            @org.apache.ibatis.annotations.Param("resultJson") String resultJson,
            @org.apache.ibatis.annotations.Param("expiryMinutes") int expiryMinutes);
}
