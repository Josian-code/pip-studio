package com.pip.studio.module.publish.service;

import cn.hutool.crypto.digest.DigestUtil;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.publish.entity.TbPublishAttempt;
import com.pip.studio.module.publish.entity.TbPublishPackageVersion;
import com.pip.studio.module.publish.entity.TbPublishPlan;
import com.pip.studio.module.publish.entity.TbPublishPlanTarget;
import com.pip.studio.module.publish.entity.TbPublishTargetClaim;
import com.pip.studio.module.publish.entity.TbPublishReceipt;
import com.pip.studio.module.publish.mapper.TbPublishAttemptMapper;
import com.pip.studio.module.publish.mapper.TbPublishPackageVersionMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanTargetMapper;
import com.pip.studio.module.publish.mapper.TbPublishReceiptMapper;
import com.pip.studio.common.enums.PublishJobTypeEnum;
import com.pip.studio.common.enums.PublishPlanStatusEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.module.publish.mapper.TbPublishTargetClaimMapper;
import com.pip.studio.module.publish.service.adapter.LocalHandoff;
import com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import com.pip.studio.module.publish.model.dto.PublishDeliveryResultDTO;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * 发布 Attempt Owner。它负责把 Job 输入重新绑定到不可变包和当前 Claim 代次。
 */
@Service
@RequiredArgsConstructor
public class PublishAttemptOwnerService {
    /** Attempt 的外部执行中状态；完成写入只能从此状态转出。 */
    private static final String RUNNING = "running";
    /** 本版草稿协议的提交阶段。 */
    private static final String STEP_SUBMIT = "submit";
    /** 租约恢复已收尾后收到的执行器响应，只存证据，不代表 Claim 已核实。 */
    private static final String LATE_OBSERVATION = "lateDeliveryObservation";
    /** 客户端尚未确认交接；不能把 Worker 准备材料当作平台效果。 */
    private static final String HANDOFF_READY = "handoffReady";
    private final TbPublishPlanMapper planMapper;
    private final TbPublishPlanTargetMapper targetMapper;
    private final TbPublishPackageVersionMapper packageVersionMapper;
    private final TbPublishTargetClaimMapper claimMapper;
    private final TbPublishAttemptMapper attemptMapper;
    private final TbPublishReceiptMapper receiptMapper;
    private final ObjectMapper objectMapper;
    private final PublishProtocolExecutionService protocolExecution;
    /** 回执时间统一记录 UTC Instant，不能依赖 Worker 默认时区。 */
    private final Clock clock;

    /**
     * 无副作用核对 Job 输入、冻结包、Claim 和执行协议，供 Worker 在创建 Attempt 前确认能力。
     *
     * @param job 已领取的发布 Job
     * @param input Job 冻结输入
     * @return 供执行器匹配的不可变投递请求
     */
    @Transactional(readOnly = true)
    public PublishDeliveryRequestDTO preflight(JobRefDTO job, JsonNode input) {
        return prepare(job, input).request();
    }

