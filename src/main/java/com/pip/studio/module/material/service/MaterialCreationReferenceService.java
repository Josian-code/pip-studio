package com.pip.studio.module.material.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.enums.CreativeSourceScopeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.material.entity.TbMediaAsset;
import com.pip.studio.module.material.mapper.TbMediaAssetMapper;
import com.pip.studio.module.material.model.dto.MaterialCreationRefDTO;
import com.pip.studio.module.material.model.dto.MaterialFrozenImageRefDTO;
import com.pip.studio.module.material.model.dto.MaterialSourceParseRequest;
import com.pip.studio.module.material.model.dto.MaterialSourceContentDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.List;

/** 媒体 Owner 的有权限引用读取；不复用旧 VO 或向 content 暴露持久化实体。 */
@Service
public class MaterialCreationReferenceService {
    /** 沿用现有素材资产的有效状态。 */
    private static final String ACTIVE_STATUS = "active";
    /** 文字资料单文件上限，单位字节；解析不解压、不运行脚本。 */
    private static final int MAX_TEXT_BYTES = 1_000_000;
    /** 图片参考单文件上限，单位字节。 */
    private static final int MAX_IMAGE_BYTES = MaterialImageInspectionService.MAX_IMAGE_BYTES;
    /** PDF 和现代 Office 单文件上限，单位字节。 */
    private static final long MAX_DOCUMENT_BYTES = 50L * 1024 * 1024;
    /** 音视频单文件上限，单位字节；元数据读取不执行媒体。 */
    private static final long MAX_MEDIA_BYTES = 500L * 1024 * 1024;
    /** 直接上传 Key 的最大字符数。 */
    private static final int MAX_STORAGE_KEY_CHARS = 1024;
    /** 纯文字资料后缀。 */
    private static final Set<String> TEXT_SUFFIXES = Set.of("txt", "md", "markdown", "csv");
    /** 图片快照对象场景；每次使用新的随机 Key，不覆盖原对象。 */
    private static final String SNAPSHOT_SCENE = "creation-source";
    /** 直接文件上传路径的后缀，禁止 ../、转义路径及非上传场景。 */
    private static final String UPLOAD_KEY_SUFFIX =
            "(content|material)/[0-9]{4}/[0-9]{2}/[0-9]{2}/[a-fA-F0-9-]{36}-[\\p{L}\\p{N}._-]+";
    private final WorkspaceService workspaceService;
    private final TbMediaAssetMapper assetMapper;
    private final ObjectStorageService objectStorageService;
    private final MaterialImageInspectionService imageInspectionService;
    private final MaterialSourceParserRegistry parserRegistry;
    private final MaterialImageOcrService imageOcrService;

    /**
     * Spring 运行时构造完整资料解析链路。
     */
    @Autowired
    public MaterialCreationReferenceService(
            WorkspaceService workspaceService,
            TbMediaAssetMapper assetMapper,
            ObjectStorageService objectStorageService,
            MaterialImageInspectionService imageInspectionService,
            MaterialSourceParserRegistry parserRegistry,
            MaterialImageOcrService imageOcrService
    ) {
        this.workspaceService = workspaceService;
        this.assetMapper = assetMapper;
        this.objectStorageService = objectStorageService;
        this.imageInspectionService = imageInspectionService;
        this.parserRegistry = parserRegistry;
        this.imageOcrService = imageOcrService;
    }

    /**
     * 保留既有单元测试和模块内直接构造的图片证据边界。
     */
    public MaterialCreationReferenceService(
            WorkspaceService workspaceService,
            TbMediaAssetMapper assetMapper,
            ObjectStorageService objectStorageService,
            MaterialImageInspectionService imageInspectionService
    ) {
        this(workspaceService, assetMapper, objectStorageService, imageInspectionService,
                new MaterialSourceParserRegistry(List.of()), new TesseractImageOcrService());
    }

