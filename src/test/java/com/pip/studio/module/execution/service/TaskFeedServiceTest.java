package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.admin.service.SystemSettingService;
import com.pip.studio.module.execution.mapper.TaskFeedMapper;
import com.pip.studio.module.execution.model.dto.TaskFeedRowDTO;
import com.pip.studio.module.execution.model.vo.JobTaskEventVO;
import com.pip.studio.module.execution.model.vo.JobTaskVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TaskFeedServiceTest {

    private final WorkspaceRequestContext reader = WorkspaceRequestContext.builder()
            .workspaceId(42L).operatorUserId(51L).permissions(List.of("execution.read", "content.read")).build();
    private final WorkspaceRequestContext writer = reader.toBuilder()
            .permissions(List.of("execution.read", "content.read", "content.write", "publish.read", "publish.write")).build();
    private final TaskFeedMapper mapper = mock(TaskFeedMapper.class);
    private final WorkspaceContextService contexts = mock(WorkspaceContextService.class);
    private final SystemSettingService settings = mock(SystemSettingService.class);
    private final TaskFeedService service = new TaskFeedService(mapper, contexts, settings);

    private TaskFeedRowDTO row(String type, String status, String result, String bucket) {
        var row = new TaskFeedRowDTO();
        row.setType(type);
        row.setGroupKey("command:11");
        row.setJobId(9007199254740993L);
        row.setCommandId(11L);
        row.setCreatedAt(LocalDateTime.of(2026,12,20,12,30));
        row.setChangedAt(row.getCreatedAt());
        row.setStatus(status);
        row.setBucket(bucket);
        row.setResultStatus(result);
        row.setInFlight("active".equals(bucket));
        row.setResultVersion("stable");
        return row;
    }

    @Test
    void checksWorkspaceMembershipAndTypePermissionsBeforeReading() {
        when(contexts.resolveExecution(42L,51L,"web",null,WorkspacePermissionEnum.EXECUTION_READ)).thenReturn(reader);
        when(contexts.resolveExecution(43L,51L,"web",null,WorkspacePermissionEnum.EXECUTION_READ))
                .thenThrow(new BusinessException(com.pip.studio.common.code.Code.WORKSPACE_FORBIDDEN));
        assertFalse(TaskAccess.visibleTypes(reader,null).contains("publish.plan.target.deliver"));
        assertTrue(TaskAccess.visibleTypes(writer,"publish").contains("publish.plan.target.deliver"));
        assertTrue(TaskAccess.visibleTypes(writer,"image").contains("content.image.edit"));
        assertTrue(TaskAccess.visibleTypes(reader,"account").isEmpty());
        assertThrows(BusinessException.class, () -> service.overview(43L,51L,null));
        assertThrows(BusinessException.class, () -> service.overview(42L,51L,"bad timestamp"));
        assertThrows(BusinessException.class, () -> service.page(42L,51L,null,null,null,null,51));
        assertThrows(BusinessException.class, () -> service.page(42L,51L,"running",null,null,1L,20));
        assertThrows(BusinessException.class, () -> service.page(42L,51L,null,null,"x".repeat(101),1L,20));
        verifyNoInteractions(mapper,settings);
    }

    @Test
    void progressUsesOnlyRealStepsAndAllowedActions() {
        var image = row("content.image.generate", "running", "running", "active");
        image.setImageTotal(6);
        image.setImagePositions("1,2,4");
        var task = TaskFeedService.present(reader,List.of(image));
        assertEquals("已生成 3/6 张", task.stageLabel());
        assertEquals(List.of(1,2,4),task.progress().positions());
        assertEquals("9007199254740993", task.jobId());
        assertEquals(List.of("creation"),task.actions());
        assertTrue(task.title().endsWith("12-20 12:30"));
        assertTrue(TaskFeedService.present(writer,List.of(image)).actions().contains("cancel"));
        image.setCancelRequested(true);
        var canceled = TaskFeedService.present(writer,List.of(image));
        assertEquals("已请求取消",canceled.stageLabel());
        assertFalse(canceled.actions().contains("cancel"));
        image.setResultStatus("billing");
        image.setBucket("attention");
        assertEquals("费用待核对",TaskFeedService.present(writer,List.of(image)).stageLabel());
        assertFalse(TaskFeedService.present(writer,List.of(image)).actions().contains("dismiss"));
        var article = row("content.article.generate","running","running","active");
        assertEquals("正在生成图文",TaskFeedService.present(writer,List.of(article)).stageLabel());
        assertNull(TaskFeedService.present(writer,List.of(article)).progress());
    }

    @Test
    void deliveryNeverGrantsGenericRetryOrTreatsDraftAsPublic() {
        var target = row("publish.plan.target.deliver","completed","draftSaved","ended");
        target.setPlatformKey("wechat_mp");
        target.setPlanId(4L);
        target.setTargetId(7L);
        target.setAccountId(30L);
        assertEquals("已存入微信草稿箱",TaskFeedService.present(writer,List.of(target)).stageLabel());
        target.setPlatformKey("other");
        assertEquals("已存入平台草稿箱",TaskFeedService.present(writer,List.of(target)).stageLabel());
        target.setBucket("attention");
        for (String result : List.of("unknown","needsAttention","handoffReady")) {
            target.setResultStatus(result);
            var task = TaskFeedService.present(writer,List.of(target));
            assertEquals(List.of("plan"), task.actions());
            assertFalse(task.targets().getFirst().canPrepareAgain());
        }
        target.setResultStatus("failed");
        assertFalse(TaskFeedService.present(writer,List.of(target)).targets().getFirst().canPrepareAgain());
        target.setReleased(true);
        var failed = TaskFeedService.present(writer,List.of(target));
        assertTrue(failed.targets().getFirst().canPrepareAgain());
        assertEquals(List.of("plan","dismiss"),failed.actions());
        var readOnly = reader.toBuilder().permissions(List.of("execution.read","publish.read")).build();
        assertFalse(TaskFeedService.present(readOnly,List.of(target)).targets().getFirst().canPrepareAgain());
        target.setInFlight(true);
        assertFalse(TaskFeedService.present(writer,List.of(target)).actions().contains("dismiss"));
    }

    @Test
    void detailAndEventIdsSurviveBrowserNumberPrecision() {
        var json = new ObjectMapper();
        var task = JobTaskVO.builder().id(9007199254740993L).workspaceId(42L).build();
        assertEquals("9007199254740993", json.valueToTree(task).path("id").textValue());
        var event = JobTaskEventVO.builder().eventId(9007199254740993L).eventSeq(23L).build();
        assertEquals("9007199254740993", json.valueToTree(event).path("eventId").textValue());
        assertEquals(23, json.valueToTree(event).path("eventSeq").intValue());
    }

    @Test
    void emptyPageCarriesCountsAndNeverEmitsPlaceholderRows() {
        when(contexts.resolveExecution(42L,51L,"web",null,WorkspacePermissionEnum.EXECUTION_READ)).thenReturn(reader);
        var header = new TaskFeedRowDTO();
        header.setAllCount(9L);
        header.setActiveCount(8L);
        when(mapper.selectFeed(any())).thenReturn(List.of(header));
        var page = service.page(42L,51L,"attention",null,null,null,5);
        assertTrue(page.tasks().isEmpty());
        assertNull(page.nextCursor());
        assertEquals(1,page.counts().ended());
        assertThrows(BusinessException.class, () -> service.group(42L,51L,11L));
    }
}
