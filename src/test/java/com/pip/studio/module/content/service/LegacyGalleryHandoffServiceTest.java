package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.config.redis.LegacyGalleryHandoffCache;
import com.pip.studio.module.content.model.dto.LegacyContentSnapshotDTO;
import com.pip.studio.module.content.model.dto.LegacyGalleryHandoffDTO;
import com.pip.studio.module.content.model.form.LegacyGalleryHandoffForm;
import com.pip.studio.module.content.model.vo.LegacyGalleryHandoffVO;
import com.pip.studio.module.material.model.dto.RegisteredImageSnapshotDTO;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 只验证短期交接身份与恢复边界，不连接 Redis、数据库、模型或平台。 */
@ExtendWith(MockitoExtension.class)
class LegacyGalleryHandoffServiceTest {
    @Mock private WorkspaceService workspaces;
    @Mock private LegacyContentMigrationService legacy;
    @Mock private ImmutableImageService images;
    @Mock private LegacyGalleryHandoffCache cache;
    private final ObjectMapper mapper = new ObjectMapper();
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(11L).operatorUserId(12L).requestSource("test").build();
    private final LegacyGalleryHandoffForm input = new LegacyGalleryHandoffForm(11L, null, "标题", "配文",
            List.of(new LegacyGalleryHandoffForm.Image(32L, "image-a", "A"),
                    new LegacyGalleryHandoffForm.Image(31L, "image-b", "B")));

    @Test
    void stagesAndRestoresExactOrderWithoutNewPermanentWork() {
        when(images.previewRegisteredImage(context, 32L, "image-a"))
                .thenReturn(new RegisteredImageSnapshotDTO(32L, 11L, "a.png", "a", null));
        when(images.previewRegisteredImage(context, 31L, "image-b"))
                .thenReturn(new RegisteredImageSnapshotDTO(31L, 11L, "b.png", "b", null));
        var staged = service().stage(context, input);
        var encoded = ArgumentCaptor.forClass(String.class);
        verify(cache).put(eq(11L), eq(12L), eq(staged.id()), encoded.capture(), eq(Duration.ofHours(2)));
        when(cache.get(11L, 12L, staged.id())).thenReturn(encoded.getValue());

        var restored = service().require(context, staged.id());

        assertThat(restored).isEqualTo(staged);
        assertThat(restored.images()).extracting(LegacyGalleryHandoffDTO.Image::assetId).containsExactly(32L, 31L);
        verifyNoInteractions(legacy);
    }

    @Test
    void differentOperatorCannotReadAnotherSession() {
        var other = context.toBuilder().operatorUserId(13L).build();
        assertThatThrownBy(() -> service().require(other, "786970e7-5833-4d6c-9a54-2d544e9a6fd4"))
                .isInstanceOf(BusinessException.class);
        verify(cache).get(11L, 13L, "786970e7-5833-4d6c-9a54-2d544e9a6fd4");
        verifyNoInteractions(images, legacy);
    }