    /**
     * 校验空间素材可引用并返回最小元数据，不读取文件、不触发网络。
     *
     * @param context 明确空间和操作者，重新校验 material.read
     * @param assetId 现有媒体素材 ID
     * @return 当前引用；跨空间、已删除或无效状态一律按不存在处理
     */
    public MaterialCreationRefDTO reference(WorkspaceRequestContext context, Long assetId) {
        if (context == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.MATERIAL_READ);
        if (assetId == null || assetId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var row = assetMapper.selectOne(Wrappers.<TbMediaAsset>lambdaQuery()
                .select(TbMediaAsset::getId, TbMediaAsset::getVersion, TbMediaAsset::getContentType,
                        TbMediaAsset::getFileName, TbMediaAsset::getSizeBytes)
                .eq(TbMediaAsset::getWorkspaceId, context.getWorkspaceId()).eq(TbMediaAsset::getId, assetId)
                .eq(TbMediaAsset::getStatus, ACTIVE_STATUS));
        if (row == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        return new MaterialCreationRefDTO(row.getId(), row.getVersion(), row.getContentType(), row.getFileName(), row.getSizeBytes());
    }

    /**
     * 验证已有直接上传路径的空间与场景；仅校验引用，不打开对象。
     *
     * @param context 当前有效成员，要求 material.read
     * @param key 文件上传返回的稳定 Key，不接受公开 URL 或任务/凭据目录
     * @return 已校验 Key；文件存在性由后台读取阶段核实
     */
    public String requireUploadKey(WorkspaceRequestContext context, String key) {
        requireRead(context);
        String prefix = "pipfile/" + context.getWorkspaceId() + "/";
        if (key == null || !key.startsWith(prefix) || key.length() > MAX_STORAGE_KEY_CHARS
                || !key.substring(prefix.length()).matches(UPLOAD_KEY_SUFFIX)) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
        }
        return objectStorageService.storageKey(context.getWorkspaceId(), key);
    }

    /**
     * 后台读取资料，校验字节、版本和实际类型；图片保存独立对象快照。
     *
     * @param context 明确空间和操作者，要求 material.read 与 content.write
     * @param assetId 素材 ID，与 uploadKey 二选一
     * @param uploadKey 现有直接上传 Key
     * @return 实际读取证据；不访问外链，不把文件名或声明 MIME 当成事实
     */
    @Transactional(propagation = Propagation.NEVER)
    public MaterialSourceContentDTO capture(WorkspaceRequestContext context, Long assetId, String uploadKey) {
        return capture(context, assetId, uploadKey, true, false);
    }

    /**
     * 后台读取资料并按显式开关请求 OCR 或音视频转写。
     *
     * @param context 明确空间和操作者，要求 material.read 与 content.write
     * @param assetId 素材 ID，与 uploadKey 二选一
     * @param uploadKey 现有直接上传 Key
     * @param requestOcr 是否请求已受控的图片 OCR
     * @param requestTranscript 是否请求已受控的音视频转写
     * @return 实际解析证据；外部能力不可用时明确返回空结果和警告
     */
    @Transactional(propagation = Propagation.NEVER)
    public MaterialSourceContentDTO capture(
            WorkspaceRequestContext context,
            Long assetId,
            String uploadKey,
            boolean requestOcr,
            boolean requestTranscript
    ) {
        requireRead(context);
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.CONTENT_WRITE);
        if ((assetId != null) == (uploadKey != null)) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
        }
        TbMediaAsset asset = assetId == null ? null : requireAsset(context, assetId);
        String originalKey = asset == null ? requireUploadKey(context, uploadKey)
                : objectStorageService.storageKey(context.getWorkspaceId(), asset.getStorageKey());
        var resource = objectStorageService.openObject(context.getWorkspaceId(), originalKey);
        String fileName = asset == null
                ? originalKey.substring(originalKey.lastIndexOf('/') + 1)
                : asset.getFileName();
        String declaredType = mediaType(resource.contentType());
        long sizeBytes = resource.sizeBytes();
        close(resource);
        if (sizeBytes <= 0 || sizeBytes > maximumFor(fileName, declaredType)) {
            throw new BusinessException(Code.CREATIVE_SOURCE_LIMIT_EXCEEDED);
        }

        Path temporaryFile = objectStorageService.downloadWorkspaceToTempFile(
                context.getWorkspaceId(), originalKey, suffix(fileName));
        try {
            var detection = MaterialSourceFileDetector.detect(temporaryFile, fileName, declaredType);
            if ("unknown".equals(detection.family()) || "archive".equals(detection.family())) {
                throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED);
            }
            String checksum = checksum(temporaryFile, sizeBytes);
            if (asset != null) {
                var current = requireAsset(context, assetId);
                if (!Objects.equals(asset.getVersion(), current.getVersion())
                        || !Objects.equals(asset.getStorageKey(), current.getStorageKey())
                        || asset.getSizeBytes() != null && asset.getSizeBytes() != sizeBytes
                        || asset.getChecksum() != null && !asset.getChecksum().isBlank()
                        && !asset.getChecksum().equalsIgnoreCase(checksum)) {
                    throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
                }
            }
            if ("image".equals(detection.family())) {
                return captureImage(context, asset, assetId, originalKey, fileName, sizeBytes,
                        temporaryFile, detection.contentType(), checksum, requestOcr);
            }

