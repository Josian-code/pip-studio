package com.pip.studio.config.minio;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import io.minio.BucketExistsArgs;
import io.minio.CreateMultipartUploadResponse;
import io.minio.GetObjectArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.ListPartsResponse;
import io.minio.MakeBucketArgs;
import io.minio.ObjectWriteResponse;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import io.minio.http.Method;
import io.minio.messages.ListPartsResult;
import io.minio.messages.Part;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * MinIO 工具类。
 */
@Component
@RequiredArgsConstructor
public class MinioUtils {

    /**
     * 分片预签名 URL 有效期。
     */
    private static final int MULTIPART_URL_EXPIRY_DAYS = 1;
    /**
     * MinIO 用户元数据中的原始文件名字段。
     */
    private static final String ORIGINAL_FILE_NAME_METADATA = "original-file-name";
    /**
     * S3 请求头中的原始文件名元数据字段。
     */
    private static final String ORIGINAL_FILE_NAME_HEADER = "X-Amz-Meta-Original-File-Name";

    private final PearMinioClient minioClient;
    private final MinioConfig minioConfig;

    /**
     * 判断 Bucket 是否存在。
     *
     * @param bucketName Bucket 名称
     * @return 是否存在
     */
    public Boolean bucketExists(String bucketName) {
        try {
            return minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucketName).build());
        } catch (Exception ex) {
            throw new RuntimeException("检查 Bucket 是否存在失败", ex);
        }
    }

    /**
     * 创建 Bucket。
     *
     * @param bucketName Bucket 名称
     */
    public void createBucket(String bucketName) {
        if (bucketExists(bucketName)) {
            return;
        }
        try {
            minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucketName).build());
        } catch (Exception ex) {
            throw new RuntimeException("创建 Bucket 失败", ex);
        }
    }

    /**
     * 上传 MultipartFile 到默认 Bucket。
     *
     * @param objectName 对象名称
     * @param file       文件
     * @return 包含 Bucket 的相对文件 URL
     */
    public String putObject(String objectName, MultipartFile file) {
        String targetObjectName = getTimeFileName(objectName);
        try (InputStream input = file.getInputStream()) {
            return putObject(
                    targetObjectName,
                    file.getContentType(),
                    file.getOriginalFilename(),
                    input,
                    file.getSize()
            );
        } catch (IOException ex) {
            throw new RuntimeException("获取文件流失败", ex);
        }
    }

    /**
     * 按指定对象 Key 上传输入流，不修改对象 Key。
     *
     * @param objectName 对象 Key
     * @param contentType 内容类型
     * @param stream 文件流
     * @param sizeBytes 文件字节大小
     * @return 包含 Bucket 的相对文件 URL
     */
    public String putObject(
            String objectName,
            String contentType,
            InputStream stream,
            long sizeBytes
    ) {
        return putObject(objectName, contentType, null, stream, sizeBytes);
    }

    /**
     * 按指定对象 Key 上传输入流，并保存原始文件名元数据。
     *
     * @param objectName 对象 Key
     * @param contentType 内容类型
     * @param originalFileName 用户上传时的原始文件名
     * @param stream 文件流
     * @param sizeBytes 文件字节大小
     * @return 包含 Bucket 的相对文件 URL
     */
    public String putObject(
            String objectName,
            String contentType,
            String originalFileName,
            InputStream stream,
            long sizeBytes
    ) {
        createBucket(bucket());
        try {
            PutObjectArgs.Builder builder = PutObjectArgs.builder()
                    .bucket(bucket())
                    .object(objectName)
                    .contentType(contentType)
                    .stream(stream, sizeBytes, -1);
            String encodedOriginalFileName = encodeOriginalFileName(originalFileName);
            if (!encodedOriginalFileName.isBlank()) {
                builder.userMetadata(Map.of(ORIGINAL_FILE_NAME_METADATA, encodedOriginalFileName));
            }
            minioClient.putObject(builder.build());
            return relativeFileUrl(objectName);
        } catch (Exception ex) {
            throw new RuntimeException("文件流上传失败", ex);
        }
    }

    /**
     * 将受控证据原件写入独立私有 Bucket，不返回公开 URL 或预签名地址。
     *
     * @param objectName 服务端生成的对象 Key
     * @param contentType 已校验的媒体类型
     * @param stream 有界输入流
     * @param sizeBytes 实际字节大小
     */
    public void putEvidenceObject(String objectName, String contentType, InputStream stream, long sizeBytes) {
        String bucketName = evidenceBucket();
        createBucket(bucketName);
        try {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(bucketName)
                    .object(objectName)
                    .contentType(contentType)
                    .stream(stream, sizeBytes, -1)
                    .build());
        } catch (Exception ex) {
            throw new RuntimeException("证据原件上传失败", ex);
        }
    }

    /**
     * 从证据私有 Bucket 读取原件，不生成公共地址。
     *
     * @param objectName 服务端持久化的对象 Key
     * @return 需由调用方关闭的输入流
     */
    public InputStream getEvidenceObject(String objectName) {
        return getObject(evidenceBucket(), objectName);
    }

    private String evidenceBucket() {
        String name = minioConfig.getEvidenceBucket();
        if (name == null || name.isBlank() || name.equals(bucket())) {
            throw new IllegalStateException("联调证据 Bucket 必须独立于普通素材 Bucket");
        }
        return name;
    }

    /**
     * 获取默认 Bucket 中的文件流。
     *
     * @param objectName 对象 Key
     * @return 文件流
     */
    public InputStream getObject(String objectName) {
        return getObject(bucket(), objectName);
    }

    /**
     * 获取指定 Bucket 中的文件流。
     *
     * @param bucketName Bucket 名称
     * @param objectName 对象 Key
     * @return 文件流
     */
    public InputStream getObject(String bucketName, String objectName) {
        try {
            return minioClient.getObject(GetObjectArgs.builder()
                    .bucket(bucketName)
                    .object(objectName)
                    .build());
        } catch (Exception ex) {
            throw new RuntimeException("根据文件名获取流失败", ex);
        }
    }

    /**
     * 查询默认 Bucket 中的对象元数据。
     *
     * @param objectName 对象 Key
     * @return 对象元数据
     */
    public ObjectMetadata statObject(String objectName) {
        try {
            StatObjectResponse response = minioClient.statObject(StatObjectArgs.builder()
                    .bucket(bucket())
                    .object(objectName)
                    .build());
            return new ObjectMetadata(
                    response.contentType(),
                    response.size(),
                    response.etag(),
                    decodeOriginalFileName(response.userMetadata())
            );
        } catch (Exception ex) {
            throw new RuntimeException("获取文件信息失败", ex);
        }
    }

    /**
     * 删除默认 Bucket 中的对象。
     *
     * @param objectName 对象 Key
     * @return 是否删除成功
     */
    public boolean removeObject(String objectName) {
        return removeObject(bucket(), objectName);
    }

    /**
     * 删除指定 Bucket 中的对象。
     *
     * @param bucketName Bucket 名称
     * @param objectName 对象 Key
     * @return 是否删除成功
     */
    public boolean removeObject(String bucketName, String objectName) {
        try {
            minioClient.removeObject(RemoveObjectArgs.builder()
                    .bucket(bucketName)
                    .object(objectName)
                    .build());
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    /**
     * 创建分片上传信息。
     *
     * @param chunkNum 分片数量
     * @param fileMinioUrl 文件在 MinIO 中的对象 Key
     * @param contentType 文件内容类型
     * @return 分片上传信息
     */
    public MinioPearVO createMultipartUploadUrl(
            Integer chunkNum,
            String fileMinioUrl,
            String contentType
    ) {
        return createMultipartUploadUrl(chunkNum, fileMinioUrl, contentType, null);
    }

    /**
     * 创建分片上传信息，并保存原始文件名元数据。
     *
     * @param chunkNum 分片数量
     * @param fileMinioUrl 文件在 MinIO 中的对象 Key
     * @param contentType 文件内容类型
     * @param originalFileName 用户上传时的原始文件名
     * @return 分片上传信息
     */
    public MinioPearVO createMultipartUploadUrl(
            Integer chunkNum,
            String fileMinioUrl,
            String contentType,
            String originalFileName
    ) {
        if (chunkNum == null || chunkNum <= 0) {
            throw new IllegalArgumentException("分片数量必须大于 0");
        }
        createBucket(bucket());
        try {
            Multimap<String, String> headerMap = HashMultimap.create();
            headerMap.put("Content-Type", contentType);
            String encodedOriginalFileName = encodeOriginalFileName(originalFileName);
            if (!encodedOriginalFileName.isBlank()) {
                headerMap.put(ORIGINAL_FILE_NAME_HEADER, encodedOriginalFileName);
            }
            CreateMultipartUploadResponse uploadResponse = minioClient.createMultipartUpload(
                    bucket(),
                    null,
                    fileMinioUrl,
                    headerMap,
                    null
            );
            if (uploadResponse == null
                    || uploadResponse.result() == null
                    || text(uploadResponse.result().uploadId()).isBlank()) {
                throw new IllegalStateException("MinIO 未返回分片上传 ID");
            }
            String uploadId = uploadResponse.result().uploadId();
            Map<String, String> requestParams = new HashMap<>(2);
            requestParams.put("uploadId", uploadId);
            List<MinioPearVO.PearUploadData> uploads = new ArrayList<>(chunkNum);
            for (int partNumber = 1; partNumber <= chunkNum; partNumber++) {
                requestParams.put("partNumber", String.valueOf(partNumber));
                String uploadUrl = minioClient.getPresignedObjectUrl(
                        GetPresignedObjectUrlArgs.builder()
                                .method(Method.PUT)
                                .bucket(bucket())
                                .object(fileMinioUrl)
                                .expiry(MULTIPART_URL_EXPIRY_DAYS, TimeUnit.DAYS)
                                .extraQueryParams(requestParams)
                                .build()
                );
                uploads.add(new MinioPearVO.PearUploadData()
                        .setParkNum(partNumber)
                        .setUploadUrl(uploadUrl));
            }
            MinioPearVO result = new MinioPearVO();
            result.setFileMinioUrl(fileMinioUrl);
            result.setUploadId(uploadId);
            result.setParts(uploads);
            return result;
        } catch (Exception ex) {
            throw new RuntimeException("创建分片上传地址失败", ex);
        }
    }

    /**
     * 合并文件分片。
     *
     * @param chunkNum 分片数量
     * @param fileMinioUrl 文件在 MinIO 中的对象 Key
     * @param contentType 文件内容类型
     * @param uploadId 分片上传 ID
     * @return 包含 Bucket 的相对文件 URL
     */
    public String completeMultipart(
            Integer chunkNum,
            String fileMinioUrl,
            String contentType,
            String uploadId
    ) {
        if (chunkNum == null || chunkNum <= 0) {
            throw new IllegalArgumentException("分片数量必须大于 0");
        }
        try {
            Multimap<String, String> headerMap = HashMultimap.create();
            headerMap.put("Content-Type", contentType);
            ListPartsResponse listMultipart = minioClient.listMultipart(
                    bucket(),
                    null,
                    fileMinioUrl,
                    chunkNum,
                    0,
                    uploadId,
                    headerMap,
                    null
            );
            ListPartsResult result = listMultipart == null ? null : listMultipart.result();
            if (result == null
                    || !fileMinioUrl.equals(result.objectName())
                    || !uploadId.equals(result.uploadId())
                    || result.isTruncated()) {
                throw new IllegalStateException("MinIO 分片上传信息不匹配");
            }
            List<Part> uploadedParts = new ArrayList<>(Objects.requireNonNullElse(
                    result.partList(),
                    List.of()
            ));
            uploadedParts.sort(Comparator.comparingInt(Part::partNumber));
            if (uploadedParts.size() != chunkNum) {
                throw new IllegalStateException("MinIO 已上传分片数量不完整");
            }
            Part[] completionParts = new Part[chunkNum];
            for (int index = 0; index < chunkNum; index++) {
                Part uploadedPart = uploadedParts.get(index);
                int expectedPartNumber = index + 1;
                if (uploadedPart.partNumber() != expectedPartNumber
                        || text(uploadedPart.etag()).isBlank()) {
                    throw new IllegalStateException("MinIO 已上传分片编号不连续");
                }
                completionParts[index] = new Part(expectedPartNumber, uploadedPart.etag());
            }
            ObjectWriteResponse completed = minioClient.completeMultipartUpload(
                    bucket(),
                    null,
                    fileMinioUrl,
                    uploadId,
                    completionParts,
                    headerMap,
                    null
            );
            if (completed == null || !fileMinioUrl.equals(completed.object())) {
                throw new IllegalStateException("MinIO 分片合并结果不匹配");
            }
            return "/" + completed.bucket() + "/" + completed.object();
        } catch (Exception ex) {
            throw new RuntimeException("合并文件分片失败", ex);
        }
    }

    /**
     * 将对象 Key 转为同源对象访问路径，由网关将 Bucket 路径转发到 MinIO。
     *
     * @param objectName 对象 Key
     * @return 浏览器可直接访问的相对路径
     */
    public String publicUrl(String objectName) {
        return "/"
                + encodePath(bucket())
                + "/"
                + encodeObjectKey(objectName);
    }

    /**
     * 将当前或历史 MinIO URL、Bucket Key 还原为对象 Key。
     *
     * @param value MinIO URL 或对象 Key
     * @return 对象 Key
     */
    public String objectKey(String value) {
        String source = text(value);
        if (source.isBlank()) {
            return null;
        }
        String urlObjectKey = objectKeyFromUrl(source);
        if (urlObjectKey != null) {
            return urlObjectKey;
        }
        String bucketPrefix = bucket() + "/";
        return source.startsWith(bucketPrefix) ? source.substring(bucketPrefix.length()) : source;
    }

    /**
     * 为文件名增加时间戳。
     *
     * @param objectName 文件名
     * @return 唯一文件名
     */
    public static String getTimeFileName(String objectName) {
        int lastDotIndex = objectName.lastIndexOf('.');
        if (lastDotIndex < 0) {
            return objectName + "_" + System.currentTimeMillis();
        }
        return objectName.substring(0, lastDotIndex)
                + "_"
                + System.currentTimeMillis()
                + objectName.substring(lastDotIndex);
    }

    private String relativeFileUrl(String objectName) {
        return "/" + bucket() + "/" + objectName;
    }

    private String objectKeyFromUrl(String value) {
        try {
            URI uri = URI.create(value);
            String scheme = text(uri.getScheme()).toLowerCase(Locale.ROOT);
            boolean relativePath = scheme.isBlank() && uri.getRawAuthority() == null && value.startsWith("/");
            if (!relativePath && !"http".equals(scheme) && !"https".equals(scheme)) {
                return null;
            }
            String rawPath = text(uri.getRawPath());
            String marker = "/" + encodePath(bucket()) + "/";
            int markerIndex = relativePath ? (rawPath.startsWith(marker) ? 0 : -1) : rawPath.indexOf(marker);
            if (markerIndex < 0) {
                return null;
            }
            // URI 路径只解码百分号，不能按表单规则把文件名中的加号改为空格。
            return org.springframework.web.util.UriUtils.decode(
                    rawPath.substring(markerIndex + marker.length()),
                    StandardCharsets.UTF_8
            );
        } catch (Exception ignored) {
            return null;
        }
    }

    private String encodeObjectKey(String objectName) {
        return java.util.Arrays.stream(text(objectName).split("/"))
                .map(this::encodePath)
                .collect(java.util.stream.Collectors.joining("/"));
    }

    private String encodePath(String value) {
        return URLEncoder.encode(text(value), StandardCharsets.UTF_8).replace("+", "%20");
    }

    private String encodeOriginalFileName(String originalFileName) {
        String value = text(originalFileName);
        if (value.isBlank()) {
            return "";
        }
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private String decodeOriginalFileName(Map<String, String> userMetadata) {
        if (userMetadata == null || userMetadata.isEmpty()) {
            return "";
        }
        String encoded = text(userMetadata.get(ORIGINAL_FILE_NAME_METADATA));
        if (encoded.isBlank()) {
            return "";
        }
        try {
            return new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ignored) {
            return encoded;
        }
    }

    private String trimRightSlash(String value) {
        return text(value).replaceAll("/+$", "");
    }

    private String bucket() {
        return text(minioConfig.getBucket());
    }

    private String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    /**
     * MinIO 对象元数据。
     *
     * @param contentType 内容类型
     * @param sizeBytes 字节大小
     * @param etag 对象 ETag
     * @param originalFileName 用户上传时的原始文件名
     */
    public record ObjectMetadata(
            String contentType,
            long sizeBytes,
            String etag,
            String originalFileName
    ) {

        public ObjectMetadata(String contentType, long sizeBytes, String etag) {
            this(contentType, sizeBytes, etag, "");
        }
    }
}
