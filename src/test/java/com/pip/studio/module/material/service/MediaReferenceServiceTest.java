package com.pip.studio.module.material.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MediaReferenceServiceTest {

    @TempDir
    private Path mediaRoot;

    @Mock
    private ObjectStorageService objectStorageService;

    @Test
    void resolvesObjectStorageReferenceToTempFile() throws Exception {
        Path tempObjectFile = mediaRoot.resolve("object-temp.webp");
        Files.write(tempObjectFile, new byte[]{1, 2, 3});
        String objectUrl = "http://localhost:19000/pip-studio/pipfile/100/stickers/2026/07/10/image.webp?x=1#hash";
        when(objectStorageService.isObjectStorageReference(objectUrl)).thenReturn(true);
        when(objectStorageService.downloadToTempFile(objectUrl, ".webp")).thenReturn(tempObjectFile);

        Path result = service().resolveMediaPath(objectUrl);

        assertThat(result).isEqualTo(tempObjectFile);
    }

    @Test
    void identifiesManagedMediaReferences() throws Exception {
        String objectUrl = "http://localhost:19000/pip-studio/pipfile/100/stickers/2026/07/10/image.webp";
        when(objectStorageService.isObjectStorageReference(anyString()))
                .thenAnswer(invocation -> objectUrl.equals(invocation.getArgument(0)));

        MediaReferenceService service = service();

        assertThat(service.isManagedMediaReference("/material/stickers/test.png")).isFalse();
        assertThat(service.isManagedMediaReference(objectUrl)).isTrue();
        assertThat(service.isManagedMediaReference("https://cdn.example.com/test.png")).isFalse();
    }

    @Test
    void deletesTemporaryObjectFileOnlyWhenRecognized() throws Exception {
        Path tempObjectFile = mediaRoot.resolve("pip-studio-object-test.png");
        Files.write(tempObjectFile, new byte[]{1});
        when(objectStorageService.isTempObjectFile(tempObjectFile)).thenReturn(true);

        service().deleteTemporaryObjectFile(tempObjectFile);

        assertThat(Files.exists(tempObjectFile)).isFalse();
        verify(objectStorageService).isTempObjectFile(tempObjectFile);
    }

    @Test
    void rejectsNonObjectStorageReference() {
        assertThatThrownBy(() -> service().resolveMediaPath("/material/stickers/test.png"))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.MEDIA_FILE_INVALID.getCode());
    }

    private MediaReferenceService service() {
        return new MediaReferenceService(objectStorageService);
    }
}
