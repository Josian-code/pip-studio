package com.pip.studio.module.execution.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.ArgumentCaptor;

@ExtendWith(MockitoExtension.class)
class LegacyArticleGenerationJobReplayTest {
    @Mock TbJobMapper jobs;
    @Mock WorkspaceService workspaces;
    @Mock CommandService commands;

    @Test
    void firstSubmissionGetsStableJobKeyAfterCheckingHistory() {
        setupIdentity();
        var service = spy(service());
        TbJob created = job(31L, "{\"payload\":{\"title\":\"A\"}}");
        doReturn(created).when(service).createJob(any(), any());

        assertThat(service.createOrReplayLegacyArticleGenerationRef(
                context(), request("{\"payload\":{\"title\":\"A\"}}")).jobId()).isEqualTo(31L);
        verify(jobs).listLegacyCreationJobs(10L, 20L, 30L, 2);
        verify(jobs).lockHotspotChannelJob("legacy-article-generate:10:30");
        ArgumentCaptor<JobCreateForm> captured = ArgumentCaptor.forClass(JobCreateForm.class);
        verify(service).createJob(any(), captured.capture());
        assertThat(captured.getValue().getJobKey()).isEqualTo("legacy-article-generate:30");
    }

    @Test
    void replayOfSameFrozenInputReturnsOldJobWithoutCreatingAnother() {
        setupIdentity();
        TbJob old = job(31L, "{\"payload\":{\"title\":\"A\"}}");
        when(jobs.listLegacyCreationJobs(10L, 20L, 30L, 2)).thenReturn(List.of(old));
        when(jobs.selectById(31L)).thenReturn(old);
        var service = spy(service());

        assertThat(service.createOrReplayLegacyArticleGenerationRef(
                context(), request("{\"payload\":{\"title\":\"A\"}}")).jobId()).isEqualTo(31L);
        verify(service, never()).createJob(any(), any());
    }

    @Test
    void changedInputWithSameCommandCannotStartAnotherJob() {
        setupIdentity();
        when(jobs.listLegacyCreationJobs(10L, 20L, 30L, 2))
                .thenReturn(List.of(job(31L, "{\"payload\":{\"title\":\"A\"}}")));
        var service = spy(service());

        assertThatThrownBy(() -> service.createOrReplayLegacyArticleGenerationRef(
                context(), request("{\"payload\":{\"title\":\"B\"}}")))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
        verify(service, never()).createJob(any(), any());
    }

    @Test
    void ambiguousHistoryCannotStartOrChooseAJob() {
        setupIdentity();
        TbJob old = job(31L, "{\"payload\":{\"title\":\"A\"}}");
        var service = spy(service());
        when(jobs.listLegacyCreationJobs(10L, 20L, 30L, 2))
                .thenReturn(List.of(old, job(32L, old.getInputJson())));

        assertThatThrownBy(() -> service.createOrReplayLegacyArticleGenerationRef(context(), request(old.getInputJson())))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
        verify(service, never()).createJob(any(), any());
    }

    @Test
    void deletedHistoryRemainsEvidenceAndCannotBeRecreated() {
        setupIdentity();
        TbJob old = job(31L, "{\"payload\":{}}");
        old.setDeleted(1);
        when(jobs.listLegacyCreationJobs(10L, 20L, 30L, 2)).thenReturn(List.of(old));

        assertThatThrownBy(() -> service().createOrReplayLegacyArticleGenerationRef(context(), request(old.getInputJson())))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
    }

    @Test
    void revokedWritePermissionCannotReplayAnOldJob() {
        when(workspaces.isActiveMember(10L, 20L)).thenReturn(true);
        org.mockito.Mockito.doThrow(new BusinessException(Code.ACCESS_DENIED))
                .when(workspaces).requirePermission(10L, 20L, WorkspacePermissionEnum.CONTENT_WRITE);

        assertThatThrownBy(() -> service().createOrReplayLegacyArticleGenerationRef(context(), request("{\"payload\":{}}")))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.ACCESS_DENIED.getCode());
        verify(jobs, never()).listLegacyCreationJobs(10L, 20L, 30L, 2);
    }

    private void setupIdentity() {
        when(workspaces.isActiveMember(10L, 20L)).thenReturn(true);
        when(commands.requireCommandRef(10L, 30L)).thenReturn(new CommandRefDTO(
                30L, 10L, 20L, 40L, "content.generate_article", "web", "",
                "approved", false, "normal", null, "{}", null, "{}", null, null, null, null,
                "trace", null, null, "{}"));
    }

    private JobService service() {
        return new JobService(jobs, null, null, workspaces, commands, null, null, null, null);
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder().workspaceId(10L).operatorUserId(20L).build();
    }

    private JobCreateForm request(String input) {
        JobCreateForm form = new JobCreateForm();
        form.setWorkspaceId(10L);
        form.setCommandId(30L);
        form.setAccountId(40L);
        form.setJobType("article_generate");
        form.setInputJson(input);
        return form;
    }

    private TbJob job(Long id, String input) {
        TbJob job = new TbJob();
        job.setId(id);
        job.setWorkspaceId(10L);
        job.setUserId(20L);
        job.setCommandId(30L);
        job.setAccountId(40L);
        job.setType("article_generate");
        job.setInputJson(input);
        job.setDeleted(0);
        return job;
    }
}
