package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.billing.service.BillingService;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.publish.service.WechatPublishSubmissionService;
import com.pip.studio.module.publish.service.WechatPublishSubmissionService.StickerDraftPublishOutput;
import com.pip.studio.module.publish.service.WechatPublishSubmissionService.StickerDraftPublishResult;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * 公众号贴图发布 Job 服务，负责认领队列任务、调用发布模块执行微信草稿创建并收敛 Job 事实。
 */
@Service
@RequiredArgsConstructor
public class StickerPublishJobService implements JobQueueTaskHandler {

    private static final String TASK_TYPE = "sticker_publish";
    private static final String WORKER_ID = "sticker-publish-worker";
    private static final JsonNodeFactory JSON_NODE_FACTORY = JsonNodeFactory.instance;
    private static final BigDecimal WECHAT_DRAFT_USAGE_UNITS = new BigDecimal("10");

    private final TbJobMapper jobMapper;
    private final JobCenterService jobCenterService;
    private final JobService jobApplicationService;
    private final WechatPublishSubmissionService wechatPublishSubmissionService;
    private final BillingService billingService;
    private final AuditLogService auditLogService;

    /**
     * 返回当前服务支持的贴图发布任务类型。
     *
     * @return 任务类型集合
     */
    @Override
    public List<String> supportedTaskTypes() {
        return List.of(TASK_TYPE);
    }

    /**
     * 按 Redis 队列传来的 Job ID 回查数据库、抢占租约并执行贴图发布。
     *
     * @param taskId Job ID
     * @return 成功抢占并执行时返回 true
     */
    @Override
    public boolean handleQueuedJob(Long taskId) {
        TbJob claimed = jobCenterService.claimQueuedJobById(taskId, supportedTaskTypes(), WORKER_ID, "正在发送公众号贴图到微信草稿箱", 120, true);
        if (claimed != null) {
            recordPublishJobEvent(claimed, "job.started", "公众号贴图发布开始", "正在发送公众号贴图到微信草稿箱", publishEventPayload("running", null), "running");
            executeClaimedJob(claimed);
            return true;
        }
        return false;
    }

    /**
     * 执行已认领的公众号贴图发布任务。
     *
     * @param task 已认领任务
     */
    public void executeClaimedJob(TbJob task) {
        if (task == null || task.getId() == null) {
            return;
        }
        try {
            StickerDraftPublishResult result = wechatPublishSubmissionService.executeStickerPostDraftJob(ExecutionRefs.toJobRef(task));
            if (isCancelRequested(task.getId())) {
                finishJob(task.getId(), "canceled", stickerDraftOutputJson(result.output()), "任务已取消");
                return;
            }
            finishJob(task.getId(), result.success() ? "completed" : "failed", stickerDraftOutputJson(result.output()), result.message());
        } catch (Exception ex) {
            StickerDraftPublishOutput output = new StickerDraftPublishOutput(null, null, null, "", null, JobPayloads.valueOrEmpty(ex.getMessage()), task.getCommandId());
            finishJob(task.getId(), "failed", stickerDraftOutputJson(output), "公众号贴图发布失败：" + JobPayloads.valueOrEmpty(ex.getMessage()));
        }
    }

    private ObjectNode stickerDraftOutputJson(StickerDraftPublishOutput output) {
        StickerDraftPublishOutput source = output == null ? StickerDraftPublishOutput.empty() : output;
        ObjectNode payload = JobPayloads.objectNode();
        putIfPresent(payload, "contentItemId", source.contentItemId());
        putIfPresent(payload, "publishPackageId", source.publishPackageId());
        putIfPresent(payload, "publishAttemptId", source.publishAttemptId());
        putIfPresent(payload, "media_id", source.mediaId());
        putIfPresent(payload, "image_count", source.imageCount());
        putIfPresent(payload, "error", source.error());
        putIfPresent(payload, "commandId", source.commandId());
        putIfPresent(payload, "published", source.mediaId() == null || source.mediaId().isBlank() ? null : Boolean.TRUE);
        return payload;
    }

    private void putIfPresent(ObjectNode payload, String key, Long value) {
        if (payload != null && value != null) {
            payload.put(key, value);
        }
    }

    private void putIfPresent(ObjectNode payload, String key, Integer value) {
        if (payload != null && value != null) {
            payload.put(key, value);
        }
    }

    private void putIfPresent(ObjectNode payload, String key, String value) {
        if (payload != null && value != null && !value.isBlank()) {
            payload.put(key, value);
        }
    }

    private void putIfPresent(ObjectNode payload, String key, Boolean value) {
        if (payload != null && value != null) {
            payload.put(key, value);
        }
    }

