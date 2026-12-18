package com.pip.studio.module.inspiration.service.admin;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminBatchTarget;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelCollectJobForm;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;

/**
 * 批量治理的单对象事务执行器。
 */
@Service
@RequiredArgsConstructor
public class InspirationAdminBatchGovernanceMutationService {

    /** 默认单对象数据库语句超时，单位秒。 */
    private static final int DEFAULT_OBJECT_TIMEOUT_SECONDS = 30;

    private final TbInspirationChannelMapper channelMapper;
    private final TbHotspotItemMapper hotspotItemMapper;
    private final TbInspirationPlatformMapper platformMapper;
    private final HotspotCacheService hotspotCacheService;
    private final AuditLogService auditLogService;
    private final JobService jobService;
    private final InspirationAdminChannelTaskService channelTaskService;

    /** 只派发恢复任务。渠道是否恢复由单渠道采集结果决定。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public Long submitRecovery(InspirationAdminBatchTarget target, Long operatorUserId, Long jobId,
                               String executionToken, String reason, int objectTimeoutSeconds) {
        channelMapper.setLocalStatementTimeout(Math.max(5, Math.min(300, objectTimeoutSeconds)) * 1000);
        jobService.lockRunningAdminJob(jobId, executionToken, BasicConstant.SYSTEM_WORKSPACE_ID, operatorUserId);
        if (target == null || target.getChannelId() == null || clean(target.getChannelKey()).isBlank()) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
        // 与单渠道任务保持相同加锁顺序，直到子任务及审计提交前都不允许更换预览版本。
        jobService.lockHotspotChannelJobCreation(target.getChannelKey());
        channelMapper.lockChannelForUpdate(target.getChannelId());
        TbInspirationChannel current = requireTarget(target);
        requireExecutable(current);
        String repair = InspirationAdminBatchGovernanceService.recoveryAction(current.getRecoveryStatus(), current.getManualRequired());
        if (repair.isEmpty() || !repair.equals(target.getRecoveryAction())
                || !InspirationAdminBatchGovernanceService.validRecoveryScope(current.getSourceScope(), current.getWorkspaceId())
                || !target.getChannelKey().equals(current.getChannelKey())
                || !"active".equals(current.getLifecycleStatus())
                || !"allowed".equals(current.getComplianceStatus())
                || !"ready".equals(current.getConfigStatus())
                || InspirationAdminBatchGovernanceService.missingCredential(current.getAuthMode(), current.getCredentialProfileKey())) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "渠道已不符合批量恢复条件");
        }
        InspirationAdminChannelCollectJobForm form = new InspirationAdminChannelCollectJobForm();
        form.setAction(repair);
        form.setChannelId(current.getId());
        form.setIdempotencyKey("batch-recover-" + jobId + "-" + current.getId());
        form.setReason(reason);
        var result = channelTaskService.submit(form, operatorUserId);
        if (Boolean.TRUE.equals(result.getAlreadyActive())) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "渠道已有任务，未重复派发恢复任务");
        }
        return result.getJobId();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void apply(
            InspirationAdminBatchTarget target,
            String action,
            Map<String, Object> parameters,
            Long operatorUserId,
            Long commandId,
            Long jobId,
            String reason
    ) {
        apply(target, action, parameters, operatorUserId, commandId, jobId, reason, DEFAULT_OBJECT_TIMEOUT_SECONDS);
    }

    /**
     * 按 Job 固化策略执行单个渠道治理事务。
     *
     * @param target               渠道和乐观版本快照
     * @param action               治理动作
     * @param parameters           动作参数
     * @param operatorUserId       管理员用户 ID
     * @param commandId            Command ID
     * @param jobId                Job ID
     * @param reason               操作原因
     * @param objectTimeoutSeconds 单对象数据库语句超时，单位秒
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void apply(
            InspirationAdminBatchTarget target,
            String action,
            Map<String, Object> parameters,
            Long operatorUserId,
            Long commandId,
            Long jobId,
            String reason,
            int objectTimeoutSeconds
    ) {
        int timeoutMillis = Math.max(5, Math.min(300, objectTimeoutSeconds)) * 1000;
        channelMapper.setLocalStatementTimeout(timeoutMillis);
        TbInspirationChannel current = requireTarget(target);

        LambdaUpdateWrapper<TbInspirationChannel> update = new LambdaUpdateWrapper<TbInspirationChannel>()
                .eq(TbInspirationChannel::getId, current.getId())
                .eq(TbInspirationChannel::getVersion, current.getVersion());
        switch (action) {
            case InspirationAdminBatchGovernanceService.ACTION_SET_CATALOG_VISIBLE -> applyCatalog(update, current, parameters);
            case InspirationAdminBatchGovernanceService.ACTION_SET_FOLLOWABLE -> {
                requireExecutableSubscription(current);
                update.set(TbInspirationChannel::getFollowable, booleanValue(parameters, "followable"));
            }
            case InspirationAdminBatchGovernanceService.ACTION_PAUSE_COLLECT -> {
                requireExecutable(current);
                if ("disabled".equals(clean(current.getLifecycleStatus()))) {
                    throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED);
                }
                update.set(TbInspirationChannel::getLifecycleStatus, "paused");
            }
            case InspirationAdminBatchGovernanceService.ACTION_RESUME_COLLECT -> {
                requireExecutable(current);
                if (!"paused".equals(clean(current.getLifecycleStatus()))
                        || !"ready".equals(clean(current.getConfigStatus()))
                        || !"allowed".equals(clean(current.getComplianceStatus()))
                        || Boolean.TRUE.equals(current.getManualRequired())) {
                    throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED);
                }
                update.set(TbInspirationChannel::getLifecycleStatus, "active")
                        .set(TbInspirationChannel::getNextCollectTime, LocalDateTime.now(java.time.Clock.systemUTC()));
            }
            case InspirationAdminBatchGovernanceService.ACTION_CHANGE_PLATFORM -> {
                requireSystemExecutable(current);
                Long platformId = longValue(parameters, "platformId");
                TbInspirationPlatform platform = platformId == null ? null : platformMapper.selectById(platformId);
                if (platform == null || (platform.getDeleted() != null && platform.getDeleted() != 0)) {
                    throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
                }
                update.set(TbInspirationChannel::getPlatformId, platformId);
            }
            case InspirationAdminBatchGovernanceService.ACTION_CHANGE_CAPABILITY -> {
                requireSystemExecutable(current);
                boolean hotlist = booleanValue(parameters, "hotlistEnabled");
                boolean subscription = booleanValue(parameters, "subscriptionEnabled");
                if (!hotlist && !subscription) {
                    throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
                }
                update.set(TbInspirationChannel::getHotlistEnabled, hotlist)
                        .set(TbInspirationChannel::getSubscriptionEnabled, subscription);
            }
            default -> throw new BusinessException(Code.INSP_ACTION_NOT_SUPPORTED);
        }
        update.setSql("f_version = f_version + 1, f_update_time = CURRENT_TIMESTAMP");
        if (channelMapper.update(null, update) != 1) {
            throw new BusinessException(Code.INSP_VERSION_CONFLICT);
        }
        if (heatAffectingAction(action)) {
            hotspotItemMapper.markHotspotsDirtyByChannelIds(java.util.List.of(current.getId()));
        }

        var summary = JsonPayloads.toJsonNode(Map.of(
                "action", action,
                "channelKey", clean(current.getChannelKey()),
                "reason", clean(reason),
                "targetVersion", target.getVersion(),
                "commandId", commandId == null ? 0L : commandId,
                "jobId", jobId == null ? 0L : jobId
        ));
        auditLogService.recordSystemExecutionAction(
                operatorUserId,
                "inspiration_channel",
                current.getId(),
                "inspiration.batch." + action,
                clean(current.getLifecycleStatus()),
                "updated",
                "succeeded",
                String.valueOf(Code.SUCCESS.getCode()),
                summary,
                commandId,
                jobId
        );
        invalidateAfterCommit();
    }

    private boolean heatAffectingAction(String action) {
        return InspirationAdminBatchGovernanceService.ACTION_PAUSE_COLLECT.equals(action)
                || InspirationAdminBatchGovernanceService.ACTION_RESUME_COLLECT.equals(action)
                || InspirationAdminBatchGovernanceService.ACTION_CHANGE_PLATFORM.equals(action)
                || InspirationAdminBatchGovernanceService.ACTION_CHANGE_CAPABILITY.equals(action);
    }

    private void applyCatalog(
            LambdaUpdateWrapper<TbInspirationChannel> update,
            TbInspirationChannel channel,
            Map<String, Object> parameters
    ) {
        String catalog = clean(parameters == null ? null : parameters.get("catalog"));
        boolean visible = booleanValue(parameters, "visible");
        if ("hotlist".equals(catalog) || "both".equals(catalog)) {
            if (visible && !Boolean.TRUE.equals(channel.getHotlistEnabled())) {
                throw new BusinessException(Code.INSP_ACTION_NOT_SUPPORTED);
            }
            update.set(TbInspirationChannel::getHotlistCatalogVisible, visible);
        }
        if ("subscription".equals(catalog) || "both".equals(catalog)) {
            if (visible && !Boolean.TRUE.equals(channel.getSubscriptionEnabled())) {
                throw new BusinessException(Code.INSP_ACTION_NOT_SUPPORTED);
            }
            update.set(TbInspirationChannel::getSubscriptionCatalogVisible, visible);
        }
    }

    private TbInspirationChannel requireTarget(InspirationAdminBatchTarget target) {
        if (target == null || target.getChannelId() == null) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
        TbInspirationChannel current = channelMapper.selectById(target.getChannelId());
        if (current == null || current.getDeleted() != null && current.getDeleted() != 0) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
        if (target.getVersion() == null || current.getVersion() == null
                || !target.getVersion().equals(current.getVersion())) {
            throw new BusinessException(Code.INSP_VERSION_CONFLICT);
        }
        return current;
    }

    private void requireExecutable(TbInspirationChannel channel) {
        if (!"executable_channel".equals(clean(channel.getEntryType()))) {
            throw new BusinessException(Code.INSP_ACTION_NOT_SUPPORTED);
        }
    }

    private void requireSystemExecutable(TbInspirationChannel channel) {
        requireExecutable(channel);
        if (!"system".equals(clean(channel.getSourceScope()))) {
            throw new BusinessException(Code.INSP_SCOPE_PROTECTED);
        }
    }

    private void requireExecutableSubscription(TbInspirationChannel channel) {
        requireExecutable(channel);
        if (!Boolean.TRUE.equals(channel.getSubscriptionEnabled())) {
            throw new BusinessException(Code.INSP_ACTION_NOT_SUPPORTED);
        }
    }

    private void invalidateAfterCommit() {
        Runnable invalidation = hotspotCacheService::invalidateInspirationCatalogCaches;
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    invalidation.run();
                }
            });
        } else {
            invalidation.run();
        }
    }

    private boolean booleanValue(Map<String, Object> values, String key) {
        Object value = values == null ? null : values.get(key);
        return value instanceof Boolean b ? b : Boolean.parseBoolean(String.valueOf(value));
    }

    private Long longValue(Map<String, Object> values, String key) {
        Object value = values == null ? null : values.get(key);
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return value == null ? null : Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private String clean(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
