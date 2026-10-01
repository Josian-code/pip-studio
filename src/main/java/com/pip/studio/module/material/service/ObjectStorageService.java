package com.pip.studio.module.material.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.minio.MinioUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 对象存储统一业务服务，负责工作空间归属、稳定对象 Key 和持久化引用转换。
 * pipfile/{workspaceId}/{业务场景}/{yyyy}/{MM}/{dd}/{文件} 对象 Key。
 */
@Service
@RequiredArgsConstructor
public class ObjectStorageService {

    public static final String STORAGE_KIND = "object_storage";
    /** 不可变创作图片的专属对象场景；普通文件接口不得覆盖、删除或绕过资产读取。 */
    public static final String IMMUTABLE_IMAGE_SCENE = "immutable-image";

    /**
     * 临时文件名称前缀。
     */
    private static final String TEMP_FILE_PREFIX = "pip-studio-object-";
    /**
     * 对象 Key 的项目根目录。
     */
    private static final String PROJECT_PREFIX = "pipfile";
    /**
     * 未指定业务场景时使用的默认目录。
     */
    private static final String DEFAULT_SCENE = "media";
    /**
     * 持久化文本中可能出现的 HTTP 对象地址匹配规则。
     */
    private static final Pattern HTTP_REFERENCE_PATTERN = Pattern.compile("https?://[^\\s\"'<>),}\\]]+");

    private final MinioUtils minioUtils;

    /**
     * 上传对象到当前对象存储。
     *
     * @param workspaceId 工作空间 ID
     * @param category    业务分类
     * @param fileName    文件名
     * @param contentType 内容类型
     * @param bytes       文件内容
     * @return 对象存储结果；内容为空时返回 null
     */
    public StoredObject uploadBytes(Long workspaceId, String category, String fileName, String contentType, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        return uploadStream(
                workspaceId,
                category,
                fileName,
                contentType,
                new ByteArrayInputStream(bytes),
                bytes.length
        );
    }

