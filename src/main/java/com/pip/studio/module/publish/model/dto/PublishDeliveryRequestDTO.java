package com.pip.studio.module.publish.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 发布执行器收到的冻结请求；不包含凭据、Secret 或任意外部 URL。
 */
public record PublishDeliveryRequestDTO(
        Long workspaceId,
        Long operatorUserId,
        Long planId,
        Long planTargetId,
        Long packageVersionId,
        Long platformAccountId,
        Integer identityVersion,
        String platformKey,
        String sceneKey,
        Long sceneVersion,
        Long ruleBundleId,
        String ruleHash,
        String contentType,
        String presentationSubtype,
        String adapterKey,
        String actionType,
        Long testGrantId,
        String payloadJson,
        String mediaManifestJson,
        String idempotencyKey,
        @JsonInclude(JsonInclude.Include.NON_NULL) PublishProtocolExecutionSnapshotDTO executionSnapshot,
        @JsonInclude(JsonInclude.Include.NON_NULL) String executionContractHash
) {
    public PublishDeliveryRequestDTO(Long workspaceId, Long operatorUserId, Long planId, Long planTargetId,
            Long packageVersionId, Long platformAccountId, Integer identityVersion, String platformKey,
            String sceneKey, Long sceneVersion, Long ruleBundleId, String ruleHash, String contentType,
            String presentationSubtype, String adapterKey, String actionType, Long testGrantId,
            String payloadJson, String mediaManifestJson, String idempotencyKey) {
        this(workspaceId, operatorUserId, planId, planTargetId, packageVersionId, platformAccountId, identityVersion,
                platformKey, sceneKey, sceneVersion, ruleBundleId, ruleHash, contentType, presentationSubtype,
                adapterKey, actionType, testGrantId, payloadJson, mediaManifestJson, idempotencyKey, null, null);
    }
}
