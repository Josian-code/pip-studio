package com.pip.studio.module.publish.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PublishPlanStatusEnum;
import com.pip.studio.common.enums.PublishTargetClaimStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.publish.entity.TbPublishPlan;
import com.pip.studio.module.publish.entity.TbPublishPlanTarget;
import com.pip.studio.module.publish.entity.TbPublishTargetClaim;
import com.pip.studio.module.publish.mapper.TbPublishPlanMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanTargetMapper;
import com.pip.studio.module.publish.mapper.TbPublishTargetClaimMapper;
import com.pip.studio.module.publish.model.dto.PublishTargetResultRowDTO;
import com.pip.studio.module.publish.model.dto.PublishPlanExecutionSummaryDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.EnumMap;

/**
 * 发布计划聚合状态 Owner。计划状态只根据目标级 Claim 事实计算，不替代平台公开状态。
 */
@Service
@RequiredArgsConstructor
public class PublishPlanStatusService {
    private final TbPublishPlanMapper planMapper;
    private final TbPublishPlanTargetMapper targetMapper;
    private final TbPublishTargetClaimMapper claimMapper;

    /**
     * 在目标事实写入后刷新批次聚合状态，并返回目标计数供 execution 收敛整批 Command。
     * 调用方可提供同一短事务；只接受原计划操作者，不以当前成员权限阻断已发生事实的收尾。
     *
     * @param workspaceId 原计划空间
     * @param planId 已确认的计划
     * @param operatorUserId 原确认操作者
     * @return 锁内计算的计划状态与目标计数；未知结果不会被计入成功
     */
    @Transactional(rollbackFor = Exception.class)
    public PublishPlanExecutionSummaryDTO refresh(Long workspaceId, Long planId, Long operatorUserId) {
        return refresh(workspaceId, planId, operatorUserId, operatorUserId);
    }

    /** 人工核对后按原计划所有者校验归属，并记录实际核对操作者。 */
    @Transactional(rollbackFor = Exception.class)
    public PublishPlanExecutionSummaryDTO refreshAfterReconciliation(Long workspaceId, Long planId,
            Long planOwnerUserId, Long reconciliationUserId) {
        return refresh(workspaceId, planId, planOwnerUserId, reconciliationUserId);
    }

