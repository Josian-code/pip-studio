package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.inspiration.service.subscription.InspirationOpmlImportExecutionService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/**
 * OPML 导入队列处理器，负责认领 Job、逐项创建关注并记录导入摘要。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class InspirationOpmlImportJobService implements JobQueueTaskHandler {

    private static final String WORKER_ID = "inspiration-opml-import-worker";

    private final JobCenterService jobCenterService;
    private final JobService jobService;
    private final InspirationOpmlImportExecutionService executionService;

    @Override
    public List<String> supportedTaskTypes() {
        return List.of(HotspotJobTypeEnum.OPML_IMPORT.getValue());
    }

    @Override
    public boolean handleQueuedJob(Long taskId) {
        TbJob task = jobCenterService.claimQueuedJobById(
                taskId,
                supportedTaskTypes(),
                WORKER_ID,
                "正在导入 OPML 订阅",
                1800,
                true
        );
        if (task == null) {
            return false;
        }
        executeClaimedJob(task);
        return true;
    }

    /**
     * 执行已认领的 OPML 导入任务。
     */
    public void executeClaimedJob(TbJob task) {
        JsonNode input = JobPayloads.parseJsonNode(task == null ? "" : task.getInputJson());
        Long workspaceId = longValue(input.path("workspace_id"), task == null ? null : task.getWorkspaceId());
        Long userId = longValue(input.path("user_id"), task == null ? null : task.getUserId());
        String previewToken = input.path("preview_token").asText("").trim();
        String inspirationType = input.path("inspiration_type").asText("article").trim();
        List<String> selectedKeys = textValues(input.path("selected_keys"));
        java.util.Map<String, String> typeOverrides = new java.util.LinkedHashMap<>();
        input.path("type_overrides").fields().forEachRemaining(entry -> typeOverrides.put(entry.getKey(), entry.getValue().asText()));
        JobRefDTO jobRef = ExecutionRefs.toJobRef(task);
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(workspaceId)
                .operatorUserId(userId)
                .memberRole("member")
                .permissions(List.of())
                .requestSource("inspiration.opml.import")
                .traceId(task == null ? "" : task.getTraceId())
                .build();
        try {
            InspirationOpmlImportExecutionService.ImportResult result = executionService.execute(
                    context,
                    previewToken,
                    selectedKeys,
                    inspirationType,
                    typeOverrides,
                    progress -> appendProgress(jobRef, progress)
            );
            ObjectNode output = resultOutput(result);
            jobService.addJobArtifactRef(
                    jobRef,
                    "opml_import_summary",
                    "OPML 导入结果",
                    output,
                    output,
                    result.failed() > 0 ? "partial" : "active"
            );
            jobService.finishJobRef(
                    task.getId(),
                    "completed",
                    output,
                    result.failed() > 0
                            ? "OPML 导入完成，部分来源将在结果中标记失败"
                            : "OPML 导入完成，订阅已进入分批首次采集"
            );
        } catch (Exception ex) {
            log.warn("OPML 导入任务失败，jobId={}", task == null ? null : task.getId(), ex);
            ObjectNode output = JobPayloads.objectNode();
            output.put("error", ex.getMessage() == null ? "" : ex.getMessage());
            output.put("previewToken", previewToken);
            jobService.finishJobRef(
                    task == null ? null : task.getId(),
                    "failed",
                    output,
                    "OPML 导入失败：" + (ex.getMessage() == null ? "未知错误" : ex.getMessage())
            );
        }
    }

    private void appendProgress(
            JobRefDTO job,
            InspirationOpmlImportExecutionService.ImportProgress progress
    ) {
        ObjectNode payload = JobPayloads.objectNode();
        payload.put("processed", progress.processed());
        payload.put("total", progress.total());
        payload.put("succeeded", progress.succeeded());
        payload.put("failed", progress.failed());
        payload.put(
                "progressPercent",
                progress.total() <= 0
                        ? 100
                        : Math.min(100, Math.round(progress.processed() * 100F / progress.total()))
        );
        jobService.appendJobEventRef(
                job,
                "inspiration.opml.import.progress",
                "importing",
                "已处理 " + progress.processed() + " / " + progress.total() + " 个订阅",
                payload,
                "user",
                "running"
        );
    }

    private ObjectNode resultOutput(InspirationOpmlImportExecutionService.ImportResult result) {
        ObjectNode output = JobPayloads.objectNode();
        output.put("total", result.total());
        output.put("succeeded", result.succeeded());
        output.put("failed", result.failed());
        output.put("partial", result.failed() > 0);
        output.put("activationPlanId", result.activationPlanId());
        ArrayNode failures = output.putArray("failures");
        result.failures().stream().limit(200).forEach(failure -> {
            ObjectNode item = failures.addObject();
            item.put("itemKey", failure.itemKey());
            item.put("title", failure.title());
            item.put("feedUrl", safeArtifactUrl(failure.feedUrl()));
            item.put("reason", safeArtifactText(failure.reason()));
        });
        output.put("failuresTruncated", Math.max(0, result.failures().size() - failures.size()));
        return output;
    }

    private String safeArtifactUrl(String value) {
        String text = value == null ? "" : value.trim();
        if (text.isBlank()) {
            return "";
        }
        try {
            URI uri = URI.create(text);
            return new URI(
                    uri.getScheme(),
                    null,
                    uri.getHost(),
                    uri.getPort(),
                    uri.getPath(),
                    uri.getRawQuery() == null ? null : "redacted",
                    null
            ).toString();
        } catch (Exception ignored) {
            return "[redacted-url]";
        }
    }

    private String safeArtifactText(String value) {
        String text = value == null ? "" : value.trim();
        return text.replaceAll("(https?://[^\\s?]+)\\?[^\\s]+", "$1?[redacted]");
    }

    private Long longValue(JsonNode value, Long fallback) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            return fallback;
        }
        if (value.isNumber()) {
            return value.asLong();
        }
        try {
            String text = value.asText("").trim();
            return text.isBlank() ? fallback : Long.parseLong(text);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private List<String> textValues(JsonNode value) {
        if (value == null || !value.isArray()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        value.forEach(item -> {
            String text = item.asText("").trim();
            if (!text.isBlank()) {
                result.add(text);
            }
        });
        return List.copyOf(result);
    }
}
