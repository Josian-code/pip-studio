package com.pip.studio.module.execution.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.material.model.dto.ArticleContentPlanSnapshot;
import com.pip.studio.module.material.model.dto.InlineImageGenerationResult;
import com.pip.studio.module.material.model.dto.InlineImageGenerationItem;
import com.pip.studio.module.material.service.ArticleMediaService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * 文章正文配图任务服务，负责认领并执行正文配图队列任务。
 */
@Service
@RequiredArgsConstructor
public class ArticleInlineImageJobService implements JobQueueTaskHandler {

    private static final String TASK_TYPE = "article_inline_images";
    private static final String WORKER_ID = "article-inline-image-worker";

    private final TbJobMapper jobMapper;
    private final JobCenterService jobCenterService;
    private final ArticleMediaService articleMediaService;
    private final JobPlatformFactService jobPlatformFactService;

    /**
     * 返回当前服务支持的正文配图任务类型。
     *
     * @return 任务类型集合
     */
    @Override
    public List<String> supportedTaskTypes() {
        return List.of(TASK_TYPE);
    }

    /**
     * 按 Redis 队列传来的 Job ID 回查数据库、抢占租约并执行正文配图。
     *
     * @param taskId Job ID
     * @return 成功抢占并执行时返回 true
     */
    @Override
    public boolean handleQueuedJob(Long taskId) {
        TbJob task = claimJobById(taskId);
        if (task == null) {
            return false;
        }
        executeClaimedJob(task);
        return true;
    }

    /**
     * 立即认领并执行指定正文配图任务。
     *
     * @param taskId 任务 ID
     * @return 执行后的任务实体；任务不存在时返回 null
     */
    public TbJob executeQueuedJobNow(Long taskId) {
        TbJob task = claimJobById(taskId);
        if (task == null) {
            return taskId == null ? null : jobMapper.selectById(taskId);
        }
        executeClaimedJob(task);
        return jobMapper.selectById(taskId);
    }

    /**
     * 按任务 ID 认领正文配图任务。
     *
     * @param taskId 任务 ID
     * @return 已认领任务；无法认领时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public TbJob claimJobById(Long taskId) {
        TbJob task = taskId == null ? null : jobMapper.selectById(taskId);
        if (task == null || !TASK_TYPE.equals(JobPayloads.text(task.getType()))
                || !"queued".equals(JobPayloads.text(task.getStatus()))
                || Boolean.TRUE.equals(task.getCancelRequested())) {
            return null;
        }
        int attempts = task.getAttempts() == null ? 0 : task.getAttempts();
        int timeoutSeconds = task.getTimeoutSeconds() == null ? 300 : Math.max(1, task.getTimeoutSeconds());
        String now = utcNowText();
        String leaseExpireTime = Instant.now().plus(timeoutSeconds, ChronoUnit.SECONDS).truncatedTo(ChronoUnit.SECONDS).toString();
        boolean updated = jobMapper.update(null, new LambdaUpdateWrapper<TbJob>()
                .eq(TbJob::getId, task.getId())
                .eq(TbJob::getType, TASK_TYPE)
                .eq(TbJob::getStatus, "queued")
                .eq(TbJob::getCancelRequested, false)
                .set(TbJob::getStatus, "running")
                .set(TbJob::getAttempts, attempts + 1)
                .set(TbJob::getStartedAt, now)
                .set(TbJob::getFinishedAt, null)
                .set(TbJob::getWorkerId, WORKER_ID)
                .set(TbJob::getLeaseExpiresAt, leaseExpireTime)
                .set(TbJob::getLeaseOwner, WORKER_ID)
                .set(TbJob::getLeaseExpireTime, leaseExpireTime)
                .set(TbJob::getLastHeartbeatTime, now)
                .set(TbJob::getMessage, "正在生成正文配图")
                .set(TbJob::getUpdateTime, LocalDateTime.now())) == 1;
        return updated ? jobMapper.selectById(task.getId()) : null;
    }

    /**
     * 执行已认领的正文配图任务。
     *
     * @param task 已认领任务
     */
    public void executeClaimedJob(TbJob task) {
        ObjectNode input = parseObjectNode(task.getInputJson());
        Long articleId = longValue(input.get("article_id"));
        Long parentTaskId = longValue(input.get("parent_task_id"));
        JsonNode contentPlan = objectOrEmpty(input.get("content_plan"));
        try {
            if (isCancelRequested(task.getId())) {
                finishJob(task.getId(), "canceled", currentOutput(task.getId()), "任务已取消");
                return;
            }
            InlineImageGenerationResult result = articleMediaService.generatePlannedInlineImagesForArticle(
                    articleId,
                    articleContentPlanSnapshot(contentPlan),
                    (htmlContent, progress) -> mergeInlineImageProgress(task.getId(), parentTaskId, articleId, htmlContent, progress, "正在生成正文配图")
            );
            ObjectNode output = inlineImageOutput(articleId, JobPayloads.valueOrEmpty(result.htmlContent()), inlineImageResultPayload(result));
            String status = "failed".equals(JobPayloads.text(result.status())) ? "failed" : "completed";
            finishJob(task.getId(), status, output, JobPayloads.blankDefault(result.message(), "正文配图已生成"));
            if (parentTaskId != null && parentTaskId > 0) {
                mergeParentOutput(parentTaskId, output, null);
            }
        } catch (Exception ex) {
            String error = JobPayloads.valueOrEmpty(ex.getMessage());
            ObjectNode currentOutput = currentOutput(task.getId());
            ObjectNode output = inlineImageFailureOutput(articleId, currentOutput, contentPlan, error);
            finishJob(task.getId(), "failed", output, "任务执行失败：" + error);
            if (parentTaskId != null && parentTaskId > 0) {
                mergeParentOutput(parentTaskId, output, null);
            }
        }
    }

