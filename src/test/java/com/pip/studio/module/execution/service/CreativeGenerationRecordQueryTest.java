package com.pip.studio.module.execution.service;

import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CreativeGenerationRecordQueryTest {
    @Mock TbJobMapper mapper;
    @Mock WorkspaceService workspaces;
    @InjectMocks CreativeGenerationRecordQueryService service;
    final WorkspaceRequestContext context = WorkspaceRequestContext.builder().workspaceId(20L).operatorUserId(9L).build();

    @Test
    void rejectsNonMembersWithoutReadingTaskHistory() {
        assertThatThrownBy(() -> service.listCreativeGenerationRecords(context, null, null, 9))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(mapper);
    }

    @Test
    void readsOnlyArticleAndImageGenerationWithWorkspaceReadPermission() {
        when(workspaces.isActiveMember(20L, 9L)).thenReturn(true);
        service.listCreativeGenerationRecords(context, null, null, 9);
        verify(workspaces).requirePermission(20L, 9L, WorkspacePermissionEnum.CONTENT_READ);
        verify(mapper).listCreativeGenerationRecords(20L, 9L,
                List.of("content.article.generate", "content.image.generate"), null, null, 9);
    }

    @Test
    void rejectsUnboundedPagesAndIncompleteCursors() {
        when(workspaces.isActiveMember(20L, 9L)).thenReturn(true);
        assertThatThrownBy(() -> service.listCreativeGenerationRecords(context, null, null, 52))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.listCreativeGenerationRecords(context, LocalDateTime.now(), null, 9))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(mapper);
    }
}
