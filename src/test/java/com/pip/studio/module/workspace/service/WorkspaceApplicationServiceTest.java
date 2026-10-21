package com.pip.studio.module.workspace.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserReferenceService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.model.dto.WorkspaceMemberDetail;
import com.pip.studio.module.workspace.entity.TbWorkspace;
import com.pip.studio.module.workspace.mapper.TbWorkspaceMapper;
import com.pip.studio.module.workspace.entity.TbWorkspaceMember;
import com.pip.studio.module.workspace.mapper.TbWorkspaceMemberMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkspaceApplicationServiceTest {

    @Mock
    private TbWorkspaceMapper workspaceMapper;

    @Mock
    private TbWorkspaceMemberMapper memberMapper;

    @Mock
    private UserReferenceService userReferenceService;

    @Mock
    private AuditLogService auditLogApplicationService;

    @BeforeAll
    static void initMybatisPlusTableInfo() {
        initTableInfo(TbWorkspace.class);
        initTableInfo(TbWorkspaceMember.class);
    }

    @ParameterizedTest
    @CsvSource({"owner,owner-workspace", "' owner ',owner-workspace", "'',default-workspace", ",default-workspace"})
    void ensureDefaultWorkspaceCreatesWorkspaceAndOwnerMember(String accountName, String expectedName) {
        when(workspaceMapper.insert(any(TbWorkspace.class))).thenAnswer(invocation -> {
            TbWorkspace workspace = invocation.getArgument(0);
            workspace.setId(100L);
            return 1;
        });

        TbWorkspace workspace = service().ensureDefaultWorkspace(9L, accountName);

        ArgumentCaptor<TbWorkspace> workspaceCaptor = ArgumentCaptor.forClass(TbWorkspace.class);
        ArgumentCaptor<TbWorkspaceMember> memberCaptor = ArgumentCaptor.forClass(TbWorkspaceMember.class);
        verify(workspaceMapper).insert(workspaceCaptor.capture());
        verify(memberMapper).insert(memberCaptor.capture());
        TbWorkspace insertedWorkspace = workspaceCaptor.getValue();
        TbWorkspaceMember insertedMember = memberCaptor.getValue();

        assertThat(workspace).isSameAs(insertedWorkspace);
        assertThat(insertedWorkspace.getId()).isEqualTo(100L);
        assertThat(insertedWorkspace.getName()).isEqualTo(expectedName);
        assertThat(insertedWorkspace.getOwnerUserId()).isEqualTo(9L);
        assertThat(insertedWorkspace.getStatus()).isEqualTo(WorkspaceService.STATUS_ACTIVE);
        assertThat(insertedMember.getWorkspaceId()).isEqualTo(100L);
        assertThat(insertedMember.getUserId()).isEqualTo(9L);
        assertThat(insertedMember.getRole()).isEqualTo(WorkspaceService.ROLE_OWNER);
        assertThat(insertedMember.getStatus()).isEqualTo(WorkspaceService.STATUS_ACTIVE);
        assertThat(insertedMember.getCreateUserId()).isEqualTo(9L);
    }

    @Test
    void existingMembershipIsNotPromotedOrReactivatedDuringInitialization() {
        TbWorkspace workspace = activeWorkspace(100L);
        workspace.setName("已有工作室");
        when(workspaceMapper.findFirstActiveForMember(9L)).thenReturn(workspace);

        assertThat(service().ensureDefaultWorkspaceId(9L, "editor")).isEqualTo(100L);
        assertThat(workspace.getName()).isEqualTo("已有工作室");

        verify(memberMapper, never()).update(any(), any());
        verify(memberMapper, never()).insert(any(TbWorkspaceMember.class));
        verify(workspaceMapper, never()).insert(any(TbWorkspace.class));
        verify(workspaceMapper, never()).updateById(any(TbWorkspace.class));
    }

    @Test
    void contextRejectsOwnerMetadataWithoutActualMembership() {
        TbWorkspace workspace = activeWorkspace(100L);
        workspace.setOwnerUserId(9L);
        when(workspaceMapper.selectById(100L)).thenReturn(workspace);

        assertThatThrownBy(() -> service().requireWorkspaceMember(100L, 9L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());

        verify(memberMapper, never()).insert(any(TbWorkspaceMember.class));
    }

    @Test
    void inactiveWorkspaceRejectsEvenAnOwnerMember() {
        TbWorkspace workspace = activeWorkspace(100L);
        workspace.setStatus("disabled");
        when(workspaceMapper.selectById(100L)).thenReturn(workspace);
        when(memberMapper.selectOne(any())).thenReturn(member(1L, 100L, 9L, "owner"));

        assertThatThrownBy(() -> service().requireWorkspaceMember(100L, 9L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());
    }

    @Test
    void currentViewerRoleCannotPublishAndGlobalAdminDoesNotBypassMembership() {
        when(workspaceMapper.selectById(100L)).thenReturn(activeWorkspace(100L));
        when(memberMapper.selectOne(any())).thenReturn(member(1L, 100L, 9L, "viewer"));

        assertThatThrownBy(() -> service().requirePermission(100L, 9L, WorkspacePermissionEnum.PUBLISH_WRITE))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());
        assertThat(service().requirePermission(100L, 9L, WorkspacePermissionEnum.CONTENT_READ).role())
                .isEqualTo("viewer");
        verify(userReferenceService, never()).userRef(any());
    }

    @Test
    void addMemberRequiresManagerAndWritesAudit() {
        WorkspaceRequestContext context = context(WorkspaceService.ROLE_OWNER);
        TbWorkspaceMember operator = member(1L, context.getWorkspaceId(), context.getOperatorUserId(), WorkspaceService.ROLE_OWNER);
        UserRefDTO newUser = user(88L, "editor");

        when(memberMapper.selectOne(any())).thenReturn(operator).thenReturn(null);
        when(userReferenceService.userRef(newUser.userId())).thenReturn(newUser);
        when(memberMapper.insert(any(TbWorkspaceMember.class))).thenAnswer(invocation -> {
            TbWorkspaceMember member = invocation.getArgument(0);
            member.setId(2L);
            return 1;
        });

        WorkspaceMemberDetail detail = service().addMember(context, newUser.userId(), "editor");

        ArgumentCaptor<TbWorkspaceMember> memberCaptor = ArgumentCaptor.forClass(TbWorkspaceMember.class);
        ArgumentCaptor<JsonNode> auditSummaryCaptor = ArgumentCaptor.forClass(JsonNode.class);
        verify(memberMapper).insert(memberCaptor.capture());
        verify(auditLogApplicationService).recordWorkspaceAction(
                eq(context),
                eq("workspaceMember"),
                eq(2L),
                eq("workspace.member.add"),
                eq(null),
                eq(WorkspaceService.STATUS_ACTIVE),
                auditSummaryCaptor.capture()
        );
        TbWorkspaceMember inserted = memberCaptor.getValue();
        assertThat(detail.getMemberId()).isEqualTo(2L);
        assertThat(detail.getUserName()).isEqualTo("editor");
        assertThat(inserted.getWorkspaceId()).isEqualTo(context.getWorkspaceId());
        assertThat(inserted.getUserId()).isEqualTo(newUser.userId());
        assertThat(inserted.getRole()).isEqualTo("editor");
        assertThat(inserted.getStatus()).isEqualTo(WorkspaceService.STATUS_ACTIVE);
        assertThat(auditSummaryCaptor.getValue().path("memberUserId").asLong()).isEqualTo(newUser.userId());
        assertThat(auditSummaryCaptor.getValue().path("role").asText()).isEqualTo("editor");
    }

    @Test
    void addMemberRejectsNonManagerBeforeWritingMember() {
        WorkspaceRequestContext context = context("viewer");
        TbWorkspaceMember operator = member(1L, context.getWorkspaceId(), context.getOperatorUserId(), "viewer");
        when(memberMapper.selectOne(any())).thenReturn(operator);

        assertThatThrownBy(() -> service().addMember(context, 88L, "editor"))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.ACCESS_DENIED.getCode());

        verify(memberMapper, never()).insert(any(TbWorkspaceMember.class));
        verify(auditLogApplicationService, never()).recordWorkspaceAction(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void updateMemberRolePreventsLastOwnerDemotion() {
        TbWorkspaceMember owner = member(1L, 100L, 9L, WorkspaceService.ROLE_OWNER);
        when(memberMapper.selectOne(any())).thenReturn(owner);
        when(memberMapper.selectCount(any())).thenReturn(1L);

        assertThatThrownBy(() -> service().updateMemberRole(100L, 9L, "viewer", 9L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.STATUS_ERROR.getCode());

        verify(memberMapper, never()).update(any(), any());
    }

    @Test
    void removeMemberRequiresManagerAndWritesAudit() {
        WorkspaceRequestContext context = context(WorkspaceService.ROLE_ADMIN);
        TbWorkspaceMember operator = member(1L, context.getWorkspaceId(), context.getOperatorUserId(), WorkspaceService.ROLE_ADMIN);
        TbWorkspaceMember before = member(2L, context.getWorkspaceId(), 88L, "editor");
        TbWorkspaceMember after = member(2L, context.getWorkspaceId(), 88L, "editor");
        after.setStatus(WorkspaceService.STATUS_REMOVED);
        UserRefDTO removedUser = user(88L, "editor");

        when(memberMapper.selectOne(any())).thenReturn(operator, before, before);
        when(memberMapper.selectById(before.getId())).thenReturn(after);
        when(userReferenceService.userRef(removedUser.userId())).thenReturn(removedUser);

        WorkspaceMemberDetail detail = service().removeMember(context, removedUser.userId());

        verify(memberMapper).update(any(), any());
        verify(auditLogApplicationService).recordWorkspaceAction(
                eq(context),
                eq("workspaceMember"),
                eq(before.getId()),
                eq("workspace.member.remove"),
                eq(WorkspaceService.STATUS_ACTIVE),
                eq(WorkspaceService.STATUS_REMOVED),
                any(JsonNode.class)
        );
        assertThat(detail.getMemberId()).isEqualTo(before.getId());
        assertThat(detail.getStatus()).isEqualTo(WorkspaceService.STATUS_REMOVED);
    }

    private WorkspaceService service() {
        return new WorkspaceService(
                workspaceMapper,
                memberMapper,
                userReferenceService,
                auditLogApplicationService
        );
    }

    private static void initTableInfo(Class<?> entityType) {
        if (TableInfoHelper.getTableInfo(entityType) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), entityType);
        }
    }

    private WorkspaceRequestContext context(String role) {
        return WorkspaceRequestContext.builder()
                .workspaceId(100L)
                .operatorUserId(9L)
                .memberRole(role)
                .requestSource("web")
                .traceId("trace-workspace")
                .build();
    }

    private TbWorkspaceMember member(Long memberId, Long workspaceId, Long userId, String role) {
        TbWorkspaceMember member = new TbWorkspaceMember();
        member.setId(memberId);
        member.setWorkspaceId(workspaceId);
        member.setUserId(userId);
        member.setRole(role);
        member.setStatus(WorkspaceService.STATUS_ACTIVE);
        return member;
    }

    private UserRefDTO user(Long userId, String name) {
        return new UserRefDTO(userId, name, "", true);
    }

    private TbWorkspace activeWorkspace(Long id) {
        TbWorkspace workspace = new TbWorkspace();
        workspace.setId(id);
        workspace.setStatus(WorkspaceService.STATUS_ACTIVE);
        return workspace;
    }
}