    /**
     * 合并正文配图进度。
     *
     * @param taskId       当前任务 ID
     * @param parentTaskId 父任务 ID
     * @param articleId    文章 ID
     * @param htmlContent  当前 HTML 正文
     * @param progress     当前配图结果
     * @param message      任务消息
     */
    private void mergeInlineImageProgress(Long taskId, Long parentTaskId, Long articleId, String htmlContent, InlineImageGenerationResult progress, String message) {
        ObjectNode progressPayload = inlineImageResultPayload(progress);
        ObjectNode output = inlineImageOutput(articleId, htmlContent, progressPayload);
        mergeJobOutput(taskId, "running", output, JobPayloads.blankDefault(textValue(progressPayload.get("message")), message));
        if (parentTaskId != null && parentTaskId > 0) {
            mergeParentOutput(parentTaskId, output, null);
        }
    }

    /**
     * 构造正文配图任务输出。
     *
     * @param articleId   文章 ID
     * @param htmlContent 当前 HTML 正文
     * @param result      配图结果
     * @return 任务输出
     */
    private ObjectNode inlineImageOutput(Long articleId, String htmlContent, ObjectNode result) {
        ObjectNode inlineResult = result == null ? JobPayloads.objectNode() : result.deepCopy();
        inlineResult.remove("article");
        ObjectNode output = JobPayloads.objectNode();
        output.put("stage", "inline_images");
        output.put("article_id", articleId);
        output.put("content_format", "html");
        output.put("partial_content", JobPayloads.valueOrEmpty(htmlContent));
        output.put("partial_char_count", JobPayloads.valueOrEmpty(htmlContent).length());
        output.set("inline_images", inlineResult);
        return output;
    }

    /**
     * 将正文配图结果写入当前任务输出协议。
     *
     * @param result 配图结果
     * @return 任务输出中的正文配图 payload
     */
    private ObjectNode inlineImageResultPayload(InlineImageGenerationResult result) {
        ObjectNode payload = JobPayloads.objectNode();
        if (result != null) {
            payload.put("status", JobPayloads.valueOrEmpty(result.status()));
            payload.put("planned", result.planned());
            payload.put("generated", result.generated());
            payload.put("failed", result.failed());
            payload.set("items", inlineImageResultItemsPayload(result.items()));
            payload.put("message", JobPayloads.valueOrEmpty(result.message()));
            if (!JobPayloads.valueOrEmpty(result.htmlContent()).isBlank()) {
                payload.put("html_content", result.htmlContent());
            }
        }
        return payload;
    }

    /**
     * 转换正文配图结果项为任务输出协议。
     *
     * @param items typed 配图结果项
     * @return 任务输出协议数组
     */
    private ArrayNode inlineImageResultItemsPayload(List<InlineImageGenerationItem> items) {
        ArrayNode payload = JobPayloads.arrayNode();
        if (items == null || items.isEmpty()) {
            return payload;
        }
        for (InlineImageGenerationItem item : items) {
            if (item == null) {
                continue;
            }
            ObjectNode value = JobPayloads.objectNode();
            value.put("image_id", item.imageId());
            value.put("status", item.status());
            if (!item.url().isBlank()) {
                value.put("url", item.url());
            }
            if (!item.alt().isBlank()) {
                value.put("alt", item.alt());
            }
            if (!item.caption().isBlank()) {
                value.put("caption", item.caption());
            }
            if (!item.message().isBlank()) {
                value.put("message", item.message());
            }
            payload.add(value);
        }
        return payload;
    }

