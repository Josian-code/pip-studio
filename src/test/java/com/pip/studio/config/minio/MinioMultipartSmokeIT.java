package com.pip.studio.config.minio;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 本地 MinIO 分片上传联调测试，仅通过 -Dtest=MinioMultipartSmokeIT 显式执行。
 */
class MinioMultipartSmokeIT {

    private static final int MIN_MULTIPART_PART_BYTES = 5 * 1024 * 1024;

    @Test
    void multipartUploadCanPutCompleteReadAndCleanupAgainstLocalMinio() throws Exception {
        MinioConfig config = new MinioConfig();
        config.setUrl("http://localhost:19000");
        config.setPublicUrl("http://localhost:19000");
        config.setAccessKey("pip_studio_minio");
        config.setSecretKey("pip_studio_minio_dev");
        config.setBucket("pip-studio");
        MinioUtils minioUtils = new MinioUtils(config.createPearMinioClient(), config);
        String objectKey = "pipfile/999999/minio-smoke/" + UUID.randomUUID() + ".bin";
        byte[] firstPart = new byte[MIN_MULTIPART_PART_BYTES];
        byte[] secondPart = "pip-studio-minio-smoke".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Arrays.fill(firstPart, (byte) 0x5A);

        try {
            MinioPearVO upload = minioUtils.createMultipartUploadUrl(
                    2,
                    objectKey,
                    "application/octet-stream",
                    "原始分片文件.bin"
            );
            putPart(upload.getParts().get(0).getUploadUrl(), firstPart);
            putPart(upload.getParts().get(1).getUploadUrl(), secondPart);

            String completed = minioUtils.completeMultipart(
                    2,
                    objectKey,
                    "application/octet-stream",
                    upload.getUploadId()
            );
            MinioUtils.ObjectMetadata metadata = minioUtils.statObject(objectKey);

            assertThat(completed).isEqualTo("/pip-studio/" + objectKey);
            assertThat(metadata.sizeBytes()).isEqualTo((long) firstPart.length + secondPart.length);
            assertThat(metadata.contentType()).isEqualTo("application/octet-stream");
            assertThat(metadata.originalFileName()).isEqualTo("原始分片文件.bin");
            try (InputStream input = minioUtils.getObject(objectKey)) {
                byte[] content = input.readAllBytes();
                assertThat(content).hasSize(firstPart.length + secondPart.length);
                assertThat(content[0]).isEqualTo((byte) 0x5A);
                assertThat(Arrays.copyOfRange(content, firstPart.length, content.length))
                        .containsExactly(secondPart);
            }
        } finally {
            minioUtils.removeObject(objectKey);
        }
    }

    private void putPart(String uploadUrl, byte[] bytes) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(uploadUrl))
                .timeout(Duration.ofSeconds(30))
                .PUT(HttpRequest.BodyPublishers.ofByteArray(bytes))
                .build();
        HttpResponse<Void> response = HttpClient.newHttpClient().send(
                request,
                HttpResponse.BodyHandlers.discarding()
        );
        assertThat(response.statusCode()).isBetween(200, 299);
    }
}
