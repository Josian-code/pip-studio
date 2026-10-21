package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.model.form.PlatformAccountRecordDeleteForm;
import com.pip.studio.module.account.model.form.WorkspaceDefaultAccountSaveForm;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.*;

/** 共享默认的期望值、删除替换及空间权限；不删除或改写发布记录。 */
@ExtendWith(MockitoExtension.class)
class PlatformAccountDefaultLifecycleTest {
    @Mock private WorkspaceService workspaceApplicationService;
    @Mock private TbPlatformAccountMapper platformAccountMapper;
    @Mock private PlatformAccountIdentityService identityService;
    @InjectMocks private PlatformAccountService service;
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(100L).operatorUserId(7L).build();

    @BeforeAll
    static void tableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbPlatformAccount.class);
    }

    @Test
    void staleExpectedDefaultCannotClearOrReplaceAnotherMembersChoice() {
        when(platformAccountMapper.findWorkspaceDefault(100L)).thenReturn(201L);
        assertThatThrownBy(() -> service.saveWorkspaceDefault(context,
                new WorkspaceDefaultAccountSaveForm(100L, 202L, 200L))).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.ACCOUNT_VERSION_CONFLICT.getCode());
        verify(workspaceApplicationService).requirePermission(100L, 7L, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        verify(platformAccountMapper).lockWorkspaceAccountIds(100L);
        verify(platformAccountMapper, never()).saveWorkspaceDefault(any(), any(), any());
        verifyNoInteractions(identityService);
    }

    @Test
    void explicitDefaultClearsOldBeforeSettingChosenAccountAndCanRemainEmpty() {
        when(platformAccountMapper.findWorkspaceDefault(100L)).thenReturn(200L);
        when(platformAccountMapper.selectOne(any())).thenReturn(account(202L));
        doReturn(1).when(platformAccountMapper).saveWorkspaceDefault(eq(100L), nullable(Long.class), eq(7L));
        var result = service.saveWorkspaceDefault(context, new WorkspaceDefaultAccountSaveForm(100L, 202L, 200L));
        assertThat(result.accountId()).isEqualTo("202");
        var order = inOrder(platformAccountMapper);
        order.verify(platformAccountMapper).lockWorkspaceAccountIds(100L);
        order.verify(platformAccountMapper).findWorkspaceDefault(100L);
        order.verify(platformAccountMapper).selectOne(any());
        order.verify(platformAccountMapper).saveWorkspaceDefault(100L, null, 7L);
        order.verify(platformAccountMapper).saveWorkspaceDefault(100L, 202L, 7L);
        verify(identityService).auditDefault(context, 200L, 202L, "account.default.save");
        clearInvocations(platformAccountMapper, identityService);
        when(platformAccountMapper.findWorkspaceDefault(100L)).thenReturn(202L);
        var cleared = service.saveWorkspaceDefault(context, new WorkspaceDefaultAccountSaveForm(100L, null, 202L));
        assertThat(cleared.accountId()).isNull();
        verify(platformAccountMapper).saveWorkspaceDefault(100L, null, 7L);
        verify(platformAccountMapper, never()).selectOne(any());
        verify(identityService).auditDefault(context, 202L, null, "account.default.save");
    }

    @Test
    void deletingDefaultRetiresItBeforeSelectingReplacementWithinTheSameOwnerOperation() {
        var old = account(200L);
        when(identityService.lockAccount(context, 200L, WorkspacePermissionEnum.ACCOUNT_MANAGE)).thenReturn(old);
        when(platformAccountMapper.findWorkspaceDefault(100L)).thenReturn(200L);
        when(platformAccountMapper.selectOne(any())).thenReturn(account(202L));
        when(platformAccountMapper.retireAccount(100L, 200L, 7L)).thenReturn(1);
        when(platformAccountMapper.saveWorkspaceDefault(100L, 202L, 7L)).thenReturn(1);
        service.deleteRecord(context, new PlatformAccountRecordDeleteForm(100L, 200L, 3L, 202L));
        var order = inOrder(platformAccountMapper, identityService);
        order.verify(platformAccountMapper).lockWorkspaceAccountIds(100L);
        order.verify(identityService).lockAccount(context, 200L, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        order.verify(platformAccountMapper).findWorkspaceDefault(100L);
        order.verify(platformAccountMapper).selectOne(any());
        order.verify(platformAccountMapper).retireAccount(100L, 200L, 7L);
        order.verify(platformAccountMapper).saveWorkspaceDefault(100L, 202L, 7L);
        verify(identityService).auditDefault(context, 200L, 202L, "account.record.delete");
    }

    @Test
    void deletingDefaultWithoutReplacementClearsItWithoutAutomaticallyChoosingAnotherAccount() {
        when(identityService.lockAccount(context, 200L, WorkspacePermissionEnum.ACCOUNT_MANAGE)).thenReturn(account(200L));
        when(platformAccountMapper.findWorkspaceDefault(100L)).thenReturn(200L);
        when(platformAccountMapper.retireAccount(100L, 200L, 7L)).thenReturn(1);
        service.deleteRecord(context, new PlatformAccountRecordDeleteForm(100L, 200L, 3L, null));
        verify(platformAccountMapper).retireAccount(100L, 200L, 7L);
        verify(platformAccountMapper, never()).saveWorkspaceDefault(any(), any(), any());
        verify(platformAccountMapper, never()).selectOne(any());
        verify(identityService).auditDefault(context, 200L, null, "account.record.delete");
    }

    @Test
    void staleRecordOrNondefaultReplacementCannotWrite() {
        when(identityService.lockAccount(context, 200L, WorkspacePermissionEnum.ACCOUNT_MANAGE)).thenReturn(account(200L));
        assertThatThrownBy(() -> service.deleteRecord(context, new PlatformAccountRecordDeleteForm(100L, 200L, 2L, null)))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.ACCOUNT_VERSION_CONFLICT.getCode());
        when(platformAccountMapper.findWorkspaceDefault(100L)).thenReturn(201L);
        assertThatThrownBy(() -> service.deleteRecord(context, new PlatformAccountRecordDeleteForm(100L, 200L, 3L, 202L)))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.PARAM_VERIFY_FAILED.getCode());
        verify(platformAccountMapper, never()).retireAccount(any(), any(), any());
        verify(platformAccountMapper, never()).saveWorkspaceDefault(any(), any(), any());
        verify(identityService, never()).auditDefault(any(), any(), any(), eq("account.record.delete"));
    }

    private TbPlatformAccount account(Long id) {
        var row = new TbPlatformAccount();
        row.setId(id); row.setWorkspaceId(100L); row.setPlatformKey("fixture"); row.setStatus("active"); row.setVersion(3L);
        return row;
    }
}
