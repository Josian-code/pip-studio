package com.pip.studio.module.admin.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 管理后台任务摘要响应。
 */
@Value
@Builder
@Schema(name = "AdminTaskVO", description = "管理后台任务摘要响应")
public class AdminTaskVO {

    Long id;
    Long jobId;
    Long workspaceId;
    Long commandId;
    Long userId;
    Long accountId;
    Long articleId;
    String type;
    String displayType;
    String status;
    String statusLabel;
    JsonNode input;
    JsonNode output;
    String message;
    Integer attempts;
    Integer maxAttempts;
    Integer timeoutSeconds;
    Boolean cancelRequested;
    String cancelRequestedAt;
    String startedAt;
    String finishedAt;
    String workerId;
    String leaseExpiresAt;
    String leaseOwner;
    String leaseExpireTime;
    String lastHeartbeatTime;
    String createdAt;
    String updatedAt;
    String accountName;
}
