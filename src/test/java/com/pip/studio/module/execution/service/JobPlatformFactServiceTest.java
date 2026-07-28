package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.billing.service.BillingService;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class JobPlatformFactServiceTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Mock
    private JobService jobApplicationService;

    @Mock
    private BillingService billingService;

    @Test
    void recordFinalJobFactsWritesEventAndArtifactForMediaJob() {
        TbJob task = task("article_inline_images", "completed");
        ObjectNode output = objectNode();
        output.put("article_id", 801L);
        output.put("contentItemId", 901L);
        output.put("image_count", 3);

        service().recordFinalJobFacts(task, output, "正文配图已完成");

        ArgumentCaptor<JsonNode> eventPayload = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobApplicationService).appendJobEvent(
                eq(task),
                eq("job.completed"),
                eq("正文配图完成"),
                eq("正文配图已完成"),
                eventPayload.capture(),
                eq("user"),
                eq("completed")
        );
        assertThat(eventPayload.getValue().path("taskId").asLong()).isEqualTo(501L);
        assertThat(eventPayload.getValue().path("taskType").asText()).isEqualTo("article_inline_images");
        assertThat(eventPayload.getValue().path("output").path("contentItemId").asLong()).isEqualTo(901L);

        ArgumentCaptor<JsonNode> artifactPayload = ArgumentCaptor.forClass(JsonNode.class);
        ArgumentCaptor<JsonNode> artifactSummary = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobApplicationService).addJobArtifact(
                eq(task),
                eq("media.articleInlineImages"),
                eq("文章正文配图"),
                artifactPayload.capture(),
                artifactSummary.capture(),
                eq("active")
        );
        assertThat(artifactPayload.getValue().path("output").path("image_count").asInt()).isEqualTo(3);
        assertThat(artifactSummary.getValue().path("article_id").asLong()).isEqualTo(801L);
        assertThat(artifactSummary.getValue().path("contentItemId").asLong()).isEqualTo(901L);
        assertThat(artifactSummary.getValue().path("image_count").asInt()).isEqualTo(3);

        ArgumentCaptor<WorkspaceRequestContext> contextCaptor = ArgumentCaptor.forClass(WorkspaceRequestContext.class);
        ArgumentCaptor<JsonNode> usagePayloadCaptor = ArgumentCaptor.forClass(JsonNode.class);
        verify(billingService).recordActualUsage(
                contextCaptor.capture(),
                eq(null),
                eq(501L),
                eq("execution"),
                eq("jobFinished"),
                eq(""),
                eq(""),
                eq("job"),
                eq(BigDecimal.ONE),
                eq(BigDecimal.ZERO),
                eq(BigDecimal.ZERO),
                eq("execution.job.finish"),
                usagePayloadCaptor.capture(),
                eq("")
        );
        assertThat(contextCaptor.getValue().getWorkspaceId()).isEqualTo(101L);
        assertThat(contextCaptor.getValue().getOperatorUserId()).isEqualTo(201L);
        assertThat(usagePayloadCaptor.getValue().path("jobId").asLong()).isEqualTo(501L);
        assertThat(usagePayloadCaptor.getValue().path("commandId").asLong()).isEqualTo(301L);
        assertThat(usagePayloadCaptor.getValue().path("jobType").asText()).isEqualTo("article_inline_images");
        assertThat(usagePayloadCaptor.getValue().path("jobStatus").asText()).isEqualTo("completed");
    }

    @Test
    void recordFinalJobFactsKeepsFailedStatusOnArtifact() {
        TbJob task = task("cover_generate", "failed");
        ObjectNode output = objectNode();
        output.put("cover_path", "/covers/failed.png");
        output.put("error", "生成失败");

        service().recordFinalJobFacts(task, output, "封面生成失败");

        verify(jobApplicationService).appendJobEvent(
                eq(task),
                eq("job.failed"),
                eq("封面生成失败"),
                eq("封面生成失败"),
                any(JsonNode.class),
                eq("user"),
                eq("failed")
        );
        ArgumentCaptor<JsonNode> summary = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobApplicationService).addJobArtifact(
                eq(task),
                eq("media.articleCover"),
                eq("文章封面图"),
                any(JsonNode.class),
                summary.capture(),
                eq("failed")
        );
        assertThat(summary.getValue().path("cover_path").asText()).isEqualTo("/covers/failed.png");
        assertThat(summary.getValue().path("error").asText()).isEqualTo("生成失败");
    }

    @Test
    void recordFinalJobFactsSkipsTaskTypesHandledByDedicatedServices() {
        TbJob task = task("article_generate", "completed");

        service().recordFinalJobFacts(task, objectNode(), "文章生成完成");

        verifyNoInteractions(jobApplicationService);
        verifyNoInteractions(billingService);
    }

    private JobPlatformFactService service() {
        return new JobPlatformFactService(jobApplicationService, billingService);
    }

    private TbJob task(String type, String status) {
        TbJob task = new TbJob();
        task.setId(501L);
        task.setWorkspaceId(101L);
        task.setUserId(201L);
        task.setCommandId(301L);
        task.setType(type);
        task.setStatus(status);
        return task;
    }

    private ObjectNode objectNode() {
        return OBJECT_MAPPER.createObjectNode();
    }
}