    @Test
    void expiredSessionDoesNotRecreateWorkOrExtendItsDeadline() throws Exception {
        String id = "786970e7-5833-4d6c-9a54-2d544e9a6fd4";
        var expired = new LegacyGalleryHandoffDTO(id, 11L, 12L, null, null, null, "标题", "配文",
                List.of(new LegacyGalleryHandoffDTO.Image(32L, "image-a", "A")),
                Instant.now().minusSeconds(1).toEpochMilli());
        when(cache.get(11L, 12L, id)).thenReturn(mapper.writeValueAsString(expired));
        assertThatThrownBy(() -> service().require(context, id)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(images, legacy);
    }

    @Test
    void stagesAndRestoresTheExactLegacyBodyRatherThanTheLatestVersion() {
        var original = source("a".repeat(64));
        when(legacy.preview(context, 42L, null)).thenReturn(original);
        when(legacy.preview(context, 42L, 44L)).thenReturn(original);
        when(images.previewRegisteredImage(context, 32L, "image-a"))
                .thenReturn(new RegisteredImageSnapshotDTO(32L, 11L, "a.png", "a", null));
        var staged = service().stage(context, new LegacyGalleryHandoffForm(11L, 42L, "标题", "配文",
                List.of(new LegacyGalleryHandoffForm.Image(32L, "image-a", "A"))));
        var encoded = ArgumentCaptor.forClass(String.class);
        verify(cache).put(eq(11L), eq(12L), eq(staged.id()), encoded.capture(), eq(Duration.ofHours(2)));
        when(cache.get(11L, 12L, staged.id())).thenReturn(encoded.getValue());

        assertThat(service().require(context, staged.id())).isEqualTo(staged);
        assertThat(staged.sourceBodyId()).isEqualTo(44L);
        assertThat(staged.sourceHash()).isEqualTo("a".repeat(64));
        assertThat(LegacyGalleryHandoffVO.from(staged).sourceBodyId()).isEqualTo("44");
        assertThat(LegacyGalleryHandoffVO.from(staged).sourceHash()).isEqualTo("a".repeat(64));
        verify(legacy).preview(context, 42L, 44L);
    }

    @Test
    void changedLegacyBodyCannotBeRestoredAsTheOriginalSource() {
        var original = source("a".repeat(64));
        var changed = source("b".repeat(64));
        when(legacy.preview(context, 42L, null)).thenReturn(original);
        when(legacy.preview(context, 42L, 44L)).thenReturn(changed);
        when(images.previewRegisteredImage(context, 32L, "image-a"))
                .thenReturn(new RegisteredImageSnapshotDTO(32L, 11L, "a.png", "a", null));
        var staged = service().stage(context, new LegacyGalleryHandoffForm(11L, 42L, "标题", "配文",
                List.of(new LegacyGalleryHandoffForm.Image(32L, "image-a", "A"))));
        var encoded = ArgumentCaptor.forClass(String.class);
        verify(cache).put(eq(11L), eq(12L), eq(staged.id()), encoded.capture(), eq(Duration.ofHours(2)));
        when(cache.get(11L, 12L, staged.id())).thenReturn(encoded.getValue());

        assertThatThrownBy(() -> service().require(context, staged.id()))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                        .isEqualTo(Code.CONTENT_REVISION_CONFLICT.getCode()));
    }

    @Test
    void oldSessionWithoutFrozenLegacyBodyRequiresAnewHandoff() throws Exception {
        String id = "786970e7-5833-4d6c-9a54-2d544e9a6fd4";
        var old = new LegacyGalleryHandoffDTO(id, 11L, 12L, 42L, null, null, "标题", "配文",
                List.of(new LegacyGalleryHandoffDTO.Image(32L, "image-a", "A")),
                Instant.now().plusSeconds(60).toEpochMilli());
        var oldJson = (ObjectNode) mapper.valueToTree(old);
        oldJson.remove(List.of("sourceBodyId", "sourceHash"));
        when(cache.get(11L, 12L, id)).thenReturn(oldJson.toString());

        assertThatThrownBy(() -> service().require(context, id)).isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                        .isEqualTo(Code.CONTENT_GALLERY_HANDOFF_EXPIRED.getCode()));
        verifyNoInteractions(legacy, images);
    }

    @Test
    void duplicateRegisteredImageCannotBeStaged() {
        when(images.previewRegisteredImage(eq(context), any(), any()))
                .thenReturn(new RegisteredImageSnapshotDTO(32L, 11L, "a.png", "a", null));
        assertThatThrownBy(() -> service().stage(context, input)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(cache, legacy);
    }

    @Test
    void revokedMaterialPermissionCannotRestoreCachedReferences() {
        when(workspaces.requirePermission(eq(11L), eq(12L), any())).thenAnswer(call -> {
            if (call.getArgument(2) == WorkspacePermissionEnum.MATERIAL_READ) {
                throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
            }
            return null;
        });
        assertThatThrownBy(() -> service().require(context, "786970e7-5833-4d6c-9a54-2d544e9a6fd4"))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(cache, images, legacy);
    }

    private LegacyGalleryHandoffService service() {
        return new LegacyGalleryHandoffService(workspaces, legacy, images, cache, mapper);
    }

    private LegacyContentSnapshotDTO source(String hash) {
        return new LegacyContentSnapshotDTO(11L, 42L, 44L, 1, CreationContentTypeEnum.IMAGE, "",
                hash, "", "", "", "", "", "", List.of(), "", "", null);
    }
}
