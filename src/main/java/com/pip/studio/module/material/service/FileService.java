package com.pip.studio.module.material.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.FileBusinessTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.TextValues;
import com.pip.studio.config.minio.MinioPearVO;
import com.pip.studio.config.minio.MinioUtils;
import com.pip.studio.module.material.model.vo.FileUploadVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Set;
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
    /** 本版创作文字资料上传上限，单位字节，与来源读取阶段一致。 */
    private static final long MAX_CREATION_TEXT_BYTES = 1_000_000;
    /** PDF 和现代 Office 资料上传上限，单位字节。 */
    private static final long MAX_CREATION_DOCUMENT_BYTES = 50L * 1024 * 1024;
    /** 音视频资料上传上限，单位字节；元数据读取不会执行媒体。 */
    private static final long MAX_CREATION_MEDIA_BYTES = 500L * 1024 * 1024;
    /** 创作入口已具备读取能力的文字扩展名。 */
    private static final Set<String> CREATION_TEXT_SUFFIXES = Set.of("txt", "md", "markdown", "csv");
    /** 允许的上传声明类型；UTF-8 字节和实际可读范围仍由来源读取阶段复查。 */
    private static final Set<String> CREATION_TEXT_MIMES = Set.of(
            "text/plain", "text/markdown", "text/csv", "application/octet-stream");
    /** 参考图只接入当前托管图片编辑协议能接收的静态格式。 */
    private static final Set<String> CREATION_IMAGE_SUFFIXES = Set.of("png", "jpg", "jpeg");
    /** 受控文档格式；实际格式仍由资料读取阶段按字节确认。 */
    private static final Set<String> CREATION_DOCUMENT_SUFFIXES = Set.of(
            "pdf", "docx", "docm", "xlsx", "xlsm", "pptx", "pptm");
    /** 受控音视频格式；默认只读取元数据，转写是独立可选能力。 */
    private static final Set<String> CREATION_MEDIA_SUFFIXES = Set.of(
            "mp3", "wav", "ogg", "oga", "aac", "m4a", "mp4", "mov", "webm", "avi", "mkv");
    private static final Set<String> CREATION_DOCUMENT_MIMES = Set.of(
            "application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-word.document.macroenabled.12",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-excel.sheet.macroenabled.12",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.ms-powerpoint.presentation.macroenabled.12");
    /**
     * 对象 Key 中系统生成的 UUID 文件名前缀。
     */
    private static final Pattern GENERATED_FILE_NAME_PATTERN = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-"
                    + "[0-9a-fA-F]{4}-[0-9a-fA-F]{12}-(.+)$"
    );

    private final ObjectStorageService objectStorageService;
    private final MinioUtils minioUtils;
    private final MaterialImageInspectionService imageInspectionService;

    /**
     * 上传创作来源资料，沿用现有对象 Key 与权限链路。
     *
     * @param context 明确工作空间及当前操作者，要求 material.write
     * @param file 用户选择的文字、PDF/Office、PNG/JPEG、音频或视频资料，按类型核验上限
     * @return 稳定上传引用；不建立 Brief、不读取正文、不生成内容
     */
    public FileUploadVO uploadCreationFile(WorkspaceRequestContext context, MultipartFile file) {
        requireWritePermission(context);
        if (file == null || file.isEmpty()) {
            throw new BusinessException(Code.FILE_UPLOAD_INVALID);
        }
        String name = TextValues.trimToEmpty(file.getOriginalFilename());
        String suffix = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        boolean image = CREATION_IMAGE_SUFFIXES.contains(suffix);
        boolean document = CREATION_DOCUMENT_SUFFIXES.contains(suffix);
        boolean media = CREATION_MEDIA_SUFFIXES.contains(suffix);
        boolean text = CREATION_TEXT_SUFFIXES.contains(suffix);
        long limit = image ? MaterialImageInspectionService.MAX_IMAGE_BYTES
                : document ? MAX_CREATION_DOCUMENT_BYTES
                : media ? MAX_CREATION_MEDIA_BYTES
                : MAX_CREATION_TEXT_BYTES;
        if (file.getSize() > limit) {
            throw new BusinessException(Code.FILE_UPLOAD_INVALID);
        }
        if (name.isBlank() || name.length() > MAX_FILE_NAME_LENGTH
                || name.contains("/") || name.contains("\\") || name.codePoints().anyMatch(Character::isISOControl)
                || !(image || text || document || media)) {
            throw new BusinessException(Code.FILE_UPLOAD_INVALID);
        }
        String declaration = TextValues.blankDefault(file.getContentType(), MediaType.APPLICATION_OCTET_STREAM_VALUE);
        if (declaration.length() > MAX_CONTENT_TYPE_LENGTH) {
            throw new BusinessException(Code.FILE_UPLOAD_INVALID);
        }
        try {
            var mime = MediaType.parseMediaType(declaration);
            String type = mime.getType().toLowerCase(Locale.ROOT) + "/" + mime.getSubtype().toLowerCase(Locale.ROOT);
            if (image) {
                if (!Set.of("image/png", "image/jpeg").contains(type)) {
                    throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED);
                }
                var inspected = imageInspectionService.inspect(file.getBytes());
                if (!type.equals(inspected.contentType()) || !suffix.equals(inspected.suffix())
                        && !("jpeg".equals(suffix) && "jpg".equals(inspected.suffix()))) {
                    throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED);
                }
            } else if ("application/octet-stream".equals(type)) {
                // 允许对象存储或浏览器不提供 MIME；解析阶段必须重新按字节识别。
            } else if (text && !CREATION_TEXT_MIMES.contains(type)) {
                throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED);
            } else if (document && !CREATION_DOCUMENT_MIMES.contains(type)) {
                throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED);
            } else if (media && !type.startsWith("audio/") && !type.startsWith("video/")) {
                throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED);
            }
        } catch (IOException exception) {
            throw new BusinessException(Code.FILE_UPLOAD_INVALID);
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(Code.FILE_UPLOAD_INVALID);
        }
        return uploadFile(context, file, FileBusinessTypeEnum.CONTENT.getValue());
    }

    /**
     * 将文件流式上传到当前工作空间的对象存储目录。
     *
     * @param context      工作空间上下文
     * @param file         上传文件
     * @param businessType 文件业务类型
     * @return 文件名、稳定对象 Key 和同源访问路径；不额外创建数据库文件记录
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
     * 打开当前工作空间文件的下载流。
     *
     * @param context    工作空间上下文
     * @param storageKey 数据库保存的稳定对象 Key
     * @return 下载资源
     */
    public FileDownload openDownload(WorkspaceRequestContext context, String storageKey) {
        requireReadPermission(context);
        String normalizedStorageKey = objectStorageService.storageKey(context.getWorkspaceId(), storageKey);
        objectStorageService.requireNonImmutableImage(normalizedStorageKey);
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
        objectStorageService.requireNonImmutableImage(storageKey);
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
     * @return 合并后的文件名、稳定对象 Key 和同源访问路径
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
        objectStorageService.requireNonImmutableImage(storageKey);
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
