package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.billing.service.BillingService;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.publish.service.WechatDraftExecutionService;
import com.pip.studio.module.publish.service.WechatDraftExecutionService.WechatDraftPublishResult;
import com.pip.studio.module.publish.service.WechatDraftExecutionService.WechatDraftPublishOutput;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/**
 * 文章发送草稿任务服务，负责认领队列任务、委托发布模块执行并收敛 Job 事实。
 */
@Service
@RequiredArgsConstructor
public class ArticlePublishJobService implements JobQueueTaskHandler {

    private static final JsonNodeFactory JSON_NODE_FACTORY = JsonNodeFactory.instance;
    private static final BigDecimal WECHAT_DRAFT_USAGE_UNITS = new BigDecimal("10");
    private static final String TASK_TYPE = "article_publish";
    private static final String WORKER_ID = "article-publish-worker";

    private final TbJobMapper jobMapper;
    private final JobCenterService jobCenterService;
    private final JobService jobApplicationService;
    private final WechatDraftExecutionService wechatDraftExecutionService;
    private final BillingService billingService;
    private final AuditLogService auditLogService;

    /**
     * 返回当前服务支持的文章发布任务类型。
     *
     * @return 任务类型集合
     */
    @Override
    public List<String> supportedTaskTypes() {
        return List.of(TASK_TYPE);
    }

    /**
     * 按 Redis 队列传来的 Job ID 回查数据库、抢占租约并执行文章发布。
     *
     * @param taskId Job ID
     * @return 成功抢占并执行时返回 true
     */
    @Override
    public boolean handleQueuedJob(Long taskId) {
        TbJob claimed = jobCenterService.claimQueuedJobById(taskId, supportedTaskTypes(), WORKER_ID, "正在发送到微信草稿箱", 120, true);
        if (claimed != null) {
            recordPublishJobEvent(claimed, "job.started", "文章发布开始", "正在发送到微信草稿箱", publishEventPayload("running", null), "running");
            executeClaimedJob(claimed);
            return true;
        }
        return false;
    }

    /**
     * 执行已认领的文章发送任务。
     *
     * @param task 已认领任务
     */
    public void executeClaimedJob(TbJob task) {
        if (task == null || task.getId() == null) {
            return;
        }
        WechatDraftPublishResult result;
        try {
            result = wechatDraftExecutionService.executeJobDraft(ExecutionRefs.toJobRef(task));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            failClaimedTask(task, ex);
            return;
        } catch (Exception ex) {
            failClaimedTask(task, ex);
            return;
        }
        if (result.externalEffectUnknown()) {
            finishJob(task, "unknown", wechatDraftOutputJson(result.output(), true), result.message());
        } else if (!result.success() && isCancelRequested(task.getId())) {
            finishJob(task, "canceled", wechatDraftOutputJson(result.output(), false), "任务已取消");
        } else {
            finishJob(task, result.success() ? "completed" : "failed",
                    wechatDraftOutputJson(result.output(), false), result.message());
        }
    }

    private void failClaimedTask(TbJob task, Exception ex) {
        WechatDraftPublishResult result = wechatDraftExecutionService.recordJobFailure(ExecutionRefs.toJobRef(task), ex);
        finishJob(task, "failed", wechatDraftOutputJson(result.output(), false), result.message());
    }

    private ObjectNode wechatDraftOutputJson(WechatDraftPublishOutput output, boolean externalEffectUnknown) {
        WechatDraftPublishOutput source = output == null ? WechatDraftPublishOutput.empty() : output;
        ObjectNode payload = JobPayloads.objectNode();
        putIfPresent(payload, "article_id", source.articleId());
        putIfPresent(payload, "publishPackageId", source.publishPackageId());
        putIfPresent(payload, "publishAttemptId", source.publishAttemptId());
        putIfPresent(payload, "media_id", source.mediaId());
        putIfPresent(payload, "inline_image_count", source.inlineImageCount());
        putIfPresent(payload, "error", source.error());
        putIfPresent(payload, "commandId", source.commandId());
        if (!externalEffectUnknown && source.mediaId() != null && !source.mediaId().isBlank()) {
            payload.put("draftSaved", true);
            payload.put("successMeaning", "draftSaved");
        }
        if (externalEffectUnknown) {
            payload.put("externalEffectUnknown", true);
            payload.put("successMeaning", "unknown");
        }
        return payload;
    }

