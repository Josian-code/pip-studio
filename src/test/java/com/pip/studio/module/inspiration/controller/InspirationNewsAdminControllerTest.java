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
import com.pip.studio.module.inspiration.service.admin.InspirationAdminChannelManagementService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminChannelConfigSchemaService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminChannelTaskService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminBatchGovernanceService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminPlatformManagementService;
import com.pip.studio.module.inspiration.service.query.InspirationNewsAdminQueryService;
import com.pip.studio.module.inspiration.service.query.InspirationAdminBatchResultQueryService;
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
    private InspirationNewsAdminQueryService queryService;

    @Mock
    private InspirationAdminPlatformManagementService platformManagementService;

    @Mock
    private InspirationAdminChannelManagementService channelManagementService;

    @Mock
    private InspirationAdminChannelTaskService channelTaskService;

    @Mock
    private InspirationAdminChannelConfigSchemaService channelConfigSchemaService;

    @Mock
    private InspirationAdminBatchGovernanceService batchGovernanceService;

    @Mock
    private InspirationAdminBatchResultQueryService batchResultQueryService;

    private InspirationNewsAdminController controller;

    @BeforeEach
    void setUp() {
        controller = new InspirationNewsAdminController(
                userService,
                new AdminAccessService(),
                queryService,
                platformManagementService,
                channelManagementService,
                channelTaskService,
                channelConfigSchemaService,
                batchGovernanceService,
                batchResultQueryService
        );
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
    void allowsAdminToQueryOverview() {
        HttpSession session = new MockHttpSession();
        CurrentUserIdentity admin = new CurrentUserIdentity(9L, "admin", "admin");
        InspirationAdminOverviewVO overview = InspirationAdminOverviewVO.builder()
                .platformCount(3L)
                .channelCount(8L)
                .asOfTime(java.time.LocalDateTime.of(2026, 8, 2, 12, 0))
                .build();
        when(userService.currentUserIdentity(session)).thenReturn(admin);
        when(queryService.overview("24h", "all")).thenReturn(overview);

        BaseResult<InspirationAdminOverviewVO> result = controller.overview(new InspirationAdminOverviewForm(), session);

        assertThat(result.getCode()).isEqualTo(Code.SUCCESS.getCode());
        assertThat(result.getData()).isSameAs(overview);
        verify(queryService).overview("24h", "all");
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
        when(channelTaskService.submit(form, 9L)).thenReturn(response);

        BaseResult<InspirationAdminChannelCollectJobVO> result = controller.submitChannelTask(form, session);

        assertThat(result.getCode()).isEqualTo(Code.SUCCESS.getCode());
        assertThat(result.getData()).isSameAs(response);
        verify(channelTaskService).submit(form, 9L);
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
        when(batchResultQueryService.list(form)).thenReturn(response);

        BaseResult<InspirationAdminBatchResultPageVO> result = controller.listBatchResults(form, session);

        assertThat(result.getCode()).isEqualTo(Code.SUCCESS.getCode());
        assertThat(result.getData()).isSameAs(response);
        verify(batchResultQueryService).list(form);
    }
}
