package com.pip.studio.module.publish.model.dto;

import java.time.LocalDateTime;

/** 发布 Attempt 的后台脱敏监控投影，不包含请求/响应 JSON、正文、Token 或凭据。 */
public record PublishAttemptMonitorRowDTO(
        Long workspaceId,
        Long attemptId,
        Long publishPackageId,
        Long packageVersionId,
        Long platformAccountId,
        String platformKey,
        String sceneKey,
        Long ruleBundleId,
        Integer ruleVersionNo,
        String ruleHash,
        String adapterKey,
        Integer adapterVersion,
        String actionType,
        String step,
        String status,
        String failureCategory,
        String errorCode,
        String errorMessage,
        String externalRefId,
        boolean externalRefPresent,
        Long planId,
        Long planTargetId,
        Long claimVersion,
        LocalDateTime startedTime,
        LocalDateTime finishedTime
) {
}
