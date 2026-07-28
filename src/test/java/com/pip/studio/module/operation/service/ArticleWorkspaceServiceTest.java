package com.pip.studio.module.operation.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.content.model.vo.ArticleDraftQuotaVO;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ArticleWorkspaceServiceTest {

    @Mock
    private ContentService contentApplicationService;

    @Mock
    private JobService jobApplicationService;

    @Mock
    private UserService userService;

    @Mock
    private PlatformAccountService platformAccountService;

    @Mock
    private WorkspaceService workspaceApplicationService;

    @Mock
    private CommandService commandApplicationService;

    @Test
    void deleteAllDraftsRequiresApprovedCommandBeforeDeleting() {
        assertThatThrownBy(() -> service().deleteAllDrafts(9L, "tester", null))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());

        verifyNoInteractions(
                contentApplicationService,
                jobApplicationService,
                userService,
                platformAccountService,
                workspaceApplicationService,
                commandApplicationService
        );
    }

    @Test
    void draftQuotaStatusReturnsTypedQuotaFromArticleAndTaskCounts() {
        when(contentApplicationService.countOpenDrafts(9L)).thenReturn(3L);
        when(jobApplicationService.countUserActiveArticleGenerationJobs(9L)).thenReturn(2L);

        ArticleDraftQuotaVO quota = service().draftQuotaStatus(9L);

        assertThat(quota.getUnlimited()).isTrue();
        assertThat(quota.getOpenDrafts()).isEqualTo(3L);
        assertThat(quota.getPendingGenerations()).isEqualTo(2L);
        assertThat(quota.getUsed()).isEqualTo(5L);
        assertThat(quota.getLimit()).isNull();
        assertThat(quota.getRemaining()).isNull();
    }

    private ArticleWorkspaceService service() {
        return new ArticleWorkspaceService(
                contentApplicationService,
                jobApplicationService,
                userService,
                platformAccountService,
                workspaceApplicationService,
                commandApplicationService
        );
    }
}
