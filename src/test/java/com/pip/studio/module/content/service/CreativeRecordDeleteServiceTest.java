package com.pip.studio.module.content.service;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.content.entity.TbContentItem;
import com.pip.studio.module.content.entity.TbCreativeBrief;
import com.pip.studio.module.content.mapper.TbContentItemMapper;
import com.pip.studio.module.content.mapper.TbCreativeBriefMapper;
import com.pip.studio.module.content.model.form.CreativeRecordDeleteForm;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CreativeRecordDeleteServiceTest {
    @Mock TbCreativeBriefMapper briefs;
    @Mock TbContentItemMapper items;
    @Mock WorkspaceService workspaces;
    @Mock CommandService commands;
    @Mock JobService jobs;
    @Mock AuditLogService audit;
    @InjectMocks CreativeRecordDeleteService service;
    final WorkspaceRequestContext context = WorkspaceRequestContext.builder().workspaceId(20L).operatorUserId(9L).build();
    final String time = "2026-10-21T09:12:30.123456";

    CreativeRecordDeleteForm form(String kind) {
        return new CreativeRecordDeleteForm(20L, kind, kind.equals("work") ? 40L : 30L, 30L, time, 50L);
    }

    void command(CreativeRecordDeleteForm form, long actor, String status, String recordId) {
        var json = JsonPayloads.objectNode().put("kind", form.kind()).put("recordId", recordId)
                .put("briefId", "30").put("expectedUpdatedAt", time).toString();
        when(commands.requireCommandRef(20L, 50L)).thenReturn(new CommandRefDTO(50L, 20L, actor, null,
                "content.delete_creation_record", "web", "delete-key", status, true, "high",
                LocalDateTime.parse(time), json, null, null, null, null, null, null, null, null, null, null));
    }

    TbCreativeBrief brief() {
        var row = new TbCreativeBrief();
        row.setId(30L); row.setWorkspaceId(20L); row.setSchemaVersion(1); row.setUpdateTime(LocalDateTime.parse(time));
        when(briefs.lockDraft(20L, 30L)).thenReturn(row);
        return row;
    }

    TbContentItem work() {
        var row = new TbContentItem();
        row.setId(40L); row.setWorkspaceId(20L); row.setBriefId(30L);
        row.setRevisionSchemaVersion(1); row.setUpdateTime(LocalDateTime.parse(time));
        when(items.lockRevisionHead(20L, 40L)).thenReturn(row);
        return row;
    }

    @Test
    void requiresWorkspaceWritePermissionBeforeLookingUpRecords() {
        doThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN)).when(workspaces)
                .requirePermission(20L, 9L, WorkspacePermissionEnum.CONTENT_WRITE);
        assertThatThrownBy(() -> service.delete(context, form("work"))).isInstanceOf(BusinessException.class);
        verifyNoInteractions(items, briefs, commands, jobs, audit);
        assertThatThrownBy(() -> service.delete(context.toBuilder().workspaceId(21L).build(), form("work")))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void rejectsUnapprovedCommandsAndCommandsForAnotherActorOrRecord() {
        var form = form("work");
        command(form, 9L, "awaitingConfirmation", "40");
        assertThatThrownBy(() -> service.delete(context, form)).isInstanceOf(BusinessException.class);
        command(form, 10L, "approved", "40");
        assertThatThrownBy(() -> service.delete(context, form)).isInstanceOf(BusinessException.class);
        command(form, 9L, "approved", "41");
        assertThatThrownBy(() -> service.delete(context, form)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(items, briefs, audit);
    }

    @Test
    void deletesLastWorkAndItsBriefButKeepsHistoricalBodiesOutsideTheDeleteBoundary() {
        var form = form("work"); command(form, 9L, "approved", "40"); brief(); work();
        when(items.deleteCreativeRecord(20L, 40L, 9L)).thenReturn(1);
        when(briefs.deleteCreativeRecord(20L, 30L, 9L)).thenReturn(1);
        service.delete(context, form);
        var order = inOrder(briefs, items, commands);
        order.verify(briefs).lockDraft(20L, 30L);
        order.verify(items).lockRevisionHead(20L, 40L);
        order.verify(items).deleteCreativeRecord(20L, 40L, 9L);
        order.verify(briefs).deleteCreativeRecord(20L, 30L, 9L);
        order.verify(commands).completeConfirmedAction(eq(context), eq(50L), any());
        verify(audit).recordWorkspaceAction(eq(context), eq("content_item"), eq(40L),
                eq("content.delete_creation_record"), eq(""), eq("deleted"), any());
    }

    @Test
    void keepsSharedBriefWhenAnotherWorkStillUsesIt() {
        var form = form("work"); command(form, 9L, "approved", "40"); brief(); work();
        when(items.selectCount(any(Wrapper.class))).thenReturn(1L);
        when(items.deleteCreativeRecord(20L, 40L, 9L)).thenReturn(1);
        service.delete(context, form);
        verify(briefs, never()).deleteCreativeRecord(anyLong(), anyLong(), anyLong());
    }

    @Test
    void deletesAnEmptyDraftAndRejectsADraftThatHasGainedAWork() {
        var form = form("brief"); command(form, 9L, "approved", "30"); brief();
        when(items.selectCount(any(Wrapper.class))).thenReturn(1L);
        assertThatThrownBy(() -> service.delete(context, form)).isInstanceOf(BusinessException.class);
        verify(briefs, never()).deleteCreativeRecord(anyLong(), anyLong(), anyLong());
        when(items.selectCount(any(Wrapper.class))).thenReturn(0L);
        when(briefs.deleteCreativeRecord(20L, 30L, 9L)).thenReturn(1);
        service.delete(context, form);
        verify(items, never()).deleteCreativeRecord(anyLong(), anyLong(), anyLong());
    }

    @Test
    void rejectsChangedRecordsAndActiveJobsWithoutDeletingAnything() {
        var form = form("work"); command(form, 9L, "approved", "40"); brief();
        var item = work(); item.setUpdateTime(LocalDateTime.parse(time).plusSeconds(1));
        assertThatThrownBy(() -> service.delete(context, form)).isInstanceOf(BusinessException.class);
        item.setUpdateTime(LocalDateTime.parse(time));
        when(jobs.hasActiveCreativeRecordJobs(context, 30L, 40L)).thenReturn(true);
        assertThatThrownBy(() -> service.delete(context, form)).isInstanceOf(BusinessException.class);
        verify(items, never()).deleteCreativeRecord(anyLong(), anyLong(), anyLong());
        verify(briefs, never()).deleteCreativeRecord(anyLong(), anyLong(), anyLong());
        verifyNoInteractions(audit);
    }

    @Test
    void completedCommandReplaysWithoutLookingUpDeletedRecords() {
        var form = form("work"); command(form, 9L, "succeeded", "40");
        service.delete(context, form);
        verifyNoInteractions(items, briefs, audit);
        verify(commands, never()).completeConfirmedAction(any(), any(), any());
    }

    @Test
    void deleteSqlIsScopedAndSoftAndActiveJobsStayWithinExecutionTables() throws Exception {
        var configuration = new Configuration();
        for (var mapper : new Class<?>[]{TbContentItemMapper.class, TbCreativeBriefMapper.class, TbJobMapper.class}) {
            var path = Path.of("src/main/resources/mapper/" + mapper.getSimpleName() + ".xml");
            try (var input = Files.newInputStream(path)) {
                new XMLMapperBuilder(input, configuration, path.toString(), configuration.getSqlFragments()).parse();
            }
        }
        var params = Map.of("workspaceId", 20L, "briefId", 30L, "contentItemId", 40L, "operatorUserId", 9L);
        for (var mapper : new Class<?>[]{TbContentItemMapper.class, TbCreativeBriefMapper.class}) {
            var sql = configuration.getMappedStatement(mapper.getName() + ".deleteCreativeRecord").getBoundSql(params);
            assertThat(sql.getSql()).contains("f_deleted = 1", "f_version = f_version + 1", "f_update_time = CURRENT_TIMESTAMP",
                    "WHERE f_workspace_id = ? AND f_id = ? AND f_deleted = 0").doesNotContain("DELETE FROM");
        }
        var sql = configuration.getMappedStatement(TbJobMapper.class.getName() + ".hasActiveCreativeRecordJobs").getBoundSql(params);
        assertThat(sql.getSql()).contains("job.f_workspace_id = ?", "('queued', 'running')", "'contentItemId'", "'briefId'")
                .doesNotContain("tb_content_item", "tb_creative_brief");
    }
}
