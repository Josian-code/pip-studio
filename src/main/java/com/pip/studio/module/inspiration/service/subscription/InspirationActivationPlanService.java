package com.pip.studio.module.inspiration.service.subscription;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotCollectRecordStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.mapper.TbInspirationUserFollowMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationActivationPlanRow;
import com.pip.studio.module.inspiration.model.form.InspirationActivationBatchForm;
import com.pip.studio.module.inspiration.model.form.InspirationActivationCancelForm;
import com.pip.studio.module.inspiration.model.form.InspirationActivationTargetForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowCancelForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowCreateForm;
import com.pip.studio.module.inspiration.model.vo.InspirationActivationBatchVO;
import com.pip.studio.module.inspiration.model.vo.InspirationActivationFailureVO;
import com.pip.studio.module.inspiration.model.vo.InspirationActivationProgressVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 首次批量订阅激活计划服务。
 */
@Service
@RequiredArgsConstructor
public class InspirationActivationPlanService {

    private static final int MAX_BATCH_SIZE = 200;
    private static final int MAX_PLAN_SIZE = 5000;
    private static final String STATUS_ACTIVE = "active";
    private static final String STATUS_CANCELLED = "cancelled";
    private static final String STATUS_FAILED = "failed";
    private static final String STATUS_COMPLETED = "completed";
    private static final String STATUS_RUNNING = "running";
    private static final String STATUS_PENDING = "pending";
    private static final Pattern PLAN_ID_PATTERN = Pattern.compile("[A-Za-z0-9_-]{8,64}");

    private final TbInspirationUserFollowMapper followMapper;
    private final InspirationFollowService followService;
    private final WorkspaceService workspaceService;
    private final Clock clock;

    /**
     * 分批创建订阅。同一批量导入的多次请求复用同一个计划 ID。
     */
    public InspirationActivationBatchVO create(
            WorkspaceRequestContext context,
            InspirationActivationBatchForm form
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        List<InspirationActivationTargetForm> targets = form == null || form.getTargets() == null
                ? List.of()
                : form.getTargets();
        if (targets.isEmpty() || targets.size() > MAX_BATCH_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        String planId = normalizeOrCreatePlanId(form == null ? "" : form.getActivationPlanId());
        List<InspirationActivationPlanRow> existing = planRows(safeContext, planId);
        if (existing.size() + targets.size() > MAX_PLAN_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "单个激活计划最多包含 5000 个订阅。");
        }

        Map<Long, InspirationActivationTargetForm> uniqueTargets = new LinkedHashMap<>();
        List<InspirationActivationFailureVO> failures = new ArrayList<>();
        for (InspirationActivationTargetForm target : targets) {
            Long channelId = target == null ? null : target.getChannelId();
            if (channelId == null) {
                failures.add(failure(null, "channel_id_required"));
                continue;
            }
            if (uniqueTargets.putIfAbsent(channelId, target) != null) {
                failures.add(failure(channelId, "duplicate_channel"));
            }
        }

        int acceptedCount = 0;
        for (Map.Entry<Long, InspirationActivationTargetForm> entry : uniqueTargets.entrySet()) {
            InspirationFollowCreateForm request = new InspirationFollowCreateForm();
            request.setFollowScene("subscription");
            request.setTargetType("channel");
            request.setTargetId(entry.getKey());
            request.setInspirationType(clean(entry.getValue().getInspirationType()).toLowerCase(Locale.ROOT));
            request.setActivationPlanId(planId);
            try {
                followService.create(safeContext, request);
                acceptedCount++;
            } catch (BusinessException ex) {
                failures.add(failure(entry.getKey(), clean(ex.getMessage())));
            }
        }
        return InspirationActivationBatchVO.builder()
                .activationPlanId(planId)
                .requestedCount(targets.size())
                .acceptedCount(acceptedCount)
                .failedCount(failures.size())
                .failures(List.copyOf(failures))
                .build();
    }

    /**
     * 查询首次激活计划的聚合进度。
     */
    public InspirationActivationProgressVO progress(
            WorkspaceRequestContext context,
            String activationPlanId
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        String planId = requirePlanId(activationPlanId);
        List<InspirationActivationPlanRow> rows = planRows(safeContext, planId);
        if (rows.isEmpty()) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        return aggregate(planId, rows);
    }

    /**
     * 取消计划中尚未完成的订阅激活，已完成订阅保持可用。
     */
    public InspirationActivationProgressVO cancel(
            WorkspaceRequestContext context,
            InspirationActivationCancelForm form
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        String planId = requirePlanId(form == null ? "" : form.getActivationPlanId());
        List<InspirationActivationPlanRow> rows = planRows(safeContext, planId);
        if (rows.isEmpty()) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        for (InspirationActivationPlanRow row : rows) {
            String state = rowState(row);
            if (!STATUS_PENDING.equals(state) && !STATUS_RUNNING.equals(state)) {
                continue;
            }
            InspirationFollowCancelForm cancelForm = new InspirationFollowCancelForm();
            cancelForm.setFollowId(row.getFollowId());
            followService.cancel(safeContext, cancelForm);
        }
        return aggregate(planId, planRows(safeContext, planId));
    }

