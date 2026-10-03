package com.pip.studio.module.publish.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.account.model.dto.PlatformAccountPublishCredentialDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountCredentialReadinessDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.content.entity.TbArticle;
import com.pip.studio.module.content.model.dto.ArticlePublishSnapshotDTO;
import com.pip.studio.module.billing.service.BillingService;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.user.entity.TbUser;
import com.pip.studio.module.content.mapper.TbArticleMapper;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.content.entity.TbContentItem;
import com.pip.studio.module.content.model.dto.StickerPostPublishPayloadResult;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.execution.service.JobQueueDispatchService;
import com.pip.studio.module.material.service.MediaReferenceService;
import com.pip.studio.module.material.service.TemplateAssetResourceService;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatDraftCreationResult;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatArticleDraftRequest;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatNewspicDraftRequest;
import com.pip.studio.module.external.publish.wechat.client.PublishClient;
import com.pip.studio.module.publish.entity.TbPublishAttempt;
import com.pip.studio.module.publish.entity.TbPublishPackage;
import com.pip.studio.module.publish.service.WechatDraftExecutionService.WechatDraftPublishOutput;
import com.pip.studio.module.publish.service.WechatDraftExecutionService.WechatDraftPublishResult;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.entity.TbWorkspace;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.execution.service.ArticlePublishJobService;
import com.pip.studio.module.execution.service.StickerPublishJobService;
import com.pip.studio.module.publish.service.WechatPublishSubmissionService.StickerDraftPublishOutput;
import com.pip.studio.module.publish.service.WechatPublishSubmissionService.StickerDraftPublishResult;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.nio.file.Path;
import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PublishAdapterRoutingTest {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Mock
    private TbJobMapper jobMapper;

    @Mock
    private TbArticleMapper articleMapper;

    @Mock
    private PlatformAccountService platformAccountService;

    @Mock
    private PublishService publishApplicationService;

    @Mock
    private PublishClient publishClient;

    @Mock
    private LegacyPublishDistributionGuardService legacyDistributionGuard;

    @Mock
    private MediaReferenceService mediaReferenceApplicationService;

    @Mock
    private JobService jobApplicationService;

    @Mock
    private JobQueueDispatchService jobQueueDispatchService;

    @Mock
    private ContentService contentApplicationService;

    @Mock
    private UserService userApplicationService;

    @Mock
    private WorkspaceService workspaceApplicationService;

    @Mock
    private CommandService commandApplicationService;

    @Mock
    private WechatDraftExecutionService wechatDraftExecutionApplicationService;

    @Mock
    private WechatPublishSubmissionService wechatPublishSubmissionApplicationService;

    @Mock
    private BillingService billingService;

    @Mock
    private AuditLogService auditLogService;

    @Test
    void retiredArticleSubmissionCannotInvokeAdapterOrCreateLegacyFacts() {
        assertThatThrownBy(() -> wechatPublishSubmissionService().submitArticleDraftAction(
                new UserRefDTO(9L, "owner", "user"), 101L, "标题", "摘要", null, null))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.PUBLISH_LEGACY_ENTRY_RETIRED.getCode());
        org.mockito.Mockito.verifyNoInteractions(contentApplicationService, publishApplicationService,
                platformAccountService, commandApplicationService, jobApplicationService, publishClient);
    }

    @Test
    void wechatDraftExecutionRejectsPayloadAccountDifferentFromPersistedJob() {
        TbJob task = wechatDraftJob();
        task.setAccountId(20L);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> wechatDraftExecutionService().executeJobDraft(jobRef(task)))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.ARTICLE_PUBLISH_PARAM_INVALID.getCode());
        org.mockito.Mockito.verifyNoInteractions(publishClient);
    }

    @Test
    void revokedPublishPermissionStopsJobBeforePlatformCall() {
        TbJob task = wechatDraftJob();
        org.mockito.Mockito.doThrow(new com.pip.studio.common.exception.BusinessException(Code.WORKSPACE_FORBIDDEN))
                .when(publishApplicationService).requireSubmissionPermission(task.getWorkspaceId(), task.getUserId());

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> wechatDraftExecutionService().executeJobDraft(jobRef(task)))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());
        org.mockito.Mockito.verifyNoInteractions(publishClient, platformAccountService, contentApplicationService);
    }

    @Test
    void wechatDraftExecutionRecordsAttemptWithPlatformAccountShell() throws Exception {
        TbArticle article = article();
        TbUser user = user();
        ArticlePublishSnapshotDTO articleSnapshot = articleSnapshot(article);
        UserRefDTO userRef = userRef(user);
        PlatformAccountShellDTO platformAccount = platformAccount();
        TbJob task = wechatDraftJob();
        PlatformAccountPublishCredentialDTO credential = publishCredential(platformAccount);
        WechatDraftCreationResult draft = new WechatDraftCreationResult("wechat-media-1", 0, 0);

        when(contentApplicationService.findArticlePublishSnapshot(article.getId())).thenReturn(articleSnapshot);
        when(contentApplicationService.markArticleReadyToPublish(eq(article.getId()), any(String.class), any(String.class), any(String.class)))
                .thenReturn(articleSnapshot);
        when(contentApplicationService.markArticlePublished(article.getId(), "wechat-media-1")).thenReturn(articleSnapshot);
        when(userApplicationService.userRef(article.getUserId())).thenReturn(userRef);
        when(platformAccountService.wechatPublishCredentialForContext(any(WorkspaceRequestContext.class),
                eq(platformAccount.getId()))).thenReturn(credential);
        when(platformAccountService.shellForContext(any(WorkspaceRequestContext.class),
                eq(platformAccount.getId()))).thenReturn(platformAccount);
        when(publishClient.createArticleDraft(any(WechatArticleDraftRequest.class))).thenReturn(draft);
        when(publishApplicationService.recordArticleDraftAttempt(eq(userRef), eq(platformAccount),
                eq(articleSnapshot), eq(jobRef(task)), eq(8001L), eq(true), any(), any()))
                .thenReturn(publishAttempt());

        WechatDraftPublishResult result = wechatDraftExecutionService().executeJobDraft(jobRef(task));

        assertThat(result.success()).isTrue();
        verify(legacyDistributionGuard).requireLegacyExecutionAllowed(eq(jobRef(task)), eq(8001L),
                eq(PublishService.PACKAGE_TYPE_WECHAT_ARTICLE_DRAFT));
        verify(legacyDistributionGuard).startLegacyDispatch(eq(jobRef(task)), eq(8001L),
                eq(PublishService.PACKAGE_TYPE_WECHAT_ARTICLE_DRAFT));
        verify(publishApplicationService).recordArticleDraftAttempt(
                eq(userRef),
                eq(platformAccount),
                eq(articleSnapshot),
                eq(jobRef(task)),
                eq(8001L),
                eq(true),
                org.mockito.ArgumentMatchers.contains("wechat-media-1"),
                any(JsonNode.class)
        );
    }

    @Test
    void articleProviderFailureAfterDispatchRemainsUnknownWithoutFailedAttempt() throws Exception {
        TbJob task = prepareLegacyArticleDispatch();
        when(publishClient.createArticleDraft(any(WechatArticleDraftRequest.class)))
                .thenThrow(new IOException("provider response lost"));

        WechatDraftPublishResult result = wechatDraftExecutionService().executeJobDraft(jobRef(task));

        assertThat(result.success()).isFalse();
        assertThat(result.externalEffectUnknown()).isTrue();
        assertThat(result.output().publishPackageId()).isEqualTo(8001L);
        assertThat(result.output().mediaId()).isBlank();
        assertThat(result.message()).contains("禁止自动重发");
        verify(legacyDistributionGuard).startLegacyDispatch(eq(jobRef(task)), eq(8001L),
                eq(PublishService.PACKAGE_TYPE_WECHAT_ARTICLE_DRAFT));
        verify(publishApplicationService, never()).recordArticleDraftAttempt(any(), any(), any(),
                any(), any(), eq(false), any(), any());
    }

    @Test
    void articleLocalWriteFailureAfterRemoteSuccessPreservesMediaId() throws Exception {
        TbJob task = prepareLegacyArticleDispatch();
        when(publishClient.createArticleDraft(any(WechatArticleDraftRequest.class)))
                .thenReturn(new WechatDraftCreationResult("remote-article-1", 0, 0));
        org.mockito.Mockito.doThrow(new IllegalStateException("local write failed"))
                .when(contentApplicationService).markArticlePublished(401L, "remote-article-1");

        WechatDraftPublishResult result = wechatDraftExecutionService().executeJobDraft(jobRef(task));

        assertThat(result.success()).isFalse();
        assertThat(result.externalEffectUnknown()).isTrue();
        assertThat(result.output().mediaId()).isEqualTo("remote-article-1");
        assertThat(result.output().articleId()).isEqualTo(401L);
        verify(publishApplicationService, never()).recordArticleDraftAttempt(any(), any(), any(),
                any(), any(), eq(false), any(), any());
    }

    @Test
    void articleMissingAttemptAfterRemoteSuccessIsUnknown() throws Exception {
        TbJob task = prepareLegacyArticleDispatch();
        when(publishClient.createArticleDraft(any(WechatArticleDraftRequest.class)))
                .thenReturn(new WechatDraftCreationResult("remote-article-2", 0, 0));
        when(contentApplicationService.markArticlePublished(401L, "remote-article-2"))
                .thenReturn(articleSnapshot(article()));

        WechatDraftPublishResult result = wechatDraftExecutionService().executeJobDraft(jobRef(task));

        assertThat(result.success()).isFalse();
        assertThat(result.externalEffectUnknown()).isTrue();
        assertThat(result.output().mediaId()).isEqualTo("remote-article-2");
        verify(publishApplicationService).recordArticleDraftAttempt(any(), any(), any(),
                any(), eq(8001L), eq(true), any(), any());
    }

    @Test
    void articleUnknownJobIgnoresLateCancellation() throws Exception {
        TbJob task = wechatDraftJob();
        task.setCancelRequested(true);
        stubLegacyJobFinish(task);
        when(wechatDraftExecutionApplicationService.executeJobDraft(jobRef(task)))
                .thenReturn(new WechatDraftPublishResult(false, true, "平台结果待核对",
                        WechatDraftPublishOutput.article(401L).withPublishPackageId(8001L)
                                .withMediaId("remote-article-3")));

        wechatDraftJobService().executeClaimedJob(task);

        assertThat(task.getStatus()).isEqualTo("unknown");
        JsonNode output = parseJson(task.getOutputJson());
        assertThat(output.path("externalEffectUnknown").asBoolean()).isTrue();
        assertThat(output.path("media_id").asText()).isEqualTo("remote-article-3");
        org.mockito.Mockito.verifyNoInteractions(billingService);
    }

    @Test
    void articleSuccessfulRemoteResultIgnoresLateCancellation() throws Exception {
        TbJob task = wechatDraftJob();
        task.setCancelRequested(true);
        stubLegacyJobFinish(task);
        when(wechatDraftExecutionApplicationService.executeJobDraft(jobRef(task)))
                .thenReturn(new WechatDraftPublishResult(true, "微信草稿已创建",
                        WechatDraftPublishOutput.article(401L).withPublishPackageId(8001L)
                                .withPublishAttemptId(8801L).withMediaId("remote-article-4")));

        wechatDraftJobService().executeClaimedJob(task);

        assertThat(task.getStatus()).isEqualTo("completed");
        assertThat(parseJson(task.getOutputJson()).path("media_id").asText())
                .isEqualTo("remote-article-4");
    }

    private TbJob prepareLegacyArticleDispatch() {
        TbJob task = wechatDraftJob();
        TbArticle article = article();
        ArticlePublishSnapshotDTO snapshot = articleSnapshot(article);
        PlatformAccountShellDTO account = platformAccount();
        when(contentApplicationService.findArticlePublishSnapshot(401L)).thenReturn(snapshot);
        when(contentApplicationService.markArticleReadyToPublish(eq(401L), any(), any(), any()))
                .thenReturn(snapshot);
        when(platformAccountService.wechatPublishCredentialForContext(
                any(WorkspaceRequestContext.class), eq(200L))).thenReturn(publishCredential(account));
        return task;
    }

    @Test
    void legacyStickerSubmissionRejectsWithoutCreatingJobOrCallingAdapter() throws Exception {
        TbUser user = user();
        UserRefDTO userRef = userRef(user);
        PlatformAccountShellDTO platformAccount = platformAccount();
        assertThatThrownBy(() -> wechatPublishSubmissionService().submitStickerPostDraftForAccount(
                userRef,
                platformAccount,
                WechatPublishSubmissionService.StickerDraftRequest.scheduled(
                        701L,
                        null,
                        "增长贴图",
                        "一张图讲清楚增长飞轮",
                        List.of(WechatPublishSubmissionService.StickerDraftImageRequest.ready("/material/stickers/test.png", "test.png"))
                )
        )).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.PUBLISH_LEGACY_ENTRY_RETIRED.getCode());
        verify(jobApplicationService, never()).createJobRef(any(), any());
        verify(contentApplicationService, never()).saveStickerPostPublishPayload(any(UserRefDTO.class), any(), any());
        verify(publishApplicationService, never()).prepareStickerDraftPackage(any(), any(), any(), any(), any());
        verify(publishClient, never()).createNewspicDraft(any(WechatNewspicDraftRequest.class));
    }

    @Test
    void stickerPublishJobLinksJobArtifactToPublishAttempt() throws Exception {
        TbJob task = stickerPublishJob();
        stubLegacyJobFinish(task);
        TbPublishAttempt attempt = publishAttempt();
        StickerDraftPublishOutput output = new StickerDraftPublishOutput(
                300L,
                8001L,
                attempt.getId(),
                "wechat-newspic-1",
                1,
                "",
                701L
        );

        when(wechatPublishSubmissionApplicationService.executeStickerPostDraftJob(jobRef(task)))
                .thenReturn(new StickerDraftPublishResult(true, "公众号贴图草稿已发送到微信草稿箱。", output));

        stickerPublishJobService().executeClaimedJob(task);

        JsonNode outputJson = parseJson(task.getOutputJson());
        assertThat(outputJson.path("publishAttemptId").asLong()).isEqualTo(attempt.getId());
        assertThat(outputJson.path("publishPackageId").asLong()).isEqualTo(8001L);
        assertThat(outputJson.path("media_id").asText()).isEqualTo("wechat-newspic-1");

        ArgumentCaptor<JsonNode> artifactPayloadCaptor = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobApplicationService).addJobArtifact(
                any(TbJob.class),
                org.mockito.ArgumentMatchers.eq("publish.wechatStickerDraftReceipt"),
                org.mockito.ArgumentMatchers.eq("公众号贴图草稿发布回执"),
                artifactPayloadCaptor.capture(),
                any(JsonNode.class),
                org.mockito.ArgumentMatchers.eq("active")
        );
        assertThat(artifactPayloadCaptor.getValue().path("publishAttemptId").asLong()).isEqualTo(attempt.getId());

        ArgumentCaptor<JsonNode> usagePayloadCaptor = ArgumentCaptor.forClass(JsonNode.class);
        verify(billingService).recordActualUsage(
                any(WorkspaceRequestContext.class),
                eq(701L),
                eq(9002L),
                eq("publish"),
                eq("wechatStickerDraftSubmit"),
                eq("wechat"),
                eq(""),
                eq("draft"),
                eq(java.math.BigDecimal.ONE),
                eq(new java.math.BigDecimal("10")),
                eq(new java.math.BigDecimal("10")),
                eq("publish.wechat.stickerDraftJob"),
                usagePayloadCaptor.capture(),
                eq("")
        );
        assertThat(usagePayloadCaptor.getValue().path("publishPackageId").asLong()).isEqualTo(8001L);
        assertThat(usagePayloadCaptor.getValue().path("publishAttemptId").asLong()).isEqualTo(attempt.getId());

        verify(auditLogService).recordWorkspaceExecutionAction(
                any(WorkspaceRequestContext.class),
                eq("publishPackage"),
                eq(8001L),
                eq("publish.wechatStickerDraft.finish"),
                eq("running"),
                eq("completed"),
                any(JsonNode.class),
                eq(701L),
                eq(9002L)
        );
    }

    @Test
    void stickerProviderFailureAfterDispatchRemainsUnknownWithoutFailedAttempt() throws Exception {
        TbJob task = prepareLegacyStickerDispatch();
        when(publishClient.createNewspicDraft(any(WechatNewspicDraftRequest.class)))
                .thenThrow(new IllegalStateException("provider response lost"));

        StickerDraftPublishResult result = wechatPublishSubmissionService().executeStickerPostDraftJob(jobRef(task));

        assertThat(result.success()).isFalse();
        assertThat(result.externalEffectUnknown()).isTrue();
        assertThat(result.output().mediaId()).isBlank();
        assertThat(result.output().publishPackageId()).isEqualTo(8001L);
        assertThat(result.message()).contains("禁止自动重发");
        verify(legacyDistributionGuard).startLegacyDispatch(eq(jobRef(task)), eq(8001L),
                eq(PublishService.PACKAGE_TYPE_WECHAT_NEWSPIC_DRAFT));
        verify(publishApplicationService, never()).recordStickerDraftAttempt(any(), any(), any(),
                eq(false), any(), any());
    }

    @Test
    void stickerLocalWriteFailureAfterRemoteSuccessKeepsMediaIdForReconciliation() throws Exception {
        TbJob task = prepareLegacyStickerDispatch();
        when(publishClient.createNewspicDraft(any(WechatNewspicDraftRequest.class)))
                .thenReturn(new WechatDraftCreationResult("remote-media-1", 1, 0));
        when(contentApplicationService.saveStickerPostPublishPayload(any(), any(), any()))
                .thenReturn(new StickerPostPublishPayloadResult(300L, OBJECT_MAPPER.createObjectNode()))
                .thenThrow(new IllegalStateException("local write failed"));

        StickerDraftPublishResult result = wechatPublishSubmissionService().executeStickerPostDraftJob(jobRef(task));

        assertThat(result.success()).isFalse();
        assertThat(result.externalEffectUnknown()).isTrue();
        assertThat(result.output().mediaId()).isEqualTo("remote-media-1");
        assertThat(result.output().contentItemId()).isEqualTo(300L);
        assertThat(result.message()).contains("本地结果未完整保存");
        verify(publishApplicationService, never()).recordStickerDraftAttempt(any(), any(), any(),
                eq(false), any(), any());
    }

    @Test
    void stickerMissingAttemptAfterRemoteSuccessIsUnknown() throws Exception {
        TbJob task = prepareLegacyStickerDispatch();
        when(publishClient.createNewspicDraft(any(WechatNewspicDraftRequest.class)))
                .thenReturn(new WechatDraftCreationResult("remote-media-2", 1, 0));

        StickerDraftPublishResult result = wechatPublishSubmissionService().executeStickerPostDraftJob(jobRef(task));

        assertThat(result.success()).isFalse();
        assertThat(result.externalEffectUnknown()).isTrue();
        assertThat(result.output().mediaId()).isEqualTo("remote-media-2");
        verify(publishApplicationService).recordStickerDraftAttempt(any(), any(), any(),
                eq(true), any(), any());
    }

    @Test
    void stickerBlankMediaIdAfterDispatchIsUnknownWithoutSuccessAttempt() throws Exception {
        TbJob task = prepareLegacyStickerDispatch();
        when(publishClient.createNewspicDraft(any(WechatNewspicDraftRequest.class)))
                .thenReturn(new WechatDraftCreationResult("", 1, 0));

        StickerDraftPublishResult result = wechatPublishSubmissionService().executeStickerPostDraftJob(jobRef(task));

        assertThat(result.success()).isFalse();
        assertThat(result.externalEffectUnknown()).isTrue();
        assertThat(result.output().mediaId()).isBlank();
        verify(publishApplicationService, never()).recordStickerDraftAttempt(any(), any(), any(),
                eq(true), any(), any());
    }

    @Test
    void stickerUnknownJobCannotBeCanceledOrMarkedAsCompleted() {
        TbJob task = stickerPublishJob();
        task.setCancelRequested(true);
        stubLegacyJobFinish(task);
        when(wechatPublishSubmissionApplicationService.executeStickerPostDraftJob(jobRef(task)))
                .thenReturn(new StickerDraftPublishResult(false, true, "平台结果待核对",
                        new StickerDraftPublishOutput(300L, 8001L, null, "remote-media-1", 1,
                                "平台结果待核对", 701L)));

        stickerPublishJobService().executeClaimedJob(task);

        assertThat(task.getStatus()).isEqualTo("unknown");
        JsonNode output = parseJson(task.getOutputJson());
        assertThat(output.path("externalEffectUnknown").asBoolean()).isTrue();
        assertThat(output.path("media_id").asText()).isEqualTo("remote-media-1");
        assertThat(output.has("published")).isFalse();
        org.mockito.Mockito.verifyNoInteractions(billingService);
    }

    @Test
    void stickerSuccessfulRemoteResultIsNotOverwrittenByLateCancellation() {
        TbJob task = stickerPublishJob();
        task.setCancelRequested(true);
        stubLegacyJobFinish(task);
        when(wechatPublishSubmissionApplicationService.executeStickerPostDraftJob(jobRef(task)))
                .thenReturn(new StickerDraftPublishResult(true, "微信草稿已创建",
                        new StickerDraftPublishOutput(300L, 8001L, 8801L, "remote-media-1", 1, "", 701L)));

        stickerPublishJobService().executeClaimedJob(task);

        assertThat(task.getStatus()).isEqualTo("completed");
        assertThat(parseJson(task.getOutputJson()).path("media_id").asText()).isEqualTo("remote-media-1");
    }

    @Test
    void stickerJobWriteFailureAfterRemoteSuccessDoesNotRetryAsFailed() {
        TbJob task = stickerPublishJob();
        when(jobApplicationService.finishLegacyPublishJob(eq(task), eq("completed"), any(), any()))
                .thenThrow(new IllegalStateException("database unavailable"));
        when(wechatPublishSubmissionApplicationService.executeStickerPostDraftJob(jobRef(task)))
                .thenReturn(new StickerDraftPublishResult(true, "微信草稿已创建",
                        new StickerDraftPublishOutput(300L, 8001L, 8801L, "remote-media-1", 1, "", 701L)));

        assertThatThrownBy(() -> stickerPublishJobService().executeClaimedJob(task))
                .isInstanceOf(IllegalStateException.class);
        verify(jobApplicationService, org.mockito.Mockito.times(1))
                .finishLegacyPublishJob(eq(task), eq("completed"), any(), any());
    }

    private TbJob prepareLegacyStickerDispatch() throws Exception {
        TbJob task = stickerPublishJob();
        task.setInputJson("""
                {"contentItemId":300,"publishPackageId":8001,"title":"贴图标题",
                 "images":[{"url":"/material/stickers/ready.png","status":"ready"}]}
                """);
        PlatformAccountShellDTO account = PlatformAccountShellDTO.builder()
                .id(200L).workspaceId(100L).platformKey("wechat_mp").name("公众号")
                .wechatAppId("appid").wechatSecret("secret").build();
        TbPublishPackage publishPackage = new TbPublishPackage();
        publishPackage.setId(8001L);
        publishPackage.setContentItemId(300L);
        when(userApplicationService.userRef(9L)).thenReturn(new UserRefDTO(9L, "owner", "user"));
        when(platformAccountService.shellForContext(any(WorkspaceRequestContext.class), eq(200L)))
                .thenReturn(account);
        when(platformAccountService.wechatPublishCredentialForContext(any(WorkspaceRequestContext.class), eq(200L)))
                .thenReturn(publishCredential(account));
        when(platformAccountService.wechatCredentialReadinessForContext(any(WorkspaceRequestContext.class), eq(200L)))
                .thenReturn(new PlatformAccountCredentialReadinessDTO(200L, "appid", true, "active"));
        when(publishApplicationService.requirePublishPackage(100L, 8001L)).thenReturn(publishPackage);
        when(workspaceApplicationService.ensureDefaultWorkspaceId(9L, "owner")).thenReturn(100L);
        CommandRefDTO approved = commandRef(command(701L, CommandService.STATUS_APPROVED));
        when(commandApplicationService.requireCommandRef(100L, 701L)).thenReturn(approved);
        when(contentApplicationService.saveStickerPostPublishPayload(any(), any(), any()))
                .thenReturn(new StickerPostPublishPayloadResult(300L, OBJECT_MAPPER.createObjectNode()));
        when(mediaReferenceApplicationService.resolveMediaPath("/material/stickers/ready.png"))
                .thenReturn(Path.of("/tmp/sticker-ready.png"));
        return task;
    }

    @Test
    void retiredStickerSubmissionDoesNotConfirmOldCommand() throws Exception {
        TbUser user = user();
        UserRefDTO userRef = userRef(user);
        PlatformAccountShellDTO platformAccount = platformAccount();
        assertThatThrownBy(() -> wechatPublishSubmissionService().submitStickerPostDraftForAccount(
                userRef,
                platformAccount,
                WechatPublishSubmissionService.StickerDraftRequest.scheduled(
                        701L,
                        null,
                        "增长贴图",
                        "一张图讲清楚增长飞轮",
                        List.of(WechatPublishSubmissionService.StickerDraftImageRequest.ready("/material/stickers/test.png", "test.png"))
                )
        )).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.PUBLISH_LEGACY_ENTRY_RETIRED.getCode());
        verify(commandApplicationService, never()).requireCommandRef(any(), any());
        verify(contentApplicationService, never()).saveStickerPostPublishPayload(any(UserRefDTO.class), any(), any());
        verify(publishApplicationService, never()).prepareStickerDraftPackage(any(), any(), any(), any(), any());
        verify(publishClient, never()).createNewspicDraft(any(WechatNewspicDraftRequest.class));
    }

    @Test
    void wechatDraftJobLinksJobArtifactToPublishAttempt() throws Exception {
        TbArticle article = article();
        TbJob task = wechatDraftJob();
        stubLegacyJobFinish(task);
        TbPublishAttempt attempt = publishAttempt();
        WechatDraftPublishOutput publishOutput = WechatDraftPublishOutput.article(article.getId())
                .withPublishPackageId(8001L)
                .withPublishAttemptId(attempt.getId())
                .withMediaId("wechat-media-1")
                .withInlineImageCount(0);

        when(wechatDraftExecutionApplicationService.executeJobDraft(jobRef(task)))
                .thenReturn(new WechatDraftPublishResult(true, "已推送到微信草稿箱，media_id: wechat-media-1", publishOutput));

        wechatDraftJobService().executeClaimedJob(task);

        JsonNode output = parseJson(task.getOutputJson());
        assertThat(output.path("publishAttemptId").asLong()).isEqualTo(attempt.getId());

        ArgumentCaptor<JsonNode> artifactPayloadCaptor = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobApplicationService).addJobArtifact(
                any(TbJob.class),
                org.mockito.ArgumentMatchers.eq("publish.wechatDraftReceipt"),
                org.mockito.ArgumentMatchers.eq("公众号草稿发布回执"),
                artifactPayloadCaptor.capture(),
                any(JsonNode.class),
                org.mockito.ArgumentMatchers.eq("active")
        );
        assertThat(artifactPayloadCaptor.getValue().path("publishAttemptId").asLong()).isEqualTo(attempt.getId());
    }

    private ArticlePublishJobService wechatDraftJobService() {
        return new ArticlePublishJobService(
                jobMapper,
                null,
                jobApplicationService,
                wechatDraftExecutionApplicationService,
                billingService,
                auditLogService
        );
    }

    private StickerPublishJobService stickerPublishJobService() {
        return new StickerPublishJobService(
                jobMapper,
                null,
                jobApplicationService,
                wechatPublishSubmissionApplicationService,
                billingService,
                auditLogService
        );
    }

    private void stubLegacyJobFinish(TbJob task) {
        when(jobApplicationService.finishLegacyPublishJob(eq(task), any(), any(), any()))
                .thenAnswer(invocation -> {
                    task.setStatus(invocation.getArgument(1));
                    task.setOutputJson(invocation.<JsonNode>getArgument(2).toString());
                    task.setMessage(invocation.getArgument(3));
                    return task;
                });
    }

    private JsonNode parseJson(String value) {
        try {
            return OBJECT_MAPPER.readTree(value);
        } catch (Exception ex) {
            throw new AssertionError("Invalid JSON: " + value, ex);
        }
    }

    private WechatDraftExecutionService wechatDraftExecutionService() {
        return new WechatDraftExecutionService(
                contentApplicationService,
                userApplicationService,
                platformAccountService,
                publishApplicationService,
                legacyDistributionGuard,
                publishClient,
                mediaReferenceApplicationService,
                new TemplateAssetResourceService()
        );
    }

    private WechatPublishSubmissionService wechatPublishSubmissionService() {
        return new WechatPublishSubmissionService(
                userApplicationService,
                platformAccountService,
                contentApplicationService,
                publishApplicationService,
                legacyDistributionGuard,
                workspaceApplicationService,
                commandApplicationService,
                mediaReferenceApplicationService,
                publishClient
        );
    }

    private TbUser user() {
        TbUser user = new TbUser();
        user.setId(9L);
        user.setName("owner");
        user.setRole("user");
        return user;
    }

    private UserRefDTO userRef(TbUser user) {
        return new UserRefDTO(user.getId(), user.getName(), user.getRole());
    }

    private PlatformAccountShellDTO platformAccount() {
        return PlatformAccountShellDTO.builder()
                .id(200L)
                .platformKey("wechat_mp")
                .platformLabel("微信公众号")
                .name("公众号")
                .wechatAppId("appid")
                .wechatSecret("secret")
                .active(true)
                .build();
    }

    private PlatformAccountPublishCredentialDTO publishCredential(PlatformAccountShellDTO account) {
        return PlatformAccountPublishCredentialDTO.builder()
                .platformAccountId(account.getId())
                .platformKey(account.getPlatformKey())
                .accountName(account.getName())
                .wechatAppId(account.getWechatAppId())
                .wechatSecret("platform-secret")
                .wechatAuthor(account.getWechatAuthor())
                .build();
    }

    private TbArticle article() {
        TbArticle article = new TbArticle();
        article.setWorkspaceId(100L);
        article.setId(401L);
        article.setUserId(9L);
        article.setAccountId(20L);
        article.setTitle("文章标题");
        article.setHtmlContent("<p>正文</p>");
        article.setSourcePayloadJson("{}");
        return article;
    }

    private ArticlePublishSnapshotDTO articleSnapshot(TbArticle article) {
        return new ArticlePublishSnapshotDTO(
                article.getId(),
                article.getWorkspaceId(),
                article.getUserId(),
                article.getAccountId(),
                article.getTitle(),
                article.getStatus(),
                article.getSourceType(),
                article.getSourcePayloadJson(),
                article.getThemeName(),
                article.getMarkdownContent(),
                article.getHtmlContent(),
                article.getSummary(),
                article.getCoverImagePath(),
                article.getPublishedMediaId()
        );
    }

    private TbJob wechatDraftJob() {
        TbJob task = new TbJob();
        task.setId(9001L);
        task.setWorkspaceId(100L);
        task.setCommandId(701L);
        task.setUserId(9L);
        task.setAccountId(200L);
        task.setArticleId(401L);
        task.setType("article_publish");
        task.setStatus("running");
        task.setInputJson("{\"article_id\":401,\"platformAccountId\":200,\"publishPackageId\":8001}");
        task.setOutputJson("{}");
        return task;
    }

    private TbJob stickerPublishJob() {
        TbJob task = new TbJob();
        task.setId(9002L);
        task.setWorkspaceId(100L);
        task.setCommandId(701L);
        task.setUserId(9L);
        task.setAccountId(200L);
        task.setType("sticker_publish");
        task.setStatus("running");
        task.setInputJson("{\"contentItemId\":300,\"publishPackageId\":8001}");
        task.setOutputJson("{}");
        return task;
    }

    private TbPublishAttempt publishAttempt() {
        TbPublishAttempt attempt = new TbPublishAttempt();
        attempt.setId(8801L);
        attempt.setWorkspaceId(100L);
        attempt.setPublishPackageId(8001L);
        attempt.setCommandId(701L);
        attempt.setJobId(9001L);
        attempt.setStatus(PublishService.STATUS_SUCCEEDED);
        return attempt;
    }

    private TbWorkspace workspace() {
        TbWorkspace workspace = new TbWorkspace();
        workspace.setId(100L);
        return workspace;
    }

    private TbCommandRequest command(Long commandId, String status) {
        TbCommandRequest command = new TbCommandRequest();
        command.setId(commandId);
        command.setWorkspaceId(100L);
        command.setStatus(status);
        command.setRequiresConfirmation(CommandService.STATUS_AWAITING_CONFIRMATION.equals(status));
        command.setRiskLevel("high");
        return command;
    }

    private CommandRefDTO commandRef(TbCommandRequest command) {
        return new CommandRefDTO(
                command.getId(),
                command.getWorkspaceId(),
                command.getOperatorUserId(),
                command.getActivePlatformAccountId(),
                command.getCommandType(),
                command.getCommandSource(),
                command.getIdempotencyKey(),
                command.getStatus(),
                command.getRequiresConfirmation(),
                command.getRiskLevel(),
                command.getConfirmedTime(),
                command.getRequestJson(),
                command.getOperatingBriefSnapshotId(),
                command.getPolicySnapshotJson(),
                command.getQuotaReservationId(),
                command.getResultJson(),
                command.getErrorCode(),
                command.getErrorMessage(),
                command.getTraceId(),
                command.getCreateTime(),
                command.getUpdateTime(),
                command.getMetaJson()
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

    private TbContentItem stickerContentItem() {
        TbContentItem contentItem = new TbContentItem();
        contentItem.setId(300L);
        contentItem.setWorkspaceId(100L);
        contentItem.setContentType(ContentService.CONTENT_TYPE_STICKER_POST);
        contentItem.setTitle("增长贴图");
        return contentItem;
    }

    private TbPublishPackage stickerPublishPackage() {
        TbPublishPackage publishPackage = new TbPublishPackage();
        publishPackage.setId(8001L);
        publishPackage.setWorkspaceId(100L);
        publishPackage.setContentItemId(300L);
        publishPackage.setPlatformAccountId(200L);
        publishPackage.setCommandId(701L);
        publishPackage.setPackageType(PublishService.PACKAGE_TYPE_WECHAT_NEWSPIC_DRAFT);
        publishPackage.setPlatformKey(PublishService.PLATFORM_WECHAT_OFFICIAL_ACCOUNT);
        publishPackage.setContentType(ContentService.CONTENT_TYPE_STICKER_POST);
        publishPackage.setPackageJson("{\"title\":\"增长贴图\"}");
        publishPackage.setTraceId("trace-sticker");
        return publishPackage;
    }
}