    /**
     * 将任务输入中的内容规划事实转换为媒体模块 typed 快照。
     *
     * @param contentPlan 内容规划 JSON
     * @return 内容规划快照
     */
    private ArticleContentPlanSnapshot articleContentPlanSnapshot(JsonNode contentPlan) {
        if (!isObjectNode(contentPlan) || contentPlan.isEmpty()) {
            return ArticleContentPlanSnapshot.empty();
        }
        List<ArticleContentPlanSnapshot.Section> sections = articleContentPlanSections(contentPlan.get("sections"));
        List<ArticleContentPlanSnapshot.InlineImage> images = articleContentPlanInlineImages(contentPlan, sections);
        return new ArticleContentPlanSnapshot(sections, images);
    }

    /**
     * 转换规划小节快照。
     *
     * @param rawSections 原始小节数组
     * @return typed 小节列表
     */
    private List<ArticleContentPlanSnapshot.Section> articleContentPlanSections(JsonNode rawSections) {
        if (!isArrayNode(rawSections) || rawSections.isEmpty()) {
            return List.of();
        }
        List<ArticleContentPlanSnapshot.Section> sections = new java.util.ArrayList<>();
        for (int i = 0; i < rawSections.size(); i++) {
            JsonNode section = rawSections.get(i);
            if (!isObjectNode(section)) {
                continue;
            }
            int index = positiveInt(firstNotBlank(section.get("plan_section_index"), section.get("section_index")), i + 1);
            sections.add(new ArticleContentPlanSnapshot.Section(
                    firstNotBlank(section.get("plan_section_id"), section.get("section_id"), section.get("id"), section.get("anchor_id"), "section_" + String.format("%02d", index)),
                    index,
                    firstNotBlank(section.get("heading"), section.get("title")),
                    firstNotBlank(section.get("title"), section.get("heading")),
                    firstNotBlank(section.get("evidence_anchor"), section.get("evidence"), section.get("anchor")),
                    firstNotBlank(section.get("goal"), section.get("content_need"), section.get("slot_reason"))
            ));
        }
        return sections;
    }

    /**
     * 转换正文配图规划快照。
     *
     * @param contentPlan 内容规划
     * @param sections    typed 小节列表
     * @return typed 配图列表
     */
    private List<ArticleContentPlanSnapshot.InlineImage> articleContentPlanInlineImages(JsonNode contentPlan, List<ArticleContentPlanSnapshot.Section> sections) {
        JsonNode visualPlan = isObjectNode(contentPlan) ? contentPlan.get("visual_plan") : null;
        if (!isObjectNode(visualPlan) || Boolean.FALSE.equals(boolValue(visualPlan.get("enabled")))) {
            return List.of();
        }
        ArrayNode rawImages = firstArray(visualPlan.get("images"), visualPlan.get("image_slots"));
        if (rawImages.isEmpty()) {
            return List.of();
        }
        List<ArticleContentPlanSnapshot.InlineImage> images = new java.util.ArrayList<>();
        int maxSection = Math.max(1, sections == null ? 0 : sections.size());
        for (int i = 0; i < rawImages.size(); i++) {
            JsonNode rawImage = rawImages.get(i);
            if (!isObjectNode(rawImage)) {
                continue;
            }
            String prompt = firstNotBlank(rawImage.get("prompt"), rawImage.get("image_prompt"), rawImage.get("generation_prompt"));
            if (prompt.isBlank()) {
                continue;
            }
            int fallbackIndex = images.size() + 1;
            int sectionIndex = positiveInt(firstNotBlank(rawImage.get("insert_after_section_index"), rawImage.get("section_index"), rawImage.get("after_section_index")), fallbackIndex);
            sectionIndex = Math.max(1, Math.min(sectionIndex, maxSection));
            ArticleContentPlanSnapshot.Section section = articleContentPlanSectionAt(sections, sectionIndex);
            String planSectionId = firstNotBlank(rawImage.get("plan_section_id"), rawImage.get("section_id"), rawImage.get("anchor_id"), section == null ? "" : section.planSectionId());
            images.add(new ArticleContentPlanSnapshot.InlineImage(
                    firstNotBlank(rawImage.get("image_id"), rawImage.get("id"), "img_" + fallbackIndex),
                    prompt,
                    sectionIndex,
                    positiveInt(firstNotBlank(rawImage.get("insert_after_paragraph_index"), rawImage.get("after_paragraph_index"), rawImage.get("paragraph_index")), 1),
                    planSectionId,
                    firstNotBlank(rawImage.get("caption"), rawImage.get("image_caption"), rawImage.get("figcaption")),
                    firstNotBlank(rawImage.get("alt"), rawImage.get("caption"), section == null ? "" : section.heading()),
                    firstNotBlank(rawImage.get("section_heading"), rawImage.get("heading"), section == null ? "" : section.heading()),
                    firstNotBlank(rawImage.get("section_anchor"), rawImage.get("anchor"), rawImage.get("evidence_anchor"), section == null ? "" : section.evidenceAnchor(), section == null ? "" : section.goal())
            ));
        }
        return images;
    }

