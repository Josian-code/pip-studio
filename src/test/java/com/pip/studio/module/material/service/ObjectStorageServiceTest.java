package com.pip.studio.module.material.service;

import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.minio.MinioUtils;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ObjectStorageServiceTest {

    @Test
    void uploadBytesBuildsMaterialStoredObjectAndDelegatesToMinio() throws Exception {
        MinioUtils minioUtils = mock(MinioUtils.class);
        ObjectStorageService service = service(minioUtils);
        byte[] bytes = new byte[]{1, 2, 3};
        doAnswer(invocation -> {
            InputStream input = invocation.getArgument(2);
            input.transferTo(java.io.OutputStream.nullOutputStream());
            return null;
        }).when(minioUtils).putObject(
                any(String.class),
                eq("image/png"),
                any(InputStream.class),
                eq(3L)
        );

        ObjectStorageService.StoredObject result = service.uploadBytes(
                100L,
                "Stickers/Generated",
                "image.png",
                "image/png",
                bytes
        );

        verify(minioUtils).putObject(
                startsWith("pipfile/100/stickers/generated/"),
                eq("image/png"),
                any(InputStream.class),
                eq(3L)
        );
        assertThat(result.storageKind()).isEqualTo("object_storage");
        assertThat(result.storageKey())
                .matches("pipfile/100/stickers/generated/\\d{4}/\\d{2}/\\d{2}/[0-9a-f-]+-image\\.png");
        assertThat(result.publicUrl())
                .matches("http://cdn\\.example\\.com/pip-studio/pipfile/100/stickers/generated/\\d{4}/\\d{2}/\\d{2}/[0-9a-f-]+-image\\.png");
        assertThat(result.fileName()).matches("[0-9a-f-]+-image\\.png");
        assertThat(result.contentType()).isEqualTo("image/png");
        assertThat(result.sizeBytes()).isEqualTo(3L);
        assertThat(result.checksum()).isEqualTo("039058c6f2c0cb492c533b0a4d14ef77cc0f78abccced5287d84a1a2011cfb81");
    }

    @Test
    void uploadBytesRejectsMissingWorkspaceOwnership() throws Exception {
        ObjectStorageService service = service(mock(MinioUtils.class));

        assertThatThrownBy(() -> service.uploadBytes(
                null,
                "material",
                "image.png",
                "image/png",
                new byte[]{1}
        ))
                .isInstanceOf(BusinessException.class)
                .hasMessage("对象存储必须指定有效的工作空间");
    }

    @Test
    void objectStorageReferencesOnlyAcceptCurrentProjectPrefix() throws Exception {
        ObjectStorageService service = service(mock(MinioUtils.class));

        assertThat(service.isObjectStorageReference(
                "http://cdn.example.com/pip-studio/pipfile/100/material/2026/07/10/image.png"
        )).isTrue();
        assertThat(service.isObjectStorageReference(
                "http://cdn.example.com/pip-studio/workspaces/100/material/2026/07/image.png"
        )).isFalse();
        assertThat(service.isObjectStorageReference(
                "workspaces/100/material/2026/07/image.png"
        )).isFalse();
        assertThat(service.previewUrl(
                100L,
                "pipfile/100/material/2026/07/10/image.png"
        )).isEqualTo("http://cdn.example.com/pip-studio/pipfile/100/material/2026/07/10/image.png");
        assertThatThrownBy(() -> service.previewUrl(
                200L,
                "pipfile/100/material/2026/07/10/image.png"
        )).isInstanceOf(BusinessException.class);
    }

    @Test
    void storageKeyAcceptsPreviousPublicDomainWhenBucketAndWorkspaceMatch() throws Exception {
        ObjectStorageService service = service(mock(MinioUtils.class));

        assertThat(service.storageKey(
                100L,
                "https://old-files.example.com/archive/pip-studio/pipfile/100/material/2026/07/10/report.pdf?download=1#preview"
        )).isEqualTo("pipfile/100/material/2026/07/10/report.pdf");
    }

    @Test
    void embeddedReferencesPersistAsKeysAndResolveWithCurrentPublicEndpoint() throws Exception {
        ObjectStorageService service = service(mock(MinioUtils.class));
        String publicUrl = "https://old-files.example.com/pip-studio/pipfile/100/content/2026/07/10/%E9%85%8D%E5%9B%BE.png";
        String html = "<p><img src=\"" + publicUrl + "\"></p>";
        String stored = service.normalizeStorageReferences(100L, html);

        assertThat(stored).isEqualTo("<p><img src=\"pipfile/100/content/2026/07/10/配图.png\"></p>");
        assertThat(service.resolvePublicReferences(100L, stored))
                .isEqualTo("<p><img src=\"http://cdn.example.com/pip-studio/pipfile/100/content/2026/07/10/%E9%85%8D%E5%9B%BE.png\"></p>");
    }

    @Test
    void embeddedReferenceConversionLeavesExternalAndOtherWorkspaceUrlsUntouched() throws Exception {
        ObjectStorageService service = service(mock(MinioUtils.class));
        String source = """
                {"external":"https://images.example.com/a.png","other":"https://old-files.example.com/pip-studio/pipfile/200/material/2026/07/10/a.png"}
                """.strip();

        assertThat(service.normalizeStorageReferences(100L, source)).isEqualTo(source);
    }

    @Test
    void openObjectReturnsStreamAndMetadataForCurrentWorkspace() throws Exception {
        MinioUtils minioUtils = mock(MinioUtils.class);
        ObjectStorageService service = service(minioUtils);
        String fileUrl = "http://cdn.example.com/pip-studio/pipfile/100/material/2026/07/10/report.pdf";
        byte[] bytes = new byte[]{4, 5, 6};
        when(minioUtils.statObject("pipfile/100/material/2026/07/10/report.pdf"))
                .thenReturn(new MinioUtils.ObjectMetadata("application/pdf", bytes.length, "etag"));
        when(minioUtils.getObject("pipfile/100/material/2026/07/10/report.pdf"))
                .thenReturn(new ByteArrayInputStream(bytes));

        ObjectStorageService.StoredObjectResource result = service.openObject(100L, fileUrl);

        assertThat(result.fileName()).isEqualTo("report.pdf");
        assertThat(result.contentType()).isEqualTo("application/pdf");
        assertThat(result.sizeBytes()).isEqualTo(3L);
        assertThat(result.inputStream().readAllBytes()).containsExactly(bytes);
    }

    @Test
    void readUtf8TextReturnsCurrentWorkspaceContent() throws Exception {
        MinioUtils minioUtils = mock(MinioUtils.class);
        ObjectStorageService service = service(minioUtils);
        String storageKey = "pipfile/100/inspiration/subscription-content/2026/07/12/article.html";
        byte[] bytes = "<p>订阅正文</p>".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        when(minioUtils.statObject(storageKey))
                .thenReturn(new MinioUtils.ObjectMetadata("text/html; charset=utf-8", bytes.length, "etag"));
        when(minioUtils.getObject(storageKey))
                .thenReturn(new ByteArrayInputStream(bytes));

        assertThat(service.readUtf8Text(100L, storageKey, 1024L)).isEqualTo("<p>订阅正文</p>");
    }

    @Test
    void readUtf8TextRejectsContentOverLimit() throws Exception {
        MinioUtils minioUtils = mock(MinioUtils.class);
        ObjectStorageService service = service(minioUtils);
        String storageKey = "pipfile/100/inspiration/subscription-content/2026/07/12/article.html";
        when(minioUtils.statObject(storageKey))
                .thenReturn(new MinioUtils.ObjectMetadata("text/html; charset=utf-8", 2048L, "etag"));

        assertThatThrownBy(() -> service.readUtf8Text(100L, storageKey, 1024L))
                .isInstanceOf(BusinessException.class)
                .hasMessage("对象正文超过单次阅读上限");
    }

    @Test
    void readUtf8TextRejectsOtherWorkspaceKey() throws Exception {
        ObjectStorageService service = service(mock(MinioUtils.class));

        assertThatThrownBy(() -> service.readUtf8Text(
                100L,
                "pipfile/200/inspiration/subscription-content/2026/07/12/article.html",
                1024L
        )).isInstanceOf(BusinessException.class);
    }

    @Test
    void readTrustedUtf8TextReturnsAuthorizedSystemContent() throws Exception {
        MinioUtils minioUtils = mock(MinioUtils.class);
        ObjectStorageService service = service(minioUtils);
        String storageKey = "pipfile/1101000000000101/inspiration/subscription-content/2026/07/12/article.md";
        byte[] bytes = "# System feed".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        when(minioUtils.statObject(storageKey))
                .thenReturn(new MinioUtils.ObjectMetadata("text/markdown; charset=utf-8", bytes.length, "etag"));
        when(minioUtils.getObject(storageKey))
                .thenReturn(new ByteArrayInputStream(bytes));

        assertThat(service.readTrustedUtf8Text(storageKey, 1024L)).isEqualTo("# System feed");
    }

    @Test
    void deleteTrustedObjectDelegatesStableDatabaseKeyToMinio() throws Exception {
        MinioUtils minioUtils = mock(MinioUtils.class);
        ObjectStorageService service = service(minioUtils);
        String storageKey = "pipfile/1101000000000101/inspiration/subscription-content/2026/07/12/article.md";
        when(minioUtils.removeObject(storageKey)).thenReturn(true);

        service.deleteTrustedObject(storageKey);

        verify(minioUtils).removeObject(storageKey);
    }

    @Test
    void uploadBytesKeepsUnicodeFileNameAndEncodesPublicUrl() throws Exception {
        MinioUtils minioUtils = mock(MinioUtils.class);
        ObjectStorageService service = service(minioUtils);
        doAnswer(invocation -> {
            InputStream input = invocation.getArgument(2);
            input.transferTo(java.io.OutputStream.nullOutputStream());
            return null;
        }).when(minioUtils).putObject(
                any(String.class),
                eq("application/pdf"),
                any(InputStream.class),
                eq(1L)
        );

        ObjectStorageService.StoredObject result = service.uploadBytes(
                100L,
                "material",
                "选题方案.pdf",
                "application/pdf",
                new byte[]{1}
        );

        assertThat(result.fileName()).endsWith("-选题方案.pdf");
        assertThat(result.publicUrl()).contains("%E9%80%89%E9%A2%98%E6%96%B9%E6%A1%88.pdf");
    }

    @Test
    void createStorageKeyBuildsWorkspaceScopedStableKey() {
        MinioUtils minioUtils = mock(MinioUtils.class);
        ObjectStorageService service = service(minioUtils);

        String result = service.createStorageKey(
                100L,
                "material",
                "报告 2026.pdf"
        );

        assertThat(result)
                .matches("pipfile/100/material/\\d{4}/\\d{2}/\\d{2}/[0-9a-f-]+-报告-2026\\.pdf");
    }

    private ObjectStorageService service(MinioUtils minioUtils) {
        lenient().when(minioUtils.publicUrl(any(String.class)))
                .thenAnswer(invocation -> publicUrl(invocation.getArgument(0)));
        lenient().when(minioUtils.objectKey(any(String.class)))
                .thenAnswer(invocation -> objectKey(invocation.getArgument(0)));
        return new ObjectStorageService(minioUtils);
    }

    private String publicUrl(String objectKey) {
        return "http://cdn.example.com/pip-studio/" + java.util.Arrays.stream(objectKey.split("/"))
                .map(part -> URLEncoder.encode(part, StandardCharsets.UTF_8).replace("+", "%20"))
                .collect(java.util.stream.Collectors.joining("/"));
    }

    private String objectKey(String value) {
        String text = value == null ? "" : value.trim();
        if (text.isBlank()) {
            return null;
        }
        try {
            URI uri = URI.create(text);
            if ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme())) {
                String marker = "/pip-studio/";
                int markerIndex = uri.getRawPath().indexOf(marker);
                return markerIndex < 0
                        ? null
                        : java.net.URLDecoder.decode(
                                uri.getRawPath().substring(markerIndex + marker.length()),
                                StandardCharsets.UTF_8
                        );
            }
        } catch (Exception ignored) {
            return null;
        }
        return text.startsWith("pip-studio/") ? text.substring("pip-studio/".length()) : text;
    }
}
