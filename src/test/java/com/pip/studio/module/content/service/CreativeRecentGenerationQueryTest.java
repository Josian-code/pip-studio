package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreativeRecordKindEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.content.mapper.TbContentItemMapper;
import com.pip.studio.module.content.mapper.TbCreativeBriefMapper;
import com.pip.studio.module.content.model.dto.CreativeRecordSummaryDTO;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.dto.CreativeGenerationRecordRefDTO;
import com.pip.studio.module.execution.service.CreativeGenerationRecordQueryService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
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
class CreativeRecentGenerationQueryTest {
    @Mock TbContentItemMapper items;
    @Mock TbCreativeBriefMapper briefs;
    @Mock WorkspaceService workspaces;
    @Mock AdminPermissionService permissions;
    @Mock CreativeGenerationRecordQueryService jobs;
    @InjectMocks CreativeRecordQueryService service;
    final WorkspaceRequestContext context = WorkspaceRequestContext.builder().workspaceId(20L).operatorUserId(9L).build();
    final LocalDateTime time = LocalDateTime.parse("2026-11-16T10:00:00.123456");

    @Test
    void onlyLoadsWorksReferencedByRealGenerationAndPreservesExecutionOrder() {
        var first = row(40L); var second = row(41L);
        when(jobs.listCreativeGenerationRecords(context, null, null, 3)).thenReturn(List.of(
                new CreativeGenerationRecordRefDTO(41L, 9007199254740993L, time),
                new CreativeGenerationRecordRefDTO(40L, null, time.minusSeconds(1)),
                new CreativeGenerationRecordRefDTO(39L, 499L, time.minusSeconds(2))));
        when(items.listCreativeRecordsByIds(20L, 1, List.of(41L, 40L), 120)).thenReturn(List.of(first, second));
        var page = service.list(context, CreativeRecordKindEnum.WORK, 2, null, null, true);
        assertThat(page.records()).extracting(CreativeRecordSummaryDTO::getRecordId).containsExactly(41L, 40L);
        var view = com.pip.studio.module.content.model.vo.CreativeRecordPageVO.from(page);
        assertThat(view.records()).extracting(record -> record.commandId()).containsExactly("9007199254740993", null);
        assertThat(page.hasMore()).isTrue();
        assertThat(page.nextUpdatedAt()).isEqualTo(time.minusSeconds(1));
        assertThat(page.nextRecordId()).isEqualTo(40L);
        assertThat(page.records().getFirst().getUpdatedAt()).isEqualTo(time.minusDays(1));
        verifyNoInteractions(briefs);
        verify(items, never()).listCreativeRecords(anyLong(), anyInt(), any(), any(), anyInt(), anyInt());
    }

    @Test
    void deletedOnlyPageStillAdvancesAndEmptyHistoryNeverQueriesAllWorks() {
        when(jobs.listCreativeGenerationRecords(context, null, null, 2)).thenReturn(List.of(
                new CreativeGenerationRecordRefDTO(40L, 500L, time), new CreativeGenerationRecordRefDTO(39L, 499L, time.minusSeconds(1))));
        when(items.listCreativeRecordsByIds(20L, 1, List.of(40L), 120)).thenReturn(List.of());
        var page = service.list(context, CreativeRecordKindEnum.WORK, 1, null, null, true);
        assertThat(page.records()).isEmpty();
        assertThat(page.hasMore()).isTrue();
        assertThat(page.nextRecordId()).isEqualTo(40L);
        when(jobs.listCreativeGenerationRecords(context, time, 40L, 2)).thenReturn(List.of());
        var end = service.list(context, CreativeRecordKindEnum.WORK, 1, time.toString(), 40L, true);
        assertThat(end.records()).isEmpty();
        assertThat(end.hasMore()).isFalse();
        verify(items, times(1)).listCreativeRecordsByIds(anyLong(), anyInt(), anyList(), anyInt());
    }

    @Test
    void permissionAndKindAreCheckedBeforeReadingExecutionHistory() {
        assertThatThrownBy(() -> service.list(context, CreativeRecordKindEnum.BRIEF, 8, null, null, true))
                .isInstanceOf(BusinessException.class);
        doThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN)).when(workspaces)
                .requirePermission(20L, 9L, WorkspacePermissionEnum.CONTENT_READ);
        assertThatThrownBy(() -> service.list(context, CreativeRecordKindEnum.WORK, 8, null, null, true))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(jobs, items, briefs);
    }

    @Test
    void mapperScopesGenerationFactsAndKeepsModuleTablesSeparate() throws Exception {
        var config = new Configuration();
        for (var name : List.of("TbContentItemMapper", "TbJobMapper")) {
            var path = Path.of("src/main/resources/mapper/" + name + ".xml");
            try (var input = Files.newInputStream(path)) {
                new XMLMapperBuilder(input, config, path.toString(), config.getSqlFragments()).parse();
            }
        }
        var params = new HashMap<String, Object>(Map.of("workspaceId", 20L, "operatorId", 9L, "jobTypes",
                List.of("content.article.generate", "content.image.generate"), "limit", 9));
        var statement = config.getMappedStatement(TbJobMapper.class.getName() + ".listCreativeGenerationRecords");
        var sql = statement.getBoundSql(params).getSql();
        assertThat(sql).contains("INNER JOIN tb_command_request", "job.f_workspace_id = ?", "job.f_deleted = 0",
                "command.f_workspace_id = job.f_workspace_id", "content.creation.generate", "command_id",
                "DISTINCT ON (item_id)", "created_at DESC, command_id DESC",
                "CASE WHEN operator_id = ? THEN command_id END", "LIMIT ?")
                .doesNotContain("tb_content_item", "job.f_status", "tb_creative_brief");
        params.put("beforeCreatedAt", time); params.put("beforeRecordId", 40L);
        assertThat(statement.getBoundSql(params).getSql()).contains("(created_at, item_id) < (?, ?)");
        var content = config.getMappedStatement(TbContentItemMapper.class.getName() + ".listCreativeRecordsByIds")
                .getBoundSql(Map.of("workspaceId", 20L, "schemaVersion", 1, "itemIds", List.of(40L, 41L), "labelLimit", 120));
        assertThat(content.getSql()).contains("item.f_workspace_id = ?", "item.f_deleted = 0", "item.f_id IN")
                .doesNotContain("tb_job", "tb_command_request");
    }

    private CreativeRecordSummaryDTO row(long id) {
        var row = new CreativeRecordSummaryDTO();
        row.setRecordId(id); row.setContentItemId(id); row.setBriefId(30L); row.setUpdatedAt(time.minusDays(1));
        return row;
    }
}