    private ArticleContentPlanSnapshot.Section articleContentPlanSectionAt(List<ArticleContentPlanSnapshot.Section> sections, int index) {
        if (sections == null || sections.isEmpty() || index <= 0 || index > sections.size()) {
            return null;
        }
        return sections.get(index - 1);
    }

    /**
     * 构造正文配图异常失败输出。
     *
     * @param articleId      文章 ID
     * @param currentOutput  当前任务输出
     * @param contentPlan    内容规划
     * @param error          异常信息
     * @return 失败输出
     */
    private ObjectNode inlineImageFailureOutput(Long articleId, JsonNode currentOutput, JsonNode contentPlan, String error) {
        JsonNode safeCurrent = currentOutput == null ? JobPayloads.emptyObjectNode() : currentOutput;
        int planned = plannedInlineImageCount(contentPlan);
        String message = "任务执行失败：" + JobPayloads.valueOrEmpty(error);
        ObjectNode inlineResult = JobPayloads.objectNode();
        inlineResult.put("status", "failed");
        inlineResult.put("planned", planned);
        inlineResult.put("generated", 0);
        inlineResult.put("failed", planned);
        inlineResult.set("items", JobPayloads.arrayNode());
        inlineResult.put("message", message);

        ObjectNode output = inlineImageOutput(articleId, textValue(safeCurrent.get("partial_content")), inlineResult);
        output.put("error", JobPayloads.valueOrEmpty(error));
        return output;
    }

    /**
     * 统计内容规划中的正文配图数量。
     *
     * @param contentPlan 内容规划
     * @return 配图数量
     */
    private int plannedInlineImageCount(JsonNode contentPlan) {
        JsonNode visualPlan = isObjectNode(contentPlan) ? contentPlan.get("visual_plan") : null;
        if (!isObjectNode(visualPlan) || Boolean.FALSE.equals(boolValue(visualPlan.get("enabled")))) {
            return 0;
        }
        ArrayNode images = firstArray(visualPlan.get("images"), visualPlan.get("image_slots"));
        return images == null ? 0 : images.size();
    }

    /**
     * 合并当前任务输出并更新状态。
     *
     * @param taskId  任务 ID
     * @param status  任务状态
     * @param patch   输出补丁
     * @param message 任务消息
     */
    private void mergeJobOutput(Long taskId, String status, ObjectNode patch, String message) {
        TbJob task = taskId == null ? null : jobMapper.selectById(taskId);
        if (task == null) {
            return;
        }
        ObjectNode output = parseObjectNode(task.getOutputJson());
        output.setAll(patch == null ? JobPayloads.objectNode() : patch);
        task.setStatus(status);
        task.setOutputJson(JobPayloads.toJsonString(output));
        task.setMessage(JobPayloads.valueOrEmpty(message));
        task.setUpdateTime(LocalDateTime.now());
        jobMapper.updateById(task);
    }

    /**
     * 合并父任务输出。
     *
     * @param parentTaskId 父任务 ID
     * @param patch        输出补丁
     * @param message      任务消息；为空时不覆盖
     */
    private void mergeParentOutput(Long parentTaskId, ObjectNode patch, String message) {
        TbJob parent = parentTaskId == null ? null : jobMapper.selectById(parentTaskId);
        if (parent == null) {
            return;
        }
        ObjectNode output = parseObjectNode(parent.getOutputJson());
        ObjectNode safePatch = patch == null ? JobPayloads.objectNode() : patch.deepCopy();
        if ("article_generate".equals(JobPayloads.text(parent.getType()))) {
            safePatch = parentInlineImageProgressPatch(safePatch);
        }
        output.setAll(safePatch);
        parent.setOutputJson(JobPayloads.toJsonString(output));
        if (message != null) {
            parent.setMessage(JobPayloads.valueOrEmpty(message));
        }
        parent.setUpdateTime(LocalDateTime.now());
        jobMapper.updateById(parent);
    }