    private void finishJob(Long taskId, String status, JsonNode output, String message) {
        TbJob task = taskId == null ? null : jobMapper.selectById(taskId);
        if (task == null) {
            return;
        }
        JsonNode safeOutput = safeObjectNode(output);
        task.setStatus(status);
        task.setOutputJson(JobPayloads.toJsonString(safeOutput));
        task.setMessage(JobPayloads.valueOrEmpty(message));
        task.setFinishedAt(utcNowText());
        task.setWorkerId(null);
        task.setLeaseExpiresAt(null);
        task.setLeaseOwner(null);
        task.setLeaseExpireTime(null);
        task.setLastHeartbeatTime(null);
        task.setUpdateTime(LocalDateTime.now());
        jobMapper.updateById(task);
        recordPublishJobEvent(task, finalJobEventType(status), finalJobEventName(status), message, publishEventPayload(status, safeOutput), status);
        recordPublishJobArtifact(task, status, safeOutput, message);
        recordPublishUsage(task, status, safeOutput);
        recordPublishAudit(task, "running", status, safeOutput, message);
    }

    private void recordPublishJobEvent(TbJob task, String type, String stage, String message, JsonNode payload, String status) {
        try {
            jobApplicationService.appendJobEvent(task, type, stage, message, payload, "user", status);
        } catch (Exception ignored) {
            // Job 事件是平台事实补充，不能影响微信贴图草稿 Job 状态收敛。
        }
    }

    private void recordPublishJobArtifact(TbJob task, String status, JsonNode output, String message) {
        JsonNode payload = publishEventPayload(status, output);
        boolean hasPublishFact = payload.has("contentItemId")
                || payload.has("publishPackageId")
                || !payload.path("mediaId").asText("").isBlank();
        if (!hasPublishFact) {
            return;
        }
        ObjectNode summary = JobPayloads.objectNode();
        summary.put("message", JobPayloads.valueOrEmpty(message));
        summary.put("taskStatus", JobPayloads.valueOrEmpty(status));
        summary.put("success", "completed".equals(status));
        summary.put("artifactSource", "stickerPublishJob");
        try {
            jobApplicationService.addJobArtifact(task, "publish.wechatStickerDraftReceipt", "公众号贴图草稿发布回执", payload, summary, artifactStatus(status));
        } catch (Exception ignored) {
            // Job 产物是平台事实补充，不能影响微信贴图草稿 Job 状态收敛。
        }
    }

    private void recordPublishUsage(TbJob task, String status, JsonNode output) {
        if (!"completed".equals(JobPayloads.valueOrEmpty(status)) || task.getWorkspaceId() == null) {
            return;
        }
        try {
            billingService.recordActualUsage(
                    workspaceContext(task),
                    commandId(task, output),
                    task.getId(),
                    "publish",
                    "wechatStickerDraftSubmit",
                    "wechat",
                    "",
                    "draft",
                    BigDecimal.ONE,
                    WECHAT_DRAFT_USAGE_UNITS,
                    WECHAT_DRAFT_USAGE_UNITS,
                    "publish.wechat.stickerDraftJob",
                    publishFactPayload(task, status, output),
                    JobPayloads.valueOrEmpty(task.getTraceId())
            );
        } catch (Exception ignored) {
            // 用量事实补充不能反向影响已完成的微信贴图草稿 Job 状态收敛。
        }
    }

    private void recordPublishAudit(TbJob task, String beforeStatus, String afterStatus, JsonNode output, String message) {
        if (task.getWorkspaceId() == null) {
            return;
        }
        ObjectNode summary = publishFactPayload(task, afterStatus, output);
        summary.put("message", JobPayloads.valueOrEmpty(message));
        try {
            auditLogService.recordWorkspaceExecutionAction(
                    workspaceContext(task),
                    "publishPackage",
                    longValue(output, "publishPackageId", "publish_package_id"),
                    "publish.wechatStickerDraft.finish",
                    beforeStatus,
                    afterStatus,
                    summary,
                    commandId(task, output),
                    task.getId()
            );
        } catch (Exception ignored) {
            // 审计事实补充不能反向影响已完成的微信贴图草稿 Job 状态收敛。
        }
    }