    private void putIfPresent(ObjectNode payload, String key, Long value) {
        if (payload == null || value == null) {
            return;
        }
        payload.put(key, value);
    }

    private void putIfPresent(ObjectNode payload, String key, Integer value) {
        if (payload == null || value == null) {
            return;
        }
        payload.put(key, value);
    }

    private void putIfPresent(ObjectNode payload, String key, String value) {
        if (payload == null || value == null || value.isBlank()) {
            return;
        }
        payload.put(key, value);
    }

    /**
     * 完成任务状态收敛。
     *
     * @param claimed 原认领快照
     * @param status  任务状态
     * @param output  任务输出
     * @param message 任务消息
     */
    private void finishJob(TbJob claimed, String status, JsonNode output, String message) {
        TbJob task = jobApplicationService.finishLegacyPublishJob(claimed, status, output, message);
        if (task == null) {
            return;
        }
        String savedStatus = task.getStatus();
        JsonNode savedOutput = safeObjectNode(JobPayloads.parseJsonNode(task.getOutputJson()));
        recordPublishJobEvent(task, finalJobEventType(savedStatus), finalJobEventName("文章发布", savedStatus),
                task.getMessage(), publishEventPayload(savedStatus, savedOutput), savedStatus);
        recordPublishJobArtifact(task, savedStatus, savedOutput, task.getMessage());
        recordPublishUsage(task, savedStatus, savedOutput);
        recordPublishAudit(task, "running", savedStatus, savedOutput, task.getMessage());
    }

    private void recordPublishJobEvent(TbJob task, String type, String stage, String message, JsonNode payload, String status) {
        try {
            jobApplicationService.appendJobEvent(task, type, stage, message, payload, "user", status);
        } catch (Exception ignored) {
            // Job 事件是平台事实补充，不能影响微信草稿 Job 状态收敛。
        }
    }