    private PublishPlanExecutionSummaryDTO refresh(Long workspaceId, Long planId, Long planOwnerUserId,
            Long updateUserId) {
        TbPublishPlan plan = planMapper.lockById(workspaceId, planId);
        if (plan == null || plan.getTargetCount() == null || plan.getTargetCount() <= 0
                || !Objects.equals(plan.getDeleted(), 0)
                || !Objects.equals(plan.getCreateUserId(), planOwnerUserId) || updateUserId == null) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        if (PublishPlanStatusEnum.PREPARING.getValue().equals(plan.getStatus())
                || PublishPlanStatusEnum.AWAITING_CONFIRMATION.getValue().equals(plan.getStatus())) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        List<TbPublishPlanTarget> targets = targetMapper.selectList(new LambdaQueryWrapper<TbPublishPlanTarget>()
                .eq(TbPublishPlanTarget::getWorkspaceId, workspaceId)
                .eq(TbPublishPlanTarget::getPlanId, planId)
                .eq(TbPublishPlanTarget::getDeleted, 0));
        if (targets.size() != plan.getTargetCount()) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        List<String> platforms = targets.stream().map(TbPublishPlanTarget::getPlatformKey).distinct().toList();
        Map<Long, TbPublishPlanTarget> targetsById = targets.stream()
                .collect(Collectors.toMap(TbPublishPlanTarget::getId, Function.identity()));
        // 占用可被后续批次复用，不能将另一目标的成功归到当前计划。
        List<TbPublishTargetClaim> allClaims = claimMapper.findForPlatforms(
                workspaceId, plan.getDistributionIdentity(), platforms);
        List<TbPublishTargetClaim> claims = allClaims.stream()
                .filter(claim -> {
                    var target = targetsById.get(claim.getOwnerPlanTargetId());
                    return target != null && Objects.equals(claim.getDeleted(), 0)
                            && Objects.equals(target.getClaimId(), claim.getId())
                            && Objects.equals(target.getPlatformAccountId(), claim.getPlatformAccountId())
                            && Objects.equals(target.getIdentityVersion(), claim.getIdentityVersion());
                }).toList();
        Map<PublishTargetClaimStatusEnum, Integer> counts = new EnumMap<>(PublishTargetClaimStatusEnum.class);
        for (var claim : claims) {
            for (var status : PublishTargetClaimStatusEnum.values()) {
                if (status.getValue().equals(claim.getStatus())) {
                    counts.merge(status, 1, Integer::sum);
                    break;
                }
            }
        }
        if (claims.size() < targets.size()) {
            // Claim 释放后可被下一批次复用，旧目标只能用自身 Attempt/核对回执恢复终态。
            List<PublishTargetResultRowDTO> rows = targetMapper.selectResultRows(
                    workspaceId, planId, targets.size() + 1);
            if (rows.size() != targets.size()) {
                throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            }
            var ownedTargetIds = claims.stream().map(TbPublishTargetClaim::getOwnerPlanTargetId)
                    .collect(Collectors.toSet());
            var recycledClaims = allClaims.stream()
                    .collect(Collectors.toMap(TbPublishTargetClaim::getId, Function.identity()));
            for (var row : rows) {
                if (ownedTargetIds.contains(row.getTargetId())) continue;
                var target = targetsById.get(row.getTargetId());
                var recycled = recycledClaims.get(row.getClaimId());
                if (target == null || !Objects.equals(target.getPlatformAccountId(), row.getAccountId())
                        || !Objects.equals(target.getClaimId(), row.getClaimId())
                        || row.getClaimStatus() != null) {
                    throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
                }
                if (recycled != null && !Objects.equals(recycled.getOwnerPlanTargetId(), row.getTargetId())
                        && Objects.equals(recycled.getDeleted(), 0)) {
                    PublishTargetClaimStatusEnum historicalStatus = historicalStatus(row);
                    if (historicalStatus != null) counts.merge(historicalStatus, 1, Integer::sum);
                }
            }
        }
        int completed = counts.getOrDefault(PublishTargetClaimStatusEnum.EFFECT_RECORDED, 0);
        int failed = counts.getOrDefault(PublishTargetClaimStatusEnum.RELEASED, 0);
        int unknown = counts.getOrDefault(PublishTargetClaimStatusEnum.UNKNOWN, 0);
        int pending = counts.getOrDefault(PublishTargetClaimStatusEnum.RESERVED, 0);
        int unresolved = plan.getTargetCount() - completed - failed - unknown - pending;
        PublishPlanStatusEnum next;
        if (completed == plan.getTargetCount()) {
            next = PublishPlanStatusEnum.COMPLETED;
        } else if (unknown > 0 || unresolved > 0) {
            next = PublishPlanStatusEnum.NEEDS_ATTENTION;
        } else if (completed > 0) {
            next = PublishPlanStatusEnum.PARTIAL;
        } else if (failed == plan.getTargetCount()) {
            next = PublishPlanStatusEnum.NEEDS_ATTENTION;
        } else {
            next = PublishPlanStatusEnum.RUNNING;
        }
        if (PublishPlanStatusEnum.COMPLETED.getValue().equals(plan.getStatus())
                && next != PublishPlanStatusEnum.COMPLETED) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        if (!next.getValue().equals(plan.getStatus())) {
            plan.setStatus(next.getValue());
            plan.setUpdateUserId(updateUserId);
            if (planMapper.updateById(plan) != 1) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            }
        }
        return new PublishPlanExecutionSummaryDTO(workspaceId, planId, plan.getVersion(), next,
                plan.getTargetCount(), completed, failed, unknown, pending, unresolved);
    }

    private PublishTargetClaimStatusEnum historicalStatus(PublishTargetResultRowDTO row) {
        if ("manualReconciliation".equals(row.getReceiptType())) {
            if ("noEffectConfirmed".equals(row.getReceiptStatus())) {
                return PublishTargetClaimStatusEnum.RELEASED;
            }
            return null;
        }
        return "failed".equals(row.getAttemptStatus()) ? PublishTargetClaimStatusEnum.RELEASED : null;
    }
}
