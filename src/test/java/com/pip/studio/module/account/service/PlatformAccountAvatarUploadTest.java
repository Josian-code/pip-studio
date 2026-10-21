package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountIdentityDTO;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.material.service.MaterialImageInspectionService;
import com.pip.studio.module.material.service.MediaStorageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PlatformAccountAvatarUploadTest {
    private final PlatformAccountIdentityService identities = mock(PlatformAccountIdentityService.class);
    private final WorkspaceService workspaces = mock(WorkspaceService.class);
    private final MediaStorageService storage = mock(MediaStorageService.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(100L).operatorUserId(7L).build();
    private final PlatformAccountAvatarService service = new PlatformAccountAvatarService(
            identities, workspaces, new MaterialImageInspectionService(), storage, audit);

    @Test
    void checksPermissionAndAccountOwnershipBeforeReadingOrStoringFile() {
        doThrow(new BusinessException(Code.ACCOUNT_RECORD_INVALID)).when(workspaces)
                .requirePermission(100L, 7L, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        assertThatThrownBy(() -> service.upload(context, 200L, null)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(identities, storage, audit);

        reset(workspaces);
        when(identities.snapshot(context, 200L)).thenThrow(new BusinessException(Code.ACCOUNT_RECORD_INVALID));
        assertThatThrownBy(() -> service.upload(context, 200L, null)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(storage, audit);
    }

    @Test
    void rejectsEmptyOversizedAndFakeImagesWithoutStorage() {
        assertThatThrownBy(() -> service.upload(context, 200L, null)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.upload(context, 200L,
                new MockMultipartFile("file", "big.png", "image/png", new byte[2 * 1024 * 1024 + 1])))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.upload(context, 200L,
                new MockMultipartFile("file", "fake.png", "image/png", "<svg/>".getBytes(java.nio.charset.StandardCharsets.UTF_8))))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(storage, audit);
    }

    @Test
    void storesInspectedImageWithGeneratedFilenameAndLeavesAccountUnchanged() throws Exception {
        when(identities.snapshot(context, 200L)).thenReturn(new PlatformAccountIdentityDTO(
                200L, 100L, 3L, "wechat_mp", "名称", "", "", "unknown", 1, null,
                "unconfigured", 0, List.of(), null, null, false));
        byte[] bytes = png();
        when(storage.storeMediaBytes(eq(100L), eq("accountAvatar"), anyString(), eq(bytes), eq("image/png")))
                .thenReturn(new MediaStorageService.StoredMedia("https://images.example/avatar.png", "minio", "key", "hash", (long) bytes.length, "image/png"));

        assertThat(service.upload(context, 200L, new MockMultipartFile("file", "../../name.jpg", "image/jpeg", bytes)))
                .isEqualTo("https://images.example/avatar.png");
        verify(storage).storeMediaBytes(eq(100L), eq("accountAvatar"), matches("[a-f0-9-]+\\.png"), eq(bytes), eq("image/png"));
        verify(identities).snapshot(context, 200L);
        verifyNoMoreInteractions(identities);
        verify(audit).recordWorkspaceAction(eq(context), eq("platform_account"), eq(200L),
                eq("account.record.avatar.upload"), isNull(), isNull(), argThat(value -> value.path("sizeBytes").asInt() == bytes.length));
    }

    @Test
    void missingStorageUrlIsAnUploadFailure() throws Exception {
        when(storage.storeMediaBytes(eq(100L), eq("accountAvatar"), anyString(), any(), eq("image/png")))
                .thenReturn(new MediaStorageService.StoredMedia("", "", "", "", 0L, ""));
        var file = new MockMultipartFile("file", "avatar.png", "image/png", png());
        assertThatThrownBy(() -> service.upload(context, 200L, file)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.OBJECT_STORAGE_UPLOAD_FAILED.getCode());
        verifyNoInteractions(audit);
    }

    private byte[] png() throws Exception {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", output);
        return output.toByteArray();
    }
}
