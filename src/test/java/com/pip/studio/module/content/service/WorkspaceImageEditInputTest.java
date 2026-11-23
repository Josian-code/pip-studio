package com.pip.studio.module.content.service;

import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import com.pip.studio.common.enums.*;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.ai.model.dto.*;
import com.pip.studio.module.ai.service.*;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.content.mapper.TbContentImageEditInputMapper;
import com.pip.studio.module.content.model.dto.*;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 新准备只冻结用户图片配置；既有托管冻结JSON继续保持原编码。 */
class WorkspaceImageEditInputTest {
    @Test void freezesWorkspaceDefaultAndSavedBaseWithoutManagedPriceOrWallet() {
        try (var fixture = new Fixture()) {
            when(fixture.selections.workspaceDefault(fixture.context, CreationModelRoleEnum.IMAGE)).thenReturn(model());
            var input = fixture.service.compile(fixture.context, fixture.intent(false));

            assertThat(input.schemaVersion()).isEqualTo(2);
            assertThat(input.usesWorkspaceModel()).isTrue();
            assertThat(input.imageInput()).isNull();
            assertThat(input.maximumQuotaUnits()).isNull();
            assertThat(input.workspaceImageInput().model()).isEqualTo(model());
            assertThat(input.baseBodyHash()).isEqualTo(fixture.base.bodyHash());
            assertThat(input.imageInputHash()).isEqualTo(fixture.workspaceModels.inputHash(input.workspaceImageInput()));
            verifyNoInteractions(fixture.quotes, fixture.quota, fixture.runtime, fixture.commands);
            verify(fixture.selections, never()).preview(any(), any(), any(), any());
        }
    }

    @Test void missingDefaultAndReferenceRequestsDoNotFallBackToManagedModel() {
        try (var fixture = new Fixture()) {
            when(fixture.selections.workspaceDefault(fixture.context, CreationModelRoleEnum.IMAGE)).thenReturn(
                    new ModelSelectionPreviewDTO(CreationModelRoleEnum.IMAGE, CreationModelSourceEnum.WORKSPACE,
                            null, null, null, "", "", null, ModelSelectionReasonEnum.DEFAULT_MISSING, "", null, null));
            assertThatThrownBy(() -> fixture.service.compile(fixture.context, fixture.intent(false)))
                    .isInstanceOf(BusinessException.class);
            assertThatThrownBy(() -> fixture.service.compile(fixture.context, fixture.intent(true)))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("仅支持文字生图");
            verifyNoInteractions(fixture.quotes, fixture.quota, fixture.runtime, fixture.commands);
        }
    }

    @Test void legacyFrozenInputDoesNotAcquireNewFieldsOrChangeItsModelSource() throws Exception {
        try (var fixture = new ContentProductionFixtures()) {
            var legacy = new ContentImageEditFrozenInputDTO(1, 11L, 21L, 41L, 2L, 3L, "a".repeat(64),
                    null, null, "原图片", 1024, 1024, false,
                    new ManagedImageStepInputDTO(1, 31L, "b".repeat(64), "原图片", "1024x1024"),
                    "c".repeat(64), BigDecimal.TEN);
            var json = fixture.mapper.writeValueAsString(legacy);
            assertThat(json).doesNotContain("workspaceImageInput", "usesWorkspaceModel");
            assertThat(fixture.mapper.readValue(json, ContentImageEditFrozenInputDTO.class)).isEqualTo(legacy);
            assertThat(legacy.usesWorkspaceModel()).isFalse();
        }
    }

    private static ModelSelectionPreviewDTO model() {
        return new ModelSelectionPreviewDTO(CreationModelRoleEnum.IMAGE, CreationModelSourceEnum.WORKSPACE,
                21L, 3L, "a".repeat(64), "用户图片模型", "model", ModelConnectionProtocolEnum.IMAGE_OPENAI,
                ModelSelectionReasonEnum.CONFIGURED, "", null, null);
    }

    private static class Fixture implements AutoCloseable {
        final ContentProductionFixtures documents = new ContentProductionFixtures();
        final ContentRevisionService revisions = mock(ContentRevisionService.class);
        final CreationModelSelectionService selections = mock(CreationModelSelectionService.class);
        final ManagedImageStepQuoteService quotes = mock(ManagedImageStepQuoteService.class);
        final CreationQuotaService quota = mock(CreationQuotaService.class);
        final ImageModelRuntimeService runtime = mock(ImageModelRuntimeService.class);
        final CommandService commands = mock(CommandService.class);
        final WorkspaceImageModelInvocationService workspaceModels = new WorkspaceImageModelInvocationService(selections,
                runtime, mock(ImmutableImageService.class), mock(JobService.class), documents.validation.getValidator());
        final WorkspaceRequestContext context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();
        final ContentDocumentDTO document = new ContentDocumentDTO(3, CreationContentTypeEnum.ARTICLE, "richArticle", "标题", "", "",
                List.of(), JsonPayloads.parseJson("{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\"}]}"));
        final ContentRevisionDTO base = new ContentRevisionDTO(21L, 41L, 11L, null, null, 1, 3L,
                ContentRevisionStatusEnum.WORKING, documents.documents.hash(documents.documents.encode(document)), null, null, null, document, null);
        final ContentImageEditInputService service = new ContentImageEditInputService(mock(TbContentImageEditInputMapper.class),
                revisions, mock(ContentImageSelectionPatchService.class), documents.documents, mock(ContentDocumentMediaService.class),
                selections, quotes, workspaceModels, commands, quota, mock(WorkspaceService.class),
                mock(IdentifierGenerator.class), documents.mapper, documents.validation.getValidator());

        Fixture() {
            when(revisions.workspace(context, 21L)).thenReturn(new ContentRevisionWorkspaceDTO(21L, 11L, 2L, null,
                    CreationContentTypeEnum.ARTICLE, "richArticle", null, base, null));
        }
        ContentImageEditIntentDTO intent(boolean reference) {
            var target = new ContentImageEditTargetDTO(ContentImageEditOperationEnum.SET_COVER, ContentMediaRoleEnum.COVER,
                    null, null, null, reference ? 71L : null);
            return new ContentImageEditIntentDTO(11L, new ContentImageEditSelectionDTO(21L, 41L, 2L, 3L, base.bodyHash(), target),
                    "一张图片", 1024, 1024, reference, "00000000-0000-0000-0000-000000000001");
        }
        @Override public void close() { documents.close(); }
    }
}
