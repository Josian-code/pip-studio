package com.pip.studio.module.publish.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PublishCommandTypeEnum;
import com.pip.studio.common.enums.PublishPlanStatusEnum;
import com.pip.studio.common.enums.PublishTargetClaimStatusEnum;
import com.pip.studio.common.enums.PlatformRuleStatusEnum;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.service.PlatformAccountIdentityService;
import com.pip.studio.module.account.service.PlatformRuleService;
import com.pip.studio.module.account.service.PlatformRuleSelectionService;
import com.pip.studio.module.account.service.PlatformRuleTestGrantService;
import com.pip.studio.module.account.service.PlatformSceneResourceQueryService;
import com.pip.studio.module.account.service.SocialPlatformCatalogService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedActionIntentDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedPublishJobIntentDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.publish.entity.TbPublishPackageVersion;
import com.pip.studio.module.publish.entity.TbPublishPackage;
import com.pip.studio.module.publish.entity.TbPublishPlan;
import com.pip.studio.module.publish.entity.TbPublishPlanTarget;
import com.pip.studio.module.publish.entity.TbPublishTargetClaim;
import com.pip.studio.module.publish.mapper.TbPublishPackageVersionMapper;
import com.pip.studio.module.publish.mapper.TbPublishPackageMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanTargetMapper;
import com.pip.studio.module.publish.mapper.TbPublishTargetClaimMapper;
import com.pip.studio.module.publish.model.form.PublishPlanConfirmForm;
import com.pip.studio.module.publish.model.vo.PublishPlanConfirmationVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.publish.service.adapter.PublishAdapterRegistry;
import com.pip.studio.module.publish.service.adapter.PublishDeliveryExecutorRegistry;
import jakarta.validation.Validator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 发布确认 Owner；在一个短事务内确认摘要、占用目标并创建可恢复执行任务。 */
@Service
@RequiredArgsConstructor
public class PublishPlanConfirmationService {
    private static final String COMMAND_SOURCE = "web";
    private static final String AUDIT_RESOURCE = "publish_plan";
    private static final String AUDIT_ACTION = "publish.plan.confirm";
    private static final String CLAIM_RESERVED = "reserved";
    /** 原确认引用JSON的持久化读取/写入上限，单位UTF-16字符。 */
    private static final int MAX_REFERENCE_CHARS = 8192;

    private final WorkspaceService workspaceService;
    private final PublishProtocolExecutionService protocolExecution;
    private final TbPublishPlanMapper planMapper;
    private final TbPublishPlanTargetMapper targetMapper;
    private final TbPublishPackageVersionMapper packageVersionMapper;
    private final TbPublishPackageMapper packageMapper;
    private final TbPublishTargetClaimMapper claimMapper;
    private final LegacyPublishDistributionGuardService legacyDistributionGuard;
    private final CommandService commandService;
    private final JobService jobService;
    private final PlatformAccountIdentityService identityService;
    private final SocialPlatformCatalogService catalogService;
    private final PlatformRuleService ruleService;
    private final PlatformRuleSelectionService ruleSelection;
    private final PlatformRuleTestGrantService testGrants;
    private final PublishAdapterRegistry adapterRegistry;
    private final PublishDeliveryExecutorRegistry executorRegistry;
    /** 发布确认必须依赖运行时健康检查；缺失时由 Spring 启动失败而不是放行。 */
    private final PublishAdapterRuntimeStatusService adapterRuntimeStatus;
    /** 发布确认必须依赖平台字段、媒体和样式资源快照检查。 */
    private final PlatformSceneResourceQueryService sceneResources;
    private final AuditLogService auditService;
    private final IdentifierGenerator identifierGenerator;
    private final Validator validator;
    private final ObjectMapper objectMapper;