    /**
     * 以流方式上传对象到当前对象存储。
     *
     * @param workspaceId 工作空间 ID
     * @param category    业务分类
     * @param fileName    文件名
     * @param contentType 内容类型
     * @param input       文件输入流，方法结束时关闭
     * @param sizeBytes   文件字节大小
     * @return 对象存储结果；输入流为空或文件大小不合法时返回 null
     */
    public StoredObject uploadStream(
            Long workspaceId,
            String category,
            String fileName,
            String contentType,
            InputStream input,
            long sizeBytes
    ) {
        if (input == null || sizeBytes <= 0L) {
            return null;
        }
        if (workspaceId == null || workspaceId <= 0L) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "对象存储必须指定有效的工作空间");
        }
        return uploadObject(
                objectKey(workspaceId, category, fileName),
                contentType,
                input,
                sizeBytes
        );
    }

    /**
     * 按内容摘要上传可去重对象。同一 Workspace、业务场景、日期和内容摘要只保留一个对象。
     *
     * @param workspaceId 工作空间 ID
     * @param category    业务分类
     * @param contentHash 内容 SHA-256
     * @param suffix      文件后缀
     * @param contentType 内容类型
     * @param bytes       文件内容
     * @return 对象存储结果；内容为空时返回 null
     */
    public StoredObject uploadDeduplicatedBytes(
            Long workspaceId,
            String category,
            String contentHash,
            String suffix,
            String contentType,
            byte[] bytes
    ) {
        String scene = safeScenePath(category);
        if (IMMUTABLE_IMAGE_SCENE.equals(scene) || scene.startsWith(IMMUTABLE_IMAGE_SCENE + "/")) {
            throw new BusinessException(Code.MATERIAL_IMAGE_IMMUTABLE);
        }
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        if (workspaceId == null || workspaceId <= 0L) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "对象存储必须指定有效的工作空间");
        }
        String safeHash = blank(contentHash).toLowerCase(Locale.ROOT);
        if (!safeHash.matches("[0-9a-f]{64}")) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "内容摘要必须是 SHA-256");
        }
        String safeSuffix = blankDefault(suffix, ".bin");
        if (!safeSuffix.startsWith(".")) {
            safeSuffix = "." + safeSuffix;
        }
        String objectKey = stableObjectKey(workspaceId, category, safeHash + safeSuffix);
        return uploadObject(
                objectKey,
                contentType,
                new ByteArrayInputStream(bytes),
                bytes.length
        );
    }

    private StoredObject uploadObject(
            String objectKey,
            String contentType,
            InputStream input,
            long sizeBytes
    ) {
        try {
            String safeContentType = blankDefault(contentType, "application/octet-stream");
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (DigestInputStream digestInput = new DigestInputStream(input, digest)) {
                minioUtils.putObject(
                        objectKey,
                        safeContentType,
                        digestInput,
                        sizeBytes
                );
            }
            return new StoredObject(
                    STORAGE_KIND,
                    objectKey,
                    publicUrl(objectKey),
                    fileNameFromKey(objectKey),
                    safeContentType,
                    sizeBytes,
                    HexFormat.of().formatHex(digest.digest())
            );
        } catch (Exception ex) {
            throw new BusinessException(Code.OBJECT_STORAGE_UPLOAD_FAILED, ex);
        }
    }

    /**
     * 为当前工作空间生成新的稳定对象 Key。
     *
     * @param workspaceId 工作空间 ID
     * @param category    业务分类
     * @param fileName    原始文件名
     * @return 稳定对象 Key
     */
    public String createStorageKey(Long workspaceId, String category, String fileName) {
        if (workspaceId == null || workspaceId <= 0L) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "对象存储必须指定有效的工作空间");
        }
        return objectKey(workspaceId, category, fileName);
    }

    /**
     * 将对象存储 URL 或 Key 转换为当前公开访问地址。
     *
     * @param workspaceId 工作空间 ID
     * @param value       对象存储 URL 或 Key
     * @return 完整公开访问 URL
     */
    public String previewUrl(Long workspaceId, String value) {
        return publicUrl(requireWorkspaceStorageKey(workspaceId, value));
    }

    /**
     * 将服务端可信数据库中的对象 Key 转换为当前公开地址，不做 Workspace 授权判断。
     *
     * @param value 对象存储 URL 或 Key
     * @return 当前 public-endpoint 下的完整地址
     */
    public String resolvePublicUrl(String value) {
        String storageKey = storageKeyFrom(value);
        if (storageKey == null || storageKey.isBlank()) {
            return "";
        }
        return publicUrl(storageKey);
    }

    /**
     * 将对象存储公开 URL 或 Key 归一化为当前工作空间的稳定对象 Key。
     *
     * @param workspaceId 工作空间 ID
     * @param value       对象存储公开 URL 或 Key
     * @return 稳定对象 Key
     */
    public String storageKey(Long workspaceId, String value) {
        return requireWorkspaceStorageKey(workspaceId, value);
    }

    /**
     * 将 HTML、Markdown 或 JSON 文本中的对象存储公开 URL 归一化为稳定对象 Key。
     *
     * @param workspaceId 工作空间 ID
     * @param value       待持久化文本
     * @return 不包含对象存储公开域名的持久化文本
     */
    public String normalizeStorageReferences(Long workspaceId, String value) {
        String source = value == null ? "" : value;
        if (source.isBlank()) {
            return source;
        }
        String workspacePrefix = workspacePrefix(workspaceId);
        Matcher matcher = HTTP_REFERENCE_PATTERN.matcher(source);
        StringBuffer result = new StringBuffer(source.length());
        while (matcher.find()) {
            String storageKey = storageKeyFrom(matcher.group());
            String replacement = storageKey != null && storageKey.startsWith(workspacePrefix)
                    ? storageKey
                    : matcher.group();
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    /**
     * 将持久化文本中的稳定对象 Key 转换为当前公开访问地址。
     *
     * @param workspaceId 工作空间 ID
     * @param value       数据库存储文本
     * @return 使用当前 public-endpoint 的客户端文本
     */
    public String resolvePublicReferences(Long workspaceId, String value) {
        String source = value == null ? "" : value;
        if (source.isBlank()) {
            return source;
        }
        Pattern pattern = Pattern.compile(
                "(?<![\\p{L}\\p{N}._/-])"
                        + Pattern.quote(workspacePrefix(workspaceId))
                        + "[^\\s\"'<>),}\\]?#]+"
        );
        Matcher matcher = pattern.matcher(source);
        StringBuffer result = new StringBuffer(source.length());
        while (matcher.find()) {
            matcher.appendReplacement(result, Matcher.quoteReplacement(publicUrl(matcher.group())));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    /**
     * 打开当前工作空间内的对象流。
     *
     * @param workspaceId 工作空间 ID
     * @param value       对象存储 URL 或 Key
     * @return 对象流及元数据，由调用方关闭输入流
     */
    public StoredObjectResource openObject(Long workspaceId, String value) {
        String storageKey = requireWorkspaceStorageKey(workspaceId, value);
        try {
            MinioUtils.ObjectMetadata metadata = minioUtils.statObject(storageKey);
            InputStream input = minioUtils.getObject(storageKey);
            return new StoredObjectResource(
                    input,
                    fileNameFromKey(storageKey),
                    blankDefault(metadata.contentType(), "application/octet-stream"),
                    metadata.sizeBytes()
            );
        } catch (Exception ex) {
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED, ex);
        }
    }

    /**
     * 读取当前工作空间内的 UTF-8 文本对象。
     *
     * @param workspaceId 工作空间 ID
     * @param value       对象存储 URL 或 Key
     * @param maxBytes    最大读取字节数
     * @return UTF-8 文本
     */
    public String readUtf8Text(Long workspaceId, String value, long maxBytes) {
        return readUtf8Text(requireWorkspaceStorageKey(workspaceId, value), maxBytes);
    }

    /**
     * 读取服务端已完成权限校验的数据库对象 Key。
     *
     * @param value    数据库存储的对象 Key
     * @param maxBytes 最大读取字节数
     * @return UTF-8 文本
     */
    public String readTrustedUtf8Text(String value, long maxBytes) {
        String storageKey = storageKeyFrom(value);
        if (storageKey == null || storageKey.isBlank()) {
            throw new BusinessException(Code.MEDIA_FILE_INVALID);
        }
        return readUtf8Text(storageKey, maxBytes);
    }

    /**
     * 读取服务端已完成权限校验的数据库对象字节。
     *
     * @param value    数据库存储的对象 Key
     * @param maxBytes 最大读取字节数
     * @return 对象字节
     */
    public byte[] readTrustedBytes(String value, long maxBytes) {
        String storageKey = storageKeyFrom(value);
        if (storageKey == null || storageKey.isBlank()) {
            throw new BusinessException(Code.MEDIA_FILE_INVALID);
        }
        return readBytes(storageKey, maxBytes);
    }

    /**
     * 删除服务端已完成业务归属校验的数据库对象 Key。
     *
     * @param value 数据库存储的对象 Key
     */
    public void deleteTrustedObject(String value) {
        String storageKey = storageKeyFrom(value);
        if (storageKey == null || storageKey.isBlank()) {
            throw new BusinessException(Code.MEDIA_FILE_INVALID);
        }
        requireNonImmutableImage(storageKey);
        try {
            if (!minioUtils.removeObject(storageKey)) {
                throw new BusinessException(Code.OBJECT_STORAGE_DELETE_FAILED);
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.OBJECT_STORAGE_DELETE_FAILED, ex);
        }
    }

    /**
     * 判断是否是当前对象存储可识别的 URL 或 Key。
     *
     * @param value URL 或 Key
     * @return 可识别时返回 true
     */
    public boolean isObjectStorageReference(String value) {
        String text = blank(value);
        return !text.isBlank() && storageKeyFrom(text) != null;
    }

    /**
     * 检查引用的对象 Key 是否属于明确空间；只是 Key 归属预检，不证明资产已登记或字节未变化。
     */
    public boolean isWorkspaceObjectStorageReference(Long workspaceId, String value) {
        if (workspaceId == null || workspaceId <= 0) return false;
        String key = storageKeyFrom(value);
        return key != null && key.startsWith(workspacePrefix(workspaceId)) && isUnambiguousKey(key);
    }

    /**
     * 判断归一化后是否属于受保护图片目录，不做调用者权限判断。
     *
     * @param value 对象 URL 或 Key；已知 Bucket URL 按中间件规则解析
     * @return 是不可变图片目录时返回 true，包含尚未登记的上传对象
     */
    public boolean isImmutableImageReference(String value) {
        String key = storageKeyFrom(value);
        if (key == null) return false;
        String[] segments = key.split("/", 4);
        return segments.length == 4 && IMMUTABLE_IMAGE_SCENE.equals(segments[2]);
    }

    /**
     * 阻止通用删除、分片合并、普通资产更新与旧文件下载绕过不可变资产服务。
     *
     * @param value 对象 URL 或 Key，调用方仍需独立校验 Workspace
     */
    public void requireNonImmutableImage(String value) {
        String key = storageKeyFrom(value);
        // 不能让 SDK/代理把未命中受保护目录的点段或反斜线重新归一化成另一对象。
        if (key != null && !isUnambiguousKey(key)) {
            throw new BusinessException(Code.MEDIA_FILE_INVALID);
        }
        if (isImmutableImageReference(value)) {
            throw new BusinessException(Code.MATERIAL_IMAGE_IMMUTABLE);
        }
    }

    /**
     * 从对象存储下载为临时文件。
     *
     * @param value URL 或 Key
     * @param suffix 文件后缀
     * @return 临时文件
     */
    public Path downloadToTempFile(String value, String suffix) {
        String storageKey = storageKeyFrom(value);
        if (storageKey == null || storageKey.isBlank()) {
            return null;
        }
        Path target = null;
        try {
            String safeSuffix = blankDefault(suffix, suffixFromKey(storageKey));
            if (!safeSuffix.startsWith(".")) {
                safeSuffix = "." + safeSuffix;
            }
            target = Files.createTempFile(TEMP_FILE_PREFIX, safeSuffix);
            try (InputStream input = minioUtils.getObject(storageKey)) {
                Files.copy(input, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            return target;
        } catch (Exception ex) {
            if (target != null) {
                try {
                    Files.deleteIfExists(target);
                } catch (java.io.IOException ignored) {
                    // 下载失败保留原异常，清理临时文件尽力而为。
                }
            }
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED, ex);
        }
    }

    /**
     * 按明确空间限定对象下载；发布包中的引用即使被篡改也不能跨空间读取。
     */
    public Path downloadWorkspaceToTempFile(Long workspaceId, String value, String suffix) {
        return downloadToTempFile(requireWorkspaceStorageKey(workspaceId, value), suffix);
    }

    /**
     * 判断是否是对象存储临时下载文件。
     *
     * @param path 文件路径
     * @return 是临时文件时返回 true
     */
    public boolean isTempObjectFile(Path path) {
        return path != null && path.getFileName() != null && path.getFileName().toString().startsWith(TEMP_FILE_PREFIX);
    }

    private String objectKey(Long workspaceId, String category, String fileName) {
        LocalDate today = LocalDate.now();
        String safeScene = safeScenePath(category);
        String safeFileName = safeFileName(fileName);
        return PROJECT_PREFIX + "/" + workspaceId + "/" + safeScene + "/"
                + today.getYear() + "/" + twoDigits(today.getMonthValue()) + "/" + twoDigits(today.getDayOfMonth()) + "/"
                + UUID.randomUUID() + "-" + safeFileName;
    }

    private String stableObjectKey(Long workspaceId, String category, String fileName) {
        LocalDate today = LocalDate.now();
        String safeScene = safeScenePath(category);
        String safeFileName = safeFileName(fileName);
        return PROJECT_PREFIX + "/" + workspaceId + "/" + safeScene + "/"
                + today.getYear() + "/" + twoDigits(today.getMonthValue()) + "/" + twoDigits(today.getDayOfMonth()) + "/"
                + safeFileName;
    }

    private String readUtf8Text(String storageKey, long maxBytes) {
        return new String(readBytes(storageKey, maxBytes), StandardCharsets.UTF_8);
    }

    private byte[] readBytes(String storageKey, long maxBytes) {
        if (maxBytes <= 0L) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        try {
            MinioUtils.ObjectMetadata metadata = minioUtils.statObject(storageKey);
            if (metadata.sizeBytes() > maxBytes) {
                throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED, "对象正文超过单次阅读上限");
            }
            try (InputStream input = minioUtils.getObject(storageKey)) {
                byte[] bytes = input.readNBytes(Math.toIntExact(maxBytes + 1L));
                if (bytes.length > maxBytes) {
                    throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED, "对象正文超过单次阅读上限");
                }
                return bytes;
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED, ex);
        }
    }

    private String publicUrl(String objectKey) {
        return minioUtils.publicUrl(objectKey);
    }

    private String storageKeyFrom(String value) {
        return currentProjectKey(minioUtils.objectKey(value));
    }

    private String currentProjectKey(String value) {
        String objectKey = blank(value);
        return objectKey.startsWith(PROJECT_PREFIX + "/") ? objectKey : null;
    }

    private String requireWorkspaceStorageKey(Long workspaceId, String value) {
        if (workspaceId == null || workspaceId <= 0L) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        String storageKey = storageKeyFrom(value);
        if (storageKey == null || storageKey.isBlank()) {
            throw new BusinessException(Code.MEDIA_FILE_INVALID);
        }
        if (!storageKey.startsWith(workspacePrefix(workspaceId))) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        if (!isUnambiguousKey(storageKey)) {
            throw new BusinessException(Code.MEDIA_FILE_INVALID);
        }
        return storageKey;
    }

    private boolean isUnambiguousKey(String key) {
        return !key.contains("\\") && !key.contains("%") && !key.contains("//")
                && !key.contains("?") && !key.contains("#")
                && key.codePoints().noneMatch(Character::isISOControl)
                && java.util.Arrays.stream(key.split("/", -1))
                    .noneMatch(segment -> segment.isEmpty() || ".".equals(segment) || "..".equals(segment));
    }

    private String workspacePrefix(Long workspaceId) {
        if (workspaceId == null || workspaceId <= 0L) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return PROJECT_PREFIX + "/" + workspaceId + "/";
    }

    private String safeFileName(String value) {
        String fileName = blankDefault(value, "media.bin").replace('\\', '/');
        int slash = fileName.lastIndexOf('/');
        if (slash >= 0) {
            fileName = fileName.substring(slash + 1);
        }
        fileName = fileName.replaceAll("[^\\p{L}\\p{N}._-]+", "-").replaceAll("^-+|-+$", "");
        if (fileName.isBlank() || ".".equals(fileName) || "..".equals(fileName)) {
            return "media.bin";
        }
        return fileName.matches("^\\.[^.]+$") ? "media" + fileName : fileName;
    }

    private String safeScenePath(String value) {
        String[] rawSegments = blankDefault(value, DEFAULT_SCENE).replace('\\', '/').split("/+");
        StringBuilder result = new StringBuilder();
        for (String rawSegment : rawSegments) {
            String segment = safeSegment(rawSegment);
            if (result.length() > 0) {
                result.append("/");
            }
            result.append(segment);
        }
        return result.isEmpty() ? DEFAULT_SCENE : result.toString();
    }

    private String safeSegment(String value) {
        String segment = blank(value)
                .replaceAll("([a-z0-9])([A-Z])", "$1-$2")
                .replaceAll("([A-Z]+)([A-Z][a-z])", "$1-$2")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9._-]+", "-")
                .replaceAll("^-+|-+$", "");
        return segment.isBlank() || ".".equals(segment) || "..".equals(segment) ? DEFAULT_SCENE : segment;
    }

    private String fileNameFromKey(String key) {
        String text = blank(key);
        int slash = text.lastIndexOf('/');
        return slash >= 0 ? text.substring(slash + 1) : text;
    }

    private String suffixFromKey(String key) {
        String fileName = fileNameFromKey(key);
        int dot = fileName.lastIndexOf('.');
        return dot >= 0 ? fileName.substring(dot) : ".bin";
    }

    private String twoDigits(int value) {
        return value < 10 ? "0" + value : String.valueOf(value);
    }

    private String blankDefault(String value, String defaultValue) {
        String text = blank(value);
        return text.isBlank() ? defaultValue : text;
    }

    private String blank(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * 对象存储结果。
     */
    public record StoredObject(
            String storageKind,
            String storageKey,
            String publicUrl,
            String fileName,
            String contentType,
            Long sizeBytes,
            String checksum
    ) {
    }

    /**
     * 对象存储读取结果。
     *
     * @param inputStream 文件输入流
     * @param fileName    对象存储中的实际文件名
     * @param contentType 内容类型
     * @param sizeBytes   字节大小
     */
    public record StoredObjectResource(
            InputStream inputStream,
            String fileName,
            String contentType,
            long sizeBytes
    ) {
    }
}
