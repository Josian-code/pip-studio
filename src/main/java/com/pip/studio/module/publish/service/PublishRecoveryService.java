package com.pip.studio.module.publish.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.enums.PublishJobTypeEnum;
import com.pip.studio.common.enums.PublishPlanStatusEnum;
import com.pip.studio.common.enums.PublishRecoveryDispositionEnum;
import com.pip.studio.common.enums.PublishTargetClaimStatusEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.JobHandoffArtifactQueryService;
import com.pip.studio.module.account.service.PlatformRuleService;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.code.Code;
import com.pip.studio.module.publish.entity.TbPublishAttempt;
import com.pip.studio.module.publish.mapper.TbPublishPlanMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanTargetMapper;
import com.pip.studio.module.publish.mapper.TbPublishPackageVersionMapper;
import com.pip.studio.module.publish.mapper.TbPublishTargetClaimMapper;
import com.pip.studio.module.publish.mapper.TbPublishAttemptMapper;
import com.pip.studio.module.publish.mapper.TbPublishReceiptMapper;
import com.pip.studio.module.publish.entity.TbPublishReceipt;
import com.pip.studio.module.publish.entity.TbPublishPlanTarget;
import com.pip.studio.module.publish.entity.TbPublishPackageVersion;
import com.pip.studio.module.publish.entity.TbPublishPlan;
import com.pip.studio.module.publish.service.adapter.ArticleHandoffAdapter;
import com.pip.studio.module.publish.service.adapter.LocalHandoff;
import com.pip.studio.module.publish.service.adapter.PublishAdapterRegistry;
import com.pip.studio.module.publish.model.dto.PublishRecoveryDecisionDTO;
import com.pip.studio.module.publish.model.vo.PublishUnknownAttemptVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import java.util.List;
import java.util.Objects;

/** 发布恢复 Owner；读取未知结果并收尾过期执行，不调用平台或把未知伪装成成功。 */
@Service
@RequiredArgsConstructor
public class PublishRecoveryService {
    /** 未知结果游标查询单页最大数量。 */
    private static final int MAX_LIMIT = 100;
    /** 未知结果默认页大小。 */
    private static final int DEFAULT_LIMIT = 50;
    private final WorkspaceService workspaceService;
    private final TbPublishAttemptMapper attemptMapper;
    private final TbPublishTargetClaimMapper claimMapper;
    private final TbPublishPlanMapper planMapper;
    private final TbPublishPlanTargetMapper targetMapper;
    private final TbPublishPackageVersionMapper versionMapper;
    private final PublishAttemptOwnerService attemptOwnerService;
    private final JobHandoffArtifactQueryService handoffArtifacts;
    private final TbPublishReceiptMapper receipts;
    private final PlatformRuleService rules;
    private final PublishAdapterRegistry adapters;
    private final Environment environment;
    private final ObjectMapper mapper;
    /** 尚未完成外部效果记录的 Attempt 状态。 */
    private static final String RUNNING = "running";
    /** 交接清单 v1 的固定字段数量；未知字段不能成为可恢复成功。 */
    private static final int HANDOFF_MANIFEST_FIELDS = 23;
    /** 原材料、回执和媒体清单的当前版本。 */
    private static final long HANDOFF_MANIFEST_VERSION = 1;
    /** ready 回执仅含原产物 ID、指纹和未验证标识。 */
    private static final int HANDOFF_RECEIPT_FIELDS = 3;

    /**
     * 查询当前空间尚未核实的发布尝试，按 ID 游标分页。
     */
    public List<PublishUnknownAttemptVO> unknown(WorkspaceRequestContext context, Long afterId, Integer limit) {
        requirePermission(context);
        int size = limit == null ? DEFAULT_LIMIT : limit;
        if (size < 1 || size > MAX_LIMIT || afterId != null && afterId <= 0) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        return attemptMapper.listUnknown(context.getWorkspaceId(), afterId, size).stream()
                .map(row -> new PublishUnknownAttemptVO(
                id(row.getId()), id(row.getPublishPackageId()), id(row.getPlatformAccountId()),
                id(row.getClaimVersion()), row.getAdapterKey(), row.getStep(),
                row.getExternalRefId(), row.getIdempotencyKey(),
                row.getStartedTime(), row.getFinishedTime())).toList();
    }

