package com.pip.studio.module.material.service;

import com.pip.studio.module.material.service.MediaStorageService.StoredMedia;
import com.pip.studio.module.material.service.ObjectStorageService.StoredObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MediaStorageServiceTest {

    @Mock
    private ObjectStorageService objectStorageService;

    @Test
    void uploadsBytesToObjectStorage() {
        byte[] bytes = new byte[]{1, 2, 3};
        when(objectStorageService.uploadBytes(
                eq(100L),
                eq("stickers/generatedStickerImage"),
                eq("image.png"),
                eq("image/png"),
                eq(bytes)
        ))
                .thenReturn(new StoredObject(
                        "object_storage",
                        "pipfile/100/stickers/generated-sticker-image/2026/07/10/object-image.png",
                        "http://localhost:19000/pip-studio/pipfile/100/stickers/generated-sticker-image/2026/07/10/object-image.png",
                        "image.png",
                        "image/png",
                        3L,
                        "sha256-value"
                ));

        StoredMedia result = service().storeMediaBytes(
                100L,
                "stickers/generatedStickerImage",
                "image.png",
                bytes,
                "image/png"
        );

        assertThat(result.publicUrl()).isEqualTo("http://localhost:19000/pip-studio/pipfile/100/stickers/generated-sticker-image/2026/07/10/object-image.png");
        assertThat(result.storageKind()).isEqualTo("object_storage");
        assertThat(result.storageKey()).isEqualTo("pipfile/100/stickers/generated-sticker-image/2026/07/10/object-image.png");
        assertThat(result.checksum()).isEqualTo("sha256-value");
        assertThat(result.sizeBytes()).isEqualTo(3L);
        assertThat(result.contentType()).isEqualTo("image/png");
    }

    @Test
    void returnsEmptyResultForNullBytes() {
        StoredMedia result = service().storeMediaBytes(100L, "articleInlineUpload", "missing.png", null, "image/png");

        assertThat(result.publicUrl()).isBlank();
        assertThat(result.storageKind()).isBlank();
        assertThat(result.storageKey()).isBlank();
        assertThat(result.sizeBytes()).isZero();
        verify(objectStorageService, never()).uploadBytes(eq(100L), eq("articleInlineUpload"), eq("missing.png"), eq("image/png"), eq(null));
    }

    private MediaStorageService service() {
        return new MediaStorageService(objectStorageService);
    }
}