            var parsed = parserRegistry.parse(new MaterialSourceParseRequest(
                    temporaryFile, fileName, declaredType, detection.contentType(), sizeBytes,
                    requestOcr, requestTranscript));
            if ("unsupported".equals(parsed.parseStatus())) {
                throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED);
            }
            CreativeSourceScopeEnum scope = textScope(detection.family(), parsed.text());
            return new MaterialSourceContentDTO(
                    assetId,
                    asset == null ? null : asset.getVersion(),
                    originalKey,
                    null,
                    fileName,
                    detection.contentType(),
                    sizeBytes,
                    checksum,
                    scope,
                    parsed.text(),
                    parsed.widthPx(),
                    parsed.heightPx(),
                    parsed.parserKey(),
                    parsed.parseStatus(),
                    parsed.detectedType(),
                    parsed.metadataJson(),
                    parsed.pageCount(),
                    parsed.durationMs(),
                    parsed.transcriptProvider(),
                    parsed.warnings(),
                    true
            );
        } finally {
            deleteTemporaryFile(temporaryFile);
        }
    }

    private MaterialSourceContentDTO captureImage(
            WorkspaceRequestContext context,
            TbMediaAsset asset,
            Long assetId,
            String originalKey,
            String fileName,
            long sizeBytes,
            Path temporaryFile,
            String detectedType,
            String checksum,
            boolean requestOcr
    ) {
        if (!Set.of("image/png", "image/jpeg").contains(detectedType) || sizeBytes > MAX_IMAGE_BYTES) {
            throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED);
        }
        try {
            byte[] bytes = Files.readAllBytes(temporaryFile);
            var image = imageInspectionService.inspect(bytes);
            if (!detectedType.equals(image.contentType()) || !checksum.equals(DigestUtil.sha256Hex(bytes))) {
                throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED);
            }
            var stored = objectStorageService.uploadBytes(context.getWorkspaceId(), SNAPSHOT_SCENE,
                    "reference." + image.suffix(), image.contentType(), bytes);
            if (stored == null || !checksum.equals(stored.checksum())) {
                throw new BusinessException(Code.OBJECT_STORAGE_UPLOAD_FAILED);
            }
            var ocr = requestOcr
                    ? imageOcrService.extract(temporaryFile, detectedType)
                    : com.pip.studio.module.material.model.dto.MaterialImageOcrResult.unavailable("本次未请求 OCR。");
            String text = ocr.available() ? ocr.text().strip() : "";
            String status = text.isBlank() ? "metadataOnly" : "ready";
            String metadata = "{\"widthPx\":" + image.width() + ",\"heightPx\":" + image.height()
                    + ",\"ocrAvailable\":" + ocr.available() + "}";
            List<String> warnings = text.isBlank()
                    ? List.of(ocr.message().isBlank() ? "图片只完成格式和尺寸核验，未取得 OCR 文字。" : ocr.message())
                    : List.of();
            return new MaterialSourceContentDTO(
                    assetId,
                    asset == null ? null : asset.getVersion(),
                    originalKey,
                    stored.storageKey(),
                    fileName,
                    detectedType,
                    sizeBytes,
                    checksum,
                    text.isBlank() ? CreativeSourceScopeEnum.MEDIA_REFERENCE : CreativeSourceScopeEnum.EXTRACTED_TEXT,
                    text,
                    image.width(),
                    image.height(),
                    "image-inspection-ocr-v1",
                    status,
                    detectedType,
                    metadata,
                    null,
                    null,
                    ocr.provider(),
                    warnings,
                    true
            );
        } catch (IOException exception) {
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED, exception);
        }
    }

    private CreativeSourceScopeEnum textScope(String family, String text) {
        if (text == null || text.isBlank()) {
            return CreativeSourceScopeEnum.UNAVAILABLE;
        }
        return "text".equals(family) ? CreativeSourceScopeEnum.DOCUMENT_TEXT
                : CreativeSourceScopeEnum.EXTRACTED_TEXT;
    }

    private long maximumFor(String fileName, String declaredType) {
        String suffix = suffix(fileName);
        if (TEXT_SUFFIXES.contains(suffix) || declaredType.startsWith("text/")) {
            return MAX_TEXT_BYTES;
        }
        if (Set.of("png", "jpg", "jpeg", "gif").contains(suffix) || declaredType.startsWith("image/")) {
            return MAX_IMAGE_BYTES;
        }
        if (declaredType.startsWith("audio/") || declaredType.startsWith("video/")
                || Set.of("mp3", "wav", "ogg", "oga", "aac", "m4a", "mp4", "mov", "webm", "avi", "mkv")
                .contains(suffix)) {
            return MAX_MEDIA_BYTES;
        }
        return MAX_DOCUMENT_BYTES;
    }

    private String checksum(Path file, long expectedSize) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long total = 0L;
            byte[] buffer = new byte[64 * 1024];
            try (InputStream input = Files.newInputStream(file)) {
                int read;
                while ((read = input.read(buffer)) >= 0) {
                    if (read == 0) {
                        continue;
                    }
                    total += read;
                    digest.update(buffer, 0, read);
                }
            }
            if (total != expectedSize) {
                throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED, exception);
        }
    }

    private void close(ObjectStorageService.StoredObjectResource resource) {
        try {
            resource.inputStream().close();
        } catch (IOException exception) {
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED, exception);
        }
    }

    private void deleteTemporaryFile(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // 临时目录清理由对象存储适配层负责兜底，不能覆盖本次解析结果。
        }
    }

    /**
     * 在模型调用前按原冻结身份读取参考图；重新核对成员权限、私有快照、字节和媒体规格。
     *
     * @param context 原任务空间及操作者
     * @param reference 来源快照写入冻结步骤的不可变引用
     * @return 与原来源摘要完全一致的图片字节，不回传给前端或 Job 事件
     */
    @Transactional(propagation = Propagation.NEVER)
    public byte[] readFrozenImage(WorkspaceRequestContext context, MaterialFrozenImageRefDTO reference) {
        requireRead(context);
        String prefix = "pipfile/" + context.getWorkspaceId() + "/" + SNAPSHOT_SCENE + "/";
        if (reference == null || reference.storageKey() == null || !reference.storageKey().startsWith(prefix)
                || reference.sizeBytes() <= 0 || reference.sizeBytes() > MAX_IMAGE_BYTES
                || reference.checksum() == null || !reference.checksum().matches("[a-f0-9]{64}")
                || !Set.of("image/png", "image/jpeg").contains(reference.contentType())) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
        }
        var resource = objectStorageService.openObject(context.getWorkspaceId(), reference.storageKey());
        if (resource.sizeBytes() != reference.sizeBytes() || !reference.contentType().equals(mediaType(resource.contentType()))) {
            try {
                resource.inputStream().close();
            } catch (IOException ignored) {
                // 对象已不可用时保持原错误，不把关闭失败误报成可调用模型。
            }
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
        }
        try (var input = resource.inputStream()) {
            byte[] bytes = input.readNBytes(MAX_IMAGE_BYTES + 1);
            if (bytes.length != reference.sizeBytes() || !reference.checksum().equals(DigestUtil.sha256Hex(bytes))) {
                throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
            }
            var inspected = imageInspectionService.inspect(bytes);
            if (!reference.contentType().equals(inspected.contentType())
                    || reference.widthPx() != inspected.width() || reference.heightPx() != inspected.height()) {
                throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
            }
            return bytes;
        } catch (IOException exception) {
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED);
        }
    }

    private TbMediaAsset requireAsset(WorkspaceRequestContext context, Long assetId) {
        if (assetId == null || assetId <= 0) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
        }
        var asset = assetMapper.selectOne(Wrappers.<TbMediaAsset>lambdaQuery()
                .eq(TbMediaAsset::getWorkspaceId, context.getWorkspaceId()).eq(TbMediaAsset::getId, assetId)
                .eq(TbMediaAsset::getStatus, ACTIVE_STATUS));
        if (asset == null) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
        }
        if (asset.getStorageKey() == null || asset.getStorageKind() == null
                || !Set.of(ObjectStorageService.STORAGE_KIND, "minio").contains(asset.getStorageKind())) {
            throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED);
        }
        return asset;
    }

    private String mediaType(String value) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED);
        }
        try {
            var mime = MediaType.parseMediaType(value);
            return mime.getType().toLowerCase(Locale.ROOT) + "/" + mime.getSubtype().toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED);
        }
    }

    private String suffix(String name) {
        return name == null ? "" : name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }

    private void requireRead(WorkspaceRequestContext context) {
        if (context == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.MATERIAL_READ);
    }

}