    /**
     * 复核已锁定过期 Job 的冻结引用并作出恢复决策；必须加入 execution 的 Job 锁事务。
     * 只有所有状态下都没有 Attempt 才允许未开始重排。已有终态只复用，不重新调用平台。
     *
     * @param job execution 锁定并复查租约/取消后的真实任务引用，不接受用户输入
     * @param mayRequeue execution 根据取消和剩余次数算出的未开始重排资格
     * @return 原计划、尝试及恢复决策；关联或状态冲突抛错并回滚，不能解释为“未尝试”
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public PublishRecoveryDecisionDTO recoverExpiredJob(JobRefDTO job, boolean mayRequeue) {
        if (job == null || job.workspaceId() == null || job.jobId() == null || job.commandId() == null
                || !PublishJobTypeEnum.isPublishJob(job.type())) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        JsonNode input = JsonPayloads.parseJson(job.inputJson());
        Long planId = positive(input, "planId");
        Long targetId = positive(input, "planTargetId");
        Long versionId = positive(input, "packageVersionId");
        Long claimId = positive(input, "claimId");
        Long claimVersion = positive(input, "claimVersion");
        var plan = planMapper.lockById(job.workspaceId(), planId);
        var target = targetMapper.lockById(job.workspaceId(), planId, targetId);
        var version = versionMapper.lockByTarget(job.workspaceId(), targetId, versionId);
        if (plan == null || target == null || version == null
                || !Objects.equals(plan.getDeleted(), 0)
                || !Objects.equals(plan.getCreateUserId(), job.userId())
                || !Objects.equals(target.getPlatformAccountId(), job.accountId())
                || !Objects.equals(target.getClaimId(), claimId)
                || !Objects.equals(target.getPublishPackageId(), version.getPublishPackageId())
                || !Objects.equals(version.getPlatformAccountId(), job.accountId())
                || !Objects.equals(version.getPlatformKey(), target.getPlatformKey())
                || !Objects.equals(target.getPlatformKey(), input.path("platformKey").asText())
                || !Objects.equals(version.getPayloadHash(), input.path("payloadHash").asText())
                || !Objects.equals(target.getDeliveryAction(), input.path("actionType").asText())
                || !Objects.equals(version.getAdapterKey(), input.path("adapterKey").asText())
                || !Objects.equals(job.jobKey(), PublishJobTypeEnum.targetJobKey(planId, targetId, versionId))) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        var attempts = attemptMapper.lockByJob(job.workspaceId(), job.jobId());
        if (attempts.size() > 1) throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        if (!attempts.isEmpty()) {
            TbPublishAttempt attempt = attempts.getFirst();
            if (!Objects.equals(attempt.getDeleted(), 0)
                    || !Objects.equals(attempt.getPackageVersionId(), versionId)
                    || !Objects.equals(attempt.getPublishPackageId(), target.getPublishPackageId())
                    || !Objects.equals(attempt.getCommandId(), job.commandId())
                    || !Objects.equals(attempt.getPlatformAccountId(), job.accountId())
                    || !Objects.equals(attempt.getClaimId(), claimId)
                    || !Objects.equals(attempt.getClaimVersion(), claimVersion)
                    || !Objects.equals(attempt.getActionType(), target.getDeliveryAction())
                    || !Objects.equals(attempt.getAdapterKey(), version.getAdapterKey())
                    || !Objects.equals(attempt.getTestGrantId(), version.getTestGrantId())
                    || !Objects.equals(version.getTestGrantId(), target.getTestGrantId())) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            }
            if (PlatformDeliveryActionEnum.HANDOFF.getValue().equals(attempt.getActionType())) {
                requireHandoffEvidence(job, attempt, version, target, plan);
            }
            if (!RUNNING.equals(attempt.getStatus())) {
                var disposition = switch (attempt.getStatus()) {
                    case "succeeded" -> PublishRecoveryDispositionEnum.SUCCEEDED;
                    case "failed" -> PublishRecoveryDispositionEnum.FAILED;
                    case "unknown" -> PublishRecoveryDispositionEnum.UNKNOWN;
                    default -> throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
                };
                return new PublishRecoveryDecisionDTO(planId, attempt.getId(), disposition);
            }
        }
        // 锁序与正常完成一致：先 Attempt 再 Claim。任何代次或身份不一致都保留占用。
        var claim = claimMapper.lockById(job.workspaceId(), claimId);
        if (claim == null || !Objects.equals(claim.getClaimVersion(), claimVersion)
                || !Objects.equals(claim.getOwnerPlanTargetId(), targetId)
                || !Objects.equals(claim.getPlatformAccountId(), job.accountId())
                || !Objects.equals(claim.getIdentityVersion(), target.getIdentityVersion())
                || !PublishTargetClaimStatusEnum.RESERVED.getValue().equals(claim.getStatus())) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        if (!attempts.isEmpty()) {
            var attempt = attempts.getFirst();
            if (localHandoffWithoutRemoteEffect(target, version, attempt)) {
                if (!attemptOwnerService.recordExpiredLocalHandoff(attempt, target.getPlatformKey())) {
                    throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
                }
                return new PublishRecoveryDecisionDTO(planId, attempt.getId(), PublishRecoveryDispositionEnum.FAILED);
            }
            if (!attemptOwnerService.recordExpiredAttempt(attempt, target.getPlatformKey())) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            }
            return new PublishRecoveryDecisionDTO(planId, attempt.getId(), PublishRecoveryDispositionEnum.UNKNOWN);
        }
        // 同代次其他 Job 有任何 Attempt 也不允许重排；逻辑删除不恢复发送资格。
        if (attemptMapper.existsForClaim(job.workspaceId(), claimId, claimVersion)) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        if (mayRequeue) {
            if (!"ready".equals(version.getStatus())
                    || !(PublishPlanStatusEnum.RUNNING.getValue().equals(plan.getStatus())
                        || PublishPlanStatusEnum.PARTIAL.getValue().equals(plan.getStatus())
                        || PublishPlanStatusEnum.NEEDS_ATTENTION.getValue().equals(plan.getStatus()))) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            }
            return new PublishRecoveryDecisionDTO(planId, null, PublishRecoveryDispositionEnum.REQUEUE_UNSTARTED);
        }
        // Job 锁排除了并发 begin；从未有 Attempt 才能在取消/次数耗尽时释放。
        if (claimMapper.releaseClaim(job.workspaceId(), claimId, claimVersion) != 1) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        return new PublishRecoveryDecisionDTO(planId, null, PublishRecoveryDispositionEnum.FAILED);
    }

    /** 先拒绝混合产物/回执状态，不能把损坏资料解释为未开始并释放占用。 */
    private void requireHandoffEvidence(JobRefDTO job, TbPublishAttempt attempt, TbPublishPackageVersion version,
            TbPublishPlanTarget target, TbPublishPlan plan) {
        var artifact = handoffArtifacts.find(job.workspaceId(), job.jobId());
        var ready = receipts.selectList(Wrappers.<TbPublishReceipt>lambdaQuery()
                .eq(TbPublishReceipt::getWorkspaceId, job.workspaceId())
                .eq(TbPublishReceipt::getPublishAttemptId, attempt.getId())
                .eq(TbPublishReceipt::getReceiptType, "handoffReady").last("LIMIT 2"));
        if (!"succeeded".equals(attempt.getStatus())) {
            if (artifact != null || !ready.isEmpty()) throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            return;
        }
        if (artifact == null || ready.size() != 1 || !Objects.equals(artifact.commandId(), job.commandId())) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var receipt = ready.getFirst();
        var evidence = strictObject(receipt.getReceiptJson());
        var manifest = strictObject(artifact.payloadJson());
        if (!Objects.equals(receipt.getDeleted(), 0) || !"succeeded".equals(receipt.getStatus())
                || !Objects.equals(receipt.getPublishPackageId(), version.getPublishPackageId())
                || !Objects.equals(receipt.getPlatformAccountId(), job.accountId())
                || !Objects.equals(receipt.getPlatformKey(), version.getPlatformKey())
                || evidence == null || !evidence.isObject() || evidence.size() != HANDOFF_RECEIPT_FIELDS || manifest == null
                || !evidence.path("artifactHash").isTextual() || !evidence.path("artifactId").isTextual()
                || !evidence.path("providerVerified").isBoolean() || evidence.path("providerVerified").booleanValue()
                || !artifact.checksum().equals(evidence.path("artifactHash").asText())
                || !artifact.artifactId().toString().equals(evidence.path("artifactId").asText())
                || manifest.size() != HANDOFF_MANIFEST_FIELDS || !sameLong(manifest, "schemaVersion", HANDOFF_MANIFEST_VERSION)
                || !sameLong(manifest, "workspaceId", job.workspaceId())
                || !sameLong(manifest, "planId", plan.getId())
                || !sameLong(manifest, "planTargetId", target.getId())
                || !sameLong(manifest, "publishPackageId", version.getPublishPackageId())
                || !sameLong(manifest, "jobId", job.jobId())
                || !sameLong(manifest, "attemptId", attempt.getId())
                || !sameLong(manifest, "packageVersionId", version.getId())
                || !sameLong(manifest, "platformAccountId", job.accountId())
                || target.getIdentityVersion() == null
                || !sameLong(manifest, "identityVersion", target.getIdentityVersion().longValue())
                || !sameLong(manifest, "sceneVersion", version.getSceneVersion())
                || !sameLong(manifest, "ruleBundleId", version.getRuleBundleId())
                || attempt.getAdapterVersion() == null
                || !sameLong(manifest, "adapterVersion", attempt.getAdapterVersion().longValue())
                || !sameLong(manifest, "contentBodyId", version.getContentBodyId())
                || !sameText(manifest, "contentBodyHash", plan.getBodyHash())
                || !sameText(manifest, "platformKey", version.getPlatformKey())
                || !sameText(manifest, "sceneKey", version.getSceneKey())
                || !sameText(manifest, "ruleHash", version.getRuleHash())
                || !sameText(manifest, "adapterKey", version.getAdapterKey())
                || !sameText(manifest, "payloadHash", version.getPayloadHash())
                || !manifest.path("providerVerified").isBoolean() || manifest.path("providerVerified").booleanValue()) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        requireOriginalHandoffProjection(manifest, version);
    }

