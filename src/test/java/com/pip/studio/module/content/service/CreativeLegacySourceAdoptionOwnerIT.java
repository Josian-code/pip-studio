package com.pip.studio.module.content.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pip.studio.PipStudioApplication;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.module.content.entity.TbContentBody;
import com.pip.studio.module.content.entity.TbContentItem;
import com.pip.studio.module.content.entity.TbCreativeBrief;
import com.pip.studio.module.content.mapper.TbContentBodyMapper;
import com.pip.studio.module.content.mapper.TbContentItemMapper;
import com.pip.studio.module.content.mapper.TbCreativeBriefMapper;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceInputDTO;
import com.pip.studio.module.content.model.dto.LegacyContentSourceDTO;
import com.pip.studio.module.content.model.form.CreativeBriefSaveForm;
import com.pip.studio.module.content.model.form.CreativeLegacySourceAdoptForm;
import com.pip.studio.module.content.controller.CreativeBriefController;
import com.pip.studio.module.content.controller.CreativeRecoveryController;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.service.JobQueueDispatchService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.publish.service.fixture.OwnerFlowEnvironment;
import com.pip.studio.module.user.entity.TbUser;
import com.pip.studio.module.user.mapper.TbUserMapper;
import com.pip.studio.module.user.model.form.UserRegisterForm;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.user.service.CurrentUserContext;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 显式隔离环境下通过真实Owner、Mapper及Spring事务核对旧稿来源采用；不运行模型或平台。 */
@Tag("ownerflow")
@ActiveProfiles({"test", "ownerflow"})
@ContextConfiguration(initializers = OwnerFlowEnvironment.class)
@Import(LegacySourceAdoptionFaultConfiguration.class)
@SpringBootTest(classes = PipStudioApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CreativeLegacySourceAdoptionOwnerIT {
    @Autowired private UserService users;
    @Autowired private TbUserMapper userRows;
    @Autowired private WorkspaceService workspaces;
    @Autowired private TbContentItemMapper itemRows;
    @Autowired private TbContentBodyMapper bodyRows;
    @Autowired private TbCreativeBriefMapper briefRows;
    @Autowired private TbJobMapper jobRows;
    @Autowired private JobService jobs;
    @Autowired private CreativeBriefService briefs;
    @Autowired private CreativeLegacySourceAdoptionService adoptions;
    @Autowired private LegacyContentMigrationService migration;
    @Autowired private CreativeBriefController briefController;
    @Autowired private CreativeRecoveryController recoveryController;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private LegacySourceAdoptionFaultConfiguration.Faults faults;
    @MockitoBean private JobQueueDispatchService queueDispatch;

    @Test
    @Timeout(60)
    void concurrentOriginalKeyMakesOnlyOneBriefAndOneRealSourceJob() throws Exception {
        var context = owner();
        var original = original(context);
        var form = form(context, original, uuid());
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> adoptAfterBarrier(context, form, ready, start));
            var b = pool.submit(() -> adoptAfterBarrier(context, form, ready, start));
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            var first = a.get(30, TimeUnit.SECONDS);
            var second = b.get(30, TimeUnit.SECONDS);
            assertThat(first.brief().briefId()).isEqualTo(second.brief().briefId());
            assertThat(first.sourceResolution().jobId()).isEqualTo(second.sourceResolution().jobId());
            assertThat(adoptions.recover(context, form.requestId()).sourceResolution().jobId())
                    .isEqualTo(first.sourceResolution().jobId());
            assertThat(briefCount(context, form.requestId())).isEqualTo(1);
            assertThat(jobCount(context, form.requestId())).isEqualTo(1);
            var different = new CreativeLegacySourceAdoptForm(form.workspaceId(), form.sourceContentItemId(),
                    form.sourceBodyId(), form.expectedSourceHash(), form.creationMode(), null, null, null, null,
                    CreationContentTypeEnum.IMAGE, null, null, form.requestId());
            assertThatThrownBy(() -> adoptions.adopt(context, different)).isInstanceOf(RuntimeException.class);
            assertThat(briefCount(context, form.requestId())).isEqualTo(1);
            assertThat(jobCount(context, form.requestId())).isEqualTo(1);
        }
    }

    @Test
    @Timeout(60)
    void failureAfterActualJobInsertRollsBackBriefAndJobTogether() {
        var context = owner();
        var original = original(context);
        var form = form(context, original, uuid());
        faults.arm(form.requestId());
        try {
            assertThatThrownBy(() -> adoptions.adopt(context, form))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("after real source Job insert");
        } finally {
            faults.clear(form.requestId());
        }
        assertThat(briefCount(context, form.requestId())).isZero();
        assertThat(jobCount(context, form.requestId())).isZero();
        assertThat(adoptions.recover(context, form.requestId())).isNull();
        var retry = adoptions.adopt(context, form);
        assertThat(retry.sourceResolution().jobId()).isPositive();
        assertThat(briefCount(context, form.requestId())).isEqualTo(1);
        assertThat(jobCount(context, form.requestId())).isEqualTo(1);
    }

    @Test
    @Timeout(60)
    void normalSaveCannotForgeLegacySourceOrReservedKeyAndOtherWorkspaceCannotReadIt() {
        var context = owner();
        var original = original(context);
        var form = form(context, original, uuid());
        var adopted = adoptions.adopt(context, form);
        var input = adopted.brief().preview().input();
        assertThatThrownBy(() -> briefs.save(context, new CreativeBriefSaveForm(context.getWorkspaceId(),
                null, null, "legacy-source-adopt:" + uuid(), null, null, input))).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> briefs.save(context, new CreativeBriefSaveForm(context.getWorkspaceId(),
                null, null, "ordinary:" + uuid(), null, null, input))).isInstanceOf(RuntimeException.class);
        var reference = input.sources().getFirst();
        var forged = new CreativeSourceInputDTO(reference.kind(), reference.hotspotItemId(), reference.channelItemId(),
                reference.materialAssetId(), reference.url(), reference.text(), reference.label(), reference.direction(),
                reference.materialStorageKey(), reference.adoptionRequestId(),
                new LegacyContentSourceDTO(original.itemId(), original.bodyId(), "f".repeat(64)));
        var edited = new CreativeBriefInputDTO(input.entry(), input.creationMode(), input.creationMethod(),
                input.contentType(), input.presentationSubtype(), input.accountId(), input.sceneKey(), input.intent(),
                input.requirements(), List.of(forged), input.replicaMethod());
        assertThatThrownBy(() -> briefs.save(context, new CreativeBriefSaveForm(context.getWorkspaceId(),
                adopted.brief().briefId(), adopted.brief().version(), null, null, null, edited)))
                .isInstanceOf(RuntimeException.class);
        var withoutLegacy = new CreativeBriefInputDTO(input.entry(), input.creationMode(), input.creationMethod(),
                input.contentType(), input.presentationSubtype(), input.accountId(), input.sceneKey(), input.intent(),
                input.requirements(), List.of(), input.replicaMethod());
        var removed = briefs.save(context, new CreativeBriefSaveForm(context.getWorkspaceId(),
                adopted.brief().briefId(), adopted.brief().version(), null, null, null, withoutLegacy));
        assertThat(removed.preview().input().sources()).isEmpty();
        assertThatThrownBy(() -> briefs.save(context, new CreativeBriefSaveForm(context.getWorkspaceId(),
                removed.briefId(), removed.version(), null, null, null, input)))
                .isInstanceOf(RuntimeException.class);
        assertThat(briefCount(context, form.requestId())).isEqualTo(1);
        assertThat(jobCount(context, form.requestId())).isEqualTo(1);
        var other = owner();
        assertThat(adoptions.recover(other, form.requestId())).isNull();
        assertThatThrownBy(() -> adoptions.adopt(other, form)).isInstanceOf(RuntimeException.class);
        assertThat(briefCount(context, form.requestId())).isEqualTo(1);
        assertThat(jobCount(context, form.requestId())).isEqualTo(1);
    }

    @Test
    @Timeout(60)
    void revokedWritePermissionRejectsAdoptButReadOnlyRecoveryKeepsOriginalFacts() {
        var owner = owner();
        var collaboratorUser = registerUser("legacy_reader_");
        workspaces.addMember(owner, collaboratorUser.getId(), "editor");
        var collaborator = WorkspaceRequestContext.builder()
                .workspaceId(owner.getWorkspaceId())
                .operatorUserId(collaboratorUser.getId())
                .requestSource("test")
                .build();
        var original = original(owner);
        var form = form(collaborator, original, uuid());
        var adopted = adoptions.adopt(collaborator, form);
        workspaces.updateMemberRole(owner.getWorkspaceId(), collaboratorUser.getId(), "viewer", owner.getOperatorUserId());

        assertThatThrownBy(() -> adoptions.adopt(collaborator, form))
                .isInstanceOf(RuntimeException.class);
        var recovered = adoptions.recover(collaborator, form.requestId());
        assertThat(recovered.brief().briefId()).isEqualTo(adopted.brief().briefId());
        assertThat(recovered.sourceResolution().jobId()).isEqualTo(adopted.sourceResolution().jobId());
        assertThat(briefCount(owner, form.requestId())).isEqualTo(1);
        assertThat(jobCount(owner, form.requestId())).isEqualTo(1);
    }

    @Test
    @Timeout(60)
    void realHttpAdoptRejectsRevokedWriteButRecoveryRemainsReadOnlyReachable() throws Exception {
        var owner = owner();
        var collaboratorUser = registerUser("legacy_http_reader_");
        workspaces.addMember(owner, collaboratorUser.getId(), "editor");
        var collaborator = WorkspaceRequestContext.builder()
                .workspaceId(owner.getWorkspaceId())
                .operatorUserId(collaboratorUser.getId())
                .requestSource("test")
                .build();
        var original = original(owner);
        var form = form(collaborator, original, uuid());
        var adopted = adoptions.adopt(collaborator, form);
        workspaces.updateMemberRole(owner.getWorkspaceId(), collaboratorUser.getId(), "viewer", owner.getOperatorUserId());

        var mvc = MockMvcBuilders.standaloneSetup(briefController, recoveryController)
                .setControllerAdvice(new com.pip.studio.common.exception.GlobalExceptionHandlerAdvice())
                .build();
        var adoptBody = objectMapper.writeValueAsBytes(form);
        mvc.perform(post("/content/brief/adoptLegacySource")
                        .requestAttr(CurrentUserContext.REQUEST_USER_ID_ATTRIBUTE, collaboratorUser.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adoptBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(com.pip.studio.common.code.Code.WORKSPACE_FORBIDDEN.getCode()));

        mvc.perform(get("/content/creation/recovery")
                        .requestAttr(CurrentUserContext.REQUEST_USER_ID_ATTRIBUTE, collaboratorUser.getId())
                        .param("workspaceId", owner.getWorkspaceId().toString())
                        .param("legacySourceRequestId", form.requestId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(com.pip.studio.common.code.Code.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data.legacySourceBriefId").value(adopted.brief().briefId().toString()))
                .andExpect(jsonPath("$.data.legacySourceJobId").value(adopted.sourceResolution().jobId().toString()));
    }

    @Test
    @Timeout(60)
    void realHttpBriefSaveCannotInjectReservedLegacySourceIdentity() throws Exception {
        var context = owner();
        var original = original(context);
        var adopted = adoptions.adopt(context, form(context, original, uuid()));
        var input = adopted.brief().preview().input();
        var forged = new CreativeBriefSaveForm(context.getWorkspaceId(), null, null,
                "legacy-source-adopt:" + uuid(), null, null, input);
        var mvc = MockMvcBuilders.standaloneSetup(briefController)
                .setControllerAdvice(new com.pip.studio.common.exception.GlobalExceptionHandlerAdvice())
                .build();

        mvc.perform(post("/content/brief/save")
                        .requestAttr(CurrentUserContext.REQUEST_USER_ID_ATTRIBUTE, context.getOperatorUserId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(forged)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(com.pip.studio.common.code.Code.CREATIVE_BRIEF_REQUEST_CONFLICT.getCode()));
        assertThat(briefCount(context, forged.creationRequestId())).isZero();
        assertThat(jobCount(context, forged.creationRequestId())).isZero();
    }

    @Test
    @Timeout(60)
    void changedOriginalBodyCannotBeSilentlyReadAsTheReviewedSource() {
        var context = owner();
        var original = original(context);
        var form = form(context, original, uuid());
        var body = bodyRows.selectById(original.bodyId());
        body.setMarkdownContent("正文已变化");
        bodyRows.updateById(body);
        assertThatThrownBy(() -> adoptions.adopt(context, form)).isInstanceOf(RuntimeException.class);
        assertThat(briefCount(context, form.requestId())).isZero();
        assertThat(jobCount(context, form.requestId())).isZero();
    }

    @Test
    @Timeout(60)
    void briefOnlyRecoveryReportsConflictWithoutCreatingOrRepostingSourceJob() {
        var context = owner();
        var original = original(context);
        var form = form(context, original, uuid());
        var adopted = adoptions.adopt(context, form);
        jobRows.deleteById(adopted.sourceResolution().jobId());

        assertThatThrownBy(() -> adoptions.recover(context, form.requestId()))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> adoptions.adopt(context, form))
                .isInstanceOf(RuntimeException.class);
        assertThat(briefCount(context, form.requestId())).isEqualTo(1);
        assertThat(jobCount(context, form.requestId())).isZero();
    }

    @Test
    @Timeout(60)
    void jobOnlyRecoveryReportsConflictAndAdoptDoesNotRebuildBriefFromCurrentBody() {
        var context = owner();
        var original = original(context);
        var form = form(context, original, uuid());
        var adopted = adoptions.adopt(context, form);
        briefRows.deleteById(adopted.brief().briefId());

        assertThatThrownBy(() -> adoptions.recover(context, form.requestId()))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> adoptions.adopt(context, form))
                .isInstanceOf(RuntimeException.class);
        assertThat(briefCount(context, form.requestId())).isZero();
        assertThat(jobCount(context, form.requestId())).isEqualTo(1);
    }

    private com.pip.studio.module.content.model.dto.CreativeLegacySourceAdoptionDTO adoptAfterBarrier(
            WorkspaceRequestContext context, CreativeLegacySourceAdoptForm form,
            CountDownLatch ready, CountDownLatch start) throws InterruptedException {
        ready.countDown();
        if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Concurrent start timed out");
        return adoptions.adopt(context, form);
    }

    private long briefCount(WorkspaceRequestContext context, String requestId) {
        return briefRows.selectCount(Wrappers.<TbCreativeBrief>lambdaQuery()
                .eq(TbCreativeBrief::getWorkspaceId, context.getWorkspaceId())
                .eq(TbCreativeBrief::getCreationRequestId, "legacy-source-adopt:" + requestId));
    }

    private long jobCount(WorkspaceRequestContext context, String requestId) {
        return jobRows.selectCount(Wrappers.<TbJob>lambdaQuery()
                .eq(TbJob::getWorkspaceId, context.getWorkspaceId())
                .like(TbJob::getJobKey, "legacy-source-read:" + requestId));
    }

    private Original original(WorkspaceRequestContext context) {
        var item = new TbContentItem();
        item.setWorkspaceId(context.getWorkspaceId());
        item.setCreateUserId(context.getOperatorUserId());
        item.setContentType(ContentService.CONTENT_TYPE_ARTICLE);
        item.setTitle("原稿");
        item.setStatus("draft");
        item.setSourceJson("{}");
        item.setMetaJson("{}");
        itemRows.insert(item);
        var body = new TbContentBody();
        body.setWorkspaceId(context.getWorkspaceId());
        body.setContentItemId(item.getId());
        body.setBodyType(ContentService.BODY_TYPE_PRIMARY);
        body.setContentFormat("markdown");
        body.setTitle("原稿");
        body.setMarkdownContent("只读历史正文");
        body.setVersionNo(1);
        body.setStatus("draft");
        body.setCreateUserId(context.getOperatorUserId());
        bodyRows.insert(body);
        var snapshot = migration.preview(context, item.getId(), body.getId());
        return new Original(item.getId(), body.getId(), snapshot.sourceHash());
    }

    private CreativeLegacySourceAdoptForm form(WorkspaceRequestContext context, Original original, String requestId) {
        return new CreativeLegacySourceAdoptForm(context.getWorkspaceId(), original.itemId(), original.bodyId(),
                original.hash(), CreationModeEnum.GENERAL, null, null, null, null,
                CreationContentTypeEnum.ARTICLE, null, null, requestId);
    }

    private WorkspaceRequestContext owner() {
        var user = registerUser("legacy_source_");
        return WorkspaceRequestContext.builder()
                .workspaceId(workspaces.findDefaultWorkspaceShell(user.getId()).id())
                .operatorUserId(user.getId()).requestSource("test").build();
    }

    private TbUser registerUser(String prefix) {
        String name = prefix + uuid().replace("-", "");
        var registration = new UserRegisterForm();
        registration.setName(name);
        registration.setPassword(cn.hutool.crypto.digest.DigestUtil.md5Hex(uuid()));
        users.register(registration);
        var user = userRows.selectOne(Wrappers.<TbUser>lambdaQuery().eq(TbUser::getName, name));
        assertThat(user).isNotNull();
        return user;
    }

    private static String uuid() { return UUID.randomUUID().toString(); }

    private record Original(Long itemId, Long bodyId, String hash) { }
}
