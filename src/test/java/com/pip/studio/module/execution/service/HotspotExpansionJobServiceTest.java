package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.inspiration.model.vo.HotspotExpansionItemVO;
import com.pip.studio.module.inspiration.model.vo.HotspotExpansionVO;
import com.pip.studio.module.inspiration.service.expansion.HotspotExpansionService;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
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
        when(userService.userRef(77L)).thenReturn(user);
        when(hotspotExpansionService.executeGeneration(user, 100L, "session-001")).thenReturn(HotspotExpansionVO.builder()
                .sessionId("session-001")
                .generationStatus("completed")
                .items(List.of(HotspotExpansionItemVO.builder()
                        .sessionItemId(1L)
                        .topicTitle("小红书视角看 AI Agent 热点")
                        .build()))
                .build());

        boolean handled = service().handleQueuedJob(801L);

        assertThat(handled).isTrue();
        verify(hotspotExpansionService).executeGeneration(user, 100L, "session-001");
        ArgumentCaptor<JsonNode> outputCaptor = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobService).finishJobRef(eq(801L), eq("completed"), outputCaptor.capture(), eq("热点拓展选题生成完成"));
        assertThat(outputCaptor.getValue().path("sessionId").asText()).isEqualTo("session-001");
        assertThat(outputCaptor.getValue().has("expansionId")).isFalse();
        assertThat(outputCaptor.getValue().path("expansionItemCount").asInt()).isEqualTo(1);
        assertThat(outputCaptor.getValue().path("stage").asText()).isEqualTo("completed");
        verify(hotspotExpansionService).releaseGenerationSlot(100L);
    }

    @Test
    void executeClaimedJobStillFinishesFailedWhenSessionFailureMarkingFails() {
        TbJob task = task();
        UserRefDTO user = new UserRefDTO(77L, "creator", "user");
        when(userService.userRef(77L)).thenReturn(user);
        when(hotspotExpansionService.executeGeneration(user, 100L, "session-001"))
                .thenThrow(new IllegalStateException("model unavailable"));
        doThrow(new IllegalStateException("session expired")).when(hotspotExpansionService)
                .markGenerationFailed(100L, 77L, "session-001", "20002", "model unavailable");

        service().executeClaimedJob(task);

        ArgumentCaptor<JsonNode> outputCaptor = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobService).finishJobRef(eq(801L), eq("failed"), outputCaptor.capture(), contains("热点拓展选题生成失败"));
        assertThat(outputCaptor.getValue().path("sessionId").asText()).isEqualTo("session-001");
        assertThat(outputCaptor.getValue().path("error").asText()).isEqualTo("model unavailable");
        assertThat(outputCaptor.getValue().path("stage").asText()).isEqualTo("failed");
        verify(hotspotExpansionService).releaseGenerationSlot(100L);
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