    /** 恢复仅比较原冻结投影，不读媒体字节或用当前规则重新投影。 */
    private void requireOriginalHandoffProjection(JsonNode manifest, TbPublishPackageVersion version) {
        var payload = strictObject(version.getPayloadJson());
        var media = strictObject(version.getMediaManifestJson());
        if (!Objects.equals(version.getPayloadHash(), cn.hutool.crypto.digest.DigestUtil.sha256Hex(
                version.getPayloadJson() + "\n" + version.getMediaManifestJson()))
                || !payload.path("fields").isObject() || !payload.path("fields").equals(manifest.path("fields"))
                || !sameLong(media, "schemaVersion", (long) PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION))
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        var expected = mapper.createArrayNode();
        media.fields().forEachRemaining(role -> {
            if ("schemaVersion".equals(role.getKey())) return;
            if (!role.getValue().isArray()) throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            int index = 0;
            for (var image : role.getValue()) {
                if (!image.isObject() || image.size() != 6) throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
                var entry = image.deepCopy();
                ((com.fasterxml.jackson.databind.node.ObjectNode) entry).put("role", role.getKey()).put("position", index++);
                expected.add(entry);
            }
        });
        boolean textArticle = ArticleHandoffAdapter.matches(version.getPlatformKey(), version.getAdapterKey(), version.getSceneKey())
                && sameText(payload, "contentType", "article") && sameText(payload, "presentationSubtype", "richArticle")
                && payload.at("/fields/title").isTextual() && payload.at("/fields/content").isTextual() && media.size() == 1;
        if (expected.isEmpty() && !textArticle || !expected.equals(manifest.path("media"))) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
    }

