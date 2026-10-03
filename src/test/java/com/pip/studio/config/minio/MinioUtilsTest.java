package com.pip.studio.config.minio;

import com.google.common.collect.Multimap;
import io.minio.CreateMultipartUploadResponse;
import io.minio.ListPartsResponse;
import io.minio.ObjectWriteResponse;
import io.minio.PutObjectArgs;
import io.minio.StatObjectResponse;
import io.minio.messages.InitiateMultipartUploadResult;
import io.minio.messages.ListPartsResult;
import io.minio.messages.Part;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MinioUtilsTest {

    @Test
    void publicUrlAndObjectKeyStayInsideMinioMiddleware() {
        MinioUtils minioUtils = minioUtils(mock(PearMinioClient.class));
        String objectKey = "pipfile/100/material/2026/07/10/选题方案.pdf";

        assertThat(minioUtils.publicUrl(objectKey))
                .isEqualTo("/pip-studio/pipfile/100/material/2026/07/10/%E9%80%89%E9%A2%98%E6%96%B9%E6%A1%88.pdf");
        assertThat(minioUtils.objectKey(minioUtils.publicUrl(objectKey))).isEqualTo(objectKey);
        assertThat(minioUtils.objectKey("pip-studio/" + objectKey)).isEqualTo(objectKey);
        assertThat(minioUtils.objectKey(objectKey)).isEqualTo(objectKey);
    }

    @Test
    void objectKeyAcceptsHistoricalPublicDomainAndLeavesUnrelatedUrlsUnresolved() {
        MinioUtils minioUtils = minioUtils(mock(PearMinioClient.class));

        assertThat(minioUtils.objectKey(
                "https://old-files.example.com/archive/pip-studio/pipfile/100/material/report.pdf?download=1"
        )).isEqualTo("pipfile/100/material/report.pdf");
        assertThat(minioUtils.objectKey("https://images.example.com/report.pdf"))
                .isEqualTo("https://images.example.com/report.pdf");
    }

    @Test
    void objectKeyDecodesUriPathsExactlyOnceAndPreservesPlusSigns() {
        MinioUtils utils = minioUtils(mock(PearMinioClient.class));
        String key = "pipfile/100/material/a+b %20 中文.png";

        assertThat(utils.objectKey(utils.publicUrl(key))).isEqualTo(key);
        assertThat(utils.objectKey("/pip-studio/pipfile/100/a+b.png?download=1"))
                .isEqualTo("pipfile/100/a+b.png");
        assertThat(utils.objectKey("https://old-files.example.com/pip-studio/pipfile/100/a+b.png"))
                .isEqualTo("pipfile/100/a+b.png");
        assertThat(utils.objectKey("/unrelated/pip-studio/file.png")).isEqualTo("/unrelated/pip-studio/file.png");
        assertThat(utils.objectKey("//example.com/pip-studio/file.png")).isEqualTo("//example.com/pip-studio/file.png");
        assertThat(utils.objectKey("/pip-studio/%broken")).isEqualTo("/pip-studio/%broken");
    }

    @Test
    void putObjectStoresOriginalFileNameAsUtf8Metadata() throws Exception {
        PearMinioClient client = mock(PearMinioClient.class);
        when(client.bucketExists(any())).thenReturn(true);
        when(client.putObject(any(PutObjectArgs.class))).thenReturn(mock(ObjectWriteResponse.class));

        minioUtils(client).putObject(
                "pipfile/100/material/file.bin",
                "application/octet-stream",
                "原始 文件.bin",
                new ByteArrayInputStream(new byte[]{1}),
                1L
        );

        ArgumentCaptor<PutObjectArgs> argsCaptor = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(client).putObject(argsCaptor.capture());
        assertThat(argsCaptor.getValue().userMetadata().get("x-amz-meta-original-file-name"))
                .containsExactly(encodedFileName("原始 文件.bin"));
    }

    @Test
    void statObjectDecodesOriginalFileNameMetadata() throws Exception {
        PearMinioClient client = mock(PearMinioClient.class);
        StatObjectResponse response = mock(StatObjectResponse.class);
        when(response.contentType()).thenReturn("application/pdf");
        when(response.size()).thenReturn(3L);
        when(response.etag()).thenReturn("etag");
        when(response.userMetadata()).thenReturn(Map.of(
                "original-file-name",
                encodedFileName("原始方案.pdf")
        ));
        when(client.statObject(any())).thenReturn(response);

        MinioUtils.ObjectMetadata metadata = minioUtils(client)
                .statObject("pipfile/100/material/file.pdf");

        assertThat(metadata.originalFileName()).isEqualTo("原始方案.pdf");
    }

    @Test
    void createMultipartUploadUrlReturnsOnePresignedUrlPerPart() throws Exception {
        PearMinioClient client = mock(PearMinioClient.class);
        CreateMultipartUploadResponse response = mock(CreateMultipartUploadResponse.class);
        InitiateMultipartUploadResult result = mock(InitiateMultipartUploadResult.class);
        when(client.bucketExists(any())).thenReturn(true);
        when(response.result()).thenReturn(result);
        when(result.uploadId()).thenReturn("upload-1");
        when(client.createMultipartUpload(
                eq("pip-studio"),
                isNull(),
                eq("pipfile/100/material/file.bin"),
                any(),
                isNull()
        )).thenReturn(response);
        when(client.getPresignedObjectUrl(any()))
                .thenReturn("http://localhost:19000/part-1", "http://localhost:19000/part-2");

        MinioPearVO upload = minioUtils(client).createMultipartUploadUrl(
                2,
                "pipfile/100/material/file.bin",
                "application/octet-stream",
                "原始 文件.bin"
        );

        ArgumentCaptor<Multimap<String, String>> headersCaptor = ArgumentCaptor.forClass(Multimap.class);
        verify(client).createMultipartUpload(
                eq("pip-studio"),
                isNull(),
                eq("pipfile/100/material/file.bin"),
                headersCaptor.capture(),
                isNull()
        );
        assertThat(upload.getFileMinioUrl()).isEqualTo("pipfile/100/material/file.bin");
        assertThat(upload.getUploadId()).isEqualTo("upload-1");
        assertThat(headersCaptor.getValue().get("X-Amz-Meta-Original-File-Name"))
                .containsExactly(encodedFileName("原始 文件.bin"));
        assertThat(upload.getParts())
                .extracting(MinioPearVO.PearUploadData::getParkNum, MinioPearVO.PearUploadData::getUploadUrl)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, "http://localhost:19000/part-1"),
                        org.assertj.core.groups.Tuple.tuple(2, "http://localhost:19000/part-2")
                );
    }

    @Test
    void completeMultipartUsesExactlyTheListedContinuousParts() throws Exception {
        PearMinioClient client = mock(PearMinioClient.class);
        String objectKey = "pipfile/100/material/file.bin";
        ListPartsResponse response = listPartsResponse(
                objectKey,
                "upload-1",
                List.of(new Part(2, "etag-2"), new Part(1, "etag-1"))
        );
        ObjectWriteResponse completed = mock(ObjectWriteResponse.class);
        when(client.listMultipart(
                eq("pip-studio"),
                isNull(),
                eq(objectKey),
                eq(2),
                eq(0),
                eq("upload-1"),
                any(),
                isNull()
        )).thenReturn(response);
        when(completed.bucket()).thenReturn("pip-studio");
        when(completed.object()).thenReturn(objectKey);
        when(client.completeMultipartUpload(
                eq("pip-studio"),
                isNull(),
                eq(objectKey),
                eq("upload-1"),
                any(),
                any(),
                isNull()
        )).thenReturn(completed);

        String result = minioUtils(client).completeMultipart(
                2,
                objectKey,
                "application/octet-stream",
                "upload-1"
        );

        ArgumentCaptor<Part[]> partsCaptor = ArgumentCaptor.forClass(Part[].class);
        verify(client).completeMultipartUpload(
                eq("pip-studio"),
                isNull(),
                eq(objectKey),
                eq("upload-1"),
                partsCaptor.capture(),
                any(),
                isNull()
        );
        assertThat(partsCaptor.getValue())
                .extracting(Part::partNumber, Part::etag)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, "etag-1"),
                        org.assertj.core.groups.Tuple.tuple(2, "etag-2")
                );
        assertThat(result).isEqualTo("/pip-studio/" + objectKey);
    }

    @Test
    void completeMultipartRejectsMissingOrNonContinuousParts() throws Exception {
        PearMinioClient client = mock(PearMinioClient.class);
        String objectKey = "pipfile/100/material/file.bin";
        ListPartsResponse response = listPartsResponse(
                objectKey,
                "upload-1",
                List.of(new Part(2, "etag-2"))
        );
        when(client.listMultipart(
                eq("pip-studio"),
                isNull(),
                eq(objectKey),
                eq(2),
                eq(0),
                eq("upload-1"),
                any(),
                isNull()
        )).thenReturn(response);

        assertThatThrownBy(() -> minioUtils(client).completeMultipart(
                2,
                objectKey,
                "application/octet-stream",
                "upload-1"
        )).isInstanceOf(RuntimeException.class);
    }

    private ListPartsResponse listPartsResponse(String objectKey, String uploadId, List<Part> parts) {
        ListPartsResponse response = mock(ListPartsResponse.class);
        ListPartsResult result = mock(ListPartsResult.class);
        when(response.result()).thenReturn(result);
        when(result.objectName()).thenReturn(objectKey);
        when(result.uploadId()).thenReturn(uploadId);
        when(result.partList()).thenReturn(parts);
        when(result.isTruncated()).thenReturn(false);
        return response;
    }

    private String encodedFileName(String value) {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private MinioUtils minioUtils(PearMinioClient client) {
        MinioConfig config = new MinioConfig();
        config.setUrl("http://localhost:19000");
        config.setPublicUrl("http://cdn.example.com");
        config.setAccessKey("access");
        config.setSecretKey("secret");
        config.setBucket("pip-studio");
        return new MinioUtils(client, config);
    }
}