    private ObjectNode publishFactPayload(TbJob task, String status, JsonNode output) {
        ObjectNode payload = JSON_NODE_FACTORY.objectNode();
        payload.put("jobType", TASK_TYPE);
        payload.put("taskStatus", JobPayloads.valueOrEmpty(status));
        payload.put("success", "completed".equals(JobPayloads.valueOrEmpty(status)));
        putIfPresent(payload, "jobId", task.getId());
        putIfPresent(payload, "commandId", commandId(task, output));
        putIfPresent(payload, "contentItemId", longValue(output, "contentItemId", "content_item_id"));
        putIfPresent(payload, "publishPackageId", longValue(output, "publishPackageId", "publish_package_id"));
        putIfPresent(payload, "publishAttemptId", longValue(output, "publishAttemptId", "publish_attempt_id"));
        putIfPresent(payload, "imageCount", intValue(output, "image_count", "imageCount"));
        String mediaId = textValue(output, "media_id", "mediaId");
        if (!mediaId.isBlank()) {
            payload.put("mediaId", mediaId);
        }
        return payload;
    }

    private WorkspaceRequestContext workspaceContext(TbJob task) {
        return WorkspaceRequestContext.builder()
                .workspaceId(task.getWorkspaceId())
                .operatorUserId(task.getUserId())
                .requestSource("job")
                .activePlatformAccountId(task.getAccountId())
                .traceId(JobPayloads.valueOrEmpty(task.getTraceId()))
                .build();
    }

    private Long commandId(TbJob task, JsonNode output) {
        if (task.getCommandId() != null) {
            return task.getCommandId();
        }
        return longValue(output, "commandId", "command_id");
    }

    private ObjectNode publishEventPayload(String status, JsonNode output) {
        ObjectNode payload = JobPayloads.objectNode();
        payload.put("jobType", TASK_TYPE);
        payload.put("taskStatus", JobPayloads.valueOrEmpty(status));
        copyJsonValue(output, payload, "contentItemId", "contentItemId");
        copyJsonValue(output, payload, "content_item_id", "contentItemId");
        copyJsonValue(output, payload, "publishPackageId", "publishPackageId");
        copyJsonValue(output, payload, "publish_package_id", "publishPackageId");
        copyJsonValue(output, payload, "publishAttemptId", "publishAttemptId");
        copyJsonValue(output, payload, "publish_attempt_id", "publishAttemptId");
        copyJsonValue(output, payload, "media_id", "mediaId");
        copyJsonValue(output, payload, "mediaId", "mediaId");
        copyJsonValue(output, payload, "image_count", "imageCount");
        copyJsonValue(output, payload, "imageCount", "imageCount");
        copyJsonValue(output, payload, "published", "published");
        copyJsonValue(output, payload, "error", "error");
        return payload;
    }

    private void copyJsonValue(JsonNode source, ObjectNode target, String sourceKey, String targetKey) {
        if (source == null || sourceKey == null || !source.has(sourceKey) || target.has(targetKey)) {
            return;
        }
        target.set(targetKey, source.get(sourceKey));
    }

    private Long longValue(JsonNode source, String... keys) {
        if (source == null || keys == null) {
            return null;
        }
        for (String key : keys) {
            JsonNode value = source.path(key);
            if (value.isIntegralNumber()) {
                return value.asLong();
            }
            if (value.isTextual()) {
                try {
                    return Long.valueOf(value.asText("").trim());
                } catch (NumberFormatException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    private Integer intValue(JsonNode source, String... keys) {
        Long value = longValue(source, keys);
        return value == null ? null : value.intValue();
    }

    private String textValue(JsonNode source, String... keys) {
        if (source == null || keys == null) {
            return "";
        }
        for (String key : keys) {
            String value = source.path(key).asText("").trim();
            if (!value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private String finalJobEventType(String status) {
        return switch (JobPayloads.valueOrEmpty(status)) {
            case "completed" -> "job.completed";
            case "failed" -> "job.failed";
            case "canceled" -> "job.canceled";
            default -> "job.finished";
        };
    }

    private String finalJobEventName(String status) {
        return switch (JobPayloads.valueOrEmpty(status)) {
            case "completed" -> "公众号贴图发布完成";
            case "failed" -> "公众号贴图发布失败";
            case "canceled" -> "公众号贴图发布取消";
            default -> "公众号贴图发布结束";
        };
    }

    private String artifactStatus(String taskStatus) {
        return "completed".equals(taskStatus) ? "active" : JobPayloads.valueOrEmpty(taskStatus);
    }

    private JsonNode safeObjectNode(JsonNode value) {
        return value == null || value.isNull() || value.isMissingNode() || !value.isObject() ? JobPayloads.emptyObjectNode() : value;
    }

    private boolean isCancelRequested(Long taskId) {
        TbJob latest = taskId == null ? null : jobMapper.selectById(taskId);
        return latest != null && Boolean.TRUE.equals(latest.getCancelRequested());
    }

    private String utcNowText() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
    }
}
