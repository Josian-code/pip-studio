package com.pip.studio.module.material.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.material.mapper.TbMediaAssetMapper;
import com.pip.studio.module.material.model.dto.MaterialFrozenImageRefDTO;
import com.pip.studio.module.material.model.dto.MaterialImageInspectionDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 参考图调用前的 Workspace 和冻结字节边界，不打开数据库或调用模型。 */
class MaterialCreationReferenceServiceTest {
    private final WorkspaceService workspace = mock(WorkspaceService.class);
    private final ObjectStorageService storage = mock(ObjectStorageService.class);
    private final MaterialImageInspectionService inspector = mock(MaterialImageInspectionService.class);
    private final MaterialCreationReferenceService service = new MaterialCreationReferenceService(
            workspace, mock(TbMediaAssetMapper.class), storage, inspector);
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(100L).operatorUserId(9L).build();
    private final byte[] image = new byte[] { 1, 2, 3, 4 };

    @Test
    void readsOnlyTheExactFrozenSnapshotAfterPermissionCheck() {
        var reference = reference(100L, image);
        stored(reference, image, "image/png");
        when(inspector.inspect(image)).thenReturn(new MaterialImageInspectionDTO("image/png", "png", 2, 2));

        assertThat(service.readFrozenImage(context, reference)).containsExactly(image);
        verify(workspace).requirePermission(100L, 9L, WorkspacePermissionEnum.MATERIAL_READ);
        verify(storage).openObject(100L, reference.storageKey());
    }

    @Test
    void refusesForeignWorkspaceKeyBeforeOpeningStorage() {
        assertThatThrownBy(() -> service.readFrozenImage(context, reference(200L, image)))
                .isInstanceOf(BusinessException.class);
        verify(storage, never()).openObject(any(), any());
    }

    @Test
    void refusesRevokedPermissionBeforeOpeningStorage() {
        doThrow(BusinessException.class).when(workspace)
                .requirePermission(100L, 9L, WorkspacePermissionEnum.MATERIAL_READ);

        assertThatThrownBy(() -> service.readFrozenImage(context, reference(100L, image)))
                .isInstanceOf(BusinessException.class);
        verify(storage, never()).openObject(any(), any());
    }

    @Test
    void refusesChangedBytesEvenWhenObjectMetadataStillMatches() {
        var reference = reference(100L, image);
        var tampered = Arrays.copyOf(image, image.length);
        tampered[0] ^= 1;
        stored(reference, tampered, "image/png");

        assertThatThrownBy(() -> service.readFrozenImage(context, reference))
                .isInstanceOf(BusinessException.class);
        verify(inspector, never()).inspect(any());
    }

    @Test
    void refusesChangedMediaTypeOrDimensions() {
        var reference = reference(100L, image);
        stored(reference, image, "image/jpeg");
        assertThatThrownBy(() -> service.readFrozenImage(context, reference))
                .isInstanceOf(BusinessException.class);

        stored(reference, image, "image/png");
        when(inspector.inspect(image)).thenReturn(new MaterialImageInspectionDTO("image/png", "png", 3, 2));
        assertThatThrownBy(() -> service.readFrozenImage(context, reference))
                .isInstanceOf(BusinessException.class);
    }

    private MaterialFrozenImageRefDTO reference(Long workspaceId, byte[] bytes) {
        return new MaterialFrozenImageRefDTO(0, "pipfile/" + workspaceId + "/creation-source/2026/09/26/ref.png",
                DigestUtil.sha256Hex(bytes), "image/png", bytes.length, 2, 2);
    }

    private void stored(MaterialFrozenImageRefDTO reference, byte[] bytes, String contentType) {
        when(storage.openObject(eq(100L), eq(reference.storageKey())))
                .thenAnswer(ignored -> new ObjectStorageService.StoredObjectResource(
                        new ByteArrayInputStream(bytes), "ref.png", contentType, bytes.length));
    }
}