    private void recordPublishJobArtifact(TbJob task, String status, JsonNode output, String message) {
        JsonNode payload = publishEventPayload(status, output);
        boolean hasPublishFact = payload.has("articleId")
                || payload.has("publishPackageId")
                || !payload.path("mediaId").asText("").isBlank();
        if (!hasPublishFact) {
            return;
        }
        ObjectNode summary = JobPayloads.objectNode();
        summary.put("message", JobPayloads.valueOrEmpty(message));
        summary.put("taskStatus", JobPayloads.valueOrEmpty(status));
        summary.put("success", "completed".equals(status));
        summary.put("artifactSource", "wechatDraftJob");
        try {
            jobApplicationService.addJobArtifact(task, "publish.wechatDraftReceipt", "公众号草稿发布回执", payload, summary, artifactStatus(status));
        } catch (Exception ignored) {
            // Job 产物是平台事实补充，不能影响微信草稿 Job 状态收敛。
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
                    "wechatArticleDraftSubmit",
                    "wechat",
                    "",
                    "draft",
                    BigDecimal.ONE,
                    WECHAT_DRAFT_USAGE_UNITS,
                    WECHAT_DRAFT_USAGE_UNITS,
                    "publish.wechat.articleDraftJob",
                    publishFactPayload(task, status, output),
                    JobPayloads.valueOrEmpty(task.getTraceId())
            );
        } catch (Exception ignored) {
            // 用量事实补充不能反向影响已完成的微信草稿 Job 状态收敛。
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
                    "publish.wechatArticleDraft.finish",
                    beforeStatus,
                    afterStatus,
                    summary,
                    commandId(task, output),
                    task.getId()
            );
        } catch (Exception ignored) {
            // 审计事实补充不能反向影响已完成的微信草稿 Job 状态收敛。
        }
    }

    private ObjectNode publishFactPayload(TbJob task, String status, JsonNode output) {
        ObjectNode payload = JSON_NODE_FACTORY.objectNode();
        payload.put("jobType", "article_publish");
        payload.put("taskStatus", JobPayloads.valueOrEmpty(status));
        payload.put("success", "completed".equals(JobPayloads.valueOrEmpty(status)));
        payload.put("successMeaning", "completed".equals(JobPayloads.valueOrEmpty(status))
                ? "draftSaved" : "unknown");
        putIfPresent(payload, "jobId", task.getId());
        putIfPresent(payload, "commandId", commandId(task, output));
        putIfPresent(payload, "articleId", longValue(output, "article_id", "articleId"));
        putIfPresent(payload, "publishPackageId", longValue(output, "publishPackageId", "publish_package_id"));
        putIfPresent(payload, "publishAttemptId", longValue(output, "publishAttemptId", "publish_attempt_id"));
        putIfPresent(payload, "inlineImageCount", intValue(output, "inline_image_count", "inlineImageCount"));
        String mediaId = textValue(output, "media_id", "mediaId");
        if (!mediaId.isBlank()) {
            payload.put("mediaId", mediaId);
        }
        if ("completed".equals(JobPayloads.valueOrEmpty(status)) && !mediaId.isBlank()) {
            payload.put("draftSaved", true);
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
        payload.put("jobType", "article_publish");
        payload.put("taskStatus", JobPayloads.valueOrEmpty(status));
        copyJsonValue(output, payload, "article_id", "articleId");
        copyJsonValue(output, payload, "articleId", "articleId");
        copyJsonValue(output, payload, "publishPackageId", "publishPackageId");
        copyJsonValue(output, payload, "publish_package_id", "publishPackageId");
        copyJsonValue(output, payload, "publishAttemptId", "publishAttemptId");
        copyJsonValue(output, payload, "publish_attempt_id", "publishAttemptId");
        copyJsonValue(output, payload, "media_id", "mediaId");
        copyJsonValue(output, payload, "mediaId", "mediaId");
        copyJsonValue(output, payload, "inline_image_count", "inlineImageCount");
        copyJsonValue(output, payload, "inlineImageCount", "inlineImageCount");
        copyJsonValue(output, payload, "draftSaved", "draftSaved");
        copyJsonValue(output, payload, "successMeaning", "successMeaning");
        copyJsonValue(output, payload, "externalEffectUnknown", "externalEffectUnknown");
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
            case "unknown" -> "job.unknown";
            case "canceled" -> "job.canceled";
            default -> "job.finished";
        };
    }

    private String finalJobEventName(String prefix, String status) {
        return switch (JobPayloads.valueOrEmpty(status)) {
            case "completed" -> prefix + "完成";
            case "failed" -> prefix + "失败";
            case "unknown" -> prefix + "结果待核对";
            case "canceled" -> prefix + "取消";
            default -> prefix + "结束";
        };
    }

    private String artifactStatus(String taskStatus) {
        return "completed".equals(taskStatus) ? "active" : JobPayloads.valueOrEmpty(taskStatus);
    }

    private JsonNode safeObjectNode(JsonNode value) {
        return value == null || value.isNull() || value.isMissingNode() || !value.isObject() ? JobPayloads.emptyObjectNode() : value;
    }

    /**
     * 判断任务是否已被请求取消。
     *
     * @param taskId 任务 ID
     * @return 已请求取消时返回 true
     */
    private boolean isCancelRequested(Long taskId) {
        TbJob latest = taskId == null ? null : jobMapper.selectById(taskId);
        return latest != null && Boolean.TRUE.equals(latest.getCancelRequested());
    }

}
