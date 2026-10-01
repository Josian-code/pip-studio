package com.pip.studio.module.publish.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.LegacyPublishOutcomeEnum;
import com.pip.studio.common.enums.PublishTargetClaimStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.publish.entity.TbLegacyPublishResolution;
import com.pip.studio.module.publish.entity.TbPublishTargetClaim;
import com.pip.studio.module.publish.mapper.TbPublishTargetClaimMapper;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 历史已报告效果进入统一分发占用；不制造冻结版本、目标、回执或供应商验证。 */
@Service
@RequiredArgsConstructor
public class LegacyPublishClaimService {
    private final TbPublishTargetClaimMapper claims;
    private final ContentService content;
    private final AuditLogService audit;

    /**
     * 在原核对事务内回填历史效果占用；旧成功核对的同 Command 重放可补齐缺失占用。
     *
     * @param context 已获发布写权限的原 Command 操作者
     * @param resolution 已持久化且经明确确认的正向历史核对
     * @return 当前保护同分发身份/平台的 Claim；非正向结论为空
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public TbPublishTargetClaim protect(WorkspaceRequestContext context, TbLegacyPublishResolution resolution) {
        if (resolution == null || !(LegacyPublishOutcomeEnum.DRAFT_SAVED.getValue().equals(resolution.getOutcome())
                || LegacyPublishOutcomeEnum.PUBLICATION_REPORTED.getValue().equals(resolution.getOutcome()))) {
            return null;
        }
        if (!Objects.equals(resolution.getWorkspaceId(), context.getWorkspaceId())
                || !Objects.equals(resolution.getCreateUserId(), context.getOperatorUserId())
                || resolution.getId() == null || resolution.getCommandId() == null
                || resolution.getPlatformAccountId() == null || resolution.getPlatformAccountId() <= 0
                || resolution.getPlatformKey() == null || resolution.getPlatformKey().isBlank()) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var identity = content.requireLegacyDistributionIdentity(context.getWorkspaceId(), resolution.getContentItemId());
        claims.lockIdentity(context.getWorkspaceId(), identity, resolution.getPlatformKey());
        var existing = claims.lockIdentityRow(context.getWorkspaceId(), identity, resolution.getPlatformKey());
        if (existing != null && (!Objects.equals(existing.getDeleted(), 0)
                || !PublishTargetClaimStatusEnum.RELEASED.getValue().equals(existing.getStatus()))) {
            // 不覆盖已确认新目标、未知结果或另一份历史证据；原核对仍永久保留。
            return existing;
        }
        if (existing == null) {
            var row = new TbPublishTargetClaim();
            row.setId(IdWorker.getId());
            row.setWorkspaceId(context.getWorkspaceId());
            row.setDistributionIdentity(identity);
            row.setPlatformKey(resolution.getPlatformKey());
            row.setPlatformAccountId(resolution.getPlatformAccountId());
            row.setLegacyResolutionId(resolution.getId());
            row.setStatus(PublishTargetClaimStatusEnum.EFFECT_RECORDED.getValue());
            row.setClaimVersion(1L);
            row.setCreateUserId(context.getOperatorUserId());
            row.setUpdateUserId(context.getOperatorUserId());
            if (claims.insertClaim(row) != 1) throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            existing = claims.lockIdentityRow(context.getWorkspaceId(), identity, resolution.getPlatformKey());
        } else {
            if (existing.getClaimVersion() == null || existing.getClaimVersion() == Long.MAX_VALUE
                    || existing.getVersion() == null || existing.getVersion() == Long.MAX_VALUE
                    || existing.getLegacyResolutionId() != null
                    || claims.recordLegacyEffect(context.getWorkspaceId(), existing.getId(), existing.getVersion(),
                        existing.getClaimVersion(), resolution.getPlatformAccountId(), resolution.getId(),
                        context.getOperatorUserId()) != 1) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            }
            existing = claims.lockIdentityRow(context.getWorkspaceId(), identity, resolution.getPlatformKey());
        }
        if (existing == null || !Objects.equals(existing.getLegacyResolutionId(), resolution.getId())
                || !PublishTargetClaimStatusEnum.EFFECT_RECORDED.getValue().equals(existing.getStatus())) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        audit.recordWorkspaceExecutionAction(context, "publishTargetClaim", existing.getId(),
                "publish.legacy_effect_claim", "unprotected", PublishTargetClaimStatusEnum.EFFECT_RECORDED.getValue(),
                JsonPayloads.objectNode().put("resolutionId", resolution.getId().toString())
                        .put("distributionIdentity", identity.toString()).put("platformKey", resolution.getPlatformKey())
                        .put("accountId", resolution.getPlatformAccountId().toString())
                        .put("providerVerified", false), resolution.getCommandId(), 0L);
        return existing;
    }
}
