package com.pip.studio.module.publish.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PublishTargetClaimStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.publish.entity.TbPublishReceipt;
import com.pip.studio.module.publish.mapper.TbPublishAttemptMapper;
import com.pip.studio.module.publish.mapper.TbPublishPackageVersionMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanTargetMapper;
import com.pip.studio.module.publish.mapper.TbPublishReceiptMapper;
import com.pip.studio.module.publish.mapper.TbPublishTargetClaimMapper;
import com.pip.studio.module.publish.model.dto.PublishProviderStatusDTO;
import com.pip.studio.module.external.publish.model.dto.PublishProviderStatusEventDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.regex.Pattern;

/** 已验证平台事件的结果事实 Owner；不改写原投稿 Attempt、受理回执或 Claim。 */
@Service
@RequiredArgsConstructor
public class PublishProviderStatusService {
    /** 原投稿效果已记，后续审核变化不改变占用。 */
    private static final String EFFECT_RECORDED = PublishTargetClaimStatusEnum.EFFECT_RECORDED.getValue();
    /** 审核事件使用独立回执类型。 */
    private static final String PROVIDER_STATUS = "providerStatus";
    /** 协议客户端允许提供的两种经过核验的结果来源。 */
    private static final String CALLBACK = "callback";
    private static final String QUERY = "query";
    /** 平台事件标识限于可索引的不透明字符。 */
    private static final Pattern EVENT_ID = Pattern.compile("[a-zA-Z0-9][a-zA-Z0-9._:-]{0,127}");

    private final TbPublishAttemptMapper attempts;
    private final TbPublishPackageVersionMapper versions;
    private final TbPublishPlanTargetMapper targets;
    private final TbPublishTargetClaimMapper claims;
    private final TbPublishReceiptMapper receipts;
    private final AuditLogService audit;
    /** 复用系统时钟的 Instant；测试 Clock 的 Zone 不改变回执 UTC 存储口径。 */
    private final Clock clock;

