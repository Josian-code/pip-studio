package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminBatchPolicyDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminBatchTarget;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminBatchGovernanceMutationService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminBatchGovernanceService;
import com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 灵感资讯后台批量治理 Job 处理器。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class InspirationAdminBatchGovernanceJobService implements JobQueueTaskHandler {

    private static final String WORKER_ID = "inspiration-admin-batch-governance-worker";
    private static final String RESULT_SUMMARY_ARTIFACT_TYPE = "inspiration_admin_batch_result";
    private static final String RESULT_ITEM_ARTIFACT_TYPE = "inspiration_admin_batch_result_item";

    private final JobCenterService jobCenterService;
    private final JobService jobService;
    private final InspirationAdminBatchGovernanceMutationService mutationService;
    private final InspirationNewsConfigService configService;
    @Qualifier("mgrAsyncExecutor")
    private final Executor mgrAsyncExecutor;

    @Override
    public List<String> supportedTaskTypes() {
        return List.of(HotspotJobTypeEnum.ADMIN_BATCH_GOVERNANCE.getValue());
    }

    @Override
    public boolean handleQueuedJob(Long taskId) {
        InspirationAdminBatchPolicyDTO currentPolicy = configService.currentAdminBatchPolicy();
        TbJob task = jobCenterService.claimQueuedJobById(
                taskId,
                supportedTaskTypes(),
                WORKER_ID,
                "正在执行灵感渠道批量治理",
                currentPolicy.jobTimeoutSeconds(),
                true
        );
        if (task == null) {
            return false;
        }
        executeClaimedJob(task);
        return true;
    }

    public void executeClaimedJob(TbJob task) {
        JsonNode input = JobPayloads.parseJsonNode(task == null ? "" : task.getInputJson());
        String action = input.path("action").asText("").trim();
        Long operatorUserId = longValue(input.path("operator_user_id"), task == null ? null : task.getUserId());
        Long commandId = task == null ? null : task.getCommandId();
        String reason = input.path("reason").asText("").trim();
        JsonNode parametersNode = input.path("parameters");
        Map<String, Object> parameters = parseParameters(parametersNode);
        List<InspirationAdminBatchTarget> targets = parseTargets(input.path("targets"));
        InspirationAdminBatchPolicyDTO policy = parsePolicy(input.path("governance_policy"));
        List<ObjectNode> results = new ArrayList<>();
        boolean timedOut = false;
        long deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(policy.jobTimeoutSeconds());
        try {
            execution:
            for (int chunkStart = 0; chunkStart < targets.size(); chunkStart += policy.chunkSize()) {
                int chunkEnd = Math.min(targets.size(), chunkStart + policy.chunkSize());
                for (int waveStart = chunkStart; waveStart < chunkEnd; waveStart += policy.maxConcurrency()) {
                    if (isCancelRequested(task)) {
                        appendRemaining(results, targets, waveStart, "cancelled", Code.INSP_JOB_CANCELLED, "任务已取消");
                        break execution;
                    }
                    if (System.nanoTime() >= deadlineNanos) {
                        timedOut = true;
                        appendRemaining(results, targets, waveStart, "failed", Code.INSP_JOB_NOT_ACCEPTED, "任务超时，剩余对象未执行");
                        break execution;
                    }
                    int waveEnd = Math.min(chunkEnd, waveStart + policy.maxConcurrency());
                    List<CompletableFuture<TargetExecutionResult>> futures = new ArrayList<>();
                    for (int index = waveStart; index < waveEnd; index++) {
                        InspirationAdminBatchTarget target = targets.get(index);
                        futures.add(CompletableFuture.supplyAsync(
                                () -> executeTarget(task, target, action, parameters, operatorUserId, commandId, reason, policy),
                                mgrAsyncExecutor
                        ));
                    }
                    futures.stream().map(CompletableFuture::join).map(TargetExecutionResult::row).forEach(results::add);
                }
                ResultCounts counts = counts(results);
                appendProgress(task, results.size(), targets.size(), counts.succeeded(), counts.failed(),
                        counts.skipped(), counts.conflicted(), counts.cancelled());
            }
            ResultCounts counts = counts(results);
            ObjectNode output = summary(action, targets.size(), counts.succeeded(), counts.failed(), counts.skipped(),
                    counts.conflicted(), counts.cancelled(), policy, timedOut);
            jobService.addJobArtifactRows(
                    task,
                    RESULT_ITEM_ARTIFACT_TYPE,
                    "灵感渠道批量治理对象结果",
                    results
            );
            jobService.addJobArtifact(
                    task,
                    RESULT_SUMMARY_ARTIFACT_TYPE,
                    "灵感渠道批量治理结果",
                    output,
                    output,
                    counts.failed() > 0 || counts.skipped() > 0 || counts.conflicted() > 0 || counts.cancelled() > 0
                            ? "partial"
                            : "active"
            );
            String status = isCancelRequested(task) ? "canceled" : timedOut ? "failed" : "completed";
            jobService.finishJobRef(
                    task.getId(),
                    status,
                    output,
                    status.equals("canceled")
                            ? "批量治理已取消，已处理对象保留结果"
                            : timedOut
                            ? "批量治理超时，已处理对象保留结果"
                            : counts.failed() > 0 || counts.skipped() > 0 || counts.conflicted() > 0
                            ? "批量治理完成，部分对象未执行"
                            : "批量治理完成"
            );
        } catch (Exception ex) {
            log.warn("灵感渠道批量治理任务失败，jobId={}", task == null ? null : task.getId(), ex);
            ObjectNode output = JsonPayloads.objectNode();
            output.put("action", action);
            output.put("errorCode", "INSP_BATCH_JOB_FAILED");
            output.put("errorMessage", "批量治理任务执行失败");
            jobService.finishJobRef(task == null ? null : task.getId(), "failed", output, "批量治理任务失败");
        }
    }

    private void appendProgress(
            TbJob task,
            int processed,
            int total,
            int succeeded,
            int failed,
            int skipped,
            int conflicted,
            int cancelled
    ) {
        ObjectNode payload = JsonPayloads.objectNode();
        payload.put("processed", processed);
        payload.put("total", total);
        payload.put("succeeded", succeeded);
        payload.put("failed", failed);
        payload.put("skipped", skipped);
        payload.put("conflicted", conflicted);
        payload.put("cancelled", cancelled);
        payload.put("progressPercent", total == 0 ? 100 : Math.min(100, Math.round(processed * 100F / total)));
        jobService.appendJobEvent(
                task,
                "inspiration.admin.batch.progress",
                "governance",
                "已处理 " + processed + " / " + total + " 个渠道",
                payload,
                "user",
                "running"
        );
    }

    private ObjectNode summary(
            String action,
            int total,
            int succeeded,
            int failed,
            int skipped,
            int conflicted,
            int cancelled,
            InspirationAdminBatchPolicyDTO policy,
            boolean timedOut
    ) {
        ObjectNode output = JsonPayloads.objectNode();
        output.put("action", action);
        output.put("total", total);
        output.put("succeeded", succeeded);
        output.put("failed", failed);
        output.put("skipped", skipped);
        output.put("conflicted", conflicted);
        output.put("cancelled", cancelled);
        output.put("timedOut", timedOut);
        output.put("configVersion", policy.configVersion());
        output.set("governancePolicy", JsonPayloads.toJsonNode(policy));
        output.put("partial", failed > 0 || skipped > 0 || conflicted > 0 || cancelled > 0);
        output.put("resultArtifactType", RESULT_ITEM_ARTIFACT_TYPE);
        return output;
    }

    private TargetExecutionResult executeTarget(
            TbJob task,
            InspirationAdminBatchTarget target,
            String action,
            Map<String, Object> parameters,
            Long operatorUserId,
            Long commandId,
            String reason,
            InspirationAdminBatchPolicyDTO policy
    ) {
        try {
            if (InspirationAdminBatchGovernanceService.ACTION_RECOVER_CHANNELS.equals(action)) {
                Long recoveryJobId = mutationService.submitRecovery(target, operatorUserId, task.getId(),
                        task.getExecutionToken(), reason, policy.objectTimeoutSeconds());
                ObjectNode row = result(target, "succeeded", Code.SUCCESS, "已提交恢复任务，采集结果见渠道详情");
                row.put("recoveryJobId", recoveryJobId);
                return new TargetExecutionResult(row);
            }
            mutationService.apply(
                    target,
                    action,
                    parameters,
                    operatorUserId,
                    commandId,
                    task.getId(),
                    reason,
                    policy.objectTimeoutSeconds()
            );
            return new TargetExecutionResult(result(target, "succeeded", Code.SUCCESS, "已完成"));
        } catch (BusinessException ex) {
            Code code = codeOf(ex);
            return new TargetExecutionResult(result(target, resultStatus(code), code, safeMessage(ex)));
        } catch (Exception ex) {
            log.warn("批量治理对象执行失败，jobId={}, channelId={}", task.getId(),
                    target == null ? null : target.getChannelId(), ex);
            return new TargetExecutionResult(result(target, "failed", Code.INSP_JOB_NOT_ACCEPTED, "对象执行失败"));
        }
    }

    private void appendRemaining(
            List<ObjectNode> results,
            List<InspirationAdminBatchTarget> targets,
            int start,
            String status,
            Code code,
            String message
    ) {
        for (int index = Math.max(0, start); index < targets.size(); index++) {
            results.add(result(targets.get(index), status, code, message));
        }
    }

    private ResultCounts counts(List<ObjectNode> results) {
        int succeeded = 0;
        int failed = 0;
        int skipped = 0;
        int conflicted = 0;
        int cancelled = 0;
        for (ObjectNode row : results) {
            switch (row.path("status").asText("failed")) {
                case "succeeded" -> succeeded++;
                case "skipped" -> skipped++;
                case "conflict" -> conflicted++;
                case "cancelled" -> cancelled++;
                default -> failed++;
            }
        }
        return new ResultCounts(succeeded, failed, skipped, conflicted, cancelled);
    }

    private InspirationAdminBatchPolicyDTO parsePolicy(JsonNode node) {
        InspirationAdminBatchPolicyDTO fallback = configService.currentAdminBatchPolicy();
        if (node == null || !node.isObject()) {
            return fallback;
        }
        return new InspirationAdminBatchPolicyDTO(
                node.path("configVersion").asText(fallback.configVersion()),
                bounded(node, "maxTargets", fallback.maxTargets(), 1, 2_000),
                bounded(node, "previewTtlSeconds", fallback.previewTtlSeconds(), 60, 3_600),
                bounded(node, "chunkSize", fallback.chunkSize(), 1, 500),
                bounded(node, "maxConcurrency", fallback.maxConcurrency(), 1, 8),
                bounded(node, "objectTimeoutSeconds", fallback.objectTimeoutSeconds(), 5, 300),
                bounded(node, "jobTimeoutSeconds", fallback.jobTimeoutSeconds(), 300, 86_400),
                bounded(node, "maxRetries", fallback.maxRetries(), 1, 5)
        );
    }

    private int bounded(JsonNode node, String field, int fallback, int min, int max) {
        return Math.max(min, Math.min(max, node.path(field).asInt(fallback)));
    }

    private ObjectNode result(InspirationAdminBatchTarget target, String status, Code code, String message) {
        ObjectNode row = JsonPayloads.objectNode();
        row.put("channelId", target == null || target.getChannelId() == null ? 0L : target.getChannelId());
        row.put("channelKey", target == null ? "" : JsonPayloads.valueOrEmpty(target.getChannelKey()));
        row.put("status", status);
        row.put("reasonCode", code == null ? "" : code.name());
        row.put("message", message == null ? "" : message);
        return row;
    }

    private Code codeOf(BusinessException exception) {
        if (exception == null || exception.getCodeInt() == null) {
            return Code.INSP_JOB_NOT_ACCEPTED;
        }
        for (Code code : Code.values()) {
            if (code.getCode() == exception.getCodeInt()) {
                return code;
            }
        }
        return Code.INSP_JOB_NOT_ACCEPTED;
    }

    private String resultStatus(Code code) {
        if (code == Code.INSP_VERSION_CONFLICT) {
            return "conflict";
        }
        if (code == Code.INSP_STATE_NOT_ALLOWED || code == Code.INSP_ACTION_NOT_SUPPORTED) {
            return "skipped";
        }
        return "failed";
    }

    private String safeMessage(BusinessException exception) {
        String message = exception == null ? "" : exception.getMessage();
        return message == null || message.isBlank() ? "对象未执行" : message;
    }

    private boolean isCancelRequested(TbJob task) {
        return jobService.isCancellationRequested(task);
    }

    private List<InspirationAdminBatchTarget> parseTargets(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<InspirationAdminBatchTarget> targets = new ArrayList<>();
        node.forEach(item -> targets.add(new InspirationAdminBatchTarget(
                item.path("channelId").isNumber() ? item.path("channelId").asLong() : null,
                item.path("channelKey").asText(""),
                item.path("version").isNumber() ? item.path("version").asLong() : null,
                item.path("recoveryAction").asText("recover")
        )));
        return List.copyOf(targets);
    }

    private Map<String, Object> parseParameters(JsonNode node) {
        if (node == null || !node.isObject()) {
            return Map.of();
        }
        Map<String, Object> parameters = new LinkedHashMap<>();
        node.fields().forEachRemaining(entry -> {
            JsonNode value = entry.getValue();
            if (value == null || value.isNull()) {
                parameters.put(entry.getKey(), null);
            } else if (value.isBoolean()) {
                parameters.put(entry.getKey(), value.asBoolean());
            } else if (value.isIntegralNumber()) {
                parameters.put(entry.getKey(), value.asLong());
            } else {
                parameters.put(entry.getKey(), value.asText(""));
            }
        });
        return parameters;
    }

    private Long longValue(JsonNode node, Long fallback) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return fallback;
        }
        return node.isNumber() ? node.asLong() : fallback;
    }

    private record TargetExecutionResult(ObjectNode row) {
    }

    private record ResultCounts(int succeeded, int failed, int skipped, int conflicted, int cancelled) {
    }
}
