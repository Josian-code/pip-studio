package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.inspiration.model.dto.InspirationOpmlPreviewEntry;
import com.pip.studio.module.inspiration.model.dto.InspirationOpmlPreviewSnapshot;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChannelVO;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminSourceService;
import com.pip.studio.module.inspiration.service.application.InspirationAdminCommandFacade;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class InspirationAdminOpmlImportJobServiceTest {
    private final JobCenterService center = mock(JobCenterService.class);
    private final JobService jobs = mock(JobService.class);
    private final InspirationAdminSourceService source = mock(InspirationAdminSourceService.class);
    private final InspirationAdminCommandFacade commands = mock(InspirationAdminCommandFacade.class);
    private final InspirationAdminOpmlImportJobService service =
            new InspirationAdminOpmlImportJobService(center, jobs, source, commands, new ObjectMapper());

    @Test
    void canceledImportPreservesCompletedRowsAndDoesNotStartAnotherSource() {
        TbJob job = job();
        when(center.claimQueuedJobById(any(), any(), any(), any(), anyInt(), anyBoolean())).thenReturn(job);
        when(source.requireImport("admin-token", 9L)).thenReturn(new InspirationOpmlPreviewSnapshot(
                BasicConstant.SYSTEM_WORKSPACE_ID, 9L, "admin-token", List.of(entry("a"), entry("b"))));
        when(jobs.isCancellationRequested(job)).thenReturn(false, true);
        when(commands.createChannel(any(), eq(9L))).thenReturn(InspirationAdminChannelVO.builder().channelId(101L).build());

        assertThat(service.handleQueuedJob(500L)).isTrue();

        verify(commands, times(1)).createChannel(any(), eq(9L));
        ArgumentCaptor<JsonNode> output = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobs).finishJobRef(eq(500L), eq("canceled"), output.capture(), anyString());
        assertThat(output.getValue().path("succeeded").asInt()).isEqualTo(1);
        assertThat(output.getValue().path("unprocessed").asInt()).isEqualTo(1);
        assertThat(output.getValue().path("results").get(0).path("channelId").asLong()).isEqualTo(101L);
    }

    @Test
    void importsPerRowPlatformOverridesWithoutChangingOtherDefaults() {
        TbJob job = job();
        job.setInputJson("""
                {"previewToken":"admin-token","selectedKeys":["a","b"],
                 "defaults":{"platformId":1},"platformOverrides":{"b":2}}
                """);
        when(center.claimQueuedJobById(any(), any(), any(), any(), anyInt(), anyBoolean())).thenReturn(job);
        when(source.requireImport("admin-token", 9L)).thenReturn(new InspirationOpmlPreviewSnapshot(
                BasicConstant.SYSTEM_WORKSPACE_ID, 9L, "admin-token", List.of(entry("a"), entry("b"))));
        when(commands.createChannel(any(), eq(9L))).thenReturn(InspirationAdminChannelVO.builder().channelId(101L).build());
        service.handleQueuedJob(500L);
        var forms = ArgumentCaptor.forClass(com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelCreateForm.class);
        verify(commands, times(2)).createChannel(forms.capture(), eq(9L));
        assertThat(forms.getAllValues()).extracting("platformId").containsExactly(1L, 2L);
        var output = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobs).finishJobRef(eq(500L), eq("completed"), output.capture(), anyString());
        assertThat(output.getValue().path("results").get(1).path("platformId").asLong()).isEqualTo(2L);
    }

    @Test
    void nonSystemJobCannotCreateSystemChannels() {
        TbJob job = job();
        job.setWorkspaceId(88L);
        when(center.claimQueuedJobById(any(), any(), any(), any(), anyInt(), anyBoolean())).thenReturn(job);
        service.handleQueuedJob(500L);
        verifyNoInteractions(commands, source);
        verify(jobs).finishJobRef(eq(500L), eq("failed"), any(), anyString());
    }

    private TbJob job() {
        TbJob job = new TbJob();
        job.setId(500L);
        job.setWorkspaceId(BasicConstant.SYSTEM_WORKSPACE_ID);
        job.setUserId(9L);
        job.setInputJson("{\"previewToken\":\"admin-token\",\"selectedKeys\":[\"a\",\"b\"],\"defaults\":{\"platformId\":1}}");
        return job;
    }

    private InspirationOpmlPreviewEntry entry(String key) {
        return new InspirationOpmlPreviewEntry(key, "Folder", key, "https://example.com/" + key, "", "ready", null);
    }
}
