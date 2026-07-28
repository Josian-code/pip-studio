package com.pip.studio.module.material.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.FileBusinessTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.TextValues;
import com.pip.studio.config.minio.MinioPearVO;
import com.pip.studio.config.minio.MinioUtils;
import com.pip.studio.module.material.model.vo.FilePreviewVO;
import com.pip.studio.module.material.model.vo.FileUploadVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 统一文件服务，负责文件上传、预览地址解析和下载资源读取。
 */
@Service
@RequiredArgsConstructor
public class FileService {

    private static final String MATERIAL_READ_PERMISSION = "material.read";
    private static final String MATERIAL_WRITE_PERMISSION = "material.write";
    /**
     * 单次分片上传最多允许的分片数量。
     */
    private static final int MAX_MULTIPART_PART_COUNT = 1000;
    /**
     * 接口允许的最大原始文件名长度。
     */
    private static final int MAX_FILE_NAME_LENGTH = 255;
    /**
     * 接口允许的最大 MIME 类型长度。
     */
    private static final int MAX_CONTENT_TYPE_LENGTH = 255;
    /**
     * 接口允许的最大 MinIO uploadId 长度。
     */
    private static final int MAX_UPLOAD_ID_LENGTH = 512;
    /**
     * 对象 Key 中系统生成的 UUID 文件名前缀。
     */
    private static final Pattern GENERATED_FILE_NAME_PATTERN = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-"
                    + "[0-9a-fA-F]{4}-[0-9a-fA-F]{12}-(.+)$"
    );

    private final ObjectStorageService objectStorageService;
    private final MinioUtils minioUtils;

    /**
     * 将文件流式上传到当前工作空间的对象存储目录。
     *
     * @param context      工作空间上下文
     * @param file         上传文件
     * @param businessType 文件业务类型
     * @return 文件名、稳定对象 Key 和当前公开 URL；不额外创建数据库文件记录
     */
    public FileUploadVO uploadFile(
            WorkspaceRequestContext context,
            MultipartFile file,
            String businessType
    ) {
        requireWritePermission(context);
        FileBusinessTypeEnum type = FileBusinessTypeEnum.fromValue(businessType);
        if (type == null || file == null || file.isEmpty()) {
            throw new BusinessException(Code.FILE_UPLOAD_INVALID);
        }
        String originalFileName = TextValues.trimToEmpty(file.getOriginalFilename());
        if (originalFileName.isBlank()) {
            throw new BusinessException(Code.FILE_UPLOAD_INVALID);
        }
        String storageKey = objectStorageService.createStorageKey(
                context.getWorkspaceId(),
                type.getValue(),
                originalFileName
        );
        String contentType = TextValues.blankDefault(
                file.getContentType(),
                MediaType.APPLICATION_OCTET_STREAM_VALUE
        );
        try (InputStream input = file.getInputStream()) {
            minioUtils.putObject(
                    storageKey,
                    contentType,
                    originalFileName,
                    input,
                    file.getSize()
            );
            return FileUploadVO.builder()
                    .fileName(resolveFileName(storageKey))
                    .storageKey(storageKey)
                    .fileUrl(minioUtils.publicUrl(storageKey))
                    .build();
        } catch (IOException ex) {
            throw new BusinessException(Code.FILE_UPLOAD_INVALID, ex);
        } catch (RuntimeException ex) {
            throw new BusinessException(Code.OBJECT_STORAGE_UPLOAD_FAILED, ex);
        }
    }

    /**
     * 将数据库保存的对象 Key 转换为当前公开预览地址。
     *
     * @param context    工作空间上下文
     * @param storageKey 数据库保存的稳定对象 Key
     * @return 文件预览响应
     */
    public FilePreviewVO previewFile(WorkspaceRequestContext context, String storageKey) {
        requireReadPermission(context);
        String normalizedStorageKey = objectStorageService.storageKey(context.getWorkspaceId(), storageKey);
        return FilePreviewVO.builder()
                .storageKey(normalizedStorageKey)
                .fileUrl(minioUtils.publicUrl(normalizedStorageKey))
                .build();
    }

    /**
     * 打开当前工作空间文件的下载流。
     *
     * @param context    工作空间上下文
     * @param storageKey 数据库保存的稳定对象 Key
     * @return 下载资源
     */
    public FileDownload openDownload(WorkspaceRequestContext context, String storageKey) {
        requireReadPermission(context);
        String normalizedStorageKey = objectStorageService.storageKey(context.getWorkspaceId(), storageKey);
        try {
            MinioUtils.ObjectMetadata metadata = minioUtils.statObject(normalizedStorageKey);
            return new FileDownload(
                    minioUtils.getObject(normalizedStorageKey),
                    resolveDownloadFileName(normalizedStorageKey, metadata.originalFileName()),
                    TextValues.blankDefault(metadata.contentType(), MediaType.APPLICATION_OCTET_STREAM_VALUE),
                    metadata.sizeBytes()
            );
        } catch (RuntimeException ex) {
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED, ex);
        }
    }

    /**
     * 删除当前工作空间内的直接上传对象。
     *
     * @param context 当前工作空间上下文
     * @param fileUrl 上传接口返回的完整 URL 或稳定对象 Key
     */
    public void deleteFile(WorkspaceRequestContext context, String fileUrl) {
        requireWritePermission(context);
        String storageKey = objectStorageService.storageKey(context.getWorkspaceId(), fileUrl);
        if (!minioUtils.removeObject(storageKey)) {
            throw new BusinessException(Code.OBJECT_STORAGE_DELETE_FAILED);
        }
    }

    /**
     * 创建当前工作空间文件的分片上传预签名 URL。
     *
     * @param context          当前工作空间上下文
     * @param chunkNum         分片数量，范围 1 至 1000
     * @param originalFileName 原始文件名，不允许携带目录
     * @param contentType      文件 MIME 类型
     * @param businessType     文件业务类型
     * @return 稳定对象 Key、上传 ID 和每个分片的预签名 PUT URL
     */
    public MinioPearVO createCutUrl(
            WorkspaceRequestContext context,
            Integer chunkNum,
            String originalFileName,
            String contentType,
            String businessType
    ) {
        requireWritePermission(context);
        int safeChunkNum = requireChunkNum(chunkNum);
        String safeFileName = requireSafeFileName(originalFileName);
        String safeContentType = requireContentType(contentType);
        FileBusinessTypeEnum type = FileBusinessTypeEnum.fromValue(businessType);
        if (type == null) {
            throw new BusinessException(Code.FILE_MULTIPART_INVALID);
        }
        String storageKey = objectStorageService.createStorageKey(
                context.getWorkspaceId(),
                type.getValue(),
                safeFileName
        );
        try {
            return minioUtils.createMultipartUploadUrl(
                    safeChunkNum,
                    storageKey,
                    safeContentType,
                    safeFileName
            );
        } catch (RuntimeException ex) {
            throw new BusinessException(Code.OBJECT_STORAGE_UPLOAD_FAILED, ex);
        }
    }

    /**
     * 校验并合并当前工作空间已经上传的文件分片。
     *
     * @param context      当前工作空间上下文
     * @param chunkNum     初始化时声明的分片数量
     * @param fileMinioUrl 初始化接口返回的稳定对象 Key
     * @param contentType  初始化时使用的文件 MIME 类型
     * @param uploadId     初始化接口返回的 MinIO uploadId
     * @return 合并后的文件名、稳定对象 Key 和公开 URL
     */
    public FileUploadVO completeCut(
            WorkspaceRequestContext context,
            Integer chunkNum,
            String fileMinioUrl,
            String contentType,
            String uploadId
    ) {
        requireWritePermission(context);
        int safeChunkNum = requireChunkNum(chunkNum);
        String safeContentType = requireContentType(contentType);
        String safeUploadId = TextValues.trimToEmpty(uploadId);
        if (safeUploadId.isBlank() || safeUploadId.length() > MAX_UPLOAD_ID_LENGTH) {
            throw new BusinessException(Code.FILE_MULTIPART_INVALID);
        }
        String storageKey = objectStorageService.storageKey(context.getWorkspaceId(), fileMinioUrl);
        try {
            String completedFileUrl = minioUtils.completeMultipart(
                    safeChunkNum,
                    storageKey,
                    safeContentType,
                    safeUploadId
            );
            String completedStorageKey = objectStorageService.storageKey(
                    context.getWorkspaceId(),
                    completedFileUrl
            );
            if (!storageKey.equals(completedStorageKey)) {
                throw new BusinessException(Code.FILE_MULTIPART_COMPLETE_FAILED);
            }
            return FileUploadVO.builder()
                    .fileName(resolveFileName(completedStorageKey))
                    .storageKey(completedStorageKey)
                    .fileUrl(minioUtils.publicUrl(completedStorageKey))
                    .build();
        } catch (BusinessException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new BusinessException(Code.FILE_MULTIPART_COMPLETE_FAILED, ex);
        }
    }

    private int requireChunkNum(Integer chunkNum) {
        if (chunkNum == null || chunkNum <= 0 || chunkNum > MAX_MULTIPART_PART_COUNT) {
            throw new BusinessException(Code.FILE_MULTIPART_INVALID);
        }
        return chunkNum;
    }

    private String requireSafeFileName(String originalFileName) {
        String value = TextValues.trimToEmpty(originalFileName);
        if (value.isBlank()
                || value.length() > MAX_FILE_NAME_LENGTH
                || ".".equals(value)
                || "..".equals(value)
                || value.indexOf('\0') >= 0
                || value.contains("/")
                || value.contains("\\")) {
            throw new BusinessException(Code.FILE_MULTIPART_INVALID);
        }
        return value;
    }

    private String requireContentType(String contentType) {
        String value = TextValues.trimToEmpty(contentType);
        if (value.isBlank() || value.length() > MAX_CONTENT_TYPE_LENGTH) {
            throw new BusinessException(Code.FILE_MULTIPART_INVALID);
        }
        try {
            return MediaType.parseMediaType(value).toString();
        } catch (Exception ex) {
            throw new BusinessException(Code.FILE_MULTIPART_INVALID, ex);
        }
    }

    private String resolveFileName(String storageKey) {
        int separatorIndex = storageKey.lastIndexOf('/');
        return separatorIndex >= 0 ? storageKey.substring(separatorIndex + 1) : storageKey;
    }

    private String resolveDownloadFileName(String storageKey, String originalFileName) {
        String candidate = TextValues.trimToEmpty(originalFileName)
                .replace('\\', '/')
                .replace("\r", "")
                .replace("\n", "")
                .replace("\0", "");
        int separatorIndex = candidate.lastIndexOf('/');
        if (separatorIndex >= 0) {
            candidate = candidate.substring(separatorIndex + 1);
        }
        if (!candidate.isBlank()) {
            return candidate;
        }
        String storedFileName = resolveFileName(storageKey);
        Matcher matcher = GENERATED_FILE_NAME_PATTERN.matcher(storedFileName);
        return matcher.matches() ? matcher.group(1) : storedFileName;
    }

    private void requireWritePermission(WorkspaceRequestContext context) {
        requireContext(context);
        if (!context.hasPermission(MATERIAL_WRITE_PERMISSION)) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
    }

    private void requireReadPermission(WorkspaceRequestContext context) {
        requireContext(context);
        if (!context.hasPermission(MATERIAL_READ_PERMISSION)
                && !context.hasPermission(MATERIAL_WRITE_PERMISSION)) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
    }

    private void requireContext(WorkspaceRequestContext context) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    /**
     * 文件下载资源。
     *
     * @param inputStream 文件输入流
     * @param fileName    用户上传时的原始文件名
     * @param contentType 内容类型
     * @param sizeBytes   字节大小
     */
    public record FileDownload(
            InputStream inputStream,
            String fileName,
            String contentType,
            long sizeBytes
    ) {
    }
}