    /**
     * 锁定发布事实并写入 running Attempt；调用方必须先完成执行器无副作用预检。
     */
    @Transactional(rollbackFor = Exception.class)
    public AttemptContext begin(JobRefDTO job, JsonNode input) {
        PreparedAttempt prepared = prepare(job, input);
        if (attemptMapper.existsForClaim(job.workspaceId(), prepared.claimId(), prepared.claimVersion())) {
            throw new BusinessException(com.pip.studio.common.code.Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        TbPublishAttempt attempt = new TbPublishAttempt();
        attempt.setId(IdWorker.getId());
        attempt.setWorkspaceId(job.workspaceId());
        attempt.setPublishPackageId(prepared.version().getPublishPackageId());
        attempt.setPackageVersionId(prepared.version().getId());
        attempt.setPlatformAccountId(prepared.target().getPlatformAccountId());
        attempt.setCommandId(job.commandId());
        attempt.setJobId(job.jobId());
        attempt.setClaimId(prepared.claimId());
        attempt.setClaimVersion(prepared.claimVersion());
        attempt.setAdapterKey(prepared.version().getAdapterKey());
        attempt.setTestGrantId(prepared.version().getTestGrantId());
        attempt.setActionType(prepared.request().actionType());
        attempt.setStep(STEP_SUBMIT);
        attempt.setIdempotencyKey(prepared.request().idempotencyKey());
        attempt.setStatus(RUNNING);
        attempt.setRequestJson("{}");
        attempt.setResponseJson("{}");
        attempt.setMetaJson("{}");
        attempt.setStartedTime(LocalDateTime.now());
        attempt.setCreateUserId(job.userId());
        attempt.setUpdateUserId(job.userId());
        if (attemptMapper.insert(attempt) != 1) {
            throw new BusinessException(com.pip.studio.common.code.Code.PUBLISH_PLAN_DATA_INVALID);
        }
        return new AttemptContext(attempt, prepared.request());
    }

    private PreparedAttempt prepare(JobRefDTO job, JsonNode input) {
        if (job == null || input == null || !input.isObject()) {
            throw new BusinessException(com.pip.studio.common.code.Code.PUBLISH_PLAN_DATA_INVALID);
        }
        Long planId = positive(input, "planId");
        Long targetId = positive(input, "planTargetId");
        Long versionId = positive(input, "packageVersionId");
        Long claimId = positive(input, "claimId");
        long claimVersion = input.path("claimVersion").asLong(-1L);
        TbPublishPlan plan = planMapper.lockById(job.workspaceId(), planId);
        TbPublishPlanTarget target = targetMapper.lockById(job.workspaceId(), planId, targetId);
        TbPublishPackageVersion version = packageVersionMapper.lockByTarget(job.workspaceId(), targetId, versionId);
        TbPublishTargetClaim claim = claimMapper.lockById(job.workspaceId(), claimId);
        if (plan == null || target == null || version == null || claim == null
                || !java.util.Objects.equals(target.getPlanId(), planId)
                || !PublishJobTypeEnum.PLAN_TARGET_DELIVER.getValue().equals(job.type())
                || !java.util.Objects.equals(job.accountId(), target.getPlatformAccountId())
                || !executablePlan(plan.getStatus())
                || !java.util.Objects.equals(target.getClaimId(), claimId)
                || !java.util.Objects.equals(version.getPlanTargetId(), targetId)
                || !java.util.Objects.equals(version.getPlatformAccountId(), target.getPlatformAccountId())
                || !java.util.Objects.equals(version.getTestGrantId(), target.getTestGrantId())
                || !java.util.Objects.equals(target.getTestGrantId(),
                        input.hasNonNull("testGrantId") ? positive(input, "testGrantId") : null)
                || !java.util.Objects.equals(job.userId(), plan.getCreateUserId())
                || !java.util.Objects.equals(claim.getClaimVersion(), claimVersion)
                || !java.util.Objects.equals(claim.getOwnerPlanTargetId(), targetId)
                || !java.util.Objects.equals(claim.getPlatformAccountId(), target.getPlatformAccountId())
                || !"reserved".equals(claim.getStatus())
                || !"ready".equals(version.getStatus())
                || !java.util.Objects.equals(target.getDeliveryAction(), input.path("actionType").asText(""))
                || !java.util.Objects.equals(version.getAdapterKey(), input.path("adapterKey").asText(""))
                || !java.util.Objects.equals(version.getPayloadHash(), input.path("payloadHash").asText(""))
                || version.getPayloadJson() == null || version.getMediaManifestJson() == null
                || !java.util.Objects.equals(version.getPayloadHash(), DigestUtil.sha256Hex(
                        version.getPayloadJson() + "\n" + version.getMediaManifestJson()))
                || !java.util.Objects.equals(version.getPlatformKey(), input.path("platformKey").asText(""))) {
            throw new BusinessException(com.pip.studio.common.code.Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        var executionSnapshot = protocolExecution.read(version);
        if (!java.util.Objects.equals(version.getExecutionContractHash(),
                input.hasNonNull("executionContractHash") ? input.path("executionContractHash").asText() : null)) {
            throw new BusinessException(com.pip.studio.common.code.Code.PUBLISH_EXECUTION_CONTRACT_CHANGED);
        }
        String idempotencyKey = "publish:" + job.workspaceId() + ":" + targetId + ":" + versionId;
        PublishDeliveryRequestDTO request = new PublishDeliveryRequestDTO(
                job.workspaceId(), job.userId(), planId, targetId, versionId, target.getPlatformAccountId(),
                target.getIdentityVersion(),
                version.getPlatformKey(), version.getSceneKey(), version.getSceneVersion(),
                version.getRuleBundleId(), version.getRuleHash(),
                payloadText(version.getPayloadJson(), "contentType"),
                payloadText(version.getPayloadJson(), "presentationSubtype"),
                version.getAdapterKey(), input.path("actionType").asText(""), version.getTestGrantId(),
                version.getPayloadJson(), version.getMediaManifestJson(), idempotencyKey,
                executionSnapshot, version.getExecutionContractHash());
        return new PreparedAttempt(plan, target, version, claim, claimId, claimVersion, request);
    }

    /**
     * 外部执行前在短事务内绑定当前 Worker 真正选中的执行器版本。旧 Attempt 不回填。
     *
     * @param context 已写入的 running Attempt
     * @param adapterVersion 执行器声明的正整数协议版本
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void bindAdapterVersion(AttemptContext context, int adapterVersion) {
        var row = context == null ? null : context.attempt();
        if (row == null || adapterVersion <= 0 || row.getAdapterKey() == null) {
            throw new BusinessException(com.pip.studio.common.code.Code.PUBLISH_PLAN_DATA_INVALID);
        }
        if (context.request().executionSnapshot() != null
                && context.request().executionSnapshot().adapterVersion() != adapterVersion) {
            throw new BusinessException(com.pip.studio.common.code.Code.PUBLISH_EXECUTION_CONTRACT_CHANGED);
        }
        int updated = attemptMapper.update(null, Wrappers.<TbPublishAttempt>lambdaUpdate()
                .eq(TbPublishAttempt::getWorkspaceId, row.getWorkspaceId())
                .eq(TbPublishAttempt::getId, row.getId())
                .eq(TbPublishAttempt::getJobId, row.getJobId())
                .eq(TbPublishAttempt::getAdapterKey, row.getAdapterKey())
                .eq(TbPublishAttempt::getStatus, RUNNING)
                .isNull(TbPublishAttempt::getAdapterVersion)
                .set(TbPublishAttempt::getAdapterVersion, adapterVersion));
        if (updated != 1) {
            throw new BusinessException(com.pip.studio.common.code.Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
    }

    /**
     * 在 Worker 的资格/租约复核短事务中记录受控资格用于外部副作用的时间；不调用平台。
     *
     * @param context 已绑定实际执行器版本的 running Attempt
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void markTestGrantEffectChecked(AttemptContext context) {
        var row = context == null ? null : context.attempt();
        if (row == null || context.request() == null || row.getTestGrantId() == null
                || !row.getTestGrantId().equals(context.request().testGrantId())
                || attemptMapper.markTestGrantEffectChecked(row.getWorkspaceId(), row.getId(),
                    row.getJobId(), row.getTestGrantId()) != 1) {
            throw new BusinessException(com.pip.studio.common.code.Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
    }

    /**
     * 原子保存 Attempt 与 Receipt，并以代次 CAS 更新 Claim。
     * 重复完成返回 false；旧代次结果可留证据，但不改写当前 Claim，也不授权完成当前 Job。
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean finish(AttemptContext context, com.pip.studio.module.publish.model.dto.PublishDeliveryResultDTO result) {
        TbPublishAttempt row = context == null ? null : context.attempt();
        if (row == null || result == null || context.request() == null) {
            throw new BusinessException(com.pip.studio.common.code.Code.PUBLISH_PLAN_DATA_INVALID);
        }
        return finishResult(row, context.request().platformKey(), result);
    }

    /**
     * 在恢复事务内为已锁定的 running Attempt 记录本地未知观测，复用正式结果写入语义。
     * 仅限 publish 模块内部调用；调用方已锁 Job 并复核过期、目标和代次。
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public boolean recordExpiredAttempt(TbPublishAttempt row, String platformKey) {
        if (row == null || !RUNNING.equals(row.getStatus()) || platformKey == null || platformKey.isBlank()) {
            throw new BusinessException(com.pip.studio.common.code.Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var evidence = objectMapper.createObjectNode().put("source", "staleLeaseRecovery")
                .put("externalEffectUnknown", true);
        return finishResult(row, platformKey, new PublishDeliveryResultDTO(false, true, row.getStep(),
                "Worker 租约过期，平台结果待核实", row.getExternalRefId(), evidence.toString()));
    }

    /** 原恢复 Owner 已证明隔离接力没有远端效果；仅收敛原代次，不新建 Attempt。 */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public boolean recordExpiredLocalHandoff(TbPublishAttempt row, String platformKey) {
        if (row == null || !RUNNING.equals(row.getStatus())
                || !(LocalHandoff.supports(platformKey, row.getAdapterKey())
                    || "test_handoff".equals(platformKey) && "test_handoff_adapter".equals(row.getAdapterKey())
                    && row.getTestGrantId() != null)
                || !PlatformDeliveryActionEnum.HANDOFF.getValue().equals(row.getActionType())
                || row.getTestGrantEffectCheckedAtUtc() != null
                || row.getExternalRefId() != null && !row.getExternalRefId().isBlank()) {
            throw new BusinessException(com.pip.studio.common.code.Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var evidence = objectMapper.createObjectNode().put("source", "staleLocalHandoffRecovery")
                .put("externalEffectUnknown", false).put("providerVerified", false);
        return finishResult(row, platformKey, new PublishDeliveryResultDTO(false, false, "handoffPrepare",
                "交接材料准备租约过期，未生成可用产物，请重新审阅后发起新的操作", null, evidence.toString()));
    }

    /** Attempt、Receipt 和 Claim 共用同一写入点，不修改外部平台。 */
    private boolean finishResult(TbPublishAttempt row, String platformKey, PublishDeliveryResultDTO result) {
        String status = result.success() ? "succeeded" : (result.externalEffectUnknown() ? "unknown" : "failed");
        // 不修改上下文中的实体：事务回滚后，后续补记必须重新依据数据库 running 状态。
        int finished = attemptMapper.update(null, Wrappers.<TbPublishAttempt>lambdaUpdate()
                .eq(TbPublishAttempt::getWorkspaceId, row.getWorkspaceId())
                .eq(TbPublishAttempt::getId, row.getId())
                .eq(TbPublishAttempt::getClaimId, row.getClaimId())
                .eq(TbPublishAttempt::getClaimVersion, row.getClaimVersion())
                .eq(TbPublishAttempt::getStatus, RUNNING)
                .set(TbPublishAttempt::getStatus, status)
                .set(TbPublishAttempt::getStep, result.step())
                .set(TbPublishAttempt::getExternalRefId, result.externalRefId())
                .set(TbPublishAttempt::getResponseJson, result.responseJson())
                .set(TbPublishAttempt::getErrorMessage, result.success() ? "" : result.message())
                .set(TbPublishAttempt::getFinishedTime, LocalDateTime.now())
                .set(TbPublishAttempt::getUpdateTime, LocalDateTime.now()));
        if (finished != 1) {
            recordLateObservation(row, platformKey, result);
            return false;
        }
        TbPublishReceipt receipt = new TbPublishReceipt();
        receipt.setId(IdWorker.getId());
        receipt.setWorkspaceId(row.getWorkspaceId());
        receipt.setPublishPackageId(row.getPublishPackageId());
        receipt.setPublishAttemptId(row.getId());
        receipt.setPlatformAccountId(row.getPlatformAccountId());
        receipt.setPlatformKey(platformKey);
        boolean handoffReady = result.success()
                && PlatformDeliveryActionEnum.HANDOFF.getValue().equals(row.getActionType());
        receipt.setReceiptType(handoffReady ? HANDOFF_READY
                : result.success() ? successMeaning(row.getActionType()) : "deliveryObservation");
        receipt.setExternalRefId(result.externalRefId());
        receipt.setStatus(result.success() ? "succeeded" : status);
        receipt.setReceiptJson(result.responseJson());
        receipt.setReceivedTime(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        receipt.setMetaJson("{}");
        receipt.setCreateUserId(row.getCreateUserId());
        receipt.setUpdateUserId(row.getUpdateUserId());
        if (receiptMapper.insert(receipt) != 1) {
            throw new BusinessException(com.pip.studio.common.code.Code.PUBLISH_PLAN_DATA_INVALID);
        }
        // 这里只证明服务端材料已就绪；客户端是否打开 App 需独立用户回报。
        if (handoffReady) return true;
        int affected;
        if (result.success()) {
            affected = claimMapper.markEffectRecorded(row.getWorkspaceId(), row.getClaimId(),
                    row.getClaimVersion(), receipt.getId());
        } else if (result.externalEffectUnknown()) {
            affected = claimMapper.markUnknown(row.getWorkspaceId(), row.getClaimId(),
                    row.getClaimVersion(), receipt.getId());
        } else {
            affected = claimMapper.releaseClaim(row.getWorkspaceId(), row.getClaimId(), row.getClaimVersion());
        }
        if (affected != 1) {
            // Claim 未接受本代结果时，Attempt 和回执也不能单独提交为终态。
            throw new BusinessException(com.pip.studio.common.code.Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        return true;
    }

    private String successMeaning(String action) {
        for (var value : PlatformDeliveryActionEnum.values()) {
            if (value.getValue().equals(action)) {
                return value.getSuccessMeaning();
            }
        }
        throw new BusinessException(com.pip.studio.common.code.Code.PUBLISH_PLAN_DATA_INVALID);
    }

    /** 锁住原 Attempt 后幂等留存晚到回执，既不覆盖 unknown，也不释放或推进 Claim。 */
    private void recordLateObservation(TbPublishAttempt row, String platformKey, PublishDeliveryResultDTO result) {
        var attempts = attemptMapper.lockByJob(row.getWorkspaceId(), row.getJobId());
        if (attempts.size() != 1) return;
        var current = attempts.getFirst();
        if (!java.util.Objects.equals(current.getId(), row.getId())
                || !java.util.Objects.equals(current.getDeleted(), 0)
                || !java.util.Objects.equals(current.getClaimId(), row.getClaimId())
                || !java.util.Objects.equals(current.getClaimVersion(), row.getClaimVersion())
                || !"unknown".equals(current.getStatus())) return;
        if (receiptMapper.exists(Wrappers.<TbPublishReceipt>lambdaQuery()
                .eq(TbPublishReceipt::getWorkspaceId, row.getWorkspaceId())
                .eq(TbPublishReceipt::getPublishAttemptId, row.getId())
                .eq(TbPublishReceipt::getReceiptType, LATE_OBSERVATION))) return;
        var receipt = new TbPublishReceipt();
        receipt.setId(IdWorker.getId());
        receipt.setWorkspaceId(row.getWorkspaceId());
        receipt.setPublishPackageId(current.getPublishPackageId());
        receipt.setPublishAttemptId(current.getId());
        receipt.setPlatformAccountId(current.getPlatformAccountId());
        receipt.setPlatformKey(platformKey);
        receipt.setReceiptType(LATE_OBSERVATION);
        receipt.setStatus(result.success() ? "succeeded" : result.externalEffectUnknown() ? "unknown" : "failed");
        receipt.setExternalRefId(result.externalRefId());
        receipt.setReceiptJson(result.responseJson());
        receipt.setReceivedTime(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        receipt.setMetaJson(objectMapper.createObjectNode().put("claimApplied", false).toString());
        receipt.setCreateUserId(current.getCreateUserId());
        receipt.setUpdateUserId(current.getUpdateUserId());
        if (receiptMapper.insert(receipt) != 1) {
            throw new BusinessException(com.pip.studio.common.code.Code.PUBLISH_PLAN_DATA_INVALID);
        }
    }

    private Long positive(JsonNode node, String field) {
        long value = node.path(field).asLong(-1L);
        if (value <= 0) throw new BusinessException(com.pip.studio.common.code.Code.PUBLISH_PLAN_DATA_INVALID);
        return value;
    }

    /** 一个目标的完成或未知不应阻止同计划其余已确认目标首次执行。 */
    private boolean executablePlan(String status) {
        return PublishPlanStatusEnum.RUNNING.getValue().equals(status)
                || PublishPlanStatusEnum.PARTIAL.getValue().equals(status)
                || PublishPlanStatusEnum.NEEDS_ATTENTION.getValue().equals(status);
    }

    private String payloadText(String payloadJson, String field) {
        try {
            JsonNode payload = objectMapper.readTree(payloadJson);
            String value = payload == null ? "" : payload.path(field).asText("");
            return value == null ? "" : value;
        } catch (Exception ignored) {
            return "";
        }
    }

    private record PreparedAttempt(
            TbPublishPlan plan,
            TbPublishPlanTarget target,
            TbPublishPackageVersion version,
            TbPublishTargetClaim claim,
            Long claimId,
            long claimVersion,
            PublishDeliveryRequestDTO request
    ) {}

    public record AttemptContext(TbPublishAttempt attempt, PublishDeliveryRequestDTO request) {}
}
