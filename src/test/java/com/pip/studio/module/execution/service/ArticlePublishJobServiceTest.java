package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.billing.service.BillingService;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.dto.QueueSettingsSnapshot;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.publish.service.WechatDraftExecutionService;
import com.pip.studio.module.publish.service.WechatDraftExecutionService.WechatDraftPublishOutput;
import com.pip.studio.module.publish.service.WechatDraftExecutionService.WechatDraftPublishResult;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ArticlePublishJobServiceTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Mock
    private TbJobMapper jobMapper;

    @Mock
    private JobCenterService jobCenterService;

    @Mock
    private JobService jobApplicationService;

    @Mock
    private WechatDraftExecutionService wechatDraftExecutionService;

    @Mock
    private BillingService billingService;

    @Mock
    private AuditLogService auditLogService;

    @Test
    void handleQueuedJobRejectsCanceledTaskBeforeExecution() throws Exception {
        when(jobCenterService.claimQueuedJobById(
                eq(501L),
                eq(List.of("article_publish")),
                eq("article-publish-worker"),
                eq("正在发送到微信草稿箱"),
                eq(120),
                eq(true)
        )).thenReturn(null);

        boolean handled = service().handleQueuedJob(501L);

        assertThat(handled).isFalse();
        verify(jobCenterService).claimQueuedJobById(
                eq(501L),
                eq(List.of("article_publish")),
                eq("article-publish-worker"),
                eq("正在发送到微信草稿箱"),
                eq(120),
                eq(true)
        );
        verify(wechatDraftExecutionService, never()).executeJobDraft(any());
    }

    @Test
    void executeClaimedJobWritesDraftOutputAndJobFacts() throws Exception {
        TbJob task = new TbJob();
        task.setId(41L);
        task.setWorkspaceId(100L);
        task.setCommandId(701L);
        task.setUserId(9L);
        task.setAccountId(200L);
        task.setType("article_publish");
        TbJob latest = new TbJob();
        latest.setId(task.getId());
        latest.setWorkspaceId(task.getWorkspaceId());
        latest.setCommandId(task.getCommandId());
        latest.setUserId(task.getUserId());
        latest.setAccountId(task.getAccountId());
        latest.setCancelRequested(false);
        TbJob persisted = new TbJob();
        persisted.setId(task.getId());
        persisted.setWorkspaceId(task.getWorkspaceId());
        persisted.setCommandId(task.getCommandId());
        persisted.setUserId(task.getUserId());
        persisted.setAccountId(task.getAccountId());
        persisted.setType(task.getType());
        WechatDraftPublishOutput output = WechatDraftPublishOutput.article(801L)
                .withPublishPackageId(901L)
                .withPublishAttemptId(902L)
                .withMediaId("wechat-media-1")
                .withInlineImageCount(2)
                .withCommandId(701L);
        when(wechatDraftExecutionService.executeJobDraft(jobRef(task)))
                .thenReturn(new WechatDraftPublishResult(true, "已推送到微信草稿箱", output));
        when(jobMapper.selectById(task.getId())).thenReturn(latest, persisted);

        service().executeClaimedJob(task);

        ArgumentCaptor<TbJob> taskCaptor = ArgumentCaptor.forClass(TbJob.class);
        verify(jobMapper).updateById(taskCaptor.capture());
        TbJob updated = taskCaptor.getValue();
        assertThat(updated.getStatus()).isEqualTo("completed");
        JsonNode outputJson = OBJECT_MAPPER.readTree(updated.getOutputJson());
        assertThat(outputJson.path("article_id").asLong()).isEqualTo(801L);
        assertThat(outputJson.path("publishPackageId").asLong()).isEqualTo(901L);
        assertThat(outputJson.path("publishAttemptId").asLong()).isEqualTo(902L);
        assertThat(outputJson.path("media_id").asText()).isEqualTo("wechat-media-1");
        assertThat(outputJson.path("inline_image_count").asInt()).isEqualTo(2);
        assertThat(outputJson.path("commandId").asLong()).isEqualTo(701L);

        ArgumentCaptor<JsonNode> eventPayload = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobApplicationService).appendJobEvent(
                eq(updated),
                eq("job.completed"),
                eq("文章发布完成"),
                eq("已推送到微信草稿箱"),
                eventPayload.capture(),
                eq("user"),
                eq("completed")
        );
        assertThat(eventPayload.getValue().path("articleId").asLong()).isEqualTo(801L);
        assertThat(eventPayload.getValue().path("publishPackageId").asLong()).isEqualTo(901L);
        assertThat(eventPayload.getValue().path("publishAttemptId").asLong()).isEqualTo(902L);
        assertThat(eventPayload.getValue().path("mediaId").asText()).isEqualTo("wechat-media-1");
        assertThat(eventPayload.getValue().path("inlineImageCount").asInt()).isEqualTo(2);

        ArgumentCaptor<JsonNode> artifactPayload = ArgumentCaptor.forClass(JsonNode.class);
        ArgumentCaptor<JsonNode> artifactSummary = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobApplicationService).addJobArtifact(
                eq(updated),
                eq("publish.wechatDraftReceipt"),
                eq("公众号草稿发布回执"),
                artifactPayload.capture(),
                artifactSummary.capture(),
                eq("active")
        );
        assertThat(artifactPayload.getValue().path("publishAttemptId").asLong()).isEqualTo(902L);
        assertThat(artifactSummary.getValue().path("success").asBoolean()).isTrue();
        assertThat(artifactSummary.getValue().path("artifactSource").asText()).isEqualTo("wechatDraftJob");

        ArgumentCaptor<JsonNode> usagePayload = ArgumentCaptor.forClass(JsonNode.class);
        verify(billingService).recordActualUsage(
                any(WorkspaceRequestContext.class),
                eq(701L),
                eq(41L),
                eq("publish"),
                eq("wechatArticleDraftSubmit"),
                eq("wechat"),
                eq(""),
                eq("draft"),
                eq(java.math.BigDecimal.ONE),
                eq(new java.math.BigDecimal("10")),
                eq(new java.math.BigDecimal("10")),
                eq("publish.wechat.articleDraftJob"),
                usagePayload.capture(),
                eq("")
        );
        assertThat(usagePayload.getValue().path("publishPackageId").asLong()).isEqualTo(901L);
        assertThat(usagePayload.getValue().path("publishAttemptId").asLong()).isEqualTo(902L);

        ArgumentCaptor<JsonNode> auditSummary = ArgumentCaptor.forClass(JsonNode.class);
        verify(auditLogService).recordWorkspaceExecutionAction(
                any(WorkspaceRequestContext.class),
                eq("publishPackage"),
                eq(901L),
                eq("publish.wechatArticleDraft.finish"),
                eq("running"),
                eq("completed"),
                auditSummary.capture(),
                eq(701L),
                eq(41L)
        );
        assertThat(auditSummary.getValue().path("success").asBoolean()).isTrue();
    }

    private ArticlePublishJobService service() {
        return new ArticlePublishJobService(
                jobMapper,
                jobCenterService,
                jobApplicationService,
                wechatDraftExecutionService,
                billingService,
                auditLogService
        );
    }

    private JobRefDTO jobRef(TbJob job) {
        return new JobRefDTO(
                job.getId(),
                job.getWorkspaceId(),
                job.getCommandId(),
                job.getParentJobId(),
                job.getJobKey(),
                job.getTraceId(),
                job.getUserId(),
                job.getAccountId(),
                job.getArticleId(),
                job.getType(),
                job.getStatus(),
                job.getInputJson(),
                job.getOutputJson(),
                job.getMessage(),
                job.getAttempts(),
                job.getMaxAttempts(),
                job.getTimeoutSeconds(),
                job.getCancelRequested(),
                job.getStartedAt(),
                job.getFinishedAt(),
                job.getWorkerId()
        );
    }
}
