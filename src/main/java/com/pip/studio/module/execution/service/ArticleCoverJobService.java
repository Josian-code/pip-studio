package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.material.service.ArticleMediaService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * 文章封面生成任务服务，负责认领并执行发布封面生成队列任务。
 */
@Service
@RequiredArgsConstructor
public class ArticleCoverJobService implements JobQueueTaskHandler {

    private static final String TASK_TYPE = "cover_generate";
    private static final String WORKER_ID = "article-cover-worker";

    private final TbJobMapper jobMapper;
    private final ArticleMediaService articleMediaService;
    private final JobCenterService jobCenterService;
    private final JobPlatformFactService jobPlatformFactService;

    /**
     * 返回当前服务支持的封面生成任务类型。
     *
     * @return 任务类型集合
     */
    @Override
    public List<String> supportedTaskTypes() {
        return List.of(TASK_TYPE);
    }

    /**
     * 按 Redis 队列传来的 Job ID 回查数据库、抢占租约并执行封面生成。
     *
     * @param taskId Job ID
     * @return 成功抢占并执行时返回 true
     */
    @Override
    public boolean handleQueuedJob(Long taskId) {
        TbJob task = jobCenterService.claimQueuedJobById(taskId, supportedTaskTypes(), WORKER_ID, "正在生成封面图", 180, true);
        if (task == null) {
            return false;
        }
        executeClaimedJob(task);
        return true;
    }

    /**
     * 执行已认领的封面生成任务。
     *
     * @param task 已认领任务
     */
    public void executeClaimedJob(TbJob task) {
        JsonNode input = JobPayloads.parseJsonNode(task.getInputJson());
        Long articleId = longValue(input.path("article_id"));
        try {
            String coverPath = articleMediaService.generateCoverForArticle(
                    articleId,
                    input.path("prompt_hint").asText(""),
                    input.path("title_override").asText("")
            );
            if (isCancelRequested(task.getId())) {
                finishJob(task.getId(), "canceled", currentOutput(task.getId()), "任务已取消");
                return;
            }
            ObjectNode output = JobPayloads.objectNode();
            output.put("article_id", articleId);
            output.put("cover_path", coverPath);
            finishJob(task.getId(), "completed", output, "封面图已生成");
        } catch (Exception ex) {
            ObjectNode output = JobPayloads.objectNode();
            output.put("error", JobPayloads.valueOrEmpty(ex.getMessage()));
            finishJob(task.getId(), "failed", output, "任务执行失败：" + JobPayloads.valueOrEmpty(ex.getMessage()));
        }
    }

    /**
     * 完成任务状态收敛。
     *
     * @param taskId  任务 ID
     * @param status  任务状态
     * @param output  任务输出
     * @param message 任务消息
     */
    private void finishJob(Long taskId, String status, JsonNode output, String message) {
        TbJob task = taskId == null ? null : jobMapper.selectById(taskId);
        if (task == null) {
            return;
        }
        JsonNode safeOutput = safeOutput(output);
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
        jobPlatformFactService.recordFinalJobFacts(task, safeOutput, message);
    }

    /**
     * 读取任务当前输出。
     *
     * @param taskId 任务 ID
     * @return 当前输出 JSON
     */
    private JsonNode currentOutput(Long taskId) {
        TbJob latest = taskId == null ? null : jobMapper.selectById(taskId);
        return latest == null ? JobPayloads.emptyObjectNode() : JobPayloads.parseJsonNode(latest.getOutputJson());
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

    /**
     * 返回 UTC ISO 时间文本。
     *
     * @return 时间文本
     */
    private String utcNowText() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
    }

    /**
     * 将对象转换为长整数。
     *
     * @param value 原始值
     * @return 长整数；无法转换时返回 null
     */
    private Long longValue(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) {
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

    private JsonNode safeOutput(JsonNode output) {
        return output == null || output.isNull() || output.isMissingNode() || !output.isObject() ? JobPayloads.emptyObjectNode() : output;
    }
}
