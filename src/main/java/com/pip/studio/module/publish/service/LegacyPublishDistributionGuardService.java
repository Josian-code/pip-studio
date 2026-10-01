package com.pip.studio.module.publish.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PublishTargetClaimStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.publish.entity.TbPublishPackage;
import com.pip.studio.module.publish.mapper.TbPublishPackageMapper;
import com.pip.studio.module.publish.mapper.TbPublishTargetClaimMapper;
import com.pip.studio.module.publish.mapper.TbLegacyPublishResolutionMapper;
import com.pip.studio.module.workspace.service.WorkspaceService;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 切换期间共用分发身份锁；不伪造旧包的 PlanTarget/Claim，不自动释放历史资格。 */
@Service
@RequiredArgsConstructor
public class LegacyPublishDistributionGuardService {
    /** 旧投递只允许首次认领；旧重试没有可靠冻结/无效果证据。 */
    private static final int FIRST_EXECUTION_ATTEMPT = 1;
    /** 旧 Job 的认领状态，不代表最终发布事实。 */
    private static final String JOB_RUNNING = "running";
    /** 旧微信提交受控意图；不接纳生成命令或统一计划命令冒充。 */
    private static final String LEGACY_COMMAND_TYPE = "publish.create_wechat_draft";
    private final ContentService contentService;
    private final WorkspaceService workspaceService;
    private final CommandService commandService;
    private final TbPublishPackageMapper packageMapper;
    private final TbPublishTargetClaimMapper claimMapper;
    private final TbLegacyPublishResolutionMapper resolutionMapper;

    /**
     * 旧包创建事务先锁定原作品的平台资格，再复核新链占用。
     *
     * @return 内容 Owner 核实的原作品身份；锁持续到调用方事务结束
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Long lockLegacyCreation(Long workspaceId, Long contentItemId, String platformKey) {
        Long identity = contentService.requireLegacyDistributionIdentity(workspaceId, contentItemId);
        requirePlatform(platformKey);
        claimMapper.lockIdentity(workspaceId, identity, platformKey);
        requireNoNewClaim(workspaceId, identity, platformKey);
        return identity;
    }

    /**
     * 新确认事务在相同身份锁内检查旧发送事实；prepared/failed/删除均不能证明无效果。
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireNoLegacyHistory(Long workspaceId, Long identity, String platformKey, Long excludedPackageId) {
        if (packageMapper.hasLegacyDistributionHistory(workspaceId, identity, platformKey, excludedPackageId)) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID,
                    "该作品在此平台已有历史发布记录，请先核对历史任务与平台结果");
        }
    }

    /**
     * 在旧包绑定 Job 前复核原作品及新 Claim；不允许绑定另一任务或重启终态包。
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public TbPublishPackage lockLegacyPackage(Long workspaceId, Long packageId) {
        var hint = packageMapper.findLegacyById(workspaceId, packageId);
        if (hint == null || hint.getContentItemId() == null) {
            throw new BusinessException(Code.PUBLISH_PACKAGE_NOT_FOUND);
        }
        Long identity = lockLegacyCreation(workspaceId, hint.getContentItemId(), hint.getPlatformKey());
        var row = packageMapper.lockLegacyById(workspaceId, packageId);
        if (row == null || !Objects.equals(row.getDeleted(), 0)
                || !Objects.equals(row.getContentItemId(), identity)
                || !Objects.equals(row.getPlatformKey(), hint.getPlatformKey())) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        if (resolutionMapper.hasResolution(workspaceId, "package", packageId)) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "原历史包已进入核对封存，禁止重新投递，请使用统一发布流程");
        }
        requireNoLegacyHistory(workspaceId, identity, row.getPlatformKey(), row.getId());
        return row;
    }

    /**
     * 旧 Worker 副作用前复核实际包/Job/账号/Command 与既有尝试，不补建缺失历史包。
     * 此短事务只提供双链防护，不替代旧任务冻结迁移及外部效果对账。
     */
    @Transactional(rollbackFor = Exception.class)
    public void requireLegacyExecutionAllowed(JobRefDTO task, Long packageId, String packageType) {
        if (task == null || task.jobId() == null || task.workspaceId() == null || task.userId() == null
                || task.accountId() == null || task.commandId() == null || packageId == null) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "历史发布任务关联不完整，请转入统一创作流程");
        }
        workspaceService.requirePermission(task.workspaceId(), task.userId(), WorkspacePermissionEnum.PUBLISH_WRITE);
        var row = lockLegacyPackage(task.workspaceId(), packageId);
        if (!PublishService.STATUS_SUBMITTED.equals(row.getStatus())
                || !Objects.equals(row.getJobId(), task.jobId())
                || !Objects.equals(row.getCommandId(), task.commandId())
                || !Objects.equals(row.getPlatformAccountId(), task.accountId())
                || !Objects.equals(row.getPackageType(), packageType)
                || !Objects.equals(row.getPlatformKey(), PublishService.PLATFORM_WECHAT_OFFICIAL_ACCOUNT)
                || !JOB_RUNNING.equals(task.status()) || Boolean.TRUE.equals(task.cancelRequested())
                || !Objects.equals(task.attempts(), FIRST_EXECUTION_ATTEMPT)
                || row.getLegacyDispatchStartedTime() != null
                || packageMapper.hasLegacyAttempt(task.workspaceId(), packageId)) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID,
                    "历史包已执行、任务关联已变化或结果待核实，禁止自动重投");
        }
        var command = commandService.requireCommandRef(task.workspaceId(), task.commandId());
        if (!CommandService.STATUS_APPROVED.equals(command.status())
                || !LEGACY_COMMAND_TYPE.equals(command.commandType())
                || !Objects.equals(command.operatorUserId(), task.userId())
                || !Objects.equals(command.activePlatformAccountId(), task.accountId())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
    }

    /**
     * 外部调用前以独立短事务提交一次性标记；提交结果不明即终止，不持锁跨越平台 IO。
     * 标记不证明已成功；失败、回执缺失及进程故障保留标记，后续必须核对而非重投。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void startLegacyDispatch(JobRefDTO task, Long packageId, String packageType) {
        requireLegacyExecutionAllowed(task, packageId, packageType);
        if (packageMapper.startLegacyDispatch(task.workspaceId(), packageId, task.jobId(), task.userId()) != 1) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED, "旧发布包已开始投递，请核对原任务结果");
        }
    }

    private void requireNoNewClaim(Long workspaceId, Long identity, String platformKey) {
        var claim = claimMapper.lockIdentityRow(workspaceId, identity, platformKey);
        if (claim != null && (!Objects.equals(claim.getDeleted(), 0)
                || !PublishTargetClaimStatusEnum.RELEASED.getValue().equals(claim.getStatus()))) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "该作品在此平台已有统一发布占用，请使用原发布计划");
        }
    }

    private void requirePlatform(String platformKey) {
        if (platformKey == null || platformKey.isBlank()) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
    }
}
