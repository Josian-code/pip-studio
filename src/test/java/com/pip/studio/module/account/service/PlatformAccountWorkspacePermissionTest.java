package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.mapper.TbAccountProfileMapper;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.mapper.TbPublishPreferenceMapper;
import com.pip.studio.module.account.mapper.TbWorkspaceCredentialMapper;
import com.pip.studio.module.account.model.form.PlatformAccountSaveForm;
import com.pip.studio.module.material.service.TemplateOptionService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PlatformAccountWorkspacePermissionTest {
    @Mock private WorkspaceService workspaceApplicationService;
    @Mock private WorkspaceContextService workspaceContextService;
    @Mock private TbPlatformAccountMapper platformAccountMapper;
    @Mock private TbAccountProfileMapper profileMapper;
    @Mock private TbPublishPreferenceMapper publishPreferenceMapper;
    @Mock private TbWorkspaceCredentialMapper workspaceCredentialMapper;
    @Mock private TemplateOptionService templateOptionService;
    @InjectMocks private PlatformAccountService service;

    @BeforeAll
    static void tableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbPlatformAccount.class);
    }

    @Test
    void listQueriesSelectedWorkspaceAndDoesNotResolveDefaultWorkspace() {
        when(platformAccountMapper.selectList(any())).thenReturn(List.of());

        assertThat(service.listAccountsForContext(context()).getAccounts()).isEmpty();

        ArgumentCaptor<LambdaQueryWrapper<TbPlatformAccount>> query = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(platformAccountMapper).selectList(query.capture());
        assertThat(query.getValue().getSqlSegment()).contains("f_workspace_id");
        assertThat(query.getValue().getParamNameValuePairs()).containsValue(200L);
        verify(workspaceApplicationService).requirePermission(200L, 9L, WorkspacePermissionEnum.ACCOUNT_READ);
        verify(workspaceApplicationService, never()).findDefaultWorkspaceShell(any());
        verifyNoInteractions(profileMapper, publishPreferenceMapper, workspaceCredentialMapper);
    }

    @Test
    void forgedOwnerContextCannotWriteAccountsAfterDemotion() {
        when(workspaceApplicationService.requirePermission(200L, 9L, WorkspacePermissionEnum.ACCOUNT_MANAGE))
                .thenThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN));

        assertThatThrownBy(() -> service.saveForContext(context(), new PlatformAccountSaveForm()))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());
        assertThatThrownBy(() -> service.deleteForContext(context(), 301L))
                .isInstanceOf(BusinessException.class);

        verifyNoInteractions(platformAccountMapper, profileMapper, publishPreferenceMapper, workspaceCredentialMapper);
    }

    @Test
    void missingDefaultWorkspaceDoesNotCreateOneWhileReadingAccounts() {
        assertThatThrownBy(() -> service.listAccounts(9L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());

        verify(workspaceApplicationService, never()).ensureDefaultWorkspaceId(any(), any());
        verifyNoInteractions(platformAccountMapper);
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder().workspaceId(200L).operatorUserId(9L).memberRole("owner").build();
    }
}
