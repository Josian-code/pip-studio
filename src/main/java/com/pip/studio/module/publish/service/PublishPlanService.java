package com.pip.studio.module.publish.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.enums.PublishPlanStatusEnum;
import com.pip.studio.common.enums.PublishTargetClaimStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.service.PlatformAccountIdentityService;
import com.pip.studio.module.account.service.PlatformRuleSelectionService;
import com.pip.studio.module.account.service.PlatformRuleTestGrantService;
import com.pip.studio.module.account.service.SocialPlatformCatalogService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.content.model.dto.ContentFrozenReferenceDTO;
import com.pip.studio.module.content.service.ContentRevisionService;
import com.pip.studio.module.publish.entity.TbPublishPlan;
import com.pip.studio.module.publish.entity.TbPublishPlanTarget;
import com.pip.studio.module.publish.mapper.TbPublishPlanMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanTargetMapper;
import com.pip.studio.module.publish.mapper.TbPublishTargetClaimMapper;
import com.pip.studio.module.publish.model.dto.PublishPlanDTO;
import com.pip.studio.module.publish.model.form.PublishPlanPrepareForm;
import com.pip.studio.module.publish.model.form.PublishPlanTargetExcludeForm;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 发布批次 Owner；本阶段只建立意向，包准备、确认、占用写入和执行另有明确事务。 */
@Service
@RequiredArgsConstructor
public class PublishPlanService {
    /** 目标集合与请求上限一致，读取也从数据库限制到上限加一。 */
    private static final int MAX_TARGETS = 50;
    /** 请求 UUID 协议，不允许空串成为全空间共享请求。 */
    private static final String REQUEST_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    /** 普通准备意向审计动作，不是确认发送。 */
    private static final String PREPARE_ACTION = "publish.plan.prepare";
    /** 批次审计资源。 */
    private static final String AUDIT_RESOURCE = "publish_plan";
    /** 请求摘要结构版本，后续改变规范化方式必须兼容原请求。 */
    private static final int REQUEST_SCHEMA_VERSION = 1;
    /** 短事务超时，单位秒；事务内不进行平台或模型调用。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;

    private final TbPublishPlanMapper planMapper;
    private final TbPublishPlanTargetMapper targetMapper;
    private final TbPublishTargetClaimMapper claimMapper;
    private final WorkspaceService workspaceService;
    private final ContentRevisionService revisionService;
    private final PlatformAccountIdentityService identityService;
    private final PlatformRuleSelectionService ruleSelection;
    private final PlatformRuleTestGrantService testGrants;
    private final SocialPlatformCatalogService catalogService;
    private final AuditLogService auditService;
    private final IdentifierGenerator identifierGenerator;
    private final Validator validator;
    private final ObjectMapper objectMapper;

    /**
     * 原子保存冻结作品与显式目标集合；相同请求返回同一计划的当前状态，不按新配置重建。
     *
     * @param context 服务端空间及当前操作者
     * @param form 原定稿摘要、账号身份和场景版本
     * @return preparing 计划及当前占用观测；不创建包、claim、Command 或 Job
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED,
            timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PublishPlanDTO prepare(WorkspaceRequestContext context, PublishPlanPrepareForm form) {
        requirePermission(context, WorkspacePermissionEnum.PUBLISH_WRITE);
        requirePermission(context, WorkspacePermissionEnum.PUBLISH_READ);
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_READ);
        if (form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(context.getWorkspaceId(), form.workspaceId())) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        var selections = form.targets().stream().sorted(Comparator.comparing(PublishPlanPrepareForm.Target::accountId)
                .thenComparing(PublishPlanPrepareForm.Target::sceneKey)).toList();
        String requestHash = requestHash(context.getOperatorUserId(), form, selections);
        var existing = planMapper.findRequest(context.getWorkspaceId(), form.requestId());
        if (existing != null) {
            return replay(context, existing, requestHash);
        }
        var content = revisionService.frozenReference(context, form.contentBodyId());
        if (!Objects.equals(content.bodyHash(), form.expectedBodyHash())) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        var targets = resolveTargets(context, selections, content);
        var plan = new TbPublishPlan();
        plan.setId(identifierGenerator.nextId(plan).longValue());
        plan.setWorkspaceId(context.getWorkspaceId());
        plan.setRequestId(form.requestId());
        plan.setRequestHash(requestHash);
        plan.setContentItemId(content.contentItemId());
        plan.setContentBodyId(content.contentBodyId());
        plan.setBodyHash(content.bodyHash());
        plan.setDistributionIdentity(content.distributionIdentity());
        plan.setTargetCount(targets.size());
        plan.setStatus(PublishPlanStatusEnum.PREPARING.getValue());
        plan.setCreateUserId(context.getOperatorUserId());
        plan.setUpdateUserId(context.getOperatorUserId());
        if (planMapper.insertIfAbsent(plan) != 1) {
            // 唯一冲突不使事务中止，下一条 READ COMMITTED 查询读取并发提交的完整批次。
            return replay(context, planMapper.findRequest(context.getWorkspaceId(), form.requestId()), requestHash);
        }
        for (var target : targets) {
            target.setPlanId(plan.getId());
            if (targetMapper.insert(target) != 1) {
                throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            }
        }
        auditService.recordWorkspaceAction(context, AUDIT_RESOURCE, plan.getId(), PREPARE_ACTION, "",
                plan.getStatus(), JsonPayloads.objectNode().put("contentBodyId", content.contentBodyId().toString())
                        .put("targetCount", targets.size()).put("requestHash", requestHash));
        return snapshot(context, requirePlan(context, plan.getId()));
    }

    /**
     * 读取已保存批次和当前有效目标，不刷新目标身份或隐式生成发布包。
     * @param context 当前空间读取成员
     * @param planId 明确计划 ID
     * @return 计划与当前占用观测，原作品删除不抹除发送意向历史
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PublishPlanDTO detail(WorkspaceRequestContext context, Long planId) {
        requirePermission(context, WorkspacePermissionEnum.PUBLISH_READ);
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_READ);
        return snapshot(context, requirePlan(context, planId));
    }

    /**
     * 原操作者按 UUID 恢复已提交批次；不重新执行创建。
     * @param context 当前空间读取成员
     * @param requestId 原请求 UUID
     * @return 原计划或 null；未观察到不证明在途事务已失败
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PublishPlanDTO recover(WorkspaceRequestContext context, String requestId) {
        requirePermission(context, WorkspacePermissionEnum.PUBLISH_READ);
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_READ);
        if (requestId == null || !requestId.matches(REQUEST_PATTERN)) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        var row = planMapper.findRequest(context.getWorkspaceId(), requestId);
        if (row == null || !Objects.equals(row.getCreateUserId(), context.getOperatorUserId())) {
            return null;
        }
        return snapshot(context, row);
    }

    /**
     * 原操作者在确认前明确移出单个目标；同事务保留剩余目标和原请求、包的历史。
     *
     * @param context 当前空间和原操作者
     * @param form 原计划与目标 CAS，不能移出最后一个目标
     * @return 当前有效目标集合；不取得 Claim、不创建任务或调用外部平台
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED,
            timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PublishPlanDTO excludeTarget(WorkspaceRequestContext context, PublishPlanTargetExcludeForm form) {
        requirePermission(context, WorkspacePermissionEnum.PUBLISH_WRITE);
        requirePermission(context, WorkspacePermissionEnum.PUBLISH_READ);
        requirePermission(context, WorkspacePermissionEnum.ACCOUNT_READ);
        if (form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(context.getWorkspaceId(), form.workspaceId())) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        var plan = planMapper.lockById(context.getWorkspaceId(), form.planId());
        if (plan == null || !Objects.equals(plan.getDeleted(), 0)
                || !Objects.equals(plan.getCreateUserId(), context.getOperatorUserId())
                || !Objects.equals(plan.getVersion(), form.expectedPlanVersion())
                || !PublishPlanStatusEnum.PREPARING.getValue().equals(plan.getStatus())
                || plan.getTargetCount() == null || plan.getTargetCount() <= 1) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        long activeCount = targetMapper.selectCount(Wrappers.<TbPublishPlanTarget>lambdaQuery()
                .eq(TbPublishPlanTarget::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPlanTarget::getPlanId, plan.getId())
                .eq(TbPublishPlanTarget::getDeleted, 0));
        if (activeCount != plan.getTargetCount()) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var target = targetMapper.lockById(context.getWorkspaceId(), plan.getId(), form.targetId());
        if (target == null || !Objects.equals(target.getVersion(), form.expectedTargetVersion())
                || target.getClaimId() != null) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        if (targetMapper.excludeBeforeConfirmation(context.getWorkspaceId(), plan.getId(), target.getId(),
                form.expectedTargetVersion(), context.getOperatorUserId()) != 1
                || planMapper.shrinkPreparing(context.getWorkspaceId(), plan.getId(),
                    form.expectedPlanVersion(), context.getOperatorUserId()) != 1) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        auditService.recordWorkspaceAction(context, AUDIT_RESOURCE, plan.getId(), "publish.plan.target.exclude",
                PublishPlanStatusEnum.PREPARING.getValue(), PublishPlanStatusEnum.PREPARING.getValue(),
                JsonPayloads.objectNode().put("targetId", target.getId())
                        .put("platformKey", target.getPlatformKey())
                        .put("hadPackage", target.getPublishPackageId() != null)
                        .put("remainingTargets", plan.getTargetCount() - 1));
        return snapshot(context, requirePlan(context, plan.getId()));
    }

    private List<TbPublishPlanTarget> resolveTargets(WorkspaceRequestContext context,
            List<PublishPlanPrepareForm.Target> selections, ContentFrozenReferenceDTO content) {
        var result = new ArrayList<TbPublishPlanTarget>();
        var platforms = new HashSet<String>();
        for (var selection : selections) {
            var account = identityService.snapshot(context, selection.accountId());
            var scene = catalogService.scene(selection.sceneKey());
            if (account.identityVersion() != selection.expectedIdentityVersion()
                    || !Objects.equals(scene.version(), selection.expectedSceneVersion())) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            }
            if (!Objects.equals(scene.platformKey(), account.platformKey())
                    || !Objects.equals(scene.contentType(), content.contentType().getValue())
                    || scene.presentationSubtype() != null && !Objects.equals(scene.presentationSubtype(), content.presentationSubtype())) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
            }
            var action = Arrays.stream(PlatformDeliveryActionEnum.values())
                    .filter(value -> value.getValue().equals(scene.deliveryAction())
                            && value.getDeliveryMode().getValue().equals(scene.deliveryMode())).findFirst()
                    .orElseThrow(() -> new BusinessException(Code.PUBLISH_PLAN_INVALID));
            if (action.getDeliveryMode() == PlatformDeliveryModeEnum.EXPORT) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "纯导出不选择平台账号，请使用独立导出流程");
            }
            if (selection.testGrantId() != null) {
                testGrants.requireForTarget(context, selection.testGrantId(), account.id(),
                        scene.sceneKey(), scene.deliveryAction());
            } else {
                var selected = ruleSelection.requireForTarget(scene, context, account.id());
                if (scene.emergencyDisabled() || scene.disabled() && !selected.canary()) {
                    throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "当前场景已停止普通发布包准备");
                }
            }
            if (!platforms.add(account.platformKey())) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_DUPLICATE);
            }
            var target = new TbPublishPlanTarget();
            target.setWorkspaceId(context.getWorkspaceId());
            target.setPlatformKey(account.platformKey());
            target.setPlatformAccountId(account.id());
            target.setIdentityVersion(account.identityVersion());
            target.setSceneKey(scene.sceneKey());
            target.setSceneVersion(scene.version());
            target.setDeliveryMode(scene.deliveryMode());
            target.setDeliveryAction(scene.deliveryAction());
            target.setTestGrantId(selection.testGrantId());
            target.setCreateUserId(context.getOperatorUserId());
            target.setUpdateUserId(context.getOperatorUserId());
            result.add(target);
        }
        return result;
    }

    private PublishPlanDTO replay(WorkspaceRequestContext context, TbPublishPlan row, String hash) {
        if (row == null || !Objects.equals(row.getRequestHash(), hash)
                || !Objects.equals(row.getCreateUserId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.PUBLISH_PLAN_REQUEST_CONFLICT);
        }
        return snapshot(context, row);
    }

    private TbPublishPlan requirePlan(WorkspaceRequestContext context, Long id) {
        if (id == null || id <= 0) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        var row = planMapper.selectOne(Wrappers.<TbPublishPlan>lambdaQuery().eq(TbPublishPlan::getId, id)
                .eq(TbPublishPlan::getWorkspaceId, context.getWorkspaceId()));
        if (row == null) {
            throw new BusinessException(Code.PUBLISH_PLAN_NOT_FOUND);
        }
        return row;
    }

    private PublishPlanDTO snapshot(WorkspaceRequestContext context, TbPublishPlan plan) {
        if (!Objects.equals(plan.getWorkspaceId(), context.getWorkspaceId()) || !Objects.equals(plan.getDeleted(), 0)) {
            throw new BusinessException(Code.PUBLISH_PLAN_NOT_FOUND);
        }
        if (plan.getTargetCount() == null || plan.getTargetCount() < 1 || plan.getTargetCount() > MAX_TARGETS
                || plan.getVersion() == null || plan.getVersion() < 0 || plan.getDistributionIdentity() == null) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var rows = targetMapper.selectList(Wrappers.<TbPublishPlanTarget>lambdaQuery()
                .eq(TbPublishPlanTarget::getWorkspaceId, context.getWorkspaceId()).eq(TbPublishPlanTarget::getPlanId, plan.getId())
                .eq(TbPublishPlanTarget::getDeleted, 0)
                .orderByAsc(TbPublishPlanTarget::getPlatformKey).last("LIMIT " + (MAX_TARGETS + 1)));
        if (rows.size() != plan.getTargetCount()) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var claims = new HashMap<String, PublishPlanDTO.Claim>();
        for (var claim : claimMapper.findForPlatforms(context.getWorkspaceId(), plan.getDistributionIdentity(),
                rows.stream().map(TbPublishPlanTarget::getPlatformKey).toList())) {
            var status = Arrays.stream(PublishTargetClaimStatusEnum.values())
                    .filter(value -> value.getValue().equals(claim.getStatus())).findFirst()
                    .orElseThrow(() -> new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID));
            if (!Objects.equals(claim.getDeleted(), 0)) {
                throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            }
            claims.put(claim.getPlatformKey(), new PublishPlanDTO.Claim(claim.getId(), claim.getPlatformAccountId(),
                    claim.getOwnerPlanTargetId(), status, claim.getClaimVersion(), claim.getLegacyResolutionId()));
        }
        var status = Arrays.stream(PublishPlanStatusEnum.values())
                .filter(value -> value.getValue().equals(plan.getStatus())).findFirst()
                .orElseThrow(() -> new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID));
        return new PublishPlanDTO(plan.getId(), plan.getWorkspaceId(), plan.getRequestId(), plan.getVersion(),
                plan.getContentItemId(), plan.getContentBodyId(), plan.getBodyHash(), plan.getDistributionIdentity(), status,
                rows.stream().map(row -> {
                    var identity = identityService.snapshot(context, row.getPlatformAccountId());
                    String platformName = row.getPlatformKey();
                    try {
                        var platform = catalogService.platform(row.getPlatformKey());
                        if (platform.name() != null && !platform.name().isBlank()) {
                            platformName = platform.name();
                        }
                    } catch (BusinessException ignored) {
                        // 历史平台目录可能已移除；保留稳定键作为最后的展示兜底，不阻断历史计划读取。
                    }
                    String accountName = identity.name() == null || identity.name().isBlank()
                            ? "未命名账号" : identity.name();
                    return new PublishPlanDTO.Target(row.getId(), row.getVersion(), row.getPlatformKey(),
                            platformName, row.getPlatformAccountId(), accountName, row.getIdentityVersion(),
                            row.getSceneKey(), row.getSceneVersion(), row.getDeliveryMode(), row.getDeliveryAction(),
                            row.getTestGrantId(), row.getPublishPackageId(), claims.get(row.getPlatformKey()));
                }).toList());
    }

    private String requestHash(Long actor, PublishPlanPrepareForm form, List<PublishPlanPrepareForm.Target> targets) {
        try {
            var identity = objectMapper.createObjectNode().put("schemaVersion", REQUEST_SCHEMA_VERSION)
                    .put("operatorUserId", actor.toString()).put("contentBodyId", form.contentBodyId().toString())
                    .put("expectedBodyHash", form.expectedBodyHash());
            var selected = objectMapper.createArrayNode();
            for (var target : targets) {
                var item = objectMapper.createObjectNode()
                        .put("accountId", target.accountId())
                        .put("expectedIdentityVersion", target.expectedIdentityVersion())
                        .put("sceneKey", target.sceneKey())
                        .put("expectedSceneVersion", target.expectedSceneVersion());
                if (target.testGrantId() != null) {
                    item.put("testGrantId", target.testGrantId());
                }
                selected.add(item);
            }
            identity.set("targets", selected);
            return DigestUtil.sha256Hex(objectMapper.writeValueAsString(identity));
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
    }

    private void requirePermission(WorkspaceRequestContext context, WorkspacePermissionEnum permission) {
        if (context == null || context.getWorkspaceId() == null || context.getWorkspaceId() <= 0
                || context.getOperatorUserId() == null || context.getOperatorUserId() <= 0) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), permission);
    }
}
