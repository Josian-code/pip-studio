package com.pip.studio.module.inspiration.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.module.admin.service.AdminAccessService;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminOverviewVO;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminOverviewForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelCollectJobForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminBatchResultListForm;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminBatchResultPageVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChannelCollectJobVO;
import com.pip.studio.module.inspiration.service.application.InspirationAdminCommandFacade;
import com.pip.studio.module.inspiration.service.application.InspirationAdminJobFacade;
import com.pip.studio.module.inspiration.service.application.InspirationAdminQueryFacade;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationNewsAdminControllerTest {

    @Mock
    private UserService userService;

    @Mock
    private InspirationAdminQueryFacade queryFacade;

    @Mock
    private InspirationAdminCommandFacade commandFacade;

    @Mock
    private InspirationAdminJobFacade jobFacade;

    @Mock
    private com.pip.studio.module.inspiration.service.admin.InspirationAdminIndustryService industryService;

    private InspirationNewsAdminController controller;

    @BeforeEach
    void setUp() {
        controller = new InspirationNewsAdminController(
                userService,
                new AdminAccessService(),
                queryFacade,
                commandFacade,
                jobFacade,
                industryService
        );
    }

    @Test
    void industryManagementIsAdminOnlyAndUsesTheAuthenticatedOperator() {
        HttpSession session = new MockHttpSession();
        var form = new com.pip.studio.module.inspiration.model.form.admin.InspirationAdminIndustrySaveForm();
        when(userService.currentUserIdentity(session)).thenReturn(new CurrentUserIdentity(7L, "member", "user"));
        assertThatThrownBy(() -> controller.saveIndustry(form, session)).hasMessage(Code.INSP_ADMIN_FORBIDDEN.getMessage());
        org.mockito.Mockito.verifyNoInteractions(industryService);
        when(userService.currentUserIdentity(session)).thenReturn(new CurrentUserIdentity(9L, "admin", "admin"));
        controller.saveIndustry(form, session);
        org.mockito.Mockito.verify(industryService).save(form, 9L);
    }

    @Test
    void currentPolicySaveIsAdminOnlyAndUsesAuthenticatedOperator() {
        var form = new com.pip.studio.module.inspiration.model.form.admin.InspirationAdminConfigSaveForm();
        form.setConfigType("heat");
        form.setExpectedProfileId(0L);
        form.setValues(com.pip.studio.module.inspiration.service.ops.InspirationConfigPolicy.effective("heat", null));
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            assertThat(factory.getValidator().validate(form)).isEmpty();
        }
        HttpSession session = new MockHttpSession();
        when(userService.currentUserIdentity(session)).thenReturn(new CurrentUserIdentity(7L, "member", "user"));
        assertThatThrownBy(() -> controller.saveProfile(form, session))
                .hasMessage(Code.INSP_ADMIN_FORBIDDEN.getMessage());
        org.mockito.Mockito.verifyNoInteractions(commandFacade);
        when(userService.currentUserIdentity(session)).thenReturn(new CurrentUserIdentity(9L, "admin", "admin"));
        controller.saveProfile(form, session);
        verify(commandFacade).saveConfig(form, 9L);
    }

    @Test
    void rejectsNonAdminBeforeQueryingAnyBackendData() {
        HttpSession session = new MockHttpSession();
        when(userService.currentUserIdentity(session))
                .thenReturn(new CurrentUserIdentity(7L, "operator", "user"));

        assertThatThrownBy(() -> controller.overview(new InspirationAdminOverviewForm(), session))
                .hasMessage(Code.INSP_ADMIN_FORBIDDEN.getMessage());
    }

    @Test
    void templateInstanceQueryIsAdminOnlyAndPassesPaginationUnchanged() {
        var form = new com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelItemListForm();
        form.setChannelId(10L);
        form.setLimit(20);
        form.setOffset(40);
        HttpSession session = new MockHttpSession();
        when(userService.currentUserIdentity(session)).thenReturn(new CurrentUserIdentity(7L, "member", "user"));
        assertThatThrownBy(() -> controller.channelInstances(form, session))
                .hasMessage(Code.INSP_ADMIN_FORBIDDEN.getMessage());
        org.mockito.Mockito.verifyNoInteractions(queryFacade);
        when(userService.currentUserIdentity(session)).thenReturn(new CurrentUserIdentity(9L, "admin", "admin"));
        controller.channelInstances(form, session);
        verify(queryFacade).listChannelInstances(10L, 20, 40);
    }

    @Test
    void repairHistoryIsAdminOnlyAndKeepsChannelScope() {
        var list = new com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelRepairListForm();
        list.setChannelId(10L);
        var detail = new com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelRepairDetailForm();
        detail.setChannelId(10L);
        detail.setRepairId(20L);
        HttpSession session = new MockHttpSession();
        when(userService.currentUserIdentity(session)).thenReturn(new CurrentUserIdentity(7L, "member", "user"));
        assertThatThrownBy(() -> controller.channelRepairs(list, session)).hasMessage(Code.INSP_ADMIN_FORBIDDEN.getMessage());
        assertThatThrownBy(() -> controller.channelRepairDetail(detail, session)).hasMessage(Code.INSP_ADMIN_FORBIDDEN.getMessage());
        org.mockito.Mockito.verifyNoInteractions(queryFacade);
        when(userService.currentUserIdentity(session)).thenReturn(new CurrentUserIdentity(9L, "admin", "admin"));
        controller.channelRepairs(list, session);
        controller.channelRepairDetail(detail, session);
        verify(queryFacade).listChannelRepairs(list);
        verify(queryFacade).getChannelRepair(10L, 20L);
    }

    @Test
    void runQueryCarriesExactJobIdAlongsideChannelId() {
        var form = new com.pip.studio.module.inspiration.model.form.admin.InspirationAdminRunListForm();
        form.setChannelId(10L);
        form.setJobId(99L);
        HttpSession session = new MockHttpSession();
        when(userService.currentUserIdentity(session)).thenReturn(new CurrentUserIdentity(9L, "admin", "admin"));
        controller.listRuns(form, session);
        verify(queryFacade).listRuns("", 10L, 99L, "", "", null, null, 30, 0);
    }

    @Test
    void allowsAdminToQueryOverview() {
        HttpSession session = new MockHttpSession();
        CurrentUserIdentity admin = new CurrentUserIdentity(9L, "admin", "admin");
        InspirationAdminOverviewVO overview = InspirationAdminOverviewVO.builder()
                .platformCount(3L)
                .channelCount(8L)
                .asOfTime(java.time.LocalDateTime.of(2026, 8, 2, 12, 0))
                .build();
        when(userService.currentUserIdentity(session)).thenReturn(admin);
        when(queryFacade.overview("24h", "all")).thenReturn(overview);

        BaseResult<InspirationAdminOverviewVO> result = controller.overview(new InspirationAdminOverviewForm(), session);

        assertThat(result.getCode()).isEqualTo(Code.SUCCESS.getCode());
        assertThat(result.getData()).isSameAs(overview);
        verify(queryFacade).overview("24h", "all");
    }

    @Test
    void allowsAdminToSubmitExplicitChannelTask() {
        HttpSession session = new MockHttpSession();
        CurrentUserIdentity admin = new CurrentUserIdentity(9L, "admin", "admin");
        InspirationAdminChannelCollectJobForm form = new InspirationAdminChannelCollectJobForm();
        form.setChannelId(71L);
        form.setAction("validate");
        form.setIdempotencyKey("test-validation-1");
        InspirationAdminChannelCollectJobVO response = InspirationAdminChannelCollectJobVO.builder()
                .channelId(71L)
                .channelKey("demo-channel")
                .action("validate")
                .accepted(true)
                .jobId(201L)
                .jobStatus("queued")
                .build();
        when(userService.currentUserIdentity(session)).thenReturn(admin);
        when(jobFacade.submitChannelTask(form, 9L)).thenReturn(response);

        BaseResult<InspirationAdminChannelCollectJobVO> result = controller.submitChannelTask(form, session);

        assertThat(result.getCode()).isEqualTo(Code.SUCCESS.getCode());
        assertThat(result.getData()).isSameAs(response);
        verify(jobFacade).submitChannelTask(form, 9L);
    }

    @Test
    void allowsAdminToReadBatchResults() {
        HttpSession session = new MockHttpSession();
        CurrentUserIdentity admin = new CurrentUserIdentity(9L, "admin", "admin");
        InspirationAdminBatchResultListForm form = new InspirationAdminBatchResultListForm();
        form.setJobId(301L);
        InspirationAdminBatchResultPageVO response = InspirationAdminBatchResultPageVO.builder()
                .jobId(301L)
                .jobStatus("completed")
                .artifactStatus("ready")
                .records(java.util.List.of())
                .totalCount(0L)
                .build();
        when(userService.currentUserIdentity(session)).thenReturn(admin);
        when(queryFacade.listBatchResults(form)).thenReturn(response);

        BaseResult<InspirationAdminBatchResultPageVO> result = controller.listBatchResults(form, session);

        assertThat(result.getCode()).isEqualTo(Code.SUCCESS.getCode());
        assertThat(result.getData()).isSameAs(response);
        verify(queryFacade).listBatchResults(form);
    }
}
