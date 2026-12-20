package com.pip.studio.module.agent.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.mybatis.MybatisPlusConfig;
import com.pip.studio.module.agent.mapper.TbAgentSessionMapper;
import com.pip.studio.module.agent.mapper.TbAgentTurnMapper;
import com.pip.studio.module.agent.model.dto.AssistantExecutionPayload;
import com.pip.studio.module.agent.model.dto.AssistantReference;
import com.pip.studio.module.agent.model.dto.AssistantTarget;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.billing.service.BillingService;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.billing.mapper.TbQuotaWalletMapper;
import com.pip.studio.module.billing.mapper.TbQuotaReservationMapper;
import com.pip.studio.module.billing.mapper.TbUsageLedgerMapper;
import com.pip.studio.module.billing.mapper.TbUsageRecordMapper;
import com.pip.studio.module.ai.model.dto.*;
import com.pip.studio.module.ai.service.*;
import com.pip.studio.module.external.ai.client.ManagedModelEndpointClient;
import com.pip.studio.module.external.ai.model.dto.ManagedModelEndpointRefDTO;
import com.pip.studio.module.external.ai.model.dto.ManagedTextCallResultDTO;
import com.pip.studio.module.external.ai.model.dto.TextModelCallEvidenceDTO;
import com.pip.studio.module.execution.service.CommandReferenceService;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.CreationModelSourceEnum;
import com.pip.studio.common.enums.ModelCallObservationStatusEnum;
import com.pip.studio.common.enums.ModelConnectionProtocolEnum;
import com.pip.studio.common.enums.ModelSelectionReasonEnum;
import com.pip.studio.common.enums.ModelUsageEvidenceStatusEnum;
import com.pip.studio.common.enums.ModelUsageMetricEnum;
import java.math.BigDecimal;
import java.util.Map;
import com.pip.studio.module.content.service.ContentEditService;
import com.pip.studio.module.content.model.dto.ArticleWorkspaceRowDTO;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.execution.service.TaskFeedService;
import com.pip.studio.module.content.mapper.TbContentBodyMapper;
import com.pip.studio.module.content.mapper.TbContentEditCandidateMapper;
import com.pip.studio.module.content.mapper.TbContentEditInputMapper;
import com.pip.studio.module.content.mapper.TbContentItemMapper;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.model.dto.ContentEditSelectionDTO;
import com.pip.studio.module.content.service.ContentDocumentMediaService;
import com.pip.studio.module.content.service.ContentDocumentService;
import com.pip.studio.module.content.service.ContentRichTextService;
import com.pip.studio.module.content.service.ContentTextSelectionPatchService;
import com.pip.studio.module.content.service.document.ArticleDocumentCodec;
import com.pip.studio.module.content.service.document.ContentDocumentCodecRegistry;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import jakarta.validation.Validation;
import com.pip.studio.module.content.service.ContentRevisionService;
import com.pip.studio.module.execution.mapper.TbAssistantDeviceMapper;
import com.pip.studio.module.execution.mapper.TbCommandConfirmationMapper;
import com.pip.studio.module.execution.mapper.TbCommandRequestMapper;
import com.pip.studio.module.execution.mapper.TbJobArtifactMapper;
import com.pip.studio.module.execution.mapper.TbJobEventMapper;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.dto.AssistantDeviceDTO.Agent;
import com.pip.studio.module.execution.model.dto.AssistantWorkerDTO;
import com.pip.studio.module.execution.model.form.AssistantWorkerForm;
import com.pip.studio.module.execution.model.vo.AssistantWorkerVO;
import com.pip.studio.module.execution.service.AssistantDeviceService;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobCenterService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.operation.service.OperatingBriefService;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserReferenceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 只在指定的本机一次性 PostgreSQL 测试库中运行。每个测试独立 schema，使用真实 Mapper 和事务。 */
@EnabledIfEnvironmentVariable(named = "PIP_ASSISTANT_TEST_PORT", matches = "[0-9]{4,5}")
class AssistantPostgresTest {
    private final WorkspaceRequestContext ctx = WorkspaceRequestContext.builder().workspaceId(410L)
            .operatorUserId(51L).permissions(List.of("content.read","content.write"))
            .traceId("test-assistant").requestSource("assistant").build();
    private final String schema = "assistant_" + UUID.randomUUID().toString().replace("-", "");
    private final String token = "7".repeat(64);
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
    private final BillingService billing = mock(BillingService.class);
    private final WorkspaceContextService contexts = mock(WorkspaceContextService.class);
    private final WorkspaceService workspace = mock(WorkspaceService.class);
    private TransactionTemplate tx;
    private JdbcTemplate jdbc;
    private AgentService sessions;
    private AssistantDeviceService devices;
    private AssistantDispatchService dispatch;
    private final CreationModelSelectionService selections = mock(CreationModelSelectionService.class);
    private final ManagedModelEndpointClient endpoint = mock(ManagedModelEndpointClient.class);
    private final ManagedModelPolicyService policies = mock(ManagedModelPolicyService.class);
    private final TextModelRuntimeService personal = mock(TextModelRuntimeService.class);
    private AssistantPlatformService platform;
    private AssistantService assistant;
    private ContentService works;
    private TbAgentTurnMapper turns;
    private ContentRevisionService revisions;
    private ContentEditService edits;
    private JobCenterService center;
    private ContentDocumentService documents;
    private jakarta.validation.ValidatorFactory validators;
    private Long deviceId;
    private Long sessionId;

