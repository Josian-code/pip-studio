package com.pip.studio.module.execution.service;

import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbCommandRequestMapper;
import com.pip.studio.module.execution.mapper.TbJobArtifactMapper;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.dto.JobArtifactBatchResultQuery;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class JobArtifactQueryServiceTest {
    @ParameterizedTest
    @CsvSource({"none,1", "channelId,2", "channelKey,2", "status,2", "reason,2"})
    void onlyUnfilteredRequestsReuseTotalCount(String filter, int countQueries) {
        var jobs = mock(TbJobMapper.class);
        var commands = mock(TbCommandRequestMapper.class);
        var artifacts = mock(TbJobArtifactMapper.class);
        var job = new TbJob(); job.setId(42L); job.setWorkspaceId(1L);
        when(jobs.selectById(42L)).thenReturn(job);
        when(artifacts.selectCount(any())).thenReturn(5L, 2L);
        when(artifacts.selectList(any())).thenReturn(List.of());
        var request = JobArtifactBatchResultQuery.builder().workspaceId(1L).jobId(42L)
                .summaryArtifactType("summary").itemArtifactType("item").limit(30)
                .channelId(filter.equals("channelId") ? 7L : null)
                .channelKey(filter.equals("channelKey") ? " channel " : " ")
                .status(filter.equals("status") ? " succeeded " : null)
                .reasonCode(filter.equals("reason") ? "failure" : null).build();
        var result = new JobArtifactQueryService(jobs, commands, artifacts).queryBatchResult(request);
        assertThat(result.getItemArtifactCount()).isEqualTo(5);
        assertThat(result.getFilteredTotal()).isEqualTo(countQueries == 1 ? 5 : 2);
        verify(artifacts, times(countQueries)).selectCount(any());
    }
}
