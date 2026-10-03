package com.pip.studio.module.execution.service;

import com.pip.studio.common.enums.ContentJobTypeEnum;
import com.pip.studio.module.content.service.CreativeSourceSnapshotService;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.TaskScheduler;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 来源 Worker 只领取 SOURCE_RESOLVE，并把数据库租约身份交给来源 Owner。 */
@ExtendWith(MockitoExtension.class)
class CreativeSourceJobServiceDispatchTest {
    @Mock private JobCenterService jobCenter;
    @Mock private CreativeSourceSnapshotService sourceSnapshots;
    @Mock private TaskScheduler heartbeatScheduler;

    @Test
    void supportsOnlySourceResolutionAndPassesClaimedLeaseToOwner() {
        var task = new TbJob();
        task.setId(91L);
        task.setWorkspaceId(11L);
        task.setUserId(7L);
        task.setType(ContentJobTypeEnum.SOURCE_RESOLVE.getValue());
        task.setWorkerId("creative-source:worker");
        task.setExecutionToken("execution-token");
        task.setTraceId("trace-91");
        task.setTimeoutSeconds(120);
        when(jobCenter.claimQueuedJobById(eq(91L), eq(List.of(ContentJobTypeEnum.SOURCE_RESOLVE.getValue())),
                anyString(), anyString(), anyInt(), eq(true))).thenReturn(task);

        var service = new CreativeSourceJobService(jobCenter, sourceSnapshots, heartbeatScheduler);

        assertThat(service.supportedTaskTypes()).containsExactly(ContentJobTypeEnum.SOURCE_RESOLVE.getValue());
        assertThat(service.handleQueuedJob(91L)).isTrue();

        var lease = ArgumentCaptor.forClass(JobExecutionLeaseDTO.class);
        verify(sourceSnapshots).execute(lease.capture());
        assertThat(lease.getValue()).isEqualTo(new JobExecutionLeaseDTO(
                91L, 11L, null, 7L, null, ContentJobTypeEnum.SOURCE_RESOLVE.getValue(),
                "creative-source:worker", "execution-token", "trace-91"));
    }

    @Test
    void doesNotInvokeOwnerWhenQueueClaimWasNotObtained() {
        when(jobCenter.claimQueuedJobById(eq(91L), eq(List.of(ContentJobTypeEnum.SOURCE_RESOLVE.getValue())),
                anyString(), anyString(), anyInt(), eq(true))).thenReturn(null);

        var service = new CreativeSourceJobService(jobCenter, sourceSnapshots, heartbeatScheduler);

        assertThat(service.handleQueuedJob(91L)).isFalse();
        verify(sourceSnapshots, never()).execute(any(JobExecutionLeaseDTO.class));
    }
}