    @BeforeEach
    void initialize() throws Exception {
        String port = System.getenv("PIP_ASSISTANT_TEST_PORT");
        var ds = new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:" + port
                + "/pip_assistant_test?currentSchema=" + schema, "postgres", System.getenv("PIP_ASSISTANT_TEST_PASSWORD"));
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE SCHEMA " + schema);
        new ResourceDatabasePopulator(new FileSystemResource("sql/agent/01_schema.sql"),
                new FileSystemResource("sql/execution/01_schema.sql"), new FileSystemResource("sql/content/01_schema.sql"),
                new FileSystemResource("sql/billing/01_schema.sql")).execute(ds);
        tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(ds);
        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(TbUsageLedgerMapper.class);
        factory.setConfiguration(config);
        factory.setPlugins(new MybatisPlusConfig().mybatisPlusInterceptor());
        factory.setMapperLocations(Stream.of("TbAgentSession", "TbAgentTurn", "TbAssistantDevice", "TbCommandRequest",
                        "TbCommandConfirmation", "TbJob", "TbJobEvent", "TbJobArtifact", "TbContentItem", "TbContentBody",
                        "TbContentEditInput", "TbContentEditCandidate", "TbQuotaWallet", "TbQuotaReservation", "TbUsageRecord")
                .map(name -> new ClassPathResource("mapper/" + name + "Mapper.xml")).toArray(ClassPathResource[]::new));
        var sql = new SqlSessionTemplate(java.util.Objects.requireNonNull(factory.getObject()));
        turns = sql.getMapper(TbAgentTurnMapper.class);
        var jobsMapper = sql.getMapper(TbJobMapper.class);
        var users = mock(UserReferenceService.class);
        when(workspace.isActiveMember(410L,51L)).thenReturn(true);
        when(users.activeAccessIdentity(51L, false)).thenReturn(new UserRefDTO(51L, "studio", "user"));
        when(contexts.resolveExecution(eq(410L), eq(51L), anyString(), nullable(String.class),
                eq(WorkspacePermissionEnum.CONTENT_WRITE))).thenReturn(ctx);
        when(contexts.resolveExecution(eq(410L), eq(51L), anyString(), nullable(String.class),
                eq(WorkspacePermissionEnum.CONTENT_READ))).thenReturn(ctx);
        sessions = new AgentService(sql.getMapper(TbAgentSessionMapper.class), turns, mock(com.pip.studio.module.tool.service.ToolExecutionService.class), mapper);
        var commands = new CommandService(sql.getMapper(TbCommandRequestMapper.class), sql.getMapper(TbCommandConfirmationMapper.class),
                jobsMapper, workspace, mock(AuditLogService.class), mock(OperatingBriefService.class), billing);
        var jobs = transactional(new JobService(jobsMapper, sql.getMapper(TbJobEventMapper.class), sql.getMapper(TbJobArtifactMapper.class),
                workspace, commands, mock(com.pip.studio.module.execution.service.JobQueueDispatchService.class), null, null, null));
        center = new JobCenterService(jobsMapper, null, null, null, null, null, contexts, commands, jobs,
                null, null, null, null, null, null, null, workspace);
        devices = new AssistantDeviceService(sql.getMapper(TbAssistantDeviceMapper.class), contexts, users, mapper, jobs);
        validators = Validation.buildDefaultValidatorFactory();
        var validator = validators.getValidator();
        documents = new ContentDocumentService(mapper,validator,
                new ContentDocumentCodecRegistry(List.of(new ArticleDocumentCodec(new ContentRichTextService()))));
        var quota = transactional(new CreationQuotaService(sql.getMapper(TbQuotaWalletMapper.class),
                sql.getMapper(TbQuotaReservationMapper.class),sql.getMapper(TbUsageRecordMapper.class),
                sql.getMapper(TbUsageLedgerMapper.class),workspace,new CommandReferenceService(sql.getMapper(TbCommandRequestMapper.class)),
                jobs,mock(AuditLogService.class),mapper,validator,tx.getTransactionManager()));
        var managed = new ManagedTextModelInvocationService(policies,endpoint,quota,
                new TextModelMeteringService(policies,quota,validator),workspace,mock(AuditLogService.class),mapper,validator);
        var own = new WorkspaceTextModelInvocationService(selections,personal,jobs,mapper,validator);
        var inputs = new com.pip.studio.module.content.service.ContentEditTextInputService(own,selections,managed,null);
        revisions = new ContentRevisionService(sql.getMapper(TbContentItemMapper.class),sql.getMapper(TbContentBodyMapper.class),
                sql.getMapper(TbContentEditInputMapper.class),sql.getMapper(TbContentEditCandidateMapper.class),
                null,null,null,documents,new ContentTextSelectionPatchService(documents),inputs,managed,mock(ContentDocumentMediaService.class),
                workspace,jobs,commands,mock(AuditLogService.class),new com.baomidou.mybatisplus.core.incrementer.DefaultIdentifierGenerator(),
                validator,mapper,null,null,null);
        edits = transactional(new ContentEditService(revisions,sql.getMapper(TbContentEditInputMapper.class),quota,
                commands,jobs,managed,contexts,workspace,tx.getTransactionManager(),mapper,own));
        platform = transactional(new AssistantPlatformService(selections,managed,personal,quota,commands,jobs,center,sessions,mapper));
        dispatch = transactional(new AssistantDispatchService(devices, sessions, turns, commands, jobs, center,
                revisions, edits, contexts, mapper, platform));
        works = spy(new ContentService(sql.getMapper(TbContentItemMapper.class), sql.getMapper(TbContentBodyMapper.class),
                null, null, null, null, null, null, workspace, null));
        doReturn(List.of()).when(works).listWorkspaceDraftRows(anyLong(),isNull(),anyInt());
        doReturn(List.of()).when(works).listWorkspaceResultRows(anyLong(),isNull(),anyInt(),anyInt());
        doReturn(List.of()).when(works).listWorkspaceResultRowsUpdatedBetween(anyLong(),any(),any(),anyInt());
        assistant = new AssistantService(null, works, mock(TaskFeedService.class),
                platform, workspace, commands, sessions, devices, dispatch, null, revisions, mapper);
        sessionId = Long.valueOf(in(() -> sessions.create(ctx, "session-key")).sessionId());
    }

    @SuppressWarnings("unchecked")
    private <T> T transactional(T service) {
        var factory = new org.springframework.aop.framework.ProxyFactory(service);
        factory.setProxyTargetClass(true);
        var interceptor = new org.springframework.transaction.interceptor.TransactionInterceptor();
        interceptor.setTransactionManager(tx.getTransactionManager());
        interceptor.setTransactionAttributeSource(new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource());
        factory.addAdvice(interceptor);
        return (T) factory.getProxy();
    }

    @AfterEach
    void cleanUp() {
        if (validators != null) validators.close();
        if (jdbc != null) jdbc.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        verifyNoInteractions(billing);
    }

    private <T> T in(Supplier<T> action) { return tx.execute(status -> action.get()); }
    private void change(Runnable action) { tx.executeWithoutResult(status -> action.run()); }

    private AssistantWorkerVO client(AssistantWorkerForm form) {
        return in(() -> dispatch.client(token, form));
    }

    private AssistantWorkerVO pulse(String action, Long refreshAt) {
        var report = refreshAt == null ? null : List.of(new Agent("codex","1.2.3","ready",null));
        return client(new AssistantWorkerForm(action,null,null,report,refreshAt,null,null,null,null));
    }

    private AssistantWorkerVO report(AssistantWorkerDTO task, String action, String text) {
        return client(new AssistantWorkerForm(action,null,null,null,null,task.requestId(),task.receipt(),text,null));
    }

    private void pair() {
        var challenge = in(() -> devices.pair(ctx));
        deviceId = Long.valueOf(challenge.deviceId());
        var join = new AssistantWorkerForm("join",challenge.code(),"我的电脑",null,null,null,null,null,null);
        var proposal = client(join);
        assertEquals("proposed",proposal.state());
        assertThrows(BusinessException.class, () -> client(join));
        assertNull(pulse("poll",null).task());
        assertThrows(BusinessException.class, () -> change(() -> devices.update(ctx,deviceId,"confirm","wrong")));
        change(() -> devices.update(ctx,deviceId,"confirm",proposal.verification()));
        assertEquals("paired",pulse("heartbeat",0L).state());
        assertTrue(devices.require(ctx,deviceId,"codex",false).online());
    }

    private AssistantExecutionPayload message(String key, String message) {
        return new AssistantExecutionPayload(message,null,sessionId,key,new AssistantTarget("codex",deviceId),
                List.of(new AssistantReference("idea","i1","参考资料","摘录内容")),true,null,null,true,null,null,null,null);
    }

    @Test
    void isolatesConversationsAndSerializesSimultaneousSubmissions() throws Exception {
        pair();
        var stranger = ctx.toBuilder().operatorUserId(52L).build();
        var otherSpace = ctx.toBuilder().workspaceId(411L).build();
        assertEquals(sessionId.toString(),in(() -> sessions.create(ctx,"session-key")).sessionId());
        assertThrows(BusinessException.class,() -> sessions.session(otherSpace,sessionId));
        assertTrue(devices.list(stranger).isEmpty());
        var payload = message("same-request","写一段导语");
        var preference = in(() -> sessions.prefer(ctx,null,payload.target(),0L));
        assertEquals(1L,preference.version());
        assertThrows(BusinessException.class,() -> in(() -> sessions.prefer(ctx,null,AssistantTarget.PLATFORM,0L)));
        assertEquals(payload.target(), in(() -> sessions.create(ctx,"next-session")).target());
        assertEquals(AssistantTarget.PLATFORM,sessions.list(otherSpace,0).preference().target());
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var start = new CountDownLatch(1);
            var tasks = java.util.stream.IntStream.range(0,4).mapToObj(i -> pool.submit(() -> {
                start.await();
                return in(() -> dispatch.accept(ctx,payload,null));
            })).toList();
            start.countDown();
            int accepted = 0;
            for (var task : tasks) if (task.get().replay() == null) accepted++;
            assertEquals(1,accepted);
        }
        assertNull(sessions.detail(stranger,payload.requestId()));
        assertTrue(sessions.history(otherSpace,sessionId,null,20).isEmpty());
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM tb_job",Integer.class));
        assertThrows(BusinessException.class,() -> in(() -> dispatch.accept(ctx,message("same-request","换个要求"),null)));
        assertThrows(BusinessException.class,() -> in(() -> dispatch.accept(ctx,message("next-request","再来一版"),null)));
        assertThrows(BusinessException.class,() -> in(() -> sessions.clear(ctx,sessionId)));
        var task = pulse("poll",null).task();
        assertNotNull(task);
        assertTrue(task.prompt().contains("摘录内容"));
        assertNull(pulse("poll",null).task());
        assertEquals("running",report(task,"check",null).state());
        assertThrows(BusinessException.class, () -> client(new AssistantWorkerForm("finish",null,null,null,
                null,task.requestId(),UUID.randomUUID().toString(),"错误结果",null)));
        assertEquals("closed",report(task,"finish","第一版").state());
        assertEquals("closed",report(task,"finish","第二版").state());
        assertThrows(BusinessException.class, () -> client(new AssistantWorkerForm("finish",null,null,null,
                null,task.requestId(),UUID.randomUUID().toString(),"错误回执",null)));
        var history = sessions.history(ctx,sessionId,null,20);
        assertEquals(1,history.size());
        assertEquals("第一版",history.getFirst().getAssistantText());
        assertEquals(1L,history.getFirst().getTurnSeq());
        assertEquals("completed",jdbc.queryForObject("SELECT f_status FROM tb_job", String.class));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM tb_job_artifact", Integer.class));
        assertEquals(1,in(() -> sessions.clear(ctx,sessionId)));
        assertNull(sessions.detail(ctx,payload.requestId()));
        assertEquals("closed",report(task,"finish","清除后补报").state());
        assertEquals(1,sessions.list(ctx,0).items().size());
    }

    private AssistantExecutionPayload chat(String key, boolean confirmed, String quote) {
        return new AssistantExecutionPayload("写一段开头",null,sessionId,key,AssistantTarget.PLATFORM,
                List.of(),confirmed,null,null,true,null,null,quote,0L);
    }

    private String send(AssistantExecutionPayload payload) {
        var response = new java.io.ByteArrayOutputStream();
        assistant.writeAssistantEvents(ctx, payload, response);
        return response.toString(java.nio.charset.StandardCharsets.UTF_8);
    }

    private TextModelCallEvidenceDTO evidence() {
        return new TextModelCallEvidenceDTO("openai-chat-response-v1",ModelCallObservationStatusEnum.RETURNED,
                ModelUsageEvidenceStatusEnum.REPORTED,"answer-01","test-model","stop",true,true,
                Map.of(ModelUsageMetricEnum.INPUT,20L, ModelUsageMetricEnum.OUTPUT,10L,ModelUsageMetricEnum.TOTAL,30L));
    }

    private void select(CreationModelSourceEnum source, String hash) {
        var role = CreationModelRoleEnum.EXECUTOR;
        var protocol = ModelConnectionProtocolEnum.TEXT_OPENAI;
        var price = new TextModelPriceSpecDTO(1,BigDecimal.valueOf(10000),null,BigDecimal.valueOf(10000),
                BigDecimal.valueOf(6),List.of("test-model"));
        var spec = new ManagedModelSpecDTO(1,"test","test-model",10000,1000,30,List.of(),"隔离测试",price,null);
        when(selections.selected(ctx,role)).thenReturn(new ModelSelectionPreviewDTO(role,source,2L,0L,hash,
                "测试","test-model",protocol,ModelSelectionReasonEnum.CONFIGURED,"测试",
                source == CreationModelSourceEnum.MANAGED ? price : null,null));
        when(policies.detail(2L)).thenReturn(new ManagedModelPolicySnapshotDTO(2L,"test","测试",role,protocol,spec,
                "d".repeat(64),hash,true,true,0L));
        when(endpoint.describe("test")).thenReturn(new ManagedModelEndpointRefDTO("test",protocol,"d".repeat(64),true));
    }

    private void wallet() {
        jdbc.update("""
            INSERT INTO tb_quota_wallet (f_id,f_workspace_id,f_wallet_type,f_currency,f_balance_units)
            VALUES (900,410,'creationQuota','quotaUnit',100)
            """);
    }

    @Test
    void blankSessionIsAtomicAndCannotReuseAnotherConversationsQuote() {
        select(CreationModelSourceEnum.WORKSPACE, "a".repeat(64));
        String id = "fresh-chat";
        var before = sessions.list(ctx,0).items().size();
        var bound = assistant.quote(ctx,chat(id,false,null));
        java.util.function.Function<String,AssistantExecutionPayload> fresh = hash ->
                new AssistantExecutionPayload("写一段开头",null,null,id,AssistantTarget.PLATFORM,List.of(),
                        true,null,null,true,null,null,hash,0L);
        var quote = assistant.quote(ctx,fresh.apply(null));
        assertNotEquals(bound.hash(),quote.hash());
        assertTrue(send(fresh.apply(bound.hash())).contains("19009"));
        assertEquals(before,sessions.list(ctx,0).items().size());
        verifyNoInteractions(personal);
        when(personal.invokeFrozenText(eq(ctx),any(),any())).thenReturn(new TextModelInvocationDTO("openai","新会话回复",evidence()));
        var confirmed = fresh.apply(quote.hash());
        assertTrue(send(confirmed).contains("新会话回复"));
        assertTrue(send(confirmed).contains("新会话回复"));
        var item = assistant.detail(ctx,id);
        assertNotEquals(sessionId.toString(),item.getSessionId());
        assertEquals(before+1,sessions.list(ctx,0).items().size());
        assertEquals(1,sessions.history(ctx,Long.valueOf(item.getSessionId()),null,20).size());
        assertTrue(sessions.history(ctx,sessionId,null,20).isEmpty());
        assertThrows(BusinessException.class, () -> in(() -> sessions.clear(ctx,null)));
        assertEquals(1, in(() -> sessions.clear(ctx,Long.valueOf(item.getSessionId()))));
        assertTrue(send(confirmed).contains("19004"));
        assertNull(sessions.detail(ctx,id));
        assertEquals(before,sessions.list(ctx,0).items().size());
        assertFalse(turns.clearedRequest(ctx.getWorkspaceId(),52L,id));
        assertFalse(turns.clearedRequest(411L,ctx.getOperatorUserId(),id));
        verify(personal,times(1)).invokeFrozenText(any(),any(),any());
    }

    @Test
    void readOnlyShortcutDoesNotUseModelsWalletOrDevice() {
        var payload = new AssistantExecutionPayload("最近草稿",null,sessionId,"find-drafts",
                new AssistantTarget("codex",123456L),List.of(),false,"drafts",null,false,null,null,null,0L);
        var stream = send(payload);
        assertTrue(stream.contains("最近草稿"),stream);
        var saved = assistant.detail(ctx,payload.requestId());
        assertEquals("completed",saved.getStatus());
        assertEquals(AssistantTarget.PLATFORM,saved.getTarget());
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM tb_quota_reservation",Integer.class));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM tb_job",Integer.class));
        assertEquals("agent.list_recent",jdbc.queryForObject("SELECT f_command_type FROM tb_command_request",String.class));
        verifyNoInteractions(personal,endpoint,selections,billing);
    }

    @Test
    void oneTimeChoiceKeepsExplicitThreadTargetAfterFirstResponseAndRecovery() {
        pair();
        var preferred = new AssistantTarget("codex",deviceId);
        var shortcut = new AssistantExecutionPayload("最近草稿",preferred,null,"first-only",AssistantTarget.PLATFORM,
                List.of(),false,"drafts",null,false,null,null,null,0L);
        assertTrue(send(shortcut).contains("最近草稿"));
        var result = assistant.detail(ctx,"first-only");
        assertEquals(AssistantTarget.PLATFORM,result.getTarget());
        assertEquals(preferred,result.getSession().target());
        assertEquals("completed",result.getSession().status());
        assertEquals(sessions.session(ctx,Long.valueOf(result.getSessionId())),result.getSession());
        assertEquals(AssistantTarget.PLATFORM,sessions.list(ctx,0).preference().target());
        var other = new AssistantExecutionPayload("最近草稿",new AssistantTarget("codex",deviceId+10),null,"other-only",
                AssistantTarget.PLATFORM,List.of(),false,"drafts",null,false,null,null,null,0L);
        assertThrows(BusinessException.class, () -> dispatch.accept(ctx,other,null));
        assertNull(sessions.detail(ctx,"other-only"));
    }

    @Test
    void workCardsAndQuotesRespectWorkspaceTimeVersionAndContentBoundaries() {
        var today = java.time.LocalDate.now();
        String work = "9154321098765432101";
        jdbc.update("""
            INSERT INTO tb_creative_brief (f_id,f_workspace_id,f_creation_request_id,f_creation_request_hash,
                 f_creation_mode,f_input_json,f_create_user_id,f_update_user_id,f_deleted)
            VALUES (76,410,'test','abc','general','{"intent":"创作条件保密"}',51,51,0),
                   (77,411,'test','abc','general','{}',51,51,0),
                   (78,410,'removed','abc','general','{}',51,51,1)
            """);
        jdbc.update("""
            INSERT INTO tb_content_item (f_id,f_workspace_id,f_revision_schema_version,f_brief_id,f_content_type,
                f_working_body_id,f_frozen_body_id,f_title,f_summary,f_deleted,f_update_time)
            VALUES (9154321098765432101,410,1,76,'article',65,NULL,'当日工作稿','仅在引用时附加摘要',0,?),
                   (56,410,1,76,'article',NULL,66,'上午定稿','定稿摘要',0,?),
                   (57,410,1,76,'article',67,NULL,'昨日稿件','',0,?),
                   (58,410,1,76,'article',NULL,NULL,'禁止无正文','',0,now()),
                   (59,410,1,77,'article',68,NULL,'禁止跨空间条件','',0,now()),
                   (60,411,1,77,'article',69,NULL,'禁止其他空间','',0,now()),
                   (61,410,1,78,'article',70,NULL,'禁止已删条件','',0,now()),
                   (62,410,1,76,'article',71,NULL,'禁止已删记录','',1,now()),
                   (63,410,2,76,'article',72,NULL,'禁止未知版本','',0,now())
            """, today.atTime(12,0), today.atTime(11,59,59,800000000), today.minusDays(1).atTime(15,0));
        assertEquals(3,works.recentWorks(410L,51L,false,null,null,8).size());
        verify(workspace).requirePermission(410L,51L,WorkspacePermissionEnum.CONTENT_READ);
        var prior = ArticleWorkspaceRowDTO.builder().id(57L).title("旧版文章").status("draft")
                .updatedAt(today + " 13:00:00").build();
        doReturn(List.of(prior)).when(works).listWorkspaceDraftRows(eq(410L),isNull(),anyInt());
        var drafts = new AssistantExecutionPayload("最近草稿",null,null,"work-list",AssistantTarget.PLATFORM,
                List.of(),false,"drafts",null,false,null,null,null,0L);
        var stream = send(drafts);
        assertFalse(stream.contains("禁止"),stream);
        assertFalse(stream.contains("上午定稿"),stream);
        var list = assistant.detail(ctx,"work-list").getCards().getFirst().getItems();
        assertEquals(List.of("旧版文章","当日工作稿","昨日稿件"), list.stream().map(item -> item.getTitle()).toList());
        var link = list.get(1).getActions().getFirst();
        assertEquals("editWork",link.getActionKey());
        assertEquals(work,link.getContentItemId());
        assertNull(link.getArticleId());
        assertEquals("editArticle",list.getFirst().getActions().getFirst().getActionKey());
        assertEquals("仅在引用时附加摘要",list.get(1).getDesc());
        var morning = new AssistantExecutionPayload("上午更新",null,null,"work-morning",AssistantTarget.PLATFORM,
                List.of(),false,"morning",null,false,null,null,null,0L);
        assertTrue(send(morning).contains("上午定稿"));
        var result = assistant.detail(ctx,"work-morning").getCards().getFirst().getRows();
        assertEquals(1,result.size());
        assertEquals("56",result.getFirst().getActions().getFirst().getContentItemId());
        select(CreationModelSourceEnum.WORKSPACE,"b".repeat(64));
        var scope = assistant.quote(ctx,chat("scope-work",false,null)).context();
        assertTrue(scope.contains("当日工作稿") && scope.contains("上午定稿") && scope.contains("昨日稿件"),scope);
        assertFalse(scope.contains("摘要") || scope.contains("禁止") || scope.contains("保密") || scope.contains(work),scope);
        verifyNoInteractions(personal,endpoint);
    }

    @Test
    void managedQuoteMustMatchAndIsChargedOnceByTheRealLedger() {
        wallet();
        select(CreationModelSourceEnum.MANAGED, "a".repeat(64));
        String id = "managed-case";
        var quote = assistant.quote(ctx,chat(id,false,null));
        assertEquals("6",quote.maximumUnits());
        assertEquals(1,quote.maximumCalls());
        assertTrue(send(chat(id,false,quote.hash())).contains("19009"));
        assertTrue(send(chat(id,true,"c".repeat(64))).contains("19009"));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM tb_quota_reservation", Integer.class));
        verify(endpoint,never()).invokeText(any());
        when(endpoint.invokeText(any())).thenReturn(new ManagedTextCallResultDTO("托管模型回答",evidence(),null));
        var confirmed = chat(id,true,quote.hash());
        var stream = send(confirmed);
        assertTrue(stream.contains("托管模型回答"),stream);
        assertTrue(stream.contains("使用 0.3 额度"),stream);
        assertEquals("completed",sessions.detail(ctx,id).getStatus());
        assertTrue(send(confirmed).contains("托管模型回答"));
        verify(endpoint,times(1)).invokeText(any());
        verifyNoInteractions(personal);
        assertEquals(new BigDecimal("0.3000"),jdbc.queryForObject("SELECT f_consumed_units FROM tb_quota_wallet",BigDecimal.class));
        assertEquals(new BigDecimal("0.0000"),jdbc.queryForObject("SELECT f_reserved_units FROM tb_quota_wallet",BigDecimal.class));
        assertEquals("closed",jdbc.queryForObject("SELECT f_status FROM tb_quota_reservation",String.class));
        assertEquals("completed",jdbc.queryForObject("SELECT f_status FROM tb_job",String.class));
    }

    @Test
    void personalModelUsesFrozenVersionAndDoesNotNeedWalletOrPlatformProvider() {
        select(CreationModelSourceEnum.WORKSPACE,"a".repeat(64));
        String id = "personal-case";
        var quote = assistant.quote(ctx,chat(id,false,null));
        assertTrue(quote.maximumUnits().isBlank());
        select(CreationModelSourceEnum.WORKSPACE,"b".repeat(64));
        assertTrue(send(chat(id,true,quote.hash())).contains("19009"));
        verifyNoInteractions(personal);
        var current = assistant.quote(ctx,chat(id,false,null));
        when(personal.invokeFrozenText(eq(ctx),any(),any())).thenAnswer(call -> {
            var input = call.getArgument(1,WorkspaceTextStepInputDTO.class);
            assertEquals("b".repeat(64),input.model().configurationHash());
            java.util.function.Consumer<String> chunks = call.getArgument(2);
            chunks.accept("第一句");
            chunks.accept("第二句");
            return new TextModelInvocationDTO("openai","第一句第二句",evidence());
        });
        var stream = send(chat(id,true,current.hash()));
        assertTrue(stream.contains("第一句第二句"),stream);
        assertEquals(2,stream.lines().filter(line -> line.contains("\"type\":\"delta\"")).count());
        assertEquals("completed",sessions.detail(ctx,id).getStatus());
        verify(endpoint,never()).invokeText(any());
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM tb_quota_reservation",Integer.class));
        assertEquals("completed",jdbc.queryForObject("SELECT f_status FROM tb_job",String.class));
    }

    @Test
    void managedCancellationBeforeDispatchReleasesReservationWithoutCallingSupplier() {
        wallet();
        select(CreationModelSourceEnum.MANAGED,"a".repeat(64));
        var payload = chat("cancel-platform",true,null);
        var plan = platform.prepare(ctx,payload,null,new AssistantPlatformService.Prompt("hello","question"),"");
        var confirmed = chat(payload.requestId(),true,plan.quote().hash());
        var accepted = dispatch.accept(ctx,confirmed,plan);
        dispatch.stopJob(ctx,accepted.run().lease().jobId());
        assertThrows(BusinessException.class,() -> sessions.assertRunning(accepted.record()));
        assertThrows(BusinessException.class,() -> platform.invoke(ctx,accepted.run(),false,null));
        platform.finish(ctx,accepted.record(),accepted.run(),"",mapper.createArrayNode(),false);
        assertEquals("canceled",sessions.detail(ctx,payload.requestId()).getStatus());
        assertEquals("canceled",jdbc.queryForObject("SELECT f_status FROM tb_job",String.class));
        assertEquals(new BigDecimal("0.0000"),jdbc.queryForObject("SELECT f_reserved_units FROM tb_quota_wallet",BigDecimal.class));
        verify(endpoint,never()).invokeText(any());
    }

    @Test
    void checksRefreshCancellationRevocationAndExpiredLeases() {
        pair();
        var payload = message("cancel-request","写一段导语");
        change(() -> devices.update(ctx,deviceId,"refresh",null));
        var refresh = pulse("heartbeat",0L).refreshAt();
        assertTrue(devices.list(ctx).getFirst().refreshing());
        assertThrows(BusinessException.class,() -> in(() -> dispatch.accept(ctx,payload,null)));
        pulse("heartbeat",refresh);
        in(() -> dispatch.accept(ctx,payload,null));
        change(() -> dispatch.stop(ctx,payload.requestId()));
        assertEquals("canceled",sessions.detail(ctx,payload.requestId()).getStatus());
        assertNull(pulse("poll",null).task());
        in(() -> dispatch.accept(ctx,message("cancel-claimed","取消测试"),null));
        var task = pulse("poll",null).task();
        change(() -> dispatch.stop(ctx,task.requestId()));
        assertEquals("stop",report(task,"check",null).state());
        report(task,"finish","迟到的回答");
        assertEquals("canceled",sessions.detail(ctx,task.requestId()).getStatus());
        assertFalse(sessions.detail(ctx,task.requestId()).getAssistantText().contains("迟到的回答"));
        var expired = in(() -> dispatch.accept(ctx,message("no-response","失联测试"),null));
        var lost = pulse("poll",null).task();
        jdbc.update("UPDATE tb_agent_turn SET f_plan_json=jsonb_set(f_plan_json::jsonb,'{deadline}','0')::text WHERE f_id=?",
                expired.record().agentTurnId());
        var due = turns.expiredTurns(System.currentTimeMillis());
        assertEquals(List.of(expired.record().agentTurnId()),due);
        change(() -> dispatch.reconcile(due.getFirst()));
        assertEquals("unknown",sessions.detail(ctx,lost.requestId()).getStatus());
        assertEquals("closed",report(lost,"finish","不应写入").state());
        assertNull(pulse("poll",null).task());
        in(() -> dispatch.accept(ctx,message("revoke-request","撤销测试"),null));
        var revoked = pulse("poll",null).task();
        change(() -> dispatch.updateDevice(ctx,deviceId,"revoke",null));
        assertEquals("unknown",sessions.detail(ctx,revoked.requestId()).getStatus());
        assertThrows(BusinessException.class,() -> report(revoked,"finish","无效结果"));
        assertTrue(devices.list(ctx).isEmpty());
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM tb_job_artifact",Integer.class));
    }

    private ContentEditSelectionDTO articleSelection() throws Exception {
        var tree = mapper.readTree("""
                {"type":"doc","content":[{"type":"paragraph","content":[
                  {"type":"text","text":"保留前文。修改这里。保留后文。"}]}]}
                """);
        var content = new ContentDocumentDTO(2, CreationContentTypeEnum.ARTICLE, "richArticle", "标题", "", "",
                List.of(), tree);
        var json = documents.encode(content);
        var hash = documents.hash(json);
        jdbc.update("""
            INSERT INTO tb_content_item (f_id,f_workspace_id,f_revision_schema_version,f_brief_id,f_content_type,
               f_presentation_subtype,f_distribution_identity,f_next_version_no,f_working_body_id,f_title,f_summary)
            VALUES (55,410,1,76,'article','richArticle',55,2,65,'标题','')
            """);
        jdbc.update("""
            INSERT INTO tb_content_body (f_id,f_workspace_id,f_content_item_id,f_body_type,f_content_format,
              f_title,f_summary,f_markdown_content,f_payload_json,f_body_hash,f_schema_version,f_status,f_media_manifest_json)
            VALUES (65,410,55,'primary','neutralArticleJson','标题','','',?,?,2,'working','[]')
            """,json,hash);
        return new ContentEditSelectionDTO(55L,65L,0L,0L,hash,List.of(0,0),5,9,"修改这里");
    }

    @Test
    void managedEditHonorsConfirmedQuoteAndSettlesOnlyOnceBeforeAdoption() throws Exception {
        wallet();
        select(CreationModelSourceEnum.MANAGED, "a".repeat(64));
        var selection = articleSelection();
        var key = "managed-edit";
        var prepared = edits.prepare(ctx,selection,"请简化这句话",key);
        assertNull(prepared.job());
        assertEquals(0,BigDecimal.valueOf(6).compareTo(prepared.policy().maximumUnits()));
        var stale = new AssistantExecutionPayload("请简化这句话",null,sessionId,key,AssistantTarget.PLATFORM,
                List.of(),true,null,selection,true,prepared.command().commandId(),"e".repeat(64),null,0L);
        assertThrows(BusinessException.class, () -> dispatch.accept(ctx, stale, null));
        assertNull(sessions.detail(ctx,key));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM tb_quota_reservation",Integer.class));
        verify(endpoint,never()).invokeText(any());
        var request = new AssistantExecutionPayload("请简化这句话",null,sessionId,key,AssistantTarget.PLATFORM,
                List.of(),true,null,selection,true,prepared.command().commandId(),prepared.policy().scopeHash(),null,0L);
        var accepted = dispatch.accept(ctx,request,null);
        var queued = edits.detail(ctx,prepared.command().commandId()).job();
        assertEquals("queued",queued.status());
        assertEquals(new BigDecimal("6.0000"),jdbc.queryForObject("SELECT f_reserved_units FROM tb_quota_wallet",BigDecimal.class));
        var job = in(() -> center.claimQueuedJobById(queued.jobId(),List.of(queued.type()),
                "test-managed-edit","处理中",300,true));
        assertNotNull(job);
        when(endpoint.invokeText(any())).thenReturn(new ManagedTextCallResultDTO("精简候选",evidence(),null));
        edits.execute(new com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO(job.getId(),410L,
                job.getCommandId(),51L,null,job.getType(),job.getWorkerId(),job.getExecutionToken(),ctx.getTraceId()));
        var completed = edits.detail(ctx,job.getCommandId());
        assertEquals("completed",completed.job().status(),completed.job().message());
        jdbc.update("UPDATE tb_agent_turn SET f_plan_json = jsonb_set(f_plan_json::jsonb,'{deadline}','0')::text WHERE f_trace_id=?",key);
        dispatch.reconcile(accepted.record().agentTurnId());
        var result = assistant.detail(ctx,key);
        assertEquals("completed",result.getStatus());
        assertEquals("平台托管 · 选区编辑",result.getModelLabel());
        assertEquals("使用 0.3 额度",result.getUsage());
        assertEquals("精简候选",result.getCards().getFirst().getReplacement());
        assertEquals(65L,jdbc.queryForObject("SELECT f_working_body_id FROM tb_content_item",Long.class));
        assertEquals("completed",dispatch.accept(ctx,request,null).replay().getStatus());
        verify(endpoint,times(1)).invokeText(any());
        verifyNoInteractions(personal);
        assertEquals(new BigDecimal("0.3000"),jdbc.queryForObject("SELECT f_consumed_units FROM tb_quota_wallet",BigDecimal.class));
        assertEquals(new BigDecimal("0.0000"),jdbc.queryForObject("SELECT f_reserved_units FROM tb_quota_wallet",BigDecimal.class));
    }

    @Test
    void transfersOnlyConfirmedCandidatesBetweenLocalAndPlatformEdits() throws Exception {
        pair();
        var selection = articleSelection();
        var local = new AssistantTarget("codex",deviceId);
        var first = new AssistantExecutionPayload("缩短",null,sessionId,"device-edit-a",local,
                List.of(),true,null,selection,true,null,null,null,0L);
        dispatch.accept(ctx,first,null);
        report(pulse("poll",null).task(),"finish","第一版");
        var prior = assistant.detail(ctx,first.requestId());
        assertEquals("用量未知",prior.getUsage());
        var candidate = prior.getCards().getFirst();
        var id = Long.valueOf(candidate.getCandidateId());
        String key = "platform-edit-b";
        select(CreationModelSourceEnum.WORKSPACE, "a".repeat(64));
        var selected = selections.selected(ctx,CreationModelRoleEnum.EXECUTOR);
        when(selections.preview(ctx,selected.role(),selected.source(),selected.configurationId())).thenReturn(selected);
        var prepared = edits.prepare(ctx,selection,"再换个语气",key,null,id);
        assertNull(prepared.job());
        verifyNoInteractions(personal,endpoint);
        var request = new AssistantExecutionPayload("再换个语气",null,sessionId,key,AssistantTarget.PLATFORM,
                List.of(new AssistantReference("candidate",candidate.getCandidateId(),"上一版候选","第一版")),
                true,null,selection,true,prepared.command().commandId(),prepared.workspacePolicy().scopeHash(),null,
                prior.getSession().version());
        var accepted = dispatch.accept(ctx,request,null);
        var queued = edits.detail(ctx,prepared.command().commandId()).job();
        assertEquals("queued",queued.status());
        var job = in(() -> center.claimQueuedJobById(queued.jobId(),List.of(queued.type()),
                "test-edit","处理中",300,true));
        assertNotNull(job);
        when(personal.invokeFrozenText(eq(ctx),any())).thenAnswer(call -> {
            var step = call.getArgument(1,WorkspaceTextStepInputDTO.class);
            var body = mapper.readTree(step.userPrompt());
            assertEquals("第一版",body.path("previousCandidate").asText());
            assertEquals("修改这里",body.path("selectedText").asText());
            assertEquals("再换个语气",body.path("instruction").asText());
            return new TextModelInvocationDTO("openai","第二版",evidence());
        });
        edits.execute(new com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO(job.getId(),410L,
                job.getCommandId(),51L,null,job.getType(),job.getWorkerId(),job.getExecutionToken(),ctx.getTraceId()));
        var completed = edits.detail(ctx,job.getCommandId());
        assertEquals("completed",completed.job().status(),completed.job().message());
        jdbc.update("UPDATE tb_agent_turn SET f_plan_json = jsonb_set(f_plan_json::jsonb,'{deadline}','0')::text WHERE f_trace_id=?",key);
        dispatch.reconcile(accepted.record().agentTurnId());
        var result = assistant.detail(ctx,key);
        assertEquals("completed",result.getStatus());
        assertEquals("我的配置 · 服务商计费",result.getModelLabel());
        var b = result.getCards().getFirst();
        assertEquals("第二版",b.getReplacement());
        assertEquals("修改这里",b.getOriginal());
        assertEquals(AssistantTarget.PLATFORM,result.getTarget());
        assertEquals("completed",dispatch.accept(ctx,request,null).replay().getStatus());
        verify(personal,times(1)).invokeFrozenText(eq(ctx),any());
        var third = new AssistantExecutionPayload("保留事实",null,sessionId,"device-edit-c",local,
                List.of(new AssistantReference("candidate",b.getCandidateId(),"上版","第二版")),true,null,selection,
                true,null,null,null,result.getSession().version());
        dispatch.accept(ctx,third,null);
        var task = pulse("poll",null).task();
        assertTrue(task.prompt().contains("第二版") && task.prompt().contains("修改这里"));
        assertFalse(task.prompt().contains("第一版") || task.prompt().contains("保留前文"));
        report(task,"finish","最终版");
        var finalCard = assistant.detail(ctx,third.requestId()).getCards().getFirst();
        assertEquals(65L,jdbc.queryForObject("SELECT f_working_body_id FROM tb_content_item",Long.class));
        var head = in(() -> revisions.adoptEditCandidate(ctx,Long.valueOf(finalCard.getCandidateId()),
                finalCard.getDocumentHash(),0L));
        assertEquals("保留前文。最终版。保留后文。",String.join("",head.working().document().richText().findValuesAsText("text")));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM tb_quota_reservation",Integer.class));
    }

    @Test
    void editNeedsExplicitAdoptionAndRejectsStaleCandidate() throws Exception {
        pair();
        var selection = articleSelection();
        var first = new AssistantExecutionPayload("简化",null,sessionId,"edit-first",new AssistantTarget("codex",deviceId),
                List.of(),true,null,selection,true,null,null,null,null);
        var second = new AssistantExecutionPayload("换一种语气",null,sessionId,"edit-second",first.target(),
                List.of(),true,null,selection,true,null,null,null,null);
        for (var payload : List.of(first,second)) {
            in(() -> dispatch.accept(ctx,payload,null));
            var task = pulse("poll",null).task();
            assertTrue(task.prompt().contains("修改这里"));
            assertFalse(task.prompt().contains("保留前文"));
            assertFalse(task.prompt().contains("保留后文"));
            report(task,"finish",payload == first ? "改好" : "  再来\n ");
            assertEquals(65L,jdbc.queryForObject("SELECT f_working_body_id FROM tb_content_item",Long.class));
        }
        var cards = sessions.history(ctx,sessionId,null,20);
        var a = mapper.readTree(cards.getLast().getCardsJson()).get(0);
        var b = mapper.readTree(cards.getFirst().getCardsJson()).get(0);
        assertEquals("修改这里",a.path("original").asText());
        assertEquals("改好",a.path("replacement").asText());
        assertEquals("  再来\n ",assistant.detail(ctx,"edit-second").getCards().getFirst().getReplacement());
        var id = a.path("candidateId").asLong();
        assertEquals("65",a.path("selection").path("contentBodyId").asText());
        assertEquals("改好", revisions.previousEditText(ctx, selection, id));
        var wrong = new AssistantExecutionPayload("沿用上一版",null,sessionId,"edit-wrong",first.target(),
                List.of(new AssistantReference("candidate",id+"","上一版候选","被改动")),
                true,null,selection,true,null,null,null,null);
        assertThrows(BusinessException.class,() -> dispatch.accept(ctx,wrong,null));
        assertNull(sessions.detail(ctx,wrong.requestId()));
        var next = new AssistantExecutionPayload("沿用上一版",null,sessionId,"edit-next",first.target(),
                List.of(new AssistantReference("candidate",id+"","上一版候选","改好")),
                true,null,selection,true,null,null,null,null);
        dispatch.accept(ctx,next,null);
        var followUp = pulse("poll",null).task();
        assertTrue(followUp.prompt().contains("改好"));
        assertTrue(followUp.prompt().contains("修改这里"));
        assertFalse(followUp.prompt().contains("保留前文"));
        report(followUp,"finish","第三稿");
        var tooLong = new AssistantExecutionPayload("简化",null,sessionId,"edit-too-long",first.target(),
                List.of(),true,null,selection,true,null,null,null,null);
        dispatch.accept(ctx,tooLong,null);
        var over = pulse("poll",null).task();
        assertEquals("closed",report(over,"finish","字".repeat(24001)).state());
        assertEquals("failed",sessions.detail(ctx,over.requestId()).getStatus());
        assertEquals("closed",report(over,"finish","忽略迟到结果").state());
        assertEquals(3,jdbc.queryForObject("SELECT count(*) FROM tb_content_edit_candidate",Integer.class));
        assertEquals(65L,jdbc.queryForObject("SELECT f_working_body_id FROM tb_content_item",Long.class));
        assertThrows(BusinessException.class,() -> revisions.previousEditText(ctx.toBuilder()
                .operatorUserId(52L).build(), selection, id));
        assertThrows(BusinessException.class,() -> in(() -> revisions.adoptEditCandidate(ctx.toBuilder()
                .operatorUserId(52L).build(),id,a.path("documentHash").asText(),0L)));
        var head = in(() -> revisions.adoptEditCandidate(ctx,id,a.path("documentHash").asText(),0L));
        assertThrows(BusinessException.class,() -> revisions.previousEditText(ctx,selection,id));
        assertEquals("保留前文。改好。保留后文。",String.join("",head.working().document().richText().findValuesAsText("text")));
        assertEquals(head.working().contentBodyId(),in(() -> revisions.adoptEditCandidate(ctx,id,
                a.path("documentHash").asText(),0L)).working().contentBodyId());
        assertThrows(BusinessException.class,() -> in(() -> revisions.adoptEditCandidate(ctx,
                b.path("candidateId").asLong(),b.path("documentHash").asText(),0L)));
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM tb_content_body",Integer.class));
        var query = new com.pip.studio.module.agent.model.form.AssistantHistoryForm();
        query.setSessionId(sessionId);
        var history = assistant.historyPayload(ctx, query);
        assertEquals(4, history.getItems().size());
        assertTrue(history.getItems().stream().allMatch(it -> sessionId.toString().equals(it.getSessionId())));
        assertTrue(history.getItems().getFirst().getCards().getFirst().getAdopted());
        assertFalse(history.getItems().get(1).getCards().getFirst().getAdopted());
        assertTrue(assistant.detail(ctx,first.requestId()).getCards().getFirst().getAdopted());
    }

    /** 真实 Node 入口和浏览器使用同一服务，只有终端程序与用户身份为固定测试替身。 */
    @Test
    @EnabledIfEnvironmentVariable(named = "PIP_ASSISTANT_TEST_NODE", matches = "true")
    void nodeConnectorPairsAndCompletesTextOverHttp(@org.junit.jupiter.api.io.TempDir java.nio.file.Path home) throws Exception {
        var testServer = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
        var error = new java.util.concurrent.atomic.AtomicReference<Throwable>();
        var sent = new java.util.concurrent.atomic.AtomicBoolean();
        var received = new java.util.concurrent.CountDownLatch(1);
        var pair = in(() -> devices.pair(ctx));
        var controller = new com.pip.studio.module.execution.controller.AssistantDeviceController(devices,contexts,dispatch);
        deviceId = Long.valueOf(pair.deviceId());
        testServer.createContext("/execution/device/client",exchange -> {
            try (exchange) {
                try {
                    var key = exchange.getRequestHeaders().getFirst("X-Pip-Device");
                    assertEquals("POST", exchange.getRequestMethod());
                    var form = mapper.readValue(exchange.getRequestBody(), AssistantWorkerForm.class);
                    var answer = in(() -> controller.client(key,form));
                    var bytes = mapper.writeValueAsBytes(answer);
                    exchange.getResponseHeaders().set("Content-Type","application/json");
                    exchange.sendResponseHeaders(200,bytes.length);
                    exchange.getResponseBody().write(bytes);
                    if ("join".equals(form.action())) {
                        var device = devices.list(ctx).getFirst();
                        assertEquals(device.verification(),answer.getData().verification());
                        change(() -> dispatch.updateDevice(ctx,deviceId,"confirm",device.verification()));
                    } else if (form.agents() != null && sent.compareAndSet(false,true)) {
                        assertFalse(mapper.writeValueAsString(form.agents()).contains(home.toString()));
                        assertEquals("ready",form.agents().getFirst().status());
                        in(() -> dispatch.accept(ctx,message("http-test","帮我写作"),null));
                    } else if ("finish".equals(form.action())) {
                        received.countDown();
                    }
                } catch (Throwable failure) {
                    error.set(failure);
                    received.countDown();
                }
            }
        });
        testServer.start();
        var bin = java.nio.file.Files.createDirectories(home.resolve("bin"));
        var program = bin.resolve("codex");
        java.nio.file.Files.writeString(program, """
                #!/usr/bin/env node
                const args = process.argv.slice(2)
                if (args.includes("--version")) console.log("1.2.3")
                else if (args.includes("--help")) console.log("--ignore-user-config --ephemeral --ignore-rules --sandbox")
                else if (args.includes("features")) {
                  for (const flag of ["shell_tool","unified_exec","apps","plugins","hooks","computer_use","multi_agent",
                    "multi_agent_v2","view_image","image_generation","js_repl","memories"]) console.log(flag + " stable false")
                } else if (args[0] === "exec" && require("node:fs").readFileSync(0,"utf8").includes("帮我写作")) {
                  console.log("写作助手联调成功")
                }
                """);
        assertTrue(program.toFile().setExecutable(true,true));
        for (var tool : List.of("claude","dsh")) java.nio.file.Files.createLink(bin.resolve(tool),program);
        var endpoint = "http://127.0.0.1:" + testServer.getAddress().getPort() + "/execution/device/client";
        var builder = new ProcessBuilder("node","frontend/public/connector/pip-connector.mjs","pair",
                java.net.URLEncoder.encode(endpoint, java.nio.charset.StandardCharsets.UTF_8));
        builder.environment().put("PATH",bin + java.io.File.pathSeparator + builder.environment().get("PATH"));
        builder.environment().put("PIP_CONNECTOR_DIR",home.resolve("state").toString());
        builder.redirectErrorStream(true);
        var process = builder.start();
        try {
            var input = process.outputWriter(java.nio.charset.StandardCharsets.UTF_8);
            var output = process.inputReader(java.nio.charset.StandardCharsets.UTF_8);
            var questions = List.of("登录状态？[y/N] ","关闭此项：","关闭此项：","关闭此项：","我的电脑）：","粘贴到这里：");
            var answers = List.of("y","y","","","联调电脑",pair.code());
            var log = new StringBuilder();
            long deadline = System.nanoTime() + java.time.Duration.ofSeconds(20).toNanos();
            for (int i = 0; i < questions.size(); i++) {
                while (!log.toString().endsWith(questions.get(i)) && System.nanoTime() < deadline) {
                    if (!output.ready()) {
                        assertTrue(process.isAlive(),"模拟连接器提前退出");
                        Thread.sleep(10);
                        continue;
                    }
                    log.append((char)output.read());
                }
                assertTrue(log.toString().endsWith(questions.get(i)), "连接器未显示第 " + i + " 个配对提示");
                log.setLength(0);
                input.write(answers.get(i) + "\n");
                input.flush();
            }
            assertTrue(received.await(20,java.util.concurrent.TimeUnit.SECONDS),"未收到回执");
            if (error.get() != null) throw new AssertionError(error.get());
            assertEquals("写作助手联调成功",sessions.detail(ctx,"http-test").getAssistantText());
            assertEquals("completed",sessions.detail(ctx,"http-test").getStatus());
        } finally {
            process.destroy();
            if (!process.waitFor(3,java.util.concurrent.TimeUnit.SECONDS)) process.destroyForcibly();
            testServer.stop(0);
        }
    }
}
