package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.inspiration.model.vo.HotspotExpansionItemVO;
import com.pip.studio.module.inspiration.model.vo.HotspotExpansionVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotExpansionService;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 热点 AI 发散 Job handler 测试。
 */
@ExtendWith(MockitoExtension.class)
class HotspotExpansionJobServiceTest {

    @Mock
    private UserService userService;

    @Mock
    private HotspotExpansionService hotspotExpansionService;

    @Mock
    private JobCenterService jobCenterService;

    @Mock
    private JobService jobService;

    @Test
    void handleQueuedJobRunsSessionGenerationAndFinishesCompletedJob() {
        TbJob task = task();
        UserRefDTO user = new UserRefDTO(77L, "creator", "user");
        when(jobCenterService.claimQueuedJobById(
                eq(801L),
                eq(List.of("hotspot_expansion_generate")),
                eq("hotspot-expansion-worker"),
                contains("热点拓展"),
                eq(300),
                eq(true)
        )).thenReturn(task);
        when(userService.requireUserRef(77L)).thenReturn(user);
        when(hotspotExpansionService.executeGeneration(any(WorkspaceRequestContext.class), eq(801L), eq("session-001"))).thenReturn(HotspotExpansionVO.builder()
                .sessionId("session-001")
                .generationStatus("completed")
                .items(List.of(HotspotExpansionItemVO.builder()
                        .sessionItemId(1L)
                        .topicTitle("小红书视角看 AI Agent 热点")
                        .build()))
                .build());

        boolean handled = service().handleQueuedJob(801L);

        assertThat(handled).isTrue();
        ArgumentCaptor<WorkspaceRequestContext> contextCaptor = ArgumentCaptor.forClass(WorkspaceRequestContext.class);
        verify(hotspotExpansionService).executeGeneration(contextCaptor.capture(), eq(801L), eq("session-001"));
        assertThat(contextCaptor.getValue().getWorkspaceId()).isEqualTo(100L);
        assertThat(contextCaptor.getValue().getOperatorUserId()).isEqualTo(77L);
        assertThat(contextCaptor.getValue().getRequestSource()).isEqualTo("job");
        ArgumentCaptor<JsonNode> outputCaptor = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobService).finishJobRef(eq(801L), eq("completed"), outputCaptor.capture(), eq("热点拓展选题生成完成"));
        assertThat(outputCaptor.getValue().path("sessionId").asText()).isEqualTo("session-001");
        assertThat(outputCaptor.getValue().has("expansionId")).isFalse();
        assertThat(outputCaptor.getValue().path("expansionItemCount").asInt()).isEqualTo(1);
        assertThat(outputCaptor.getValue().path("stage").asText()).isEqualTo("completed");
        verify(hotspotExpansionService).releaseGenerationSlot(100L);
    }

    @Test
    void executeClaimedJobUsesSafeFailureWithoutOverwritingSession() {
        TbJob task = task();
        UserRefDTO user = new UserRefDTO(77L, "creator", "user");
        when(userService.requireUserRef(77L)).thenReturn(user);
        when(hotspotExpansionService.executeGeneration(any(WorkspaceRequestContext.class), eq(801L), eq("session-001")))
                .thenThrow(new IllegalStateException("model unavailable"));

        service().executeClaimedJob(task);

        ArgumentCaptor<JsonNode> outputCaptor = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobService).finishJobRef(eq(801L), eq("failed"), outputCaptor.capture(), contains("热点拓展选题生成失败"));
        assertThat(outputCaptor.getValue().path("sessionId").asText()).isEqualTo("session-001");
        assertThat(outputCaptor.getValue().path("error").asText()).isEqualTo(Code.TEXT_MODEL_NO_CONTENT.getMessage());
        assertThat(outputCaptor.getValue().path("errorCode").asText()).isEqualTo(Code.TEXT_MODEL_NO_CONTENT.name());
        assertThat(outputCaptor.getValue().path("stage").asText()).isEqualTo("failed");
        verify(hotspotExpansionService).releaseGenerationSlot(100L);
        verify(hotspotExpansionService, never()).markGenerationFailed(any(), any(), any(), any(), any());
    }

    private HotspotExpansionJobService service() {
        return new HotspotExpansionJobService(userService, hotspotExpansionService, jobCenterService, jobService);
    }

    private TbJob task() {
        TbJob task = new TbJob();
        task.setId(801L);
        task.setWorkspaceId(100L);
        task.setUserId(77L);
        task.setType("hotspot_expansion_generate");
        task.setInputJson("""
                {"user_id":77,"workspace_id":100,"session_id":"session-001"}
                """);
        return task;
    }
}
