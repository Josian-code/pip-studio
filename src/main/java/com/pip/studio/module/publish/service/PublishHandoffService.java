package com.pip.studio.module.publish.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.enums.PublishTargetClaimStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.content.service.ContentRevisionService;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.JobHandoffArtifactQueryService;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.publish.model.dto.PublishHandoffArtifactDTO;
import com.pip.studio.module.publish.service.adapter.ArticleHandoffAdapter;
import com.pip.studio.module.publish.model.vo.PublishHandoffArtifactVO;
import com.pip.studio.module.publish.model.vo.PublishPackageReviewVO;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.publish.entity.TbPublishReceipt;
import com.pip.studio.module.publish.mapper.TbPublishAttemptMapper;
import com.pip.studio.module.publish.mapper.TbPublishPackageVersionMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanTargetMapper;
import com.pip.studio.module.publish.mapper.TbPublishReceiptMapper;
import com.pip.studio.module.publish.mapper.TbPublishTargetClaimMapper;
import com.pip.studio.module.publish.model.form.PublishHandoffAcknowledgeForm;
import com.pip.studio.module.publish.model.vo.PublishHandoffAcknowledgeVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** 客户端接力的用户回报 Owner；不伪造平台验签、已公开或预选账号的外部身份。 */
@Service
@RequiredArgsConstructor
public class PublishHandoffService {
    /** Worker 准备完成的本地材料回执。 */
    private static final String READY = "handoffReady";
    /** 用户确认交接后的回执类型。 */
    private static final String HANDED_OFF = PlatformDeliveryActionEnum.HANDOFF.getSuccessMeaning();
    /** 当前用户回报的证据等级。 */
    private static final String USER_REPORTED = "userReported";
    /** 与冻结包预览共享的有限媒体上限。 */
    private static final int MAX_IMAGES = 41;
    /** 唯一当前交接材料版本；未知版本拒绝，不读当前工作稿替代。 */
    private static final int MANIFEST_VERSION = 1;
    /** ready 回执只包含原产物定位、摘要及未验证标记。 */
    private static final int READY_RECEIPT_FIELDS = 3;

    private final WorkspaceService workspace;
    private final TbPublishPlanMapper plans;
    private final TbPublishPlanTargetMapper targets;
    private final TbPublishPackageVersionMapper versions;
    private final TbPublishAttemptMapper attempts;
    private final TbPublishTargetClaimMapper claims;
    private final TbPublishReceiptMapper receipts;
    private final PublishPlanStatusService planStatus;
    private final CommandService commands;
    private final AuditLogService audit;
    private final JobHandoffArtifactQueryService artifacts;
    private final ContentRevisionService revisions;
    private final ImmutableImageService images;
    private final PublishExecutionEligibilityService eligibility;
    private final PublishProtocolExecutionService protocol;
    private final ObjectMapper mapper;
    private final PlatformTransactionManager transactionManager;

