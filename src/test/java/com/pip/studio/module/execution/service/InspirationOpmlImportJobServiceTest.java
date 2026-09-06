package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.inspiration.service.subscription.InspirationOpmlImportExecutionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationOpmlImportJobServiceTest {

    @Mock
    private JobCenterService jobCenterService;
    @Mock
    private JobService jobService;
    @Mock
    private InspirationOpmlImportExecutionService executionService;

    @Test
    void recordsProgressArtifactAndPartialCompletion() {
        TbJob job = job();
        doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Consumer<InspirationOpmlImportExecutionService.ImportProgress> consumer =
                    invocation.getArgument(5);
            consumer.accept(new InspirationOpmlImportExecutionService.ImportProgress(2, 2, 1, 1));
            return new InspirationOpmlImportExecutionService.ImportResult(
                    2,
                    1,
                    1,
                    "opml_previewtoken1234567890",
                    List.of(new InspirationOpmlImportExecutionService.ImportFailure(
                            "item-2",
                            "Private",
                            "https://example.com/feed.xml?access_token=secret",
                            "failed https://example.com/feed.xml?access_token=secret"
                    ))
            );
        }).when(executionService).execute(any(), any(), any(), any(), any(), any());
        InspirationOpmlImportJobService service =
                new InspirationOpmlImportJobService(jobCenterService, jobService, executionService);

        service.executeClaimedJob(job);

        ArgumentCaptor<JsonNode> eventPayload = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobService).appendJobEventRef(
                any(JobRefDTO.class),
                eq("inspiration.opml.import.progress"),
                eq("importing"),
                eq("已处理 2 / 2 个订阅"),
                eventPayload.capture(),
                eq("user"),
                eq("running")
        );
        assertThat(eventPayload.getValue().path("progressPercent").asInt()).isEqualTo(100);

        ArgumentCaptor<JsonNode> artifactPayload = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobService).addJobArtifactRef(
                any(JobRefDTO.class),
                eq("opml_import_summary"),
                eq("OPML 导入结果"),
                artifactPayload.capture(),
                any(JsonNode.class),
                eq("partial")
        );
        JsonNode output = artifactPayload.getValue();
        assertThat(output.path("partial").asBoolean()).isTrue();
        assertThat(output.path("failures").get(0).path("feedUrl").asText())
                .isEqualTo("https://example.com/feed.xml?redacted");
        assertThat(output.path("failures").get(0).path("reason").asText())
                .doesNotContain("access_token=secret");
        verify(jobService).finishJobRef(
                eq(800L),
                eq("completed"),
                any(JsonNode.class),
                eq("OPML 导入完成，部分来源将在结果中标记失败")
        );
    }

    @Test
    void marksJobFailedWhenExecutionThrows() {
        TbJob job = job();
        doThrow(new IllegalStateException("snapshot expired"))
                .when(executionService)
                .execute(any(), any(), any(), any(), any(), any());
        InspirationOpmlImportJobService service =
                new InspirationOpmlImportJobService(jobCenterService, jobService, executionService);

        service.executeClaimedJob(job);

        ArgumentCaptor<JsonNode> output = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobService).finishJobRef(
                eq(800L),
                eq("failed"),
                output.capture(),
                eq("OPML 导入失败：snapshot expired")
        );
        assertThat(output.getValue().path("previewToken").asText())
                .isEqualTo("previewtoken1234567890");
    }

    @Test
    void claimsOnlyOpmlJobs() {
        TbJob job = job();
        when(jobCenterService.claimQueuedJobById(
                800L,
                List.of("inspiration_opml_import"),
                "inspiration-opml-import-worker",
                "正在导入 OPML 订阅",
                1800,
                true
        )).thenReturn(job);
        when(executionService.execute(any(), any(), any(), any(), any(), any())).thenReturn(
                new InspirationOpmlImportExecutionService.ImportResult(
                        0,
                        0,
                        0,
                        "opml_previewtoken1234567890",
                        List.of()
                )
        );
        InspirationOpmlImportJobService service =
                new InspirationOpmlImportJobService(jobCenterService, jobService, executionService);

        assertThat(service.handleQueuedJob(800L)).isTrue();

        verify(jobCenterService).claimQueuedJobById(
                800L,
                List.of("inspiration_opml_import"),
                "inspiration-opml-import-worker",
                "正在导入 OPML 订阅",
                1800,
                true
        );
    }

    private TbJob job() {
        TbJob job = new TbJob();
        job.setId(800L);
        job.setWorkspaceId(10L);
        job.setUserId(20L);
        job.setTraceId("trace-opml");
        job.setType("inspiration_opml_import");
        job.setStatus("running");
        job.setInputJson("""
                {
                  "workspace_id": 10,
                  "user_id": 20,
                  "preview_token": "previewtoken1234567890",
                  "inspiration_type": "article",
                  "selected_keys": ["item-1", "item-2"]
                }
                """);
        return job;
    }
}
