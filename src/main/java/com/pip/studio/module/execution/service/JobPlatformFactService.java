package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.module.billing.service.BillingService;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * Job写入平台 JobEvent / JobArtifact 的旁路服务。
 */
@Service
@RequiredArgsConstructor
public class JobPlatformFactService {

    private final JobService jobApplicationService;
    private final BillingService billingService;

    /**
     * 为已完成收敛的Job记录最终事件和产物。
     *
     * @param task    任务记录
     * @param output  任务输出
     * @param message 任务消息
     */
    void recordFinalJobFacts(TbJob task, JsonNode output, String message) {
        if (task == null || task.getId() == null) {
            return;
        }
        JobFactDescriptor descriptor = descriptor(task);
        if (descriptor == null) {
            return;
        }
        try {
            String status = JobPayloads.blankDefault(task.getStatus(), "recorded");
            JsonNode payload = payload(task, output, message);
            jobApplicationService.appendJobEvent(
                    task,
                    finalEventType(status),
                    descriptor.stagePrefix() + finalEventSuffix(status),
                    JobPayloads.valueOrEmpty(message),
                    payload,
                    "user",
                    status
            );
            jobApplicationService.addJobArtifact(
                    task,
                    descriptor.artifactType(),
                    descriptor.artifactName(),
                    payload,
                    summary(task, output, message),
                    artifactStatus(status)
            );
            recordExecutionUsage(task, payload, message);
        } catch (Exception ignored) {
            // 平台事实记录不能影响Job状态收敛。
        }
    }

    private void recordExecutionUsage(TbJob task, JsonNode payload, String message) {
        if (billingService == null || task == null || task.getWorkspaceId() == null || task.getId() == null) {
            return;
        }
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(task.getWorkspaceId())
                .operatorUserId(task.getUserId())
                .requestSource("execution")
                .traceId(JobPayloads.valueOrEmpty(task.getTraceId()))
                .build();
        ObjectNode usagePayload = JobPayloads.objectNode();
        usagePayload.put("jobId", task.getId());
        usagePayload.put("commandId", task.getCommandId() == null ? 0L : task.getCommandId());
        usagePayload.put("jobType", JobPayloads.valueOrEmpty(task.getType()));
        usagePayload.put("jobStatus", JobPayloads.valueOrEmpty(task.getStatus()));
        usagePayload.put("message", JobPayloads.valueOrEmpty(message));
        usagePayload.set("summary", safeObjectNode(payload));
        billingService.recordActualUsage(
                context,
                null,
                task.getId(),
                "execution",
                "jobFinished",
                "",
                "",
                "job",
                BigDecimal.ONE,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                "execution.job.finish",
                usagePayload,
                JobPayloads.valueOrEmpty(task.getTraceId())
        );
    }

    private JsonNode payload(TbJob task, JsonNode output, String message) {
        ObjectNode payload = JobPayloads.objectNode();
        payload.put("taskId", task.getId());
        payload.put("taskType", JobPayloads.valueOrEmpty(task.getType()));
        payload.put("taskStatus", JobPayloads.valueOrEmpty(task.getStatus()));
        payload.put("message", JobPayloads.valueOrEmpty(message));
        payload.set("output", safeObjectNode(output));
        return payload;
    }

    private JsonNode summary(TbJob task, JsonNode output, String message) {
        ObjectNode summary = JobPayloads.objectNode();
        summary.put("taskId", task.getId());
        summary.put("taskType", JobPayloads.valueOrEmpty(task.getType()));
        summary.put("taskStatus", JobPayloads.valueOrEmpty(task.getStatus()));
        summary.put("message", JobPayloads.valueOrEmpty(message));
        JsonNode safeOutput = safeObjectNode(output);
        copyIfPresent(safeOutput, summary, "article_id");
        copyIfPresent(safeOutput, summary, "contentItemId");
        copyIfPresent(safeOutput, summary, "publishPackageId");
        copyIfPresent(safeOutput, summary, "media_id");
        copyIfPresent(safeOutput, summary, "count");
        copyIfPresent(safeOutput, summary, "image_count");
        copyIfPresent(safeOutput, summary, "cover_path");
        copyIfPresent(safeOutput, summary, "picked_hotspot_title");
        copyIfPresent(safeOutput, summary, "draftSaved");
        copyIfPresent(safeOutput, summary, "successMeaning");
        copyIfPresent(safeOutput, summary, "externalEffectUnknown");
        copyIfPresent(safeOutput, summary, "error");
        return summary;
    }

    private JsonNode safeObjectNode(JsonNode value) {
        return value == null || value.isNull() || value.isMissingNode() || !value.isObject() ? JobPayloads.emptyObjectNode() : value;
    }

    private void copyIfPresent(JsonNode source, ObjectNode target, String key) {
        if (source != null && source.has(key)) {
            target.set(key, source.get(key));
        }
    }

    private JobFactDescriptor descriptor(TbJob task) {
        JobFactDescriptor hotspotDescriptor = hotspotDescriptor(task);
        if (hotspotDescriptor != null) {
            return hotspotDescriptor;
        }
        return switch (JobPayloads.text(task.getType())) {
            case "cover_generate" -> new JobFactDescriptor("封面生成", "media.articleCover", "文章封面图");
            case "article_inline_images" -> new JobFactDescriptor("正文配图", "media.articleInlineImages", "文章正文配图");
            case "sticker_publish" -> new JobFactDescriptor("公众号贴图发布", "publish.wechatStickerDraftReceipt", "公众号贴图草稿发布回执");
            default -> null;
        };
    }

    private JobFactDescriptor hotspotDescriptor(TbJob task) {
        return HotspotJobTypeEnum.fromValue(task == null ? "" : task.getType())
                .map(type -> new JobFactDescriptor(type.getDesc(), type.getFactSourceType(), type.getFactArtifactTitle()))
                .orElse(null);
    }

    private String finalEventType(String status) {
        return switch (JobPayloads.text(status)) {
            case "completed" -> "job.completed";
            case "failed" -> "job.failed";
            case "canceled" -> "job.canceled";
            default -> "job.finished";
        };
    }

    private String finalEventSuffix(String status) {
        return switch (JobPayloads.text(status)) {
            case "completed" -> "完成";
            case "failed" -> "失败";
            case "canceled" -> "取消";
            default -> "结束";
        };
    }

    private String artifactStatus(String status) {
        return "completed".equals(JobPayloads.text(status)) ? "active" : JobPayloads.blankDefault(status, "recorded");
    }

    private record JobFactDescriptor(String stagePrefix, String artifactType, String artifactName) {
    }
}