    /**
     * 在原投递 Job 租约事务中由冻结包构造清单，无上传/出站或素材字节读取。
     * @param job execution 已锁定并复核的原运行任务
     * @param attempt 原 Attempt Owner 的冻结请求
     * @return 完整交接清单，后续由 execution 与 ready/Job 终态同事务登记
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public PublishHandoffArtifactDTO manifest(JobRefDTO job, PublishAttemptOwnerService.AttemptContext attempt) {
        if (job == null || attempt == null || attempt.request() == null || attempt.attempt() == null
                || !"running".equals(job.status())
                || !Objects.equals(job.jobId(), attempt.attempt().getJobId())
                || !Objects.equals(job.workspaceId(), attempt.request().workspaceId())
                || !Objects.equals(job.userId(), attempt.request().operatorUserId())
                || !Objects.equals(job.commandId(), attempt.attempt().getCommandId())) throw invalid();
        var request = attempt.request();
        var row = attempts.selectById(attempt.attempt().getId());
        var version = versions.selectById(request.packageVersionId());
        if (row == null || !"running".equals(row.getStatus()) || row.getAdapterVersion() == null
                || row.getAdapterVersion() <= 0 || !Objects.equals(row.getWorkspaceId(), job.workspaceId())
                || !Objects.equals(row.getJobId(), job.jobId())
                || !Objects.equals(row.getPackageVersionId(), request.packageVersionId())
                || !Objects.equals(row.getAdapterKey(), request.adapterKey())
                || !PlatformDeliveryActionEnum.HANDOFF.getValue().equals(row.getActionType())) throw invalid();
        protocol.requireRequest(version, request);
        var context = WorkspaceRequestContext.builder().workspaceId(job.workspaceId())
                .operatorUserId(job.userId()).requestSource("job").build();
        // 锁住资格直到本地材料事实提交，但不把它记作远端副作用。
        eligibility.requireEligible(request, true);
        return build(context, request.planId(), request.planTargetId(), request.identityVersion(), row, version);
    }

    /**
     * 受权读取原持久交接清单，不创建任务、不重建清单、不修改当前资格。
     * @param context 当前空间与成员
     * @param planId 原计划
     * @param targetId 原目标
     * @param attemptId 原尝试
     * @return 脱敏展示与原素材证据，所有 bigint 转为字符串
     */
    public PublishHandoffArtifactVO detail(WorkspaceRequestContext context, Long planId, Long targetId, Long attemptId) {
        var ref = read(context, planId, targetId, attemptId);
        var value = ref.manifest();
        var fields = new ArrayList<PublishPackageReviewVO.FieldVO>();
        value.fields().fields().forEachRemaining(field -> fields.add(new PublishPackageReviewVO.FieldVO(
                field.getKey(), field.getValue().isTextual() ? field.getValue().textValue() : field.getValue().toString())));
        var media = value.media().stream().map(image -> new PublishPackageReviewVO.ImageVO(image.role(),
                image.position(), image.assetId().toString(), image.checksum(), image.contentType(), image.sizeBytes(),
                image.width(), image.height())).toList();
        return new PublishHandoffArtifactVO(ref.artifact().artifactId().toString(), ref.artifact().checksum(),
                value.workspaceId().toString(), planId.toString(), targetId.toString(), attemptId.toString(), value.jobId().toString(),
                value.packageVersionId().toString(), value.platformAccountId().toString(), value.platformKey(),
                value.sceneKey(), List.copyOf(fields), media, false);
    }

    /**
     * 下载原产物的原样 JSON；鉴权/证据核查与详情相同，不拼接任意对象地址。
     * @param context 当前空间与成员
     * @param planId 原计划
     * @param targetId 原目标
     * @param attemptId 原尝试
     * @return 与持久指纹对应的 UTF-8 字节
     */
    public byte[] download(WorkspaceRequestContext context, Long planId, Long targetId, Long attemptId) {
        return read(context, planId, targetId, attemptId).artifact().payloadJson().getBytes(StandardCharsets.UTF_8);
    }

    private record HandoffRead(com.pip.studio.module.execution.model.dto.JobHandoffArtifactRefDTO artifact,
            PublishHandoffArtifactDTO manifest) {}

