package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.enums.HotspotExpansionStatusEnum;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.inspiration.model.vo.HotspotExpansionVO;
import com.pip.studio.module.inspiration.service.expansion.HotspotExpansionService;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 热点个性化拓展任务服务，负责认领并执行热点拓展生成 Job。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class HotspotExpansionJobService implements JobQueueTaskHandler {

    private static final String WORKER_ID = "hotspot-expansion-worker";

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
        Long userId = longValue(input.get("user_id"));
        Long workspaceId = longValue(input.get("workspace_id"));
        String sessionId = textValue(input.get("session_id"));
        Long effectiveWorkspaceId = workspaceId == null ? task.getWorkspaceId() : workspaceId;
        Long effectiveUserId = userId == null ? task.getUserId() : userId;
        try {
            UserRefDTO user = userService.userRef(effectiveUserId);
            HotspotExpansionVO expansion = hotspotExpansionService.executeGeneration(user, effectiveWorkspaceId, sessionId);
            ObjectNode output = JobPayloads.objectNode();
            output.put("sessionId", expansion == null ? "" : JobPayloads.valueOrEmpty(expansion.getSessionId()));
            output.put("expansionItemCount", expansion == null || expansion.getItems() == null ? 0 : expansion.getItems().size());
            output.put("stage", HotspotExpansionStatusEnum.COMPLETED.getValue());
            jobService.finishJobRef(task.getId(), HotspotExpansionStatusEnum.COMPLETED.getValue(), output, "热点拓展选题生成完成");
        } catch (Exception ex) {
            try {
                hotspotExpansionService.markGenerationFailed(effectiveWorkspaceId, effectiveUserId, sessionId, "20002", JobPayloads.valueOrEmpty(ex.getMessage()));
            } catch (Exception markException) {
                log.warn("热点拓展任务标记 session 失败，jobId={}, sessionId={}, error={}", task.getId(), sessionId, JobPayloads.valueOrEmpty(markException.getMessage()));
            }
            ObjectNode output = JobPayloads.objectNode();
            output.put("sessionId", JobPayloads.valueOrEmpty(sessionId));
            output.put("error", JobPayloads.valueOrEmpty(ex.getMessage()));
            output.put("stage", HotspotExpansionStatusEnum.FAILED.getValue());
            jobService.finishJobRef(task.getId(), HotspotExpansionStatusEnum.FAILED.getValue(), output, "热点拓展选题生成失败：" + JobPayloads.valueOrEmpty(ex.getMessage()));
        } finally {
            hotspotExpansionService.releaseGenerationSlot(effectiveWorkspaceId);
        }
    }

    private Long longValue(JsonNode value) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            return null;
        }
        if (value.isNumber()) {
            return value.asLong();
        }
        try {
            String text = value.asText("").trim();
            return text.isBlank() ? null : Long.parseLong(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String textValue(JsonNode value) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            return "";
        }
        return value.asText("").trim();
    }
}
