package com.pip.studio.module.publish.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.publish.entity.TbPublishPlanTarget;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 计划目标持久化，由计划服务校验平台唯一及空间归属。 */
@Mapper
public interface TbPublishPlanTargetMapper extends BaseMapper<TbPublishPlanTarget> {
    /** 按场景聚合当前未移出目标，不读取任何租户载荷或账号身份。 */
    com.pip.studio.module.publish.model.dto.PublishRuleImpactCountsDTO countRuleImpact(
            @Param("sceneKey") String sceneKey, @Param("ruleBundleId") Long ruleBundleId);

    /** 一个目标最多一行，优先读取已尝试的版本和对应最新回执，不装载无限历史。 */
    java.util.List<com.pip.studio.module.publish.model.dto.PublishTargetResultRowDTO> selectResultRows(
            @Param("workspaceId") Long workspaceId, @Param("planId") Long planId, @Param("limit") int limit);

    /** 最终确认锁定计划目标，避免重复取得占用和重复入队。 */
    TbPublishPlanTarget lockById(@Param("workspaceId") Long workspaceId, @Param("planId") Long planId,
            @Param("targetId") Long targetId);
    /** 仅允许在目标 CAS 未变化时绑定发布包，避免晚到准备结果覆盖新目标。 */
    int attachPackage(@Param("workspaceId") Long workspaceId, @Param("targetId") Long targetId,
            @Param("expectedVersion") Long expectedVersion, @Param("packageId") Long packageId,
            @Param("operatorUserId") Long operatorUserId);
    /** 绑定确认时取得的占用并推进目标 CAS。 */
    int attachClaim(@Param("workspaceId") Long workspaceId, @Param("planId") Long planId,
            @Param("targetId") Long targetId, @Param("expectedVersion") Long expectedVersion,
            @Param("claimId") Long claimId, @Param("operatorUserId") Long operatorUserId);
    /** 原目标无 Claim 且版本未变化时软移出；已准备包仍保留不可变历史。 */
    int excludeBeforeConfirmation(@Param("workspaceId") Long workspaceId, @Param("planId") Long planId,
            @Param("targetId") Long targetId, @Param("expectedVersion") Long expectedVersion,
            @Param("operatorUserId") Long operatorUserId);
    /** 发布包指向新版本时推进目标 CAS，使旧页面确认凭证失效。 */
    int touchPreparedPackage(@Param("workspaceId") Long workspaceId, @Param("planId") Long planId,
            @Param("targetId") Long targetId, @Param("packageId") Long packageId,
            @Param("expectedVersion") Long expectedVersion, @Param("operatorUserId") Long operatorUserId);
}