    private HandoffRead read(WorkspaceRequestContext context, Long planId, Long targetId, Long attemptId) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null
                || planId == null || planId <= 0 || targetId == null || targetId <= 0
                || attemptId == null || attemptId <= 0) throw invalid();
        workspace.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.PUBLISH_READ);
        var plan = plans.selectById(planId);
        var target = targets.selectById(targetId);
        var attempt = attempts.selectById(attemptId);
        var version = attempt == null ? null : versions.selectById(attempt.getPackageVersionId());
        if (plan == null || target == null || attempt == null || version == null
                || !Objects.equals(plan.getWorkspaceId(), context.getWorkspaceId())
                || !Objects.equals(target.getWorkspaceId(), context.getWorkspaceId())
                || !Objects.equals(attempt.getWorkspaceId(), context.getWorkspaceId())
                || !Objects.equals(version.getWorkspaceId(), context.getWorkspaceId())
                || !Objects.equals(plan.getDeleted(), 0) || !Objects.equals(target.getDeleted(), 0)
                || !Objects.equals(attempt.getDeleted(), 0) || !Objects.equals(version.getDeleted(), 0)
                || !Objects.equals(target.getPlanId(), planId) || !Objects.equals(version.getPlanTargetId(), targetId)
                || attempt.getCommandId() == null
                || !Objects.equals(attempt.getCreateUserId(), plan.getCreateUserId())
                || !Objects.equals(attempt.getClaimId(), target.getClaimId())
                || !Objects.equals(attempt.getPublishPackageId(), target.getPublishPackageId())
                || !Objects.equals(version.getPublishPackageId(), attempt.getPublishPackageId())
                || !Objects.equals(attempt.getPlatformAccountId(), target.getPlatformAccountId())
                || !Objects.equals(version.getPlatformAccountId(), target.getPlatformAccountId())
                || !Objects.equals(version.getPlatformKey(), target.getPlatformKey())
                || !"succeeded".equals(attempt.getStatus()) || !isHandoff(target.getDeliveryMode(), attempt.getActionType())
                || !PlatformDeliveryActionEnum.HANDOFF.getValue().equals(target.getDeliveryAction())) throw invalid();
        var artifact = artifacts.find(context.getWorkspaceId(), attempt.getJobId());
        if (artifact == null || !Objects.equals(artifact.commandId(), attempt.getCommandId())) throw invalid();
        PublishHandoffArtifactDTO manifest;
        try {
            manifest = mapper.readerFor(PublishHandoffArtifactDTO.class)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readValue(artifact.payloadJson());
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw invalid();
        }
        var expected = build(context, planId, targetId, target.getIdentityVersion(), attempt, version);
        if (!expected.equals(manifest)) throw invalid();
        var ready = readyReceipt(context.getWorkspaceId(), attemptId);
        if (ready == null || !Objects.equals(ready.getPublishPackageId(), version.getPublishPackageId())
                || !Objects.equals(ready.getPlatformAccountId(), version.getPlatformAccountId())
                || !Objects.equals(ready.getPlatformKey(), version.getPlatformKey())) throw invalid();
        var receipt = readReadyEvidence(ready.getReceiptJson());
        if (receipt.size() != READY_RECEIPT_FIELDS
                || !receipt.path("artifactHash").isTextual() || !receipt.path("artifactId").isTextual()
                || !Objects.equals(receipt.path("artifactHash").textValue(), artifact.checksum())
                || !Objects.equals(receipt.path("artifactId").textValue(), artifact.artifactId().toString())
                || !receipt.path("providerVerified").isBoolean() || receipt.path("providerVerified").booleanValue()) throw invalid();
        return new HandoffRead(artifact, manifest);
    }

    /** 原回执必须是单一 JSON 对象；不接受尾随对象或宽松解析后的局部证据。 */
    private JsonNode readReadyEvidence(String json) {
        try {
            JsonNode evidence = mapper.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(json);
            if (evidence != null && evidence.isObject()) return evidence;
        } catch (java.io.IOException | IllegalArgumentException exception) {
            throw invalid();
        }
        throw invalid();
    }

    private PublishHandoffArtifactDTO build(WorkspaceRequestContext context, Long planId, Long targetId,
            Integer identityVersion, com.pip.studio.module.publish.entity.TbPublishAttempt attempt,
            com.pip.studio.module.publish.entity.TbPublishPackageVersion version) {
        var plan = plans.selectById(planId);
        if (plan == null || !Objects.equals(plan.getWorkspaceId(), context.getWorkspaceId())
                || identityVersion == null || identityVersion <= 0 || attempt.getAdapterVersion() == null
                || attempt.getAdapterVersion() <= 0 || !Objects.equals(version.getAdapterKey(), attempt.getAdapterKey())
                || !Objects.equals(version.getWorkspaceId(), context.getWorkspaceId())
                || !Objects.equals(version.getContentBodyId(), plan.getContentBodyId())) throw invalid();
        var frozen = revisions.frozenReference(context, version.getContentBodyId());
        if (!Objects.equals(frozen.bodyHash(), plan.getBodyHash())) throw invalid();
        var payload = JsonPayloads.parseJson(version.getPayloadJson());
        var manifest = JsonPayloads.parseJson(version.getMediaManifestJson());
        if (payload == null || manifest == null || !payload.path("fields").isObject() || !manifest.isObject()
                || !manifest.path("schemaVersion").isIntegralNumber()
                || manifest.path("schemaVersion").intValue() != PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION
                || !Objects.equals(version.getPayloadHash(), cn.hutool.crypto.digest.DigestUtil.sha256Hex(
                    version.getPayloadJson() + "\n" + version.getMediaManifestJson()))) throw invalid();
        var media = new ArrayList<PublishHandoffArtifactDTO.Media>();
        manifest.fields().forEachRemaining(role -> {
            if ("schemaVersion".equals(role.getKey())) return;
            if (!role.getValue().isArray() || media.size() + role.getValue().size() > MAX_IMAGES) throw invalid();
            int position = 0;
            for (JsonNode image : role.getValue()) {
                if (!image.isObject() || image.size() != 6 || !image.path("assetId").isIntegralNumber()
                        || !image.path("assetId").canConvertToLong() || !image.path("checksum").isTextual()) throw invalid();
                var original = images.reference(context, image.path("assetId").longValue());
                if (!original.checksum().equals(image.path("checksum").textValue())
                        || !original.contentType().equals(image.path("contentType").asText())
                        || original.sizeBytes() != image.path("sizeBytes").asLong(-1)
                        || original.width() != image.path("width").asInt(-1)
                        || original.height() != image.path("height").asInt(-1)) throw invalid();
                media.add(new PublishHandoffArtifactDTO.Media(original.assetId(), role.getKey(), position++,
                        original.checksum(), original.contentType(), original.sizeBytes(), original.width(), original.height()));
            }
        });
        if (ArticleHandoffAdapter.matches(version.getPlatformKey(), version.getAdapterKey(), version.getSceneKey())) {
            if (!"article".equals(payload.path("contentType").textValue())
                    || !"richArticle".equals(payload.path("presentationSubtype").textValue())
                    || !payload.at("/fields/title").isTextual() || !payload.at("/fields/content").isTextual()
                    || media.stream().anyMatch(image -> !"cover".equals(image.role()) && !"inlineImages".equals(image.role()))
                    || media.isEmpty() && manifest.size() != 1) throw invalid();
        } else if (media.isEmpty()) throw invalid();
        return new PublishHandoffArtifactDTO(MANIFEST_VERSION, context.getWorkspaceId(), planId, targetId,
                version.getPublishPackageId(), version.getId(), attempt.getId(), attempt.getJobId(), version.getPlatformKey(),
                version.getPlatformAccountId(), identityVersion, version.getSceneKey(), version.getSceneVersion(),
                version.getRuleBundleId(), version.getRuleHash(), version.getAdapterKey(), attempt.getAdapterVersion(),
                frozen.contentBodyId(), frozen.bodyHash(), version.getPayloadHash(), payload.path("fields").deepCopy(),
                List.copyOf(media), false);
    }

    private TbPublishReceipt readyReceipt(Long workspaceId, Long attemptId) {
        var rows = receipts.selectList(Wrappers.<TbPublishReceipt>lambdaQuery()
                .eq(TbPublishReceipt::getWorkspaceId, workspaceId).eq(TbPublishReceipt::getPublishAttemptId, attemptId)
                .eq(TbPublishReceipt::getReceiptType, READY).last("LIMIT 2"));
        if (rows.isEmpty()) return null;
        if (rows.size() != 1 || !"succeeded".equals(rows.getFirst().getStatus())) throw invalid();
        return rows.getFirst();
    }

    private boolean isHandoff(String mode, String action) {
        return PlatformDeliveryModeEnum.CLIENT_HANDOFF.getValue().equals(mode)
                && PlatformDeliveryActionEnum.HANDOFF.getValue().equals(action);
    }

    private BusinessException invalid() { return new BusinessException(Code.PUBLISH_DELIVERY_EVIDENCE_INVALID); }

    /**
     * 用户在客户端操作后报告已交接；仅凭此报告不能证明平台账号或公开发布。
     * @param context 当前成员身份
     * @param form 原计划、目标和已准备材料的 Attempt
     * @return 用户报告回执，重复同一请求返回原回执
     */
    public PublishHandoffAcknowledgeVO acknowledge(WorkspaceRequestContext context,
            PublishHandoffAcknowledgeForm form) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null
                || form == null || !Objects.equals(context.getWorkspaceId(), form.workspaceId())
                || form.planId() == null || form.planTargetId() == null || form.attemptId() == null
                || form.planId() <= 0 || form.planTargetId() <= 0 || form.attemptId() <= 0) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        workspace.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_WRITE);
        var transactions = new TransactionTemplate(transactionManager);
        var existing = transactions.execute(status -> acknowledgeLocked(context, form, false));
        if (existing != null) return existing;
        var original = read(context, form.planId(), form.planTargetId(), form.attemptId());
        // 对象读取不能包进发布数据库事务；事务内还会复核原资格与证据。
        for (var image : original.manifest().media()) {
            images.read(context, image.assetId(), image.checksum());
        }
        return transactions.execute(status -> acknowledgeLocked(context, form, true));
    }

    private PublishHandoffAcknowledgeVO acknowledgeLocked(WorkspaceRequestContext context,
            PublishHandoffAcknowledgeForm form, boolean execute) {
        var plan = plans.lockById(form.workspaceId(), form.planId());
        var target = targets.lockById(form.workspaceId(), form.planId(), form.planTargetId());
        var attempt = attempts.lockById(form.workspaceId(), form.attemptId());
        var version = attempt == null ? null : versions.lockByTarget(form.workspaceId(),
                form.planTargetId(), attempt.getPackageVersionId());
        var claim = attempt == null ? null : claims.lockById(form.workspaceId(), attempt.getClaimId());
        if (plan == null || target == null || version == null || claim == null
                || !Objects.equals(plan.getDeleted(), 0) || !Objects.equals(target.getDeleted(), 0)
                || !Objects.equals(version.getDeleted(), 0) || !Objects.equals(claim.getDeleted(), 0)
                || !Objects.equals(plan.getCreateUserId(), context.getOperatorUserId())
                || !Objects.equals(target.getPublishPackageId(), attempt.getPublishPackageId())
                || !Objects.equals(version.getPublishPackageId(), attempt.getPublishPackageId())
                || !Objects.equals(target.getClaimId(), claim.getId())
                || !Objects.equals(target.getPlatformAccountId(), attempt.getPlatformAccountId())
                || !Objects.equals(version.getPlatformAccountId(), attempt.getPlatformAccountId())
                || !Objects.equals(claim.getPlatformAccountId(), attempt.getPlatformAccountId())
                || !Objects.equals(claim.getClaimVersion(), attempt.getClaimVersion())
                || !Objects.equals(claim.getOwnerPlanTargetId(), target.getId())
                || !Objects.equals(claim.getPlatformKey(), target.getPlatformKey())
                || !Objects.equals(version.getPlatformKey(), target.getPlatformKey())
                || !Objects.equals(attempt.getAdapterKey(), version.getAdapterKey())
                || attempt.getCommandId() == null
                || !Objects.equals(attempt.getCreateUserId(), plan.getCreateUserId())
                || !PlatformDeliveryModeEnum.CLIENT_HANDOFF.getValue().equals(target.getDeliveryMode())
                || !PlatformDeliveryActionEnum.HANDOFF.getValue().equals(target.getDeliveryAction())
                || !PlatformDeliveryActionEnum.HANDOFF.getValue().equals(attempt.getActionType())
                || !"succeeded".equals(attempt.getStatus())) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        var ready = receipts.selectOne(Wrappers.<TbPublishReceipt>lambdaQuery()
                .eq(TbPublishReceipt::getWorkspaceId, form.workspaceId())
                .eq(TbPublishReceipt::getPublishAttemptId, attempt.getId())
                .eq(TbPublishReceipt::getPublishPackageId, attempt.getPublishPackageId())
                .eq(TbPublishReceipt::getPlatformAccountId, attempt.getPlatformAccountId())
                .eq(TbPublishReceipt::getPlatformKey, target.getPlatformKey())
                .eq(TbPublishReceipt::getReceiptType, READY)
                .eq(TbPublishReceipt::getStatus, "succeeded").last("LIMIT 1"));
        if (ready == null) throw new BusinessException(Code.PUBLISH_DELIVERY_EVIDENCE_INVALID);
        if (PublishTargetClaimStatusEnum.EFFECT_RECORDED.getValue().equals(claim.getStatus())) {
            var existing = receipts.selectById(claim.getEvidenceReceiptId());
            if (existing != null && Objects.equals(existing.getWorkspaceId(), form.workspaceId())
                    && Objects.equals(existing.getPublishAttemptId(), attempt.getId())
                    && HANDED_OFF.equals(existing.getReceiptType())
                    && "succeeded".equals(existing.getStatus())
                    && USER_REPORTED.equals(JsonPayloads.parseJson(existing.getMetaJson())
                            .path("source").asText())) {
                return response(existing);
            }
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        if (!PublishTargetClaimStatusEnum.RESERVED.getValue().equals(claim.getStatus())) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        if (!execute) return null;
        read(context, form.planId(), form.planTargetId(), form.attemptId());
        var payload = JsonPayloads.parseJson(version.getPayloadJson());
        eligibility.requireEligible(new com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO(
                form.workspaceId(), context.getOperatorUserId(), plan.getId(), target.getId(), version.getId(),
                target.getPlatformAccountId(), target.getIdentityVersion(), target.getPlatformKey(), target.getSceneKey(),
                version.getSceneVersion(), version.getRuleBundleId(), version.getRuleHash(),
                payload.path("contentType").asText(), payload.path("presentationSubtype").asText(),
                version.getAdapterKey(), target.getDeliveryAction(), version.getTestGrantId(), version.getPayloadJson(),
                version.getMediaManifestJson(), attempt.getIdempotencyKey(), protocol.read(version),
                version.getExecutionContractHash()), true);
        var receipt = new TbPublishReceipt();
        receipt.setId(IdWorker.getId());
        receipt.setWorkspaceId(form.workspaceId());
        receipt.setPublishPackageId(attempt.getPublishPackageId());
        receipt.setPublishAttemptId(attempt.getId());
        receipt.setPlatformAccountId(attempt.getPlatformAccountId());
        receipt.setPlatformKey(target.getPlatformKey());
        receipt.setReceiptType(HANDED_OFF);
        receipt.setStatus("succeeded");
        receipt.setReceiptJson("{}");
        receipt.setReceivedTime(LocalDateTime.now());
        var metadata = JsonPayloads.objectNode().put("source", USER_REPORTED)
                .put("providerVerified", false).put("readyReceiptId", ready.getId().toString());
        if (version.getTestGrantId() != null) {
            metadata.put("handoffCheckedAtUtc", LocalDateTime.now(java.time.ZoneOffset.UTC).toString());
        }
        receipt.setMetaJson(metadata.toString());
        receipt.setCreateUserId(context.getOperatorUserId());
        receipt.setUpdateUserId(context.getOperatorUserId());
        if (receipts.insert(receipt) != 1
                || claims.markEffectRecorded(form.workspaceId(), claim.getId(),
                        claim.getClaimVersion(), receipt.getId()) != 1) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        var summary = planStatus.refresh(form.workspaceId(), plan.getId(), plan.getCreateUserId());
        if (summary.executionSettled()) {
            commands.settleConfirmedPublishPlan(context, attempt.getCommandId(), summary);
        }
        audit.recordWorkspaceAction(context, "publish_receipt", receipt.getId(), "publish.handoff.userReport",
                READY, HANDED_OFF, JsonPayloads.objectNode().put("attemptId", attempt.getId())
                        .put("planTargetId", target.getId()));
        return response(receipt);
    }

    private PublishHandoffAcknowledgeVO response(TbPublishReceipt receipt) {
        return new PublishHandoffAcknowledgeVO(receipt.getId().toString(), HANDED_OFF, USER_REPORTED);
    }
}
