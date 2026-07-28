package com.pip.studio.config.minio;

import io.minio.MinioAsyncClient;
import io.minio.MinioClient;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MinIO 中间件配置。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "minio")
public class MinioConfig {

    /**
     * 后端访问 MinIO API 的地址。
     */
    private String url = "";

    /**
     * 浏览器访问对象和分片预签名 URL 的地址。
     */
    private String publicUrl = "";

    /**
     * MinIO Access Key。
     */
    private String accessKey = "";

    /**
     * MinIO Secret Key。
     */
    private String secretKey = "";

    /**
     * Pip Studio 使用的默认 Bucket。
     */
    private String bucket = "pip-studio";

    /**
     * 创建支持普通对象和分片上传的 MinIO 客户端。
     *
     * @return MinIO 客户端
     */
    @Bean
    public PearMinioClient createPearMinioClient() {
        String resolvedPublicUrl = publicUrl == null || publicUrl.isBlank() ? url : publicUrl;
        MinioClient minioClient = MinioClient.builder()
                .endpoint(url)
                .credentials(accessKey, secretKey)
                .build();
        MinioAsyncClient multipartClient = MinioAsyncClient.builder()
                .endpoint(url)
                .credentials(accessKey, secretKey)
                .build();
        MinioClient presignClient = MinioClient.builder()
                .endpoint(resolvedPublicUrl)
                .credentials(accessKey, secretKey)
                .build();
        return new PearMinioClient(minioClient, multipartClient, presignClient);
    }
}