    /**
     * 构造写回文章生成父任务的正文配图进度补丁。
     *
     * @param patch 原始正文配图输出
     * @return 父任务可安全合并的输出补丁
     */
    private ObjectNode parentInlineImageProgressPatch(ObjectNode patch) {
        ObjectNode result = JobPayloads.objectNode();
        if (patch == null || patch.isEmpty()) {
            return result;
        }
        copyIfPresent(patch, result, "article_id");
        copyIfPresent(patch, result, "content_format");
        copyIfPresent(patch, result, "partial_content");
        copyIfPresent(patch, result, "partial_char_count");
        copyIfPresent(patch, result, "inline_images");
        copyIfPresent(patch, result, "error");
        return result;
    }

    /**
     * 存在字段时复制到目标对象。
     *
     * @param source 源对象
     * @param target 目标对象
     * @param key    字段名
     */
    private void copyIfPresent(ObjectNode source, ObjectNode target, String key) {
        if (source != null && source.has(key)) {
            target.set(key, source.get(key).deepCopy());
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
    private void finishJob(Long taskId, String status, ObjectNode output, String message) {
        TbJob task = taskId == null ? null : jobMapper.selectById(taskId);
        if (task == null) {
            return;
        }
        task.setStatus(status);
        ObjectNode safeOutput = output == null ? JobPayloads.objectNode() : output;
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
    private ObjectNode currentOutput(Long taskId) {
        TbJob latest = taskId == null ? null : jobMapper.selectById(taskId);
        return latest == null ? JobPayloads.objectNode() : parseObjectNode(latest.getOutputJson());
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
     * 返回第一个非空文本。
     *
     * @param values 候选值
     * @return 文本
     */
    private String firstNotBlank(Object... values) {
        for (Object value : values) {
            String text = textValue(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    /**
     * 返回第一个非空数组节点。
     *
     * @param arrays 候选数组
     * @return 数组节点
     */
    private ArrayNode firstArray(JsonNode... arrays) {
        for (JsonNode array : arrays) {
            if (isArrayNode(array) && !array.isEmpty()) {
                return (ArrayNode) array;
            }
        }
        return JobPayloads.arrayNode();
    }

    /**
     * 解析正整数。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return 正整数或默认值
     */
    private int positiveInt(Object value, int defaultValue) {
        try {
            String text = textValue(value);
            int parsed = text.isBlank() ? defaultValue : Integer.parseInt(text);
            return parsed > 0 ? parsed : defaultValue;
        } catch (Exception ignored) {
            return defaultValue;
        }
    }

    /**
     * 按客户端和模型返回习惯解析可空布尔值。
     *
     * @param value 原始值
     * @return 可识别时返回布尔值，无法识别时返回 null
     */
    private Boolean boolValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof JsonNode node) {
            if (node.isMissingNode() || node.isNull()) {
                return null;
            }
            if (node.isBoolean()) {
                return node.asBoolean();
            }
            if (node.isNumber()) {
                return node.asDouble() != 0D;
            }
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value instanceof Number number) {
            return number.doubleValue() != 0D;
        }
        String text = textValue(value).toLowerCase();
        if (text.isBlank()) {
            return null;
        }
        if (List.of("1", "true", "yes", "on").contains(text)) {
            return true;
        }
        if (List.of("0", "false", "no", "off").contains(text)) {
            return false;
        }
        return null;
    }

    /**
     * 将对象转换为长整数。
     *
     * @param value 原始值
     * @return 长整数；无法转换时返回 null
     */
    private Long longValue(Object value) {
        if (value instanceof JsonNode node) {
            if (node.isMissingNode() || node.isNull()) {
                return null;
            }
            if (node.isNumber()) {
                return node.asLong();
            }
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            String text = textValue(value).trim();
            return text.isBlank() ? null : Long.parseLong(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    private ObjectNode parseObjectNode(String value) {
        JsonNode parsed = JobPayloads.parseJsonNode(value);
        return isObjectNode(parsed) ? (ObjectNode) parsed : JobPayloads.objectNode();
    }

    private JsonNode objectOrEmpty(JsonNode value) {
        return isObjectNode(value) ? value : JobPayloads.emptyObjectNode();
    }

    private boolean isObjectNode(JsonNode value) {
        return value != null && value.isObject();
    }

    private boolean isArrayNode(JsonNode value) {
        return value != null && value.isArray();
    }

    private String textValue(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof JsonNode node) {
            if (node.isMissingNode() || node.isNull()) {
                return "";
            }
            return node.isValueNode() ? node.asText() : node.toString();
        }
        return JobPayloads.text(value);
    }
}
