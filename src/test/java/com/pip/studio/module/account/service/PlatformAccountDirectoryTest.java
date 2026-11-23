package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.model.dto.WorkspacePlatformSummaryDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PlatformAccountDirectoryTest {
    @Mock private WorkspaceService workspaceApplicationService;
    @Mock private TbPlatformAccountMapper platformAccountMapper;
    @InjectMocks private PlatformAccountService service;

    @Test
    void exactPlatformContextRemainsWorkspaceScopedAndDoesNotFilterHistoricalStatus() {
        var row = new WorkspacePlatformSummaryDTO();
        row.setPlatformKey("vendor.code"); row.setName("代码平台"); row.setAccountCount(400);
        var result = new Page<WorkspacePlatformSummaryDTO>(1, 1);
        result.setRecords(List.of(row)); result.setTotal(1);
        when(platformAccountMapper.selectWorkspacePlatformPage(any(), eq(200L), eq("vendor.code"), eq(""), eq(false), eq(""), eq("active")))
                .thenReturn(result);

        var page = service.platformPageForContext(context(), "vendor.code", null, false, null, 1, 1);

        assertThat(page.getRecords()).extracting(WorkspacePlatformSummaryDTO::getPlatformKey).containsExactly("vendor.code");
        verify(workspaceApplicationService).requirePermission(200L, 9L, WorkspacePermissionEnum.ACCOUNT_READ);
        verify(workspaceApplicationService, never()).findDefaultWorkspaceShell(any());
    }

    @Test
    void permissionAndLengthAreCheckedBeforeDirectoryQuery() {
        when(workspaceApplicationService.requirePermission(200L, 9L, WorkspacePermissionEnum.ACCOUNT_READ))
                .thenThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN));
        assertThatThrownBy(() -> service.platformPageForContext(context(), "vendor", null, false, null, 1, 20))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(platformAccountMapper);
        reset(workspaceApplicationService);
        assertThatThrownBy(() -> service.platformPageForContext(context(), "a".repeat(65), null, false, null, 1, 20))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(platformAccountMapper);
    }

    @Test
    void recommendationTextRemainsPermissionScopedAndBoundedBeforeQuerying() {
        when(workspaceApplicationService.requirePermission(200L, 9L, WorkspacePermissionEnum.ACCOUNT_READ))
                .thenThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN));
        assertThatThrownBy(() -> service.recommendationCandidateBatch(context(), "image",
                List.of(), List.of(), List.of(), "家庭烘焙"))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(platformAccountMapper);
        reset(workspaceApplicationService);
        assertThatThrownBy(() -> service.recommendationCandidateBatch(context(), "image",
                List.of(), List.of(), List.of(), "a".repeat(6001)))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(platformAccountMapper);
    }

    @Test
    void mapperBindsExactKeyAndKeepsMissingCatalogAccountsWithoutAStatusFilter() throws Exception {
        var configuration = new Configuration();
        var path = Path.of("src/main/resources/mapper/TbPlatformAccountMapper.xml");
        try (var input = Files.newInputStream(path)) {
            new XMLMapperBuilder(input, configuration, path.toString(), configuration.getSqlFragments()).parse();
        }
        var statement = configuration.getMappedStatement("com.pip.studio.module.account.mapper.TbPlatformAccountMapper.selectWorkspacePlatformPage");
        var sql = statement.getBoundSql(Map.of("workspaceId", 200L, "platformKey", "vendor.code", "queryPattern", "", "onlyMine", true,
                "platformStatus", "", "accountStatus", "active"));
        assertThat(sql.getSql()).contains("FULL JOIN", "a.f_workspace_id = ?", "COALESCE(p.f_platform_key, accounts.platformKey) = ?",
                        "COALESCE(accounts.accountCount, 0) > 0", "p.f_logo_url AS logoUrl",
                        "ORDER BY COALESCE(p.f_sort_order, 1000000), COALESCE(p.f_platform_key, accounts.platformKey)")
                .doesNotContain("AND p.f_status =");
        assertThat(sql.getParameterMappings()).extracting("property").contains("workspaceId", "platformKey");
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder().workspaceId(200L).operatorUserId(9L).memberRole("owner").build();
    }
}
