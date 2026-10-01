package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotExpansionStatusEnum;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.inspiration.model.vo.HotspotExpansionVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotExpansionService;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 热点个性化拓展任务服务，负责认领并执行热点拓展生成 Job。
 */
@Service
@RequiredArgsConstructor
public class HotspotExpansionJobService implements JobQueueTaskHandler {

    /** 热点发散任务租约的执行器标识。 */
    private static final String WORKER_ID = "hotspot-expansion-worker";
    /** 由后台任务恢复的调用上下文来源。 */
    private static final String REQUEST_SOURCE = "job";

    private final UserService userService;
    private final HotspotExpansionService hotspotExpansionService;
    private final JobCenterService jobCenterService;
    private final JobService jobService;

    /**
     * 返回当前服务支持的任务类型。
     *
     * @return 任务类型集合
     */
    @Override
    public List<String> supportedTaskTypes() {
        return List.of(HotspotJobTypeEnum.EXPANSION_GENERATE.getValue());
    }

    /**
     * 按 Redis 队列传来的 Job ID 回查数据库、抢占租约并执行热点拓展。
     *
     * @param taskId Job ID
     * @return 成功抢占并执行时返回 true
     */
    @Override
    public boolean handleQueuedJob(Long taskId) {
        TbJob task = jobCenterService.claimQueuedJobById(
                taskId,
                supportedTaskTypes(),
                WORKER_ID,
                "正在生成热点拓展选题",
                300,
                true
        );
        if (task == null) {
            return false;
        }
        executeClaimedJob(task);
        return true;
    }

    /**
     * 执行已认领的热点拓展任务。
     *
     * @param task 已认领任务
     */
    public void executeClaimedJob(TbJob task) {
        JsonNode input = JobPayloads.parseJsonNode(task == null ? "" : task.getInputJson());
        String sessionId = textValue(input.get("session_id"));
        // Job 行是身份事实，输入 JSON 只提供 session 定位，不能覆盖空间和操作者。
        Long effectiveWorkspaceId = task.getWorkspaceId();
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(effectiveWorkspaceId)
                .operatorUserId(task.getUserId())
                .traceId(task.getTraceId())
                .requestSource(REQUEST_SOURCE)
                .build();
        try {
            userService.requireUserRef(task.getUserId());
            HotspotExpansionVO expansion = hotspotExpansionService.executeGeneration(context, task.getId(), sessionId);
            ObjectNode output = JobPayloads.objectNode();
            output.put("sessionId", expansion == null ? "" : JobPayloads.valueOrEmpty(expansion.getSessionId()));
            output.put("expansionItemCount", expansion == null || expansion.getItems() == null ? 0 : expansion.getItems().size());
            output.put("stage", HotspotExpansionStatusEnum.COMPLETED.getValue());
            jobService.finishJobRef(task.getId(), HotspotExpansionStatusEnum.COMPLETED.getValue(), output, "热点拓展选题生成完成");
        } catch (Exception ex) {
            // session 的归属和失败写入由 inspiration 负责，不能在拒绝访问后再次越权覆盖。
            Code failure = ex instanceof BusinessException business
                    ? Code.getCodeByCodeInt(business.getCodeInt()) : Code.TEXT_MODEL_NO_CONTENT;
            if (failure == null) {
                failure = Code.TEXT_MODEL_NO_CONTENT;
            }
            ObjectNode output = JobPayloads.objectNode();
            output.put("sessionId", JobPayloads.valueOrEmpty(sessionId));
            output.put("errorCode", failure.name());
            output.put("error", failure.getMessage());
            output.put("stage", HotspotExpansionStatusEnum.FAILED.getValue());
            jobService.finishJobRef(task.getId(), HotspotExpansionStatusEnum.FAILED.getValue(), output, "热点拓展选题生成失败");
        } finally {
            hotspotExpansionService.releaseGenerationSlot(effectiveWorkspaceId);
        }
    }

    private String textValue(JsonNode value) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            return "";
        }
        return value.asText("").trim();
    }
}