    /**
     * 仅接收协议客户端已验签或已查询核实的事件；按原成功投稿与 Claim 核对后追加。
     * 同一事件原请求幂等，同序号不同事件冲突；较旧序号保留证据但不会成为当前结果。
     *
     * @param event 经协议边界认证且不包含原始载荷的审核事件
     * @return 持久回执及该序号是否仍为最新
     */
    @Transactional(rollbackFor = Exception.class)
    public PublishProviderStatusDTO recordVerified(PublishProviderStatusEventDTO event) {
        if (event == null || event.workspaceId() == null || event.workspaceId() <= 0
                || event.attemptId() == null || event.attemptId() <= 0
                || event.platformAccountId() == null || event.platformAccountId() <= 0
                || event.platformKey() == null || event.platformKey().isBlank()
                || event.adapterKey() == null || event.adapterKey().isBlank()
                || event.externalRefId() == null || event.externalRefId().isBlank()
                || event.externalRefId().length() > 255
                || event.providerEventId() == null || !EVENT_ID.matcher(event.providerEventId()).matches()
                || event.providerSequence() == null || event.providerSequence() <= 0
                || event.status() == null || event.occurredAtUtc() == null
                || !(CALLBACK.equals(event.source()) || QUERY.equals(event.source()))) {
            throw invalid();
        }
        var attempt = attempts.lockById(event.workspaceId(), event.attemptId());
        var version = attempt == null ? null : versions.selectById(attempt.getPackageVersionId());
        var target = version == null ? null : targets.selectById(version.getPlanTargetId());
        var claim = attempt == null ? null : claims.lockById(event.workspaceId(), attempt.getClaimId());
        var accepted = claim == null || claim.getEvidenceReceiptId() == null
                ? null : receipts.selectById(claim.getEvidenceReceiptId());
        if (attempt == null || version == null || target == null || claim == null || accepted == null
                || !Objects.equals(attempt.getDeleted(), 0) || !Objects.equals(version.getDeleted(), 0)
                || !Objects.equals(target.getDeleted(), 0) || !Objects.equals(claim.getDeleted(), 0)
                || !Objects.equals(accepted.getDeleted(), 0)
                || !Objects.equals(attempt.getWorkspaceId(), event.workspaceId())
                || !Objects.equals(version.getWorkspaceId(), event.workspaceId())
                || !Objects.equals(target.getWorkspaceId(), event.workspaceId())
                || !Objects.equals(accepted.getWorkspaceId(), event.workspaceId())
                || !Objects.equals(version.getPlanTargetId(), target.getId())
                || !Objects.equals(version.getPublishPackageId(), attempt.getPublishPackageId())
                || !Objects.equals(target.getPublishPackageId(), attempt.getPublishPackageId())
                || !Objects.equals(target.getClaimId(), claim.getId())
                || !Objects.equals(claim.getOwnerPlanTargetId(), target.getId())
                || !Objects.equals(claim.getClaimVersion(), attempt.getClaimVersion())
                || !EFFECT_RECORDED.equals(claim.getStatus())
                || !Objects.equals(attempt.getPlatformAccountId(), event.platformAccountId())
                || !Objects.equals(version.getPlatformAccountId(), event.platformAccountId())
                || !Objects.equals(target.getPlatformAccountId(), event.platformAccountId())
                || !Objects.equals(claim.getPlatformAccountId(), event.platformAccountId())
                || !Objects.equals(version.getPlatformKey(), event.platformKey())
                || !Objects.equals(target.getPlatformKey(), event.platformKey())
                || !Objects.equals(claim.getPlatformKey(), event.platformKey())
                || !Objects.equals(attempt.getAdapterKey(), event.adapterKey())
                || !Objects.equals(version.getAdapterKey(), event.adapterKey())
                || !PlatformDeliveryActionEnum.SUBMIT.getValue().equals(attempt.getActionType())
                || !PlatformDeliveryActionEnum.SUBMIT.getValue().equals(target.getDeliveryAction())
                || !"succeeded".equals(attempt.getStatus())
                || !Objects.equals(attempt.getExternalRefId(), event.externalRefId())
                || !Objects.equals(accepted.getPublishAttemptId(), attempt.getId())
                || !Objects.equals(accepted.getPublishPackageId(), attempt.getPublishPackageId())
                || !Objects.equals(accepted.getPlatformAccountId(), event.platformAccountId())
                || !Objects.equals(accepted.getPlatformKey(), event.platformKey())
                || !Objects.equals(accepted.getExternalRefId(), event.externalRefId())
                || !"accepted".equals(accepted.getReceiptType())
                || !"succeeded".equals(accepted.getStatus())) {
            throw invalid();
        }
        var existing = receipts.selectOne(Wrappers.<TbPublishReceipt>lambdaQuery()
                .eq(TbPublishReceipt::getWorkspaceId, event.workspaceId())
                .eq(TbPublishReceipt::getPlatformAccountId, event.platformAccountId())
                .eq(TbPublishReceipt::getPlatformKey, event.platformKey())
                .eq(TbPublishReceipt::getReceiptType, PROVIDER_STATUS)
                .eq(TbPublishReceipt::getProviderEventId, event.providerEventId()));
        if (existing != null) {
            if (!Objects.equals(existing.getPublishAttemptId(), event.attemptId())
                    || !Objects.equals(existing.getProviderSequence(), event.providerSequence())
                    || !Objects.equals(existing.getExternalRefId(), event.externalRefId())
                    || !Objects.equals(existing.getProviderOccurredAtUtc(),
                            event.occurredAtUtc().truncatedTo(ChronoUnit.MICROS))
                    || !Objects.equals(existing.getStatus(), event.status().getValue())) {
                throw new BusinessException(Code.PUBLISH_PROVIDER_STATUS_CONFLICT);
            }
            return result(existing, latest(event.workspaceId(), event.attemptId()));
        }
        var latest = latest(event.workspaceId(), event.attemptId());
        var row = new TbPublishReceipt();
        row.setId(IdWorker.getId());
        row.setWorkspaceId(event.workspaceId());
        row.setPublishPackageId(attempt.getPublishPackageId());
        row.setPublishAttemptId(attempt.getId());
        row.setPlatformAccountId(event.platformAccountId());
        row.setPlatformKey(event.platformKey());
        row.setReceiptType(PROVIDER_STATUS);
        row.setExternalRefId(event.externalRefId());
        row.setProviderEventId(event.providerEventId());
        row.setProviderSequence(event.providerSequence());
        row.setProviderOccurredAtUtc(event.occurredAtUtc().truncatedTo(ChronoUnit.MICROS));
        row.setStatus(event.status().getValue());
        row.setReceiptJson("{}");
        row.setReceivedTime(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        row.setMetaJson(JsonPayloads.objectNode().put("source", event.source()).toString());
        row.setCreateUserId(0L);
        row.setUpdateUserId(0L);
        try {
            if (receipts.insert(row) != 1) {
                throw invalid();
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(Code.PUBLISH_PROVIDER_STATUS_CONFLICT);
        }
        boolean current = latest == null || event.providerSequence() > latest.getProviderSequence();
        var auditContext = WorkspaceRequestContext.builder().workspaceId(event.workspaceId())
                .operatorUserId(0L).requestSource("providerCallback").build();
        audit.recordWorkspaceExecutionAction(auditContext, "publish_receipt", row.getId(),
                "publish.providerStatus.record", latest == null ? "accepted" : latest.getStatus(),
                current ? row.getStatus() : latest.getStatus(),
                JsonPayloads.objectNode().put("workspaceId", event.workspaceId())
                        .put("attemptId", event.attemptId()).put("platformKey", event.platformKey())
                        .put("source", event.source()).put("providerSequence", event.providerSequence())
                        .put("current", current), 0L, 0L);
        return new PublishProviderStatusDTO(row.getId(), row.getStatus(), row.getProviderSequence(), current);
    }

    private TbPublishReceipt latest(Long workspaceId, Long attemptId) {
        return receipts.selectList(Wrappers.<TbPublishReceipt>lambdaQuery()
                .eq(TbPublishReceipt::getWorkspaceId, workspaceId)
                .eq(TbPublishReceipt::getPublishAttemptId, attemptId)
                .eq(TbPublishReceipt::getReceiptType, PROVIDER_STATUS)
                .orderByDesc(TbPublishReceipt::getProviderSequence)
                .last("LIMIT 1")).stream().findFirst().orElse(null);
    }

    private PublishProviderStatusDTO result(TbPublishReceipt row, TbPublishReceipt latest) {
        return new PublishProviderStatusDTO(row.getId(), row.getStatus(), row.getProviderSequence(),
                latest != null && Objects.equals(row.getId(), latest.getId()));
    }

    private BusinessException invalid() {
        return new BusinessException(Code.PUBLISH_PROVIDER_STATUS_INVALID);
    }
}
