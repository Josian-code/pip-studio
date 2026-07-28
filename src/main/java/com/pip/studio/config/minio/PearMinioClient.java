package com.pip.studio.config.minio;

import com.google.common.collect.Multimap;
import io.minio.CreateMultipartUploadResponse;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.ListPartsResponse;
import io.minio.MinioAsyncClient;
import io.minio.MinioClient;
import io.minio.ObjectWriteResponse;
import io.minio.errors.ErrorResponseException;
import io.minio.errors.InsufficientDataException;
import io.minio.errors.InternalException;
import io.minio.errors.InvalidResponseException;
import io.minio.errors.ServerException;
import io.minio.errors.XmlParserException;
import io.minio.messages.Part;

import java.io.IOException;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

/**
 * 分片上传 MinIO 客户端，暴露创建、查询和合并分片所需能力。
 */
public class PearMinioClient extends MinioClient {

    private final MinioAsyncClient multipartClient;
    private final MinioClient presignClient;

    protected PearMinioClient(
            MinioClient minioClient,
            MinioAsyncClient multipartClient,
            MinioClient presignClient
    ) {
        super(minioClient);
        this.multipartClient = multipartClient;
        this.presignClient = presignClient;
    }

    /**
     * 使用浏览器可访问的 MinIO 地址生成预签名 URL。
     */
    @Override
    public String getPresignedObjectUrl(GetPresignedObjectUrlArgs args)
            throws ErrorResponseException, InsufficientDataException, InternalException,
            InvalidKeyException, InvalidResponseException, IOException, NoSuchAlgorithmException,
            XmlParserException, ServerException {
        return presignClient.getPresignedObjectUrl(args);
    }

    /**
     * 创建分片上传任务。
     */
    public CreateMultipartUploadResponse createMultipartUpload(
            String bucketName,
            String region,
            String objectName,
            Multimap<String, String> headers,
            Multimap<String, String> extraQueryParams
    ) throws Exception {
        return await(multipartClient.createMultipartUploadAsync(
                bucketName,
                region,
                objectName,
                headers,
                extraQueryParams
        ));
    }

    /**
     * 查询已上传分片。
     */
    public ListPartsResponse listMultipart(
            String bucketName,
            String region,
            String objectName,
            Integer maxParts,
            Integer partNumberMarker,
            String uploadId,
            Multimap<String, String> extraHeaders,
            Multimap<String, String> extraQueryParams
    ) throws Exception {
        return await(multipartClient.listPartsAsync(
                bucketName,
                region,
                objectName,
                maxParts,
                partNumberMarker,
                uploadId,
                extraHeaders,
                extraQueryParams
        ));
    }

    /**
     * 合并已上传分片。
     */
    public ObjectWriteResponse completeMultipartUpload(
            String bucketName,
            String region,
            String objectName,
            String uploadId,
            Part[] parts,
            Multimap<String, String> extraHeaders,
            Multimap<String, String> extraQueryParams
    ) throws Exception {
        return await(multipartClient.completeMultipartUploadAsync(
                bucketName,
                region,
                objectName,
                uploadId,
                parts,
                extraHeaders,
                extraQueryParams
        ));
    }

    private <T> T await(CompletableFuture<T> future) throws Exception {
        try {
            return future.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ex;
        } catch (ExecutionException ex) {
            if (ex.getCause() instanceof Exception cause) {
                throw cause;
            }
            throw ex;
        }
    }
}
