package com.pip.studio.module.publish.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.content.model.dto.ArticlePublishSnapshotDTO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.operation.service.MetricService;
import com.pip.studio.module.publish.entity.TbPublishAttempt;
import com.pip.studio.module.publish.mapper.TbPublishAttemptMapper;
import com.pip.studio.module.publish.entity.TbPublishDraft;
import com.pip.studio.module.publish.mapper.TbPublishDraftMapper;
import com.pip.studio.module.publish.entity.TbPublishPackage;
import com.pip.studio.module.publish.mapper.TbPublishPackageMapper;
import com.pip.studio.module.publish.entity.TbPublishReceipt;
import com.pip.studio.module.publish.mapper.TbPublishReceiptMapper;
import com.pip.studio.module.operation.service.ReviewService;
import com.pip.studio.module.material.service.ObjectStorageService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.entity.TbWorkspace;
import com.pip.studio.module.workspace.entity.TbWorkspaceMember;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PublishApplicationServiceTest {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Mock
    private TbPublishPackageMapper publishPackageMapper;

    @Mock
    private TbPublishAttemptMapper publishAttemptMapper;

    @Mock
    private TbPublishDraftMapper publishDraftMapper;

    @Mock
    private TbPublishReceiptMapper publishReceiptMapper;

    @Mock
    private WorkspaceService workspaceApplicationService;

    @Mock
    private CommandService commandApplicationService;

    @Mock
    private ContentService contentApplicationService;

    @Mock
    private AuditLogService auditLogApplicationService;

    @Mock
    private MetricService metricApplicationService;

    @Mock
    private ReviewService reviewApplicationService;

    @Mock
    private ObjectStorageService objectStorageService;

    @BeforeAll
    static void initMybatisPlusTableInfo() {
        initTableInfo(TbPublishPackage.class);
    }

    @Test
    void prepareStickerDraftPackageCreatesWechatNewspicDraftPackage() {
        UserRefDTO user = user();
        PlatformAccountShellDTO account = platformAccount();
        TbWorkspace workspace = workspace();
        TbWorkspaceMember member = member();
        TbCommandRequest command = command(701L);
        Long contentItemId = 300L;
        ObjectNode payload = JsonNodeFactory.instance.objectNode();
        payload.put("title", "转发贴图");
        payload.put("commandId", command.getId());

        when(workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name())).thenReturn(workspace.getId());
        when(workspaceApplicationService.isActiveMember(workspace.getId(), user.userId())).thenReturn(true);
        when(commandApplicationService.requireCommandRef(workspace.getId(), command.getId())).thenReturn(commandRef(command));
        when(publishPackageMapper.selectOne(any())).thenReturn(null);
        when(publishPackageMapper.insert(any(TbPublishPackage.class))).thenAnswer(invocation -> {
            TbPublishPackage publishPackage = invocation.getArgument(0);
            publishPackage.setId(9001L);
            return 1;
        });

        TbPublishPackage created = service().prepareStickerDraftPackage(user, account, contentItemId, "转发贴图", payload);

        assertThat(created.getId()).isEqualTo(9001L);
        assertThat(created.getWorkspaceId()).isEqualTo(workspace.getId());
        assertThat(created.getPlatformAccountId()).isEqualTo(account.getId());
        assertThat(created.getCommandId()).isEqualTo(command.getId());
        assertThat(created.getContentItemId()).isEqualTo(contentItemId);
        assertThat(created.getPackageType()).isEqualTo(PublishService.PACKAGE_TYPE_WECHAT_NEWSPIC_DRAFT);
        assertThat(created.getPlatformKey()).isEqualTo(PublishService.PLATFORM_WECHAT_OFFICIAL_ACCOUNT);
        assertThat(created.getContentType()).isEqualTo(ContentService.CONTENT_TYPE_STICKER_POST);
        assertThat(created.getIdempotencyKey()).isEqualTo("stickerPost:" + contentItemId + ":wechatNewspicDraft");
        assertThat(created.getPackageJson()).contains("\"title\":\"转发贴图\"");
    }

    @Test
    void prepareArticleDraftPackageUsesPlatformAccount() {
        UserRefDTO user = user();
        PlatformAccountShellDTO account = platformAccount();
        ArticlePublishSnapshotDTO article = article();
        JobRefDTO task = task();
        TbWorkspace workspace = workspace();
        TbWorkspaceMember member = member();
        Long contentItemId = 301L;
        TbCommandRequest command = command(task.commandId());

        when(workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name())).thenReturn(workspace.getId());
        when(workspaceApplicationService.isActiveMember(workspace.getId(), user.userId())).thenReturn(true);
        when(commandApplicationService.requireCommandRef(workspace.getId(), command.getId())).thenReturn(commandRef(command));
        when(contentApplicationService.ensureArticleContentItemId(user, account, article)).thenReturn(contentItemId);
        AtomicReference<TbPublishPackage> insertedPackage = new AtomicReference<>();
        when(publishPackageMapper.selectOne(any())).thenAnswer(invocation -> insertedPackage.get());
        when(publishPackageMapper.insert(any(TbPublishPackage.class))).thenAnswer(invocation -> {
            TbPublishPackage publishPackage = invocation.getArgument(0);
            publishPackage.setId(9002L);
            insertedPackage.set(publishPackage);
            return 1;
        });

        String coverKey = "pipfile/100/publish/covers/2026/07/10/a.png";
        TbPublishPackage created = service().prepareArticleDraftPackage(user, account, article, task, coverKey);

        assertThat(created.getId()).isEqualTo(9002L);
        assertThat(created.getWorkspaceId()).isEqualTo(workspace.getId());
        assertThat(created.getPlatformAccountId()).isEqualTo(account.getId());
        assertThat(created.getCommandId()).isEqualTo(task.commandId());
        assertThat(created.getContentItemId()).isEqualTo(contentItemId);
        assertThat(created.getPackageType()).isEqualTo(PublishService.PACKAGE_TYPE_WECHAT_ARTICLE_DRAFT);
        assertThat(created.getPlatformKey()).isEqualTo(PublishService.PLATFORM_WECHAT_OFFICIAL_ACCOUNT);
        assertThat(created.getContentType()).isEqualTo(ContentService.CONTENT_TYPE_ARTICLE);
        assertThat(created.getIdempotencyKey()).isEqualTo("article:" + article.articleId() + ":wechatArticleDraft");
        assertThat(created.getPackageJson()).contains("\"coverPath\":\"" + coverKey + "\"");
    }

    @Test
    void recordStickerDraftAttemptWritesWechatNewspicReceiptOnSuccess() {
        UserRefDTO user = user();
        PlatformAccountShellDTO account = platformAccount();
        TbWorkspace workspace = workspace();
        TbPublishPackage publishPackage = stickerPublishPackage();
        ObjectNode responseJson = JsonNodeFactory.instance.objectNode();
        responseJson.put("media_id", "wechat-media-1");
        responseJson.put("image_count", 2);

        when(workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name())).thenReturn(workspace.getId());
        when(publishAttemptMapper.insert(any(TbPublishAttempt.class))).thenAnswer(invocation -> {
            TbPublishAttempt attempt = invocation.getArgument(0);
            attempt.setId(9101L);
            return 1;
        });
        when(publishDraftMapper.insert(any(TbPublishDraft.class))).thenAnswer(invocation -> {
            TbPublishDraft draft = invocation.getArgument(0);
            draft.setId(9151L);
            return 1;
        });
        when(publishReceiptMapper.insert(any(TbPublishReceipt.class))).thenAnswer(invocation -> {
            TbPublishReceipt receipt = invocation.getArgument(0);
            receipt.setId(9201L);
            return 1;
        });

        TbPublishAttempt attempt = service().recordStickerDraftAttempt(user, account, publishPackage, true, "贴图草稿已创建", responseJson);

        assertThat(attempt.getId()).isEqualTo(9101L);
        assertThat(attempt.getPublishPackageId()).isEqualTo(publishPackage.getId());
        assertThat(attempt.getContentItemId()).isEqualTo(publishPackage.getContentItemId());
        assertThat(attempt.getAdapterKey()).isEqualTo(PublishService.ADAPTER_WECHAT_OFFICIAL_ACCOUNT);
        assertThat(attempt.getActionType()).isEqualTo(PublishService.ACTION_CREATE_DRAFT);
        assertThat(attempt.getStatus()).isEqualTo(PublishService.STATUS_SUCCEEDED);
        assertThat(attempt.getExternalRefId()).isEqualTo("wechat-media-1");

        ArgumentCaptor<TbPublishDraft> draftCaptor = ArgumentCaptor.forClass(TbPublishDraft.class);
        verify(publishDraftMapper).insert(draftCaptor.capture());
        TbPublishDraft draft = draftCaptor.getValue();
        assertThat(draft.getPublishPackageId()).isEqualTo(publishPackage.getId());
        assertThat(draft.getPublishAttemptId()).isEqualTo(attempt.getId());
        assertThat(draft.getContentItemId()).isEqualTo(publishPackage.getContentItemId());
        assertThat(draft.getPlatformAccountId()).isEqualTo(publishPackage.getPlatformAccountId());
        assertThat(draft.getPlatformKey()).isEqualTo(PublishService.PLATFORM_WECHAT_OFFICIAL_ACCOUNT);
        assertThat(draft.getDraftType()).isEqualTo(PublishService.DRAFT_TYPE_WECHAT_NEWSPIC);
        assertThat(draft.getExternalDraftId()).isEqualTo("wechat-media-1");
        assertThat(draft.getExternalMediaId()).isEqualTo("wechat-media-1");
        assertThat(draft.getStatus()).isEqualTo(PublishService.STATUS_SUCCEEDED);
        assertThat(draft.getDraftJson()).contains("\"media_id\":\"wechat-media-1\"");
        assertThat(parseJson(draft.getMetaJson()).path("publishAttemptId").asLong()).isEqualTo(attempt.getId());

        ArgumentCaptor<TbPublishReceipt> receiptCaptor = ArgumentCaptor.forClass(TbPublishReceipt.class);
        verify(publishReceiptMapper).insert(receiptCaptor.capture());
        TbPublishReceipt receipt = receiptCaptor.getValue();
        assertThat(receipt.getPublishPackageId()).isEqualTo(publishPackage.getId());
        assertThat(receipt.getPublishAttemptId()).isEqualTo(attempt.getId());
        assertThat(receipt.getReceiptType()).isEqualTo("wechatNewspicDraft");
        assertThat(receipt.getExternalRefId()).isEqualTo("wechat-media-1");
        assertThat(receipt.getStatus()).isEqualTo(PublishService.STATUS_SUCCEEDED);
    }

    @Test
    void recordArticleDraftAttemptClassifiesCredentialFailureWithoutReceipt() {
        UserRefDTO user = user();
        PlatformAccountShellDTO account = platformAccount();
        ArticlePublishSnapshotDTO article = article();
        JobRefDTO task = task();
        TbWorkspace workspace = workspace();
        TbPublishPackage publishPackage = articlePublishPackage();
        ObjectNode responseJson = JsonNodeFactory.instance.objectNode();
        responseJson.put("ok", false);
        responseJson.put("message", "access token 已过期");

        when(workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name())).thenReturn(workspace.getId());
        when(publishPackageMapper.selectOne(any())).thenReturn(publishPackage);
        when(publishAttemptMapper.insert(any(TbPublishAttempt.class))).thenAnswer(invocation -> {
            TbPublishAttempt attempt = invocation.getArgument(0);
            attempt.setId(9301L);
            return 1;
        });

        TbPublishAttempt attempt = service().recordArticleDraftAttempt(
                user,
                account,
                article,
                task,
                publishPackage.getId(),
                false,
                "access token 已过期",
                responseJson
        );

        assertThat(attempt.getId()).isEqualTo(9301L);
        assertThat(attempt.getPublishPackageId()).isEqualTo(publishPackage.getId());
        assertThat(attempt.getJobId()).isEqualTo(task.jobId());
        assertThat(attempt.getStatus()).isEqualTo(PublishService.STATUS_FAILED);
        assertThat(attempt.getFailureCategory()).isEqualTo(PublishService.FAILURE_CREDENTIAL_INVALID);
        assertThat(attempt.getErrorCode()).isEqualTo("WECHAT_DRAFT_FAILED");
        assertThat(attempt.getErrorMessage()).isEqualTo("access token 已过期");
        verify(publishDraftMapper, never()).insert(any(TbPublishDraft.class));
        verify(publishReceiptMapper, never()).insert(any(TbPublishReceipt.class));
    }

    @Test
    void recordArticleDraftAttemptWritesWechatArticleDraftAndReceiptOnSuccess() {
        UserRefDTO user = user();
        PlatformAccountShellDTO account = platformAccount();
        ArticlePublishSnapshotDTO article = article();
        JobRefDTO task = task();
        TbWorkspace workspace = workspace();
        TbPublishPackage publishPackage = articlePublishPackage();
        ObjectNode responseJson = JsonNodeFactory.instance.objectNode();
        responseJson.put("media_id", "wechat-article-media-1");
        responseJson.put("title", "文章");

        when(workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name())).thenReturn(workspace.getId());
        when(publishPackageMapper.selectOne(any())).thenReturn(publishPackage);
        when(publishAttemptMapper.insert(any(TbPublishAttempt.class))).thenAnswer(invocation -> {
            TbPublishAttempt attempt = invocation.getArgument(0);
            attempt.setId(9401L);
            return 1;
        });
        when(publishDraftMapper.insert(any(TbPublishDraft.class))).thenAnswer(invocation -> {
            TbPublishDraft draft = invocation.getArgument(0);
            draft.setId(9451L);
            return 1;
        });
        when(publishReceiptMapper.insert(any(TbPublishReceipt.class))).thenAnswer(invocation -> {
            TbPublishReceipt receipt = invocation.getArgument(0);
            receipt.setId(9501L);
            return 1;
        });

        TbPublishAttempt attempt = service().recordArticleDraftAttempt(
                user,
                account,
                article,
                task,
                publishPackage.getId(),
                true,
                "文章草稿已创建",
                responseJson
        );

        assertThat(attempt.getStatus()).isEqualTo(PublishService.STATUS_SUCCEEDED);
        assertThat(attempt.getExternalRefId()).isEqualTo("wechat-article-media-1");

        ArgumentCaptor<TbPublishDraft> draftCaptor = ArgumentCaptor.forClass(TbPublishDraft.class);
        verify(publishDraftMapper).insert(draftCaptor.capture());
        TbPublishDraft draft = draftCaptor.getValue();
        assertThat(draft.getWorkspaceId()).isEqualTo(publishPackage.getWorkspaceId());
        assertThat(draft.getPublishPackageId()).isEqualTo(publishPackage.getId());
        assertThat(draft.getPublishAttemptId()).isEqualTo(attempt.getId());
        assertThat(draft.getDraftType()).isEqualTo(PublishService.DRAFT_TYPE_WECHAT_ARTICLE);
        assertThat(draft.getExternalDraftId()).isEqualTo("wechat-article-media-1");
        assertThat(draft.getExternalMediaId()).isEqualTo("wechat-article-media-1");
        assertThat(draft.getTitle()).isEqualTo("文章");

        ArgumentCaptor<TbPublishReceipt> receiptCaptor = ArgumentCaptor.forClass(TbPublishReceipt.class);
        verify(publishReceiptMapper).insert(receiptCaptor.capture());
        TbPublishReceipt receipt = receiptCaptor.getValue();
        assertThat(receipt.getReceiptType()).isEqualTo("wechatDraft");
        assertThat(receipt.getExternalRefId()).isEqualTo("wechat-article-media-1");
    }

    @Test
    void recordArticleDraftAttemptClassifiesManualHandoffBeforeCredentialFailure() {
        UserRefDTO user = user();
        PlatformAccountShellDTO account = platformAccount();
        ArticlePublishSnapshotDTO article = article();
        JobRefDTO task = task();
        TbWorkspace workspace = workspace();
        TbPublishPackage publishPackage = articlePublishPackage();
        ObjectNode responseJson = JsonNodeFactory.instance.objectNode();
        responseJson.put("ok", false);

        when(workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name())).thenReturn(workspace.getId());
        when(publishPackageMapper.selectOne(any())).thenReturn(publishPackage);
        when(publishAttemptMapper.insert(any(TbPublishAttempt.class))).thenAnswer(invocation -> {
            TbPublishAttempt attempt = invocation.getArgument(0);
            attempt.setId(9302L);
            return 1;
        });

        TbPublishAttempt attempt = service().recordArticleDraftAttempt(
                user,
                account,
                article,
                task,
                publishPackage.getId(),
                false,
                "已生成可发布 HTML，但当前公众号未配置 appid/secret，暂未推送到微信草稿箱。",
                responseJson
        );

        assertThat(attempt.getFailureCategory()).isEqualTo(PublishService.FAILURE_MANUAL_HANDOFF_REQUIRED);
        JsonNode normalizedResponse = parseJson(attempt.getResponseJson());
        assertThat(normalizedResponse.path("publishPackageId").asLong()).isEqualTo(publishPackage.getId());
        assertThat(normalizedResponse.path("success").asBoolean()).isFalse();
        assertThat(normalizedResponse.path("failureCategory").asText()).isEqualTo(PublishService.FAILURE_MANUAL_HANDOFF_REQUIRED);
        assertThat(normalizedResponse.path("manualHandoffRequired").asBoolean()).isTrue();
        JsonNode meta = parseJson(attempt.getMetaJson());
        assertThat(meta.path("failureCategory").asText()).isEqualTo(PublishService.FAILURE_MANUAL_HANDOFF_REQUIRED);
        assertThat(meta.path("manualHandoffRequired").asBoolean()).isTrue();
        verify(publishDraftMapper, never()).insert(any(TbPublishDraft.class));
        verify(publishReceiptMapper, never()).insert(any(TbPublishReceipt.class));
    }

    @Test
    void recordArticleDraftAttemptClassifiesRateLimitedFailure() {
        UserRefDTO user = user();
        PlatformAccountShellDTO account = platformAccount();
        ArticlePublishSnapshotDTO article = article();
        JobRefDTO task = task();
        TbWorkspace workspace = workspace();
        TbPublishPackage publishPackage = articlePublishPackage();
        ObjectNode responseJson = JsonNodeFactory.instance.objectNode();
        responseJson.put("errcode", 429);
        responseJson.put("errmsg", "too many requests");

        when(workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name())).thenReturn(workspace.getId());
        when(publishPackageMapper.selectOne(any())).thenReturn(publishPackage);
        when(publishAttemptMapper.insert(any(TbPublishAttempt.class))).thenAnswer(invocation -> {
            TbPublishAttempt attempt = invocation.getArgument(0);
            attempt.setId(9303L);
            return 1;
        });

        TbPublishAttempt attempt = service().recordArticleDraftAttempt(
                user,
                account,
                article,
                task,
                publishPackage.getId(),
                false,
                "微信接口返回 429，触发平台限流。",
                responseJson
        );

        assertThat(attempt.getFailureCategory()).isEqualTo(PublishService.FAILURE_RATE_LIMITED);
        JsonNode normalizedResponse = parseJson(attempt.getResponseJson());
        assertThat(normalizedResponse.path("failureCategory").asText()).isEqualTo(PublishService.FAILURE_RATE_LIMITED);
        assertThat(normalizedResponse.path("manualHandoffRequired").asBoolean()).isFalse();
        verify(publishDraftMapper, never()).insert(any(TbPublishDraft.class));
        verify(publishReceiptMapper, never()).insert(any(TbPublishReceipt.class));
    }

    private PublishService service() {
        return new PublishService(
                publishPackageMapper,
                publishAttemptMapper,
                publishDraftMapper,
                publishReceiptMapper,
                workspaceApplicationService,
                commandApplicationService,
                contentApplicationService,
                auditLogApplicationService,
                metricApplicationService,
                reviewApplicationService,
                objectStorageService
        );
    }

    private static void initTableInfo(Class<?> entityType) {
        if (TableInfoHelper.getTableInfo(entityType) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), entityType);
        }
    }

    private JsonNode parseJson(String value) {
        try {
            return OBJECT_MAPPER.readTree(value);
        } catch (Exception ex) {
            throw new AssertionError("Invalid JSON: " + value, ex);
        }
    }

    private UserRefDTO user() {
        return new UserRefDTO(9L, "owner", "owner", true);
    }

    private PlatformAccountShellDTO platformAccount() {
        return PlatformAccountShellDTO.builder()
                .id(200L)
                .platformKey("wechat_mp")
                .platformLabel("微信公众号")
                .name("公众号")
                .active(true)
                .build();
    }

    private TbWorkspace workspace() {
        TbWorkspace workspace = new TbWorkspace();
        workspace.setId(100L);
        return workspace;
    }

    private TbWorkspaceMember member() {
        TbWorkspaceMember member = new TbWorkspaceMember();
        member.setWorkspaceId(100L);
        member.setUserId(9L);
        member.setRole("owner");
        member.setStatus("active");
        return member;
    }

    private TbCommandRequest command(Long commandId) {
        TbCommandRequest command = new TbCommandRequest();
        command.setId(commandId);
        command.setWorkspaceId(100L);
        command.setOperatorUserId(9L);
        command.setActivePlatformAccountId(200L);
        command.setCommandType("publish.prepare_package");
        command.setCommandSource("web");
        command.setStatus(CommandService.STATUS_APPROVED);
        command.setRiskLevel("normal");
        command.setRequiresConfirmation(false);
        command.setRequestJson("{}");
        command.setPolicySnapshotJson("{}");
        command.setMetaJson("{}");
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

    private ArticlePublishSnapshotDTO article() {
        return new ArticlePublishSnapshotDTO(
                401L,
                100L,
                9L,
                20L,
                "文章",
                "draft",
                "",
                "{}",
                "",
                "",
                "",
                "",
                "",
                ""
        );
    }

    private JobRefDTO task() {
        return new JobRefDTO(501L, 100L, 701L, 9L, 20L, "{}");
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
        publishPackage.setPackageJson("{\"title\":\"贴图\"}");
        publishPackage.setTraceId("trace-sticker");
        return publishPackage;
    }

    private TbPublishPackage articlePublishPackage() {
        TbPublishPackage publishPackage = new TbPublishPackage();
        publishPackage.setId(8002L);
        publishPackage.setWorkspaceId(100L);
        publishPackage.setContentItemId(301L);
        publishPackage.setPlatformAccountId(200L);
        publishPackage.setCommandId(701L);
        publishPackage.setJobId(501L);
        publishPackage.setPackageType(PublishService.PACKAGE_TYPE_WECHAT_ARTICLE_DRAFT);
        publishPackage.setPlatformKey(PublishService.PLATFORM_WECHAT_OFFICIAL_ACCOUNT);
        publishPackage.setContentType(ContentService.CONTENT_TYPE_ARTICLE);
        publishPackage.setPackageJson("{\"title\":\"文章\"}");
        publishPackage.setTraceId("trace-article");
        return publishPackage;
    }
}