    /**
     * 最终确认完整目标集合，并原子取得 Claim、创建 Command 和目标 Job。
     *
     * @param context 当前空间和原始操作者
     * @param form 用户确认时看到的计划/目标/包版本摘要
     * @return 发布计划、Command、Claim 和 Job 的受限引用
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public PublishPlanConfirmationVO confirm(WorkspaceRequestContext context, PublishPlanConfirmForm form) {
        requirePermission(context, WorkspacePermissionEnum.PUBLISH_WRITE);
        if (form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(context.getWorkspaceId(), form.workspaceId())) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        var plan = planMapper.lockById(context.getWorkspaceId(), form.planId());
        if (plan == null || !Objects.equals(plan.getDeleted(), 0)
                || !Objects.equals(plan.getCreateUserId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        var previous = commandService.findConfirmedActionRequest(context,
                PublishCommandTypeEnum.PLAN_EXECUTE.getValue(), form.confirmationId());
        if (previous != null) return replay(context, form, plan, previous);
        if (!Objects.equals(plan.getVersion(), form.expectedPlanVersion())
                || !PublishPlanStatusEnum.PREPARING.getValue().equals(plan.getStatus())) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        Map<Long, PublishPlanConfirmForm.Target> requested = form.targets().stream()
                .collect(java.util.stream.Collectors.toMap(PublishPlanConfirmForm.Target::targetId,
                        value -> value, (left, right) -> { throw new BusinessException(Code.PUBLISH_PLAN_TARGET_DUPLICATE); }));
        if (requested.size() != plan.getTargetCount()) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "确认目标必须覆盖完整发布计划");
        }
        List<TargetFact> facts = new ArrayList<>();
        Set<String> platforms = new HashSet<>();
        for (var entry : requested.entrySet()) {
            var target = targetMapper.lockById(context.getWorkspaceId(), plan.getId(), entry.getKey());
            var selected = entry.getValue();
            if (target == null || !Objects.equals(target.getVersion(), selected.expectedTargetVersion())
                    || target.getPublishPackageId() == null || target.getClaimId() != null
                    || !Objects.equals(target.getTestGrantId(), selected.expectedTestGrantId())
                    || !platforms.add(target.getPlatformKey())) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            }
            var packageVersion = packageVersionMapper.lockByTarget(context.getWorkspaceId(), target.getId(),
                    selected.packageVersionId());
            var header = packageMapper.selectOne(com.baomidou.mybatisplus.core.toolkit.Wrappers
                    .<TbPublishPackage>lambdaQuery()
                    .eq(TbPublishPackage::getWorkspaceId, context.getWorkspaceId())
                    .eq(TbPublishPackage::getId, target.getPublishPackageId())
                    .eq(TbPublishPackage::getPlanTargetId, target.getId())
                    .eq(TbPublishPackage::getDeleted, 0));
            if (packageVersion == null || !Objects.equals(packageVersion.getPublishPackageId(), target.getPublishPackageId())
                    || !Objects.equals(packageVersion.getPlanTargetId(), target.getId())
                    || header == null || !Objects.equals(header.getCurrentVersionId(), packageVersion.getId())
                    || !Objects.equals(header.getPackageVersionNo(), packageVersion.getVersionNo())
                    || !Objects.equals(header.getPackageJson(), packageVersion.getPayloadJson())
                    || !Objects.equals(header.getContentItemId(), plan.getContentItemId())
                    || !Objects.equals(header.getPlatformAccountId(), target.getPlatformAccountId())
                    || !Objects.equals(header.getPlatformKey(), target.getPlatformKey())
                    || !Objects.equals(header.getSceneKey(), target.getSceneKey())
                    || !"versioned".equals(header.getPackageType())
                    || !"prepared".equals(header.getStatus())
                    || !Objects.equals(packageVersion.getContentBodyId(), plan.getContentBodyId())
                    || !Objects.equals(packageVersion.getPlatformAccountId(), target.getPlatformAccountId())
                    || !Objects.equals(packageVersion.getPlatformKey(), target.getPlatformKey())
                    || !Objects.equals(packageVersion.getSceneKey(), target.getSceneKey())
                    || !Objects.equals(packageVersion.getTestGrantId(), target.getTestGrantId())
                    || !Objects.equals(packageVersion.getPayloadHash(), selected.expectedPayloadHash())
                    || packageVersion.getPayloadJson() == null || packageVersion.getMediaManifestJson() == null
                    || !Objects.equals(packageVersion.getPayloadHash(), DigestUtil.sha256Hex(
                            packageVersion.getPayloadJson() + "\n" + packageVersion.getMediaManifestJson()))
                    || !"ready".equals(packageVersion.getStatus())) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "平台发布包已变化或尚未完成准备");
            }
            var platform = catalogService.platform(target.getPlatformKey());
            var scene = catalogService.scene(target.getSceneKey());
            var selectedRule = target.getTestGrantId() == null
                    ? ruleSelection.forTarget(scene, context, target.getPlatformAccountId()) : null;
            boolean canary = selectedRule != null && selectedRule.canary();
            if (!SocialPlatformStatusEnum.ACTIVE.getValue().equals(platform.status())
                    || scene.emergencyDisabled()
                    || target.getTestGrantId() == null && !canary && (!platform.allowSubmit() || scene.disabled())) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "当前平台或场景已停止提交");
            }
            if (!Objects.equals(scene.platformKey(), target.getPlatformKey())
                    || !Objects.equals(scene.version(), target.getSceneVersion())
                    || !Objects.equals(scene.deliveryMode(), target.getDeliveryMode())
                    || !Objects.equals(scene.deliveryAction(), target.getDeliveryAction())
                    || target.getTestGrantId() == null && (selectedRule.rule() == null
                        || !canary && !ruleSelection.isActive(scene, selectedRule.rule())
                        || !Objects.equals(selectedRule.rule().ruleBundleId(), packageVersion.getRuleBundleId())
                        || !Objects.equals(selectedRule.rule().ruleHash(), packageVersion.getRuleHash()))) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            }
            if (target.getTestGrantId() != null) {
                testGrants.requireUsable(context, target.getTestGrantId(), target.getPlatformAccountId(),
                        target.getSceneKey(), packageVersion.getRuleBundleId(), packageVersion.getRuleHash(),
                        target.getDeliveryAction());
            }
            var rule = ruleService.rule(packageVersion.getRuleBundleId());
            if (target.getTestGrantId() != null && !PlatformRuleStatusEnum.DRAFT.getValue().equals(rule.status())
                    || !Objects.equals(rule.sceneKey(), scene.sceneKey())
                    || !Objects.equals(rule.ruleHash(), packageVersion.getRuleHash())
                    || !Objects.equals(rule.versionNo(), packageVersion.getRuleVersionNo())
                    || !Objects.equals(scene.version(), packageVersion.getSceneVersion())
                    || !Objects.equals(rule.spec().adapterKey(), packageVersion.getAdapterKey())) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            }
            if (!sceneResourceBlockers(scene, rule).isEmpty()) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID,
                        "当前场景的平台字段、媒体或样式资源不可用");
            }
            if (!sceneResourceFieldBlockers(scene, rule, packageVersion.getPayloadJson()).isEmpty()) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID,
                        "平台发布包包含已失效或不在当前字典中的值");
            }
            if (!sceneResourceMediaBlockers(scene, rule, packageVersion.getMediaManifestJson()).isEmpty()) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID,
                        "平台发布包媒体不符合当前媒体策略");
            }
            var compatibility = adapterRegistry.compatibility(scene, rule.spec());
            if (!compatibility.blockedReasons().isEmpty() || compatibility.combination() == null
                    || !compatibility.combination().frozenSubmissionSupported()
                    || !executorRegistry.available(rule.spec().adapterKey(), scene)) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "当前平台尚未具备冻结发布包投递能力");
            }
            if (!adapterRuntimeStatus.isReady(rule.spec().adapterKey(), compatibility.descriptor().version())) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID,
                        "当前发布适配器没有近期可用实例，暂不能确认发布包");
            }
            var identity = identityService.snapshot(context, target.getPlatformAccountId());
            var executionSnapshot = protocolExecution.read(packageVersion);
            if (!Objects.equals(packageVersion.getExecutionContractHash(), selected.expectedExecutionContractHash())) {
                throw new BusinessException(Code.PUBLISH_EXECUTION_CONTRACT_CHANGED);
            }
            protocolExecution.requireCurrent(context, target.getPlatformAccountId(), scene, rule,
                    compatibility.descriptor().version(), executionSnapshot);
            if (!Objects.equals(identity.platformKey(), target.getPlatformKey())
                    || !Objects.equals(identity.identityVersion(), target.getIdentityVersion())) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            }
            facts.add(new TargetFact(target, packageVersion, selected));
        }
        facts.sort(Comparator.comparing(value -> value.target().getPlatformKey()));
        // 计划级 Command 不绑定第一个账号；账号归属只存在于目标、Claim、Job 和 Attempt。
        CommandRefDTO command = commandService.createConfirmedPublishCommandRef(context,
                new ConfirmedActionIntentDTO(PublishCommandTypeEnum.PLAN_EXECUTE.getValue(), null,
                        form.confirmationId(), commandJson(plan, facts, form)));
        List<PublishPlanConfirmationVO.TargetJobVO> jobs = new ArrayList<>();
        for (var fact : facts) {
            TbPublishTargetClaim claim = reserveClaim(context, plan, fact.target());
            if (targetMapper.attachClaim(context.getWorkspaceId(), plan.getId(), fact.target().getId(),
                    fact.target().getVersion(), claim.getId(), context.getOperatorUserId()) != 1) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            }
            String jobKey = com.pip.studio.common.enums.PublishJobTypeEnum.targetJobKey(
                    plan.getId(), fact.target().getId(), fact.packageVersion().getId());
            JobRefDTO job = jobService.createConfirmedPublishJobRef(context,
                    new ConfirmedPublishJobIntentDTO(command.commandId(), fact.target().getPlatformAccountId(), jobKey,
                            jobJson(plan, fact, claim), "等待执行平台发布"));
            jobs.add(new PublishPlanConfirmationVO.TargetJobVO(String.valueOf(fact.target().getId()),
                    fact.target().getPlatformKey(), String.valueOf(fact.target().getPlatformAccountId()),
                    String.valueOf(fact.packageVersion().getId()), String.valueOf(claim.getId()),
                    String.valueOf(job.jobId()), job.status()));
        }
        plan.setStatus(PublishPlanStatusEnum.RUNNING.getValue());
        plan.setUpdateUserId(context.getOperatorUserId());
        if (planMapper.updateById(plan) != 1) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        auditService.recordWorkspaceAction(context, AUDIT_RESOURCE, plan.getId(), AUDIT_ACTION,
                PublishPlanStatusEnum.PREPARING.getValue(), plan.getStatus(),
                com.pip.studio.common.util.JsonPayloads.objectNode().put("confirmationId", form.confirmationId())
                        .put("commandId", command.commandId()).put("targetCount", jobs.size()));
        return new PublishPlanConfirmationVO(String.valueOf(plan.getId()), plan.getStatus(),
                String.valueOf(command.commandId()), command.status(), jobs);
    }

    private List<com.pip.studio.common.enums.PublishCapabilityReasonEnum> sceneResourceBlockers(
            com.pip.studio.module.account.model.dto.PlatformSceneRefDTO scene,
            com.pip.studio.module.account.model.dto.PlatformSceneRuleRefDTO rule) {
        if (rule == null) return List.of(
                com.pip.studio.common.enums.PublishCapabilityReasonEnum.PLATFORM_RESOURCE_UNAVAILABLE);
        return sceneResources.inspect(scene, rule.ruleBundleId(), rule.spec()).blockers();
    }

    private List<com.pip.studio.common.enums.PublishCapabilityReasonEnum> sceneResourceFieldBlockers(
            com.pip.studio.module.account.model.dto.PlatformSceneRefDTO scene,
            com.pip.studio.module.account.model.dto.PlatformSceneRuleRefDTO rule, String payloadJson) {
        if (rule == null || payloadJson == null) return List.of(
                com.pip.studio.common.enums.PublishCapabilityReasonEnum.PLATFORM_RESOURCE_UNAVAILABLE);
        try {
            JsonNode payload = objectMapper.readTree(payloadJson);
            return sceneResources.inspectFields(scene, rule.ruleBundleId(), rule.spec(),
                    payload == null ? null : payload.path("fields")).blockers();
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
    }

    private List<com.pip.studio.common.enums.PublishCapabilityReasonEnum> sceneResourceMediaBlockers(
            com.pip.studio.module.account.model.dto.PlatformSceneRefDTO scene,
            com.pip.studio.module.account.model.dto.PlatformSceneRuleRefDTO rule, String manifestJson) {
        if (rule == null || manifestJson == null) return List.of(
                com.pip.studio.common.enums.PublishCapabilityReasonEnum.PLATFORM_RESOURCE_UNAVAILABLE);
        try {
            JsonNode manifest = objectMapper.readTree(manifestJson);
            return sceneResources.inspectMediaManifest(scene, rule.ruleBundleId(), rule.spec(), manifest).blockers();
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
    }

    private TbPublishTargetClaim reserveClaim(WorkspaceRequestContext context, TbPublishPlan plan,
            TbPublishPlanTarget target) {
        claimMapper.lockIdentity(context.getWorkspaceId(), plan.getDistributionIdentity(), target.getPlatformKey());
        legacyDistributionGuard.requireNoLegacyHistory(context.getWorkspaceId(),
                plan.getDistributionIdentity(), target.getPlatformKey(), null);
        var existing = claimMapper.lockIdentityRow(context.getWorkspaceId(), plan.getDistributionIdentity(), target.getPlatformKey());
        if (existing != null && !Objects.equals(existing.getStatus(), PublishTargetClaimStatusEnum.RELEASED.getValue())) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "该平台已有未释放的分发占用");
        }
        if (existing == null) {
            var claim = new TbPublishTargetClaim();
            claim.setId(identifierGenerator.nextId(claim).longValue());
            claim.setWorkspaceId(context.getWorkspaceId());
            claim.setDistributionIdentity(plan.getDistributionIdentity());
            claim.setPlatformKey(target.getPlatformKey());
            claim.setPlatformAccountId(target.getPlatformAccountId());
            claim.setIdentityVersion(target.getIdentityVersion());
            claim.setOwnerPlanTargetId(target.getId());
            claim.setStatus(CLAIM_RESERVED);
            claim.setClaimVersion(1L);
            claim.setCreateUserId(context.getOperatorUserId());
            claim.setUpdateUserId(context.getOperatorUserId());
            if (claimMapper.insertClaim(claim) != 1) throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            return claim;
        }
        if (claimMapper.reuseClaim(existing.getId(), context.getWorkspaceId(), existing.getVersion(),
                target.getPlatformAccountId(), target.getIdentityVersion(), target.getId(),
                existing.getClaimVersion() + 1, context.getOperatorUserId()) != 1) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        existing.setPlatformAccountId(target.getPlatformAccountId());
        existing.setIdentityVersion(target.getIdentityVersion());
        existing.setOwnerPlanTargetId(target.getId());
        existing.setStatus(CLAIM_RESERVED);
        existing.setClaimVersion(existing.getClaimVersion() + 1);
        existing.setVersion(existing.getVersion() + 1);
        return existing;
    }

    /** 原键重放只核当前权限与原确认身份；不重核后来撤销的投递资格，不创建或入队。 */
    private PublishPlanConfirmationVO replay(WorkspaceRequestContext context, PublishPlanConfirmForm form,
            TbPublishPlan plan, CommandRefDTO command) {
        JsonNode original = reference(command.requestJson());
        if (!Objects.equals(command.workspaceId(), context.getWorkspaceId())
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || !Objects.equals(command.commandType(), PublishCommandTypeEnum.PLAN_EXECUTE.getValue())
                || !Objects.equals(command.idempotencyKey(), form.confirmationId())
                || !Objects.equals(positive(original, "planId"), plan.getId())
                || !Objects.equals(original.path("bodyHash").asText(), plan.getBodyHash())
                || !Objects.equals(positive(original, "distributionIdentity"), plan.getDistributionIdentity())
                || !Objects.equals(original.path("confirmationScopeHash").asText(), confirmationHash(form))
                || !original.path("targets").isArray() || original.path("targets").size() != form.targets().size()
                || !Objects.equals(plan.getTargetCount(), form.targets().size())) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        List<PublishPlanConfirmationVO.TargetJobVO> jobs = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (JsonNode frozen : original.path("targets")) {
            Long targetId = positive(frozen, "targetId");
            Long versionId = positive(frozen, "packageVersionId");
            var selected = form.targets().stream().filter(value -> Objects.equals(value.targetId(), targetId)).findFirst()
                    .orElseThrow(() -> new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED));
            var target = targetMapper.lockById(context.getWorkspaceId(), plan.getId(), targetId);
            var version = packageVersionMapper.lockByTarget(context.getWorkspaceId(), targetId, versionId);
            if (!seen.add(targetId) || target == null || version == null || !Objects.equals(version.getDeleted(), 0)
                    || !Objects.equals(versionId, selected.packageVersionId())
                    || !Objects.equals(version.getPlanTargetId(), targetId)
                    || !Objects.equals(version.getPublishPackageId(), target.getPublishPackageId())
                    || !Objects.equals(version.getContentBodyId(), plan.getContentBodyId())
                    || !Objects.equals(version.getPlatformAccountId(), target.getPlatformAccountId())
                    || !Objects.equals(version.getPlatformKey(), target.getPlatformKey())
                    || !Objects.equals(version.getSceneKey(), target.getSceneKey())
                    || !Objects.equals(version.getTestGrantId(), target.getTestGrantId())
                    || !Objects.equals(frozen.path("platformKey").asText(), target.getPlatformKey())
                    || !Objects.equals(frozen.path("payloadHash").asText(), version.getPayloadHash())
                    || !Objects.equals(version.getPayloadHash(), selected.expectedPayloadHash())
                    || !Objects.equals(version.getTestGrantId(), selected.expectedTestGrantId())
                    || !Objects.equals(frozen.has("testGrantId") ? positive(frozen, "testGrantId") : null,
                        selected.expectedTestGrantId())
                    || !Objects.equals(version.getExecutionContractHash(), selected.expectedExecutionContractHash())
                    || !Objects.equals(frozen.has("executionContractHash") ? frozen.get("executionContractHash").asText() : null,
                        selected.expectedExecutionContractHash())
                    || version.getPayloadJson() == null || version.getMediaManifestJson() == null
                    || !Objects.equals(version.getPayloadHash(), DigestUtil.sha256Hex(
                        version.getPayloadJson() + "\n" + version.getMediaManifestJson()))) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            }
            protocolExecution.read(version);
            String key = com.pip.studio.common.enums.PublishJobTypeEnum.targetJobKey(plan.getId(), targetId, versionId);
            var job = jobService.findConfirmedPublishJobRef(context, command.commandId(), key);
            if (job == null || !Objects.equals(job.accountId(), target.getPlatformAccountId())) {
                throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            }
            JsonNode input = reference(job.inputJson());
            if (!Objects.equals(positive(input, "planId"), plan.getId())
                    || !Objects.equals(positive(input, "planTargetId"), targetId)
                    || !Objects.equals(positive(input, "packageVersionId"), versionId)
                    || !Objects.equals(input.path("payloadHash").asText(), version.getPayloadHash())
                    || !Objects.equals(input.path("platformKey").asText(), target.getPlatformKey())
                    || !Objects.equals(input.path("adapterKey").asText(), version.getAdapterKey())
                    || !Objects.equals(input.path("actionType").asText(), target.getDeliveryAction())
                    || !Objects.equals(input.has("testGrantId") ? positive(input, "testGrantId") : null, version.getTestGrantId())
                    || !Objects.equals(input.has("executionContractHash") ? input.get("executionContractHash").asText() : null,
                        version.getExecutionContractHash())
                    || !Objects.equals(positive(input, "claimId"), target.getClaimId())) {
                throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            }
            positive(input, "claimVersion");
            jobs.add(new PublishPlanConfirmationVO.TargetJobVO(targetId.toString(), target.getPlatformKey(),
                    target.getPlatformAccountId().toString(), versionId.toString(), positive(input, "claimId").toString(),
                    job.jobId().toString(), job.status()));
        }
        return new PublishPlanConfirmationVO(plan.getId().toString(), plan.getStatus(), command.commandId().toString(),
                command.status(), List.copyOf(jobs));
    }

    private JsonNode reference(String json) {
        if (json == null || json.length() > MAX_REFERENCE_CHARS) throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        try {
            JsonNode value = objectMapper.readerFor(JsonNode.class).with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(json);
            if (value == null || !value.isObject()) throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            return value;
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
    }

    private Long positive(JsonNode input, String field) {
        JsonNode value = input.get(field);
        if (value == null || !value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() <= 0) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        return value.longValue();
    }

    private String confirmationHash(PublishPlanConfirmForm form) {
        try {
            return DigestUtil.sha256Hex(objectMapper.writeValueAsString(new ConfirmationScope(form.workspaceId(), form.planId(),
                    form.expectedPlanVersion(), form.targets().stream().sorted(Comparator.comparing(PublishPlanConfirmForm.Target::targetId)).toList())));
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
    }

    private String commandJson(TbPublishPlan plan, List<TargetFact> facts, PublishPlanConfirmForm form) {
        ObjectNode node = objectMapper.createObjectNode().put("planId", plan.getId())
                .put("bodyHash", plan.getBodyHash()).put("distributionIdentity", plan.getDistributionIdentity())
                .put("confirmationScopeHash", confirmationHash(form));
        node.set("targets", objectMapper.valueToTree(facts.stream().map(value -> {
            ObjectNode target = objectMapper.createObjectNode()
                    .put("targetId", value.target().getId())
                    .put("packageVersionId", value.packageVersion().getId())
                    .put("payloadHash", value.packageVersion().getPayloadHash())
                    .put("platformKey", value.target().getPlatformKey());
            if (value.target().getTestGrantId() != null) {
                target.put("testGrantId", value.target().getTestGrantId());
            }
            if (value.packageVersion().getExecutionContractHash() != null) {
                target.put("executionContractHash", value.packageVersion().getExecutionContractHash());
            }
            return target;
        }).toList()));
        return boundedJson(node);
    }

    private String jobJson(TbPublishPlan plan, TargetFact fact, TbPublishTargetClaim claim) {
        ObjectNode input = objectMapper.createObjectNode().put("planId", plan.getId())
                .put("planTargetId", fact.target().getId()).put("packageVersionId", fact.packageVersion().getId())
                .put("claimId", claim.getId()).put("claimVersion", claim.getClaimVersion())
                .put("platformKey", fact.target().getPlatformKey())
                .put("adapterKey", fact.packageVersion().getAdapterKey())
                .put("actionType", fact.target().getDeliveryAction())
                .put("payloadHash", fact.packageVersion().getPayloadHash());
        if (fact.target().getTestGrantId() != null) {
            input.put("testGrantId", fact.target().getTestGrantId());
        }
        if (fact.packageVersion().getExecutionContractHash() != null) {
            input.put("executionContractHash", fact.packageVersion().getExecutionContractHash());
        }
        return boundedJson(input);
    }

    private String boundedJson(ObjectNode value) {
        try {
            String json = objectMapper.writeValueAsString(value);
            if (json.length() > MAX_REFERENCE_CHARS) throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
            return json;
        } catch (JsonProcessingException e) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
    }

    private void requirePermission(WorkspaceRequestContext context, WorkspacePermissionEnum permission) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), permission);
    }

    private record TargetFact(TbPublishPlanTarget target, TbPublishPackageVersion packageVersion,
            PublishPlanConfirmForm.Target selected) { }

    private record ConfirmationScope(Long workspaceId, Long planId, Long expectedPlanVersion,
            List<PublishPlanConfirmForm.Target> targets) { }
}
