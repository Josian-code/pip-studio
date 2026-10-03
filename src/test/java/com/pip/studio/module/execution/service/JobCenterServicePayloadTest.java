package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.admin.service.SystemSettingService;
import com.pip.studio.module.execution.model.dto.QueueSettingsSnapshot;
import com.pip.studio.module.execution.model.dto.QueueSettingsUpdate;
import com.pip.studio.module.execution.model.dto.QueueStatsSnapshot;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.vo.JobTaskActionVO;
import com.pip.studio.module.execution.model.vo.JobTaskDetailVO;
import com.pip.studio.module.execution.model.vo.JobTaskListVO;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobCenterServicePayloadTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Test
    void toListConvertsTaskRowToLowerCamelJobTaskSummary() {
        ObjectNode row = objectNode();
        row.put("id", 501L);
        row.put("jobId", 501L);
        row.put("workspaceId", 100L);
        row.put("display_type", "生成正文");
        row.put("status", "running");
        row.put("status_label", "执行中");
        row.put("account_name", "默认公众号");
        row.put("article_id", 801L);
        row.put("article_title", "任务文章");
        row.put("quality_label", "自然");
        row.put("composite_score", 87);
        ArrayNode labels = arrayNode();
        labels.add("少模板味");
        row.set("quality_humanizer_labels", labels);
        row.put("updated_at", "2026-06-09 19:00:00");
        row.set("job", jobFacts());
        ObjectNode payload = objectNode();
        payload.set("tasks", arrayNode().add(row));

        JobTaskListVO response = service().toList(payload);

        assertThat(response.getTasks()).hasSize(1);
        assertThat(response.getTasks().get(0).getDisplayType()).isEqualTo("生成正文");
        assertThat(response.getTasks().get(0).getStatusLabel()).isEqualTo("执行中");
        assertThat(response.getTasks().get(0).getAccountName()).isEqualTo("默认公众号");
        assertThat(response.getTasks().get(0).getArticleId()).isEqualTo(801L);
        assertThat(response.getTasks().get(0).getQualityLabel()).isEqualTo("自然");
        assertThat(response.getTasks().get(0).getCompositeScore()).isEqualTo("87");
        assertThat(response.getTasks().get(0).getQualityHumanizerLabels()).containsExactly("少模板味");
        assertThat(response.getTasks().get(0).getUpdatedAt()).isEqualTo("2026-06-09 19:00:00");
        assertThat(response.getTasks().get(0).getJob().getLastEventSeq()).isEqualTo(2L);
    }

    @Test
    void detailResultConvertsTaskDetailToLowerCamelDetailShape() {
        ObjectNode task = objectNode();
        task.put("id", 501L);
        task.put("jobId", 501L);
        task.put("workspaceId", 100L);
        task.put("commandId", 900L);
        task.put("article_id", 801L);
        task.put("display_type", "生成正文");
        task.put("status", "completed");
        task.put("status_label", "已完成");
        task.put("max_attempts", 2);
        task.put("timeout_seconds", 180);
        task.put("worker_id", "worker-a");
        task.put("created_at", "2026-06-09 18:00:00");
        task.put("updated_at", "2026-06-09 19:00:00");
        ObjectNode output = objectNode();
        output.put("stage", "draft");
        task.set("output", output);
        task.set("input", objectNode());

        ObjectNode article = objectNode();
        article.put("id", 801L);
        article.put("title", "任务文章");
        article.put("status_label", "草稿");
        article.put("quality_label", "自然");
        article.put("composite_score", 88);

        ObjectNode payload = objectNode();
        payload.set("task", task);
        payload.set("article", article);
        payload.set("job", jobFacts());
        payload.set("task_account", OBJECT_MAPPER.valueToTree(account()));
        payload.put("can_view_task_data", true);
        payload.set("task_data", taskData());

        JobCenterService service = service();
        JobTaskDetailVO response = service
                .detailResult(service.operationResult(Code.SUCCESS, payload))
                .data();

        assertThat(response.getTask().getDisplayType()).isEqualTo("生成正文");
        assertThat(response.getTask().getStatusLabel()).isEqualTo("已完成");
        assertThat(response.getTask().getMaxAttempts()).isEqualTo(2);
        assertThat(response.getTask().getTimeoutSeconds()).isEqualTo(180);
        assertThat(response.getTask().getWorkerId()).isEqualTo("worker-a");
        assertThat(response.getTask().getOutputJson()).contains("\"stage\":\"draft\"");
        assertThat(response.getArticle().getStatusLabel()).isEqualTo("草稿");
        assertThat(response.getArticle().getCompositeScore()).isEqualTo("88");
        assertThat(response.getTaskAccount().getName()).isEqualTo("默认公众号");
        assertThat(response.getCanViewTaskData()).isTrue();
        assertThat(response.getTaskData().getOutputJson()).contains("\"stage\":\"draft\"");
        assertThat(response.getJob().getLatestEvent().getType()).isEqualTo("job.progress");
    }

    @Test
    void taskCommandResultConvertsRedirectToLowerCamel() {
        ObjectNode payload = objectNode();
        payload.put("ok", true);
        payload.put("message", "重试任务已提交。");

        JobCenterService service = service();
        JobTaskActionVO response = service
                .taskCommandResult(service.operationResult(Code.SUCCESS, payload))
                .data();

        assertThat(response.getOk()).isTrue();
        assertThat(response.getMessage()).isEqualTo("重试任务已提交。");
    }

    @Test
    void failureResultUsesActionMessageNotFailurePayload() {
        JobCenterService service = service();

        JobCenterService.JobResult<JobTaskActionVO> result = service
                .taskCommandResult(new JobCenterService.OperationResult(Code.TASK_RETRY_FAILED, objectNode(), "当前任务暂不支持重试。"));

        assertThat(result.success()).isFalse();
        assertThat(result.data()).isNull();
        assertThat(result.code()).isEqualTo(Code.TASK_RETRY_FAILED);
    }

    @Test
    void parsesTaskTextArrayWithJacksonBoundary() {
        assertThat(JobPayloads.parseTextArray("[\"热点\", \"标签\", \"\", 3]"))
                .containsExactly("热点", "标签", "3");
        assertThat(JobPayloads.textArrayNode("[\"热点\", \"标签\"]").toString())
                .isEqualTo("[\"热点\",\"标签\"]");
        assertThat(JobPayloads.parseTextArray("{\"unexpected\":true}")).isEmpty();
        assertThat(JobPayloads.parseTextArray("not-json")).isEmpty();
    }

    @Test
    void saveQueueSettingsStoresTypedRequestAsQueueSettingsJson() {
        SystemSettingService systemSettingService = mock(SystemSettingService.class);
        QueueSettingsUpdate request = QueueSettingsUpdate.builder()
                .dispatchEnabled(true)
                .maxConcurrency(12)
                .hotspotReservedPercent(80)
                .generalReservedPercent(-5)
                .pollIntervalSeconds(0)
                .defaultTimeoutSeconds(10)
                .graceTimeoutSeconds(120)
                .build();

        service(systemSettingService).saveQueueSettings(request);

        ArgumentCaptor<String> settingsCaptor = ArgumentCaptor.forClass(String.class);
        verify(systemSettingService).saveValueJson(eq("queue_settings"), settingsCaptor.capture());
        ObjectNode settings = JobPayloads.parseObject(settingsCaptor.getValue());
        assertThat(settings.path("dispatch_enabled").asBoolean()).isTrue();
        assertThat(settings.path("max_concurrency").asInt()).isEqualTo(12);
        assertThat(settings.path("hotspot_reserved_percent").asInt()).isEqualTo(50);
        assertThat(settings.path("general_reserved_percent").asInt()).isZero();
        assertThat(settings.path("poll_interval_seconds").asInt()).isEqualTo(1);
        assertThat(settings.path("default_timeout_seconds").asInt()).isEqualTo(30);
        assertThat(settings.path("grace_timeout_seconds").asInt()).isEqualTo(60);
    }

    @Test
    void queueSettingsReturnsTypedSnapshotFromStoredJson() {
        SystemSettingService systemSettingService = mock(SystemSettingService.class);
        ObjectNode stored = objectNode();
        stored.put("dispatch_enabled", false);
        stored.put("max_concurrency", 4);
        stored.put("hotspot_reserved_percent", 30);
        stored.put("general_reserved_percent", 20);
        stored.put("poll_interval_seconds", 2);
        stored.put("default_timeout_seconds", 480);
        stored.put("grace_timeout_seconds", 20);
        when(systemSettingService.getValueJson(eq("queue_settings"))).thenReturn(stored.toString());

        QueueSettingsSnapshot settings = service(systemSettingService).queueSettings();

        assertThat(settings.dispatchEnabledValue()).isFalse();
        assertThat(settings.maxConcurrencyValue()).isEqualTo(4);
        assertThat(settings.hotspotReservedPercentValue()).isEqualTo(30);
        assertThat(settings.generalReservedPercentValue()).isEqualTo(20);
        assertThat(settings.pollIntervalSecondsValue()).isEqualTo(2);
        assertThat(settings.defaultTimeoutSecondsValue()).isEqualTo(480);
        assertThat(settings.graceTimeoutSecondsValue()).isEqualTo(20);
    }

    @Test
    void queueSettingsUsesClusterConcurrencyDefaultWhenStoredJsonIsMissing() {
        SystemSettingService systemSettingService = mock(SystemSettingService.class);
        when(systemSettingService.getValueJson(eq("queue_settings"))).thenReturn("");

        QueueSettingsSnapshot settings = service(systemSettingService).queueSettings();

        assertThat(settings.maxConcurrencyValue()).isEqualTo(16);
        assertThat(settings.hotspotReservedPercentValue()).isEqualTo(25);
        assertThat(settings.generalReservedPercentValue()).isEqualTo(25);
    }

    @Test
    void queueSlotsReserveCapacityForHotspotAndGeneralTasks() {
        JobCenterService service = service();
        QueueSettingsSnapshot settings = QueueSettingsSnapshot.builder()
                .maxConcurrency(4)
                .hotspotReservedPercent(25)
                .generalReservedPercent(25)
                .build();

        assertThat(service.tryAcquireQueueSlot(settings, "hotspot_global_refresh")).isTrue();
        assertThat(service.tryAcquireQueueSlot(settings, "hotspot_global_refresh")).isTrue();
        assertThat(service.tryAcquireQueueSlot(settings, "hotspot_global_refresh")).isTrue();
        assertThat(service.tryAcquireQueueSlot(settings, "hotspot_global_refresh")).isFalse();
        assertThat(service.tryAcquireQueueSlot(settings, "article_generate")).isTrue();
        assertThat(service.runningQueueWorkerCount()).isEqualTo(4);

        service.releaseQueueSlot("hotspot_global_refresh");
        service.releaseQueueSlot("hotspot_global_refresh");
        service.releaseQueueSlot("hotspot_global_refresh");
        service.releaseQueueSlot("article_generate");
        assertThat(service.runningQueueWorkerCount()).isZero();
    }

    @Test
    void queueSlotsReserveCapacityForGeneralTasksWhenTheyAreSaturated() {
        JobCenterService service = service();
        QueueSettingsSnapshot settings = QueueSettingsSnapshot.builder()
                .maxConcurrency(4)
                .hotspotReservedPercent(25)
                .generalReservedPercent(25)
                .build();

        assertThat(service.tryAcquireQueueSlot(settings, "article_generate")).isTrue();
        assertThat(service.tryAcquireQueueSlot(settings, "article_publish")).isTrue();
        assertThat(service.tryAcquireQueueSlot(settings, "cover_generate")).isTrue();
        assertThat(service.tryAcquireQueueSlot(settings, "sticker_publish")).isFalse();
        assertThat(service.tryAcquireQueueSlot(settings, "hotspot_global_refresh")).isTrue();

        service.releaseQueueSlot("article_generate");
        service.releaseQueueSlot("article_publish");
        service.releaseQueueSlot("cover_generate");
        service.releaseQueueSlot("hotspot_global_refresh");
    }

    @Test
    void queueStatsReturnsTypedSnapshotFromTaskCounts() {
        TbJobMapper jobMapper = mock(TbJobMapper.class);
        when(jobMapper.selectCount(any())).thenReturn(2L, 1L, 3L, null, 5L);

        QueueStatsSnapshot stats = service(jobMapper, null).queueStats();

        assertThat(stats.queuedValue()).isEqualTo(2L);
        assertThat(stats.runningValue()).isEqualTo(1L);
        assertThat(stats.failedValue()).isEqualTo(3L);
        assertThat(stats.canceledValue()).isZero();
        assertThat(stats.completedValue()).isEqualTo(5L);
    }

    private JobCenterService service() {
        return service(null);
    }

    private JobCenterService service(SystemSettingService systemSettingService) {
        return service(null, systemSettingService);
    }

    private JobCenterService service(TbJobMapper jobMapper, SystemSettingService systemSettingService) {
        return new JobCenterService(
                jobMapper,
                null,
                null,
                null,
                systemSettingService,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );
    }

    private ObjectNode jobFacts() {
        ObjectNode latestEvent = objectNode();
        latestEvent.put("eventId", 7002L);
        latestEvent.put("jobId", 501L);
        latestEvent.put("eventSeq", 2L);
        latestEvent.put("type", "job.progress");
        latestEvent.put("stage", "任务进度");
        latestEvent.put("createdAt", "2026-06-09 19:00:00");
        latestEvent.put("message", "正文已生成");
        ObjectNode job = objectNode();
        job.put("jobId", 501L);
        job.put("workspaceId", 100L);
        job.put("eventCount", 2);
        job.put("artifactCount", 1);
        job.put("lastEventSeq", 2L);
        job.set("latestEvent", latestEvent);
        job.set("events", arrayNode().add(latestEvent));
        job.set("artifacts", arrayNode());
        return job;
    }

    private PlatformAccountShellDTO account() {
        return PlatformAccountShellDTO.builder()
                .id(12L)
                .name("默认公众号")
                .build();
    }

    private ObjectNode taskData() {
        ObjectNode output = objectNode();
        output.put("stage", "draft");
        ObjectNode data = objectNode();
        data.set("input", objectNode());
        data.set("output", output);
        return data;
    }

    private ObjectNode objectNode() {
        return OBJECT_MAPPER.createObjectNode();
    }

    private ArrayNode arrayNode() {
        return OBJECT_MAPPER.createArrayNode();
    }
}