    private InspirationActivationProgressVO aggregate(
            String planId,
            List<InspirationActivationPlanRow> rows
    ) {
        int completed = 0;
        int failed = 0;
        int cancelled = 0;
        int running = 0;
        LocalDateTime startedTime = null;
        LocalDateTime updatedTime = null;
        for (InspirationActivationPlanRow row : rows) {
            String state = rowState(row);
            if (STATUS_COMPLETED.equals(state)) {
                completed++;
            } else if (STATUS_FAILED.equals(state)) {
                failed++;
            } else if (STATUS_CANCELLED.equals(state)) {
                cancelled++;
            } else if (STATUS_RUNNING.equals(state)) {
                running++;
            }
            startedTime = earliest(startedTime, row.getFollowedTime());
            updatedTime = latest(updatedTime, latest(row.getFollowedTime(), row.getCollectFinishedTime()));
        }
        int total = rows.size();
        int pending = Math.max(0, total - completed - failed - cancelled - running);
        int terminal = completed + failed + cancelled;
        boolean finished = terminal == total;
        int progressPercent = total == 0 ? 0 : (int) Math.min(100L, Math.round(terminal * 100D / total));
        return InspirationActivationProgressVO.builder()
                .activationPlanId(planId)
                .status(planStatus(total, completed, failed, cancelled, running, pending))
                .totalCount(total)
                .completedCount(completed)
                .failedCount(failed)
                .cancelledCount(cancelled)
                .runningCount(running)
                .pendingCount(pending)
                .progressPercent(progressPercent)
                .estimatedRemainingSeconds(estimatedRemainingSeconds(
                        startedTime,
                        completed + failed,
                        running + pending
                ))
                .startedTime(startedTime)
                .updatedTime(updatedTime)
                .finished(finished)
                .build();
    }

    private String rowState(InspirationActivationPlanRow row) {
        if (row == null || !STATUS_ACTIVE.equals(clean(row.getFollowStatus()))) {
            return STATUS_CANCELLED;
        }
        JsonNode runtime = JsonPayloads.parseJson(row.getChannelMetaJson()).path("collectionRuntime");
        String activationStatus = clean(runtime.path("activationStatus").asText(""));
        if (STATUS_CANCELLED.equals(activationStatus)
                || HotspotCollectRecordStatusEnum.CANCELED.getValue().equals(clean(row.getCollectStatus()))) {
            return STATUS_CANCELLED;
        }
        if (Boolean.TRUE.equals(row.getManualRequired()) || STATUS_FAILED.equals(activationStatus)) {
            return STATUS_FAILED;
        }
        String collectStatus = clean(row.getCollectStatus());
        if ("ready".equals(activationStatus)
                && row.getCollectRecordId() != null
                || activationStatus.isBlank()
                && HotspotCollectRecordStatusEnum.isSuccessValue(collectStatus)) {
            return STATUS_COMPLETED;
        }
        if (HotspotCollectRecordStatusEnum.PENDING.getValue().equals(collectStatus)
                || HotspotCollectRecordStatusEnum.RUNNING.getValue().equals(collectStatus)) {
            return STATUS_RUNNING;
        }
        return STATUS_PENDING;
    }

    private Long estimatedRemainingSeconds(
            LocalDateTime startedTime,
            int processedCount,
            int remainingCount
    ) {
        if (remainingCount <= 0) {
            return 0L;
        }
        if (startedTime == null || processedCount <= 0) {
            return null;
        }
        long elapsedSeconds = Math.max(
                1L,
                Duration.between(startedTime, LocalDateTime.now(clock)).getSeconds()
        );
        return Math.max(1L, Math.round(elapsedSeconds * (double) remainingCount / processedCount));
    }

    private String planStatus(
            int total,
            int completed,
            int failed,
            int cancelled,
            int running,
            int pending
    ) {
        if (running > 0 || pending > 0) {
            return STATUS_RUNNING;
        }
        if (failed > 0) {
            return "completed_with_failures";
        }
        if (total > 0 && cancelled == total) {
            return STATUS_CANCELLED;
        }
        return completed > 0 ? STATUS_COMPLETED : STATUS_CANCELLED;
    }

    private List<InspirationActivationPlanRow> planRows(
            WorkspaceRequestContext context,
            String planId
    ) {
        List<InspirationActivationPlanRow> rows = followMapper.listActivationPlanRows(
                context.getWorkspaceId(),
                context.getOperatorUserId(),
                planId
        );
        return rows == null ? List.of() : rows;
    }

    private WorkspaceRequestContext requireContext(WorkspaceRequestContext context) {
        if (context == null
                || context.getWorkspaceId() == null
                || context.getOperatorUserId() == null
                || !workspaceService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        return context;
    }

    private String normalizeOrCreatePlanId(String value) {
        String planId = clean(value);
        return planId.isBlank()
                ? "activation_" + UUID.randomUUID().toString().replace("-", "")
                : requirePlanId(planId);
    }

    private String requirePlanId(String value) {
        String planId = clean(value);
        if (!PLAN_ID_PATTERN.matcher(planId).matches() || "none".equals(planId)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return planId;
    }

    private InspirationActivationFailureVO failure(Long channelId, String reason) {
        return InspirationActivationFailureVO.builder()
                .channelId(channelId)
                .reason(clean(reason).isBlank() ? "activation_failed" : clean(reason))
                .build();
    }

    private LocalDateTime earliest(LocalDateTime left, LocalDateTime right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return left.isBefore(right) ? left : right;
    }

    private LocalDateTime latest(LocalDateTime left, LocalDateTime right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return left.isAfter(right) ? left : right;
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
