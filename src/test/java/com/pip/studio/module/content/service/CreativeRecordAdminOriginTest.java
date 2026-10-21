package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AdminPermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.content.mapper.TbContentItemMapper;
import com.pip.studio.module.content.mapper.TbCreativeBriefMapper;
import com.pip.studio.module.content.model.dto.ContentCreationOriginDTO;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.reflection.ParamNameResolver;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CreativeRecordAdminOriginTest {
    @Mock private TbContentItemMapper items;
    @Mock private TbCreativeBriefMapper briefs;
    @Mock private WorkspaceService workspaces;
    @Mock private AdminPermissionService permissions;
    @InjectMocks private CreativeRecordQueryService service;
    private final CurrentUserIdentity actor = new CurrentUserIdentity(9L, "管理人员", "admin");

    @Test
    void explicitPermissionPrecedesContentLookupEvenForEmptyRequests() {
        doThrow(new BusinessException(Code.ADMIN_PERMISSION_DENIED)).when(permissions)
                .require(actor, AdminPermissionEnum.SOCIAL_PLATFORM_ACCOUNT_READ);
        assertThatThrownBy(() -> service.adminCreationOrigins(actor, 20L, List.of()))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(items, briefs, workspaces);
    }

    @Test
    void invalidAndEmptyRequestsCannotBecomeUnboundedQueries() {
        assertThatThrownBy(() -> service.adminCreationOrigins(actor, null, List.of(1L)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.adminCreationOrigins(actor, 20L, Collections.nCopies(101, 1L)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.adminCreationOrigins(actor, 20L, List.of(0L)))
                .isInstanceOf(BusinessException.class);
        assertThat(service.adminCreationOrigins(actor, 20L, List.of())).isEmpty();
        verifyNoInteractions(items, briefs, workspaces);
    }

    @Test
    void onlyRequestedFrozenBodiesAreReturnedWithoutUserWorkspaceResolution() {
        var origin = new ContentCreationOriginDTO(21L, 22L, "general", "independent");
        when(items.selectCreationOrigins(20L, List.of(21L))).thenReturn(List.of(origin));
        assertThat(service.adminCreationOrigins(actor, 20L, List.of(21L))).containsEntry(21L, origin);
        when(items.selectCreationOrigins(20L, List.of(21L)))
                .thenReturn(List.of(new ContentCreationOriginDTO(99L, 22L, "social", "inspiration")));
        assertThatThrownBy(() -> service.adminCreationOrigins(actor, 20L, List.of(21L)))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(briefs, workspaces);
    }

    @Test
    void mapperBindsWorkspaceAndBodyIdsAndReadsOnlyImmutableClassification() throws Exception {
        var configuration = new Configuration();
        var path = Path.of("src/main/resources/mapper/TbContentItemMapper.xml");
        try (var input = Files.newInputStream(path)) {
            new XMLMapperBuilder(input, configuration, path.toString(), configuration.getSqlFragments()).parse();
        }
        var method = TbContentItemMapper.class.getMethod("selectCreationOrigins", Long.class, List.class);
        var parameters = new ParamNameResolver(configuration, method).getNamedParams(new Object[]{20L, List.of(21L, 23L)});
        var query = configuration.getMappedStatement(TbContentItemMapper.class.getName() + ".selectCreationOrigins")
                .getBoundSql(parameters);
        assertThat(query.getSql().replaceAll("\\s+", " ")).contains(
                "JOIN tb_creative_brief_version version ON version.f_id = body.f_brief_version_id",
                "version.f_workspace_id = body.f_workspace_id AND version.f_deleted = 0",
                "body.f_workspace_id = ? AND body.f_deleted = 0 AND body.f_id IN ( ? , ? )",
                "'{input,creationMode}'", "'{input,creationMethod}'")
                .doesNotContain("JOIN tb_creative_brief ", "SELECT *", "f_body_json");
        assertThat(query.getParameterMappings()).hasSize(3);
    }
}