    private JsonNode strictObject(String json) {
        try {
            var value = mapper.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(json);
            if (value != null && value.isObject()) return value;
        } catch (java.io.IOException | IllegalArgumentException exception) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
    }

    private boolean sameLong(JsonNode value, String key, Long expected) {
        var node = value.path(key);
        return expected != null && node.isIntegralNumber() && node.canConvertToLong() && node.longValue() == expected;
    }

    private boolean sameText(JsonNode value, String key, String expected) {
        var node = value.path(key);
        return expected != null && node.isTextual() && expected.equals(node.textValue());
    }

    private boolean localHandoffWithoutRemoteEffect(TbPublishPlanTarget target,
            TbPublishPackageVersion version, TbPublishAttempt attempt) {
        boolean local = LocalHandoff.supports(target.getPlatformKey(), attempt.getAdapterKey());
        boolean fixture = environment.acceptsProfiles(Profiles.of("test & !prod"))
                && "test_handoff".equals(target.getPlatformKey())
                && "test_handoff_adapter".equals(attempt.getAdapterKey()) && attempt.getTestGrantId() != null;
        if ((!local && !fixture)
                || !Objects.equals(target.getPlatformKey(), version.getPlatformKey())
                || !Objects.equals(attempt.getAdapterKey(), version.getAdapterKey())
                || !PlatformDeliveryModeEnum.CLIENT_HANDOFF.getValue().equals(target.getDeliveryMode())
                || !PlatformDeliveryActionEnum.HANDOFF.getValue().equals(attempt.getActionType())
                || attempt.getTestGrantEffectCheckedAtUtc() != null
                || attempt.getExternalRefId() != null && !attempt.getExternalRefId().isBlank()
                || version.getProtocolBindingSnapshotJson() != null || version.getExecutionContractHash() != null) return false;
        var rule = rules.rule(version.getRuleBundleId());
        var spec = rule.spec();
        var descriptor = adapters.descriptor(attempt.getAdapterKey());
        return Objects.equals(rule.ruleHash(), version.getRuleHash())
                && Objects.equals(rule.sceneKey(), target.getSceneKey())
                && spec.schemaVersion() == 1 && spec.protocolBinding() == null
                && Objects.equals(spec.adapterKey(), attempt.getAdapterKey()) && spec.requiredScopes().isEmpty()
                && (local ? LocalHandoff.supports(target.getPlatformKey(), attempt.getAdapterKey(), spec.connectionStrategyKey())
                        : "test_handoff_manual".equals(spec.connectionStrategyKey()))
                && descriptor != null && descriptor.version() == 1
                && (attempt.getAdapterVersion() == null || attempt.getAdapterVersion() == 1);
    }

    private Long positive(JsonNode input, String field) {
        JsonNode value = input == null ? null : input.get(field);
        if (value == null || !value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() <= 0) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        return value.longValue();
    }

    private void requirePermission(WorkspaceRequestContext context) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_READ);
    }

    private String id(Long value) {
        return value == null ? null : value.toString();
    }
}
