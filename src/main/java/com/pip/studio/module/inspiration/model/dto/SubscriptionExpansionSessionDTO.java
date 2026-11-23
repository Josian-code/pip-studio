package com.pip.studio.module.inspiration.model.dto;

import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import com.pip.studio.module.ai.model.dto.ManagedTextStepInputDTO;
import com.pip.studio.module.content.model.dto.CreativeRequirementMergeDTO;
import com.pip.studio.module.inspiration.model.form.SubscriptionExpansionPrepareForm;
import java.util.List;

/** Redis 内部冻结输入与候选；不进入 PostgreSQL、JobArtifact、日志或公开接口。 */
public record SubscriptionExpansionSessionDTO(String sessionId, Long workspaceId, Long operatorUserId,
        Long commandId, String requestHash, String inputHash, String expiresAt,
        SubscriptionExpansionPrepareForm request, InspirationSourceContentDTO source,
        AccountProfileSnapshotDTO accountProfile, ManagedTextStepInputDTO textInput,
        String status, String errorCode, List<SubscriptionExpansionCandidateDTO> candidates,
        CreativeRequirementMergeDTO creationRequirements) {
    /** 状态更新不延长过期时间，也不修改原输入。 */
    public SubscriptionExpansionSessionDTO withResult(String nextStatus, String nextError,
            List<SubscriptionExpansionCandidateDTO> items) {
        return new SubscriptionExpansionSessionDTO(sessionId, workspaceId, operatorUserId, commandId,
                requestHash, inputHash, expiresAt, request, source, accountProfile, textInput,
                nextStatus, nextError, List.copyOf(items), creationRequirements);
    }

    @Override
    public String toString() {
        return "SubscriptionExpansionSessionDTO[sessionId=" + sessionId + ",status=" + status + "]";
    }
}
