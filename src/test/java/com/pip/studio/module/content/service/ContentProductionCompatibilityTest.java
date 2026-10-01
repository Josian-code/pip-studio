package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.code.Code;
import com.pip.studio.module.account.service.PlatformRuleValidationService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.content.entity.TbCreativeBriefVersion;
import com.pip.studio.module.content.mapper.TbCreativeBriefMapper;
import com.pip.studio.module.content.mapper.TbCreativeBriefVersionMapper;
import com.pip.studio.module.content.model.dto.CreativeFrozenInputDTO;
import com.pip.studio.module.content.model.dto.ContentProductionRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

/** 用固定原文 Hash 通过真实版本 Owner 和策略读取；不将未执行测试称为运行验证。 */
class ContentProductionCompatibilityTest {
    private final ContentProductionFixtures fixtures = new ContentProductionFixtures();
    private final TbCreativeBriefVersionMapper rows = mock(TbCreativeBriefVersionMapper.class);
    private final WorkspaceService workspace = mock(WorkspaceService.class);
    private final CreativeSourceReferenceService references = mock(CreativeSourceReferenceService.class);
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();
    private final CreativeBriefVersionService service = new CreativeBriefVersionService(
            mock(CreativeBriefService.class), mock(CreativeSourceSnapshotService.class), references,
            mock(CreativeGenerationInputService.class), fixtures.registry, mock(PlatformRuleValidationService.class),
            mock(TbCreativeBriefMapper.class), rows, workspace, mock(AuditLogService.class), mock(IdentifierGenerator.class),
            fixtures.validation.getValidator(), fixtures.mapper);
    /** 由独立原文资产固定，不在测试中通过新 encoder 计算期望摘要。 */
    private static final Map<String, String> GOLDEN_HASHES = Map.of(
            "article", "ffa2618c180719ac19d1203a43813715167983a88c6bea0b695d2587da846e49",
            "image", "ca7c6462237cb22418572993efedc8cea422843ad40d7a0f4af5bfde2292a5e6");
    @AfterEach void close() { fixtures.close(); }

    @Test void historicalInputsKeepRawHashPromptsAndStepIdentity() throws Exception {
        when(references.normalize(anyList())).thenAnswer(call -> call.getArgument(0));
        for (String type : List.of("article", "image")) {
            var raw = fixtures.raw(type);
            var row = row(raw, GOLDEN_HASHES.get(type));
            when(rows.selectOne(any())).thenReturn(row);
            var version = service.detail(context, 71L);
            var frozen = version.preparation().input();
            assertThat(version.preparation().inputHash()).isEqualTo(GOLDEN_HASHES.get(type));
            assertThat(DigestUtil.sha256Hex(raw)).isEqualTo(GOLDEN_HASHES.get(type));
            assertThat(frozen.schemaVersion()).isEqualTo(1);
            assertThat(frozen.productionRef()).isNull();
            assertThat(fixtures.mapper.writeValueAsString(frozen)).doesNotContain("productionRef");
            if (type.equals("article")) {
                assertThat(frozen.imageSteps()).isEmpty();
                assertThat(fixtures.mapper.writeValueAsString(frozen)).doesNotContain("imageSteps");
                assertThat(frozen.textSteps().getFirst().stepKey()).isEqualTo("article.compose");
                assertThat(fixtures.textHash.frozenInputHash(frozen.textSteps().getFirst().invocation()))
                        .isEqualTo("dc5a5a65d230efafb0e3052b0696a9b0c0ac767f935c212a03b397df9ac85659");
            } else {
                assertThat(frozen.imageSteps().getFirst().stepKey()).isEqualTo("image.compose.1");
                assertThat(fixtures.imageHash.frozenInputHash(frozen.imageSteps().getFirst().invocation()))
                        .isEqualTo("fbfb8d504de67b62c94abf9c56d146c62e5c5ceb4a3905422d98cd7dd8698cfb");
            }
        }
    }

    @Test void rawMismatchIsRejectedBeforeParsingAndStrategyValidation() throws Exception {
        when(rows.selectOne(any())).thenReturn(row(fixtures.raw("article") + " ", GOLDEN_HASHES.get("article")));
        assertThatThrownBy(() -> service.detail(context, 71L)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(references);
    }

    @Test void newVersionRequiresExactRefAndCannotUseUnknownVersion() throws Exception {
        when(references.normalize(anyList())).thenAnswer(call -> call.getArgument(0));
        var old = fixtures.input("article");
        var supported = ContentProductionRegistryTest.withRef(old, 2, new ContentProductionRefDTO("neutral_article", 1));
        var raw = fixtures.mapper.writeValueAsString(supported);
        when(rows.selectOne(any())).thenReturn(row(raw, DigestUtil.sha256Hex(raw)));
        assertThat(service.detail(context, 71L).preparation().input().productionRef()).isEqualTo(supported.productionRef());
        for (var candidate : List.of(ContentProductionRegistryTest.withRef(old, 2, null),
                ContentProductionRegistryTest.withRef(old, 2, new ContentProductionRefDTO("neutral_article", 99)))) {
            raw = fixtures.mapper.writeValueAsString(candidate);
            when(rows.selectOne(any())).thenReturn(row(raw, DigestUtil.sha256Hex(raw)));
            assertThatThrownBy(() -> service.detail(context, 71L)).isInstanceOf(BusinessException.class);
        }
    }

    @Test void crossWorkspaceAndRevokedReadPermissionCannotRecoverOriginal() throws Exception {
        when(references.normalize(anyList())).thenAnswer(call -> call.getArgument(0));
        when(rows.selectOne(any())).thenReturn(row(fixtures.raw("article"), GOLDEN_HASHES.get("article")));
        var other = WorkspaceRequestContext.builder().workspaceId(22L).operatorUserId(12L).build();
        assertThatThrownBy(() -> service.detail(other, 71L)).isInstanceOf(BusinessException.class);
        doThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN)).when(workspace)
                .requirePermission(11L, 12L, WorkspacePermissionEnum.CONTENT_READ);
        clearInvocations(rows);
        assertThatThrownBy(() -> service.detail(context, 71L)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(rows);
    }

    private TbCreativeBriefVersion row(String raw, String hash) throws Exception {
        var input = fixtures.mapper.readValue(raw, CreativeFrozenInputDTO.class);
        var row = new TbCreativeBriefVersion();
        row.setId(71L); row.setWorkspaceId(11L); row.setBriefId(42L); row.setBriefHeadVersion(3L);
        row.setSchemaVersion(input.schemaVersion()); row.setVersionNo(1L);
        row.setContentType(input.input().contentType().getValue()); row.setInputJson(raw); row.setInputHash(hash);
        return row;
    }
}
