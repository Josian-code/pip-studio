package com.pip.studio.module.material.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.TextValues;
import com.pip.studio.module.material.entity.TbMediaAsset;
import com.pip.studio.module.material.mapper.TbMediaAssetMapper;
import com.pip.studio.module.material.model.dto.MediaAssetRefDTO;
import com.pip.studio.module.material.model.vo.MaterialAssetVO;
import com.pip.studio.module.material.service.MediaStorageService.StoredMedia;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.Collection;
import java.util.Map;

/**
 * 媒体资产服务，负责媒体事实的查询和写入。
 */
@Service
@RequiredArgsConstructor
public class MediaAssetService {

    private static final String STATUS_ACTIVE = "active";
    private static final String STORAGE_KIND_EXTERNAL = "external";
    private static final String STORAGE_KIND_LEGACY_MINIO = "minio";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final DateTimeFormatter MATERIAL_UPLOAD_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final TbMediaAssetMapper mediaAssetMapper;
    private final MediaStorageService mediaStorageService;
    private final ObjectStorageService objectStorageService;

    /**
     * 查询内容资产关联的媒体资产。
     *
     * @param workspaceId   工作空间 ID
     * @param contentItemId 内容资产 ID
     * @return 媒体资产列表
     */
    public List<TbMediaAsset> listContentMediaAssets(Long workspaceId, Long contentItemId) {
        return mediaAssetMapper.selectList(new LambdaQueryWrapper<TbMediaAsset>()
                .eq(TbMediaAsset::getWorkspaceId, workspaceId)
                .eq(TbMediaAsset::getContentItemId, contentItemId)
                .orderByAsc(TbMediaAsset::getCreateTime)
                .orderByAsc(TbMediaAsset::getId));
    }

    /**
     * 查询内容资产关联的媒体资产引用快照。
     *
     * @param workspaceId   工作空间 ID
     * @param contentItemId 内容资产 ID
     * @return 媒体资产引用快照列表
     */
    public List<MediaAssetRefDTO> listContentMediaAssetRefs(Long workspaceId, Long contentItemId) {
        return listContentMediaAssets(workspaceId, contentItemId).stream()
                .map(this::toMediaAssetRef)
                .filter(asset -> asset != null)
                .toList();
    }

    /**
     * 按当前工作空间批量读取媒体资产证据；调用方只能拿到快照，不能凭 ID 越权读取其他空间。
     */
    @Transactional(readOnly = true)
    public List<MediaAssetRefDTO> references(WorkspaceRequestContext context, Collection<Long> assetIds) {
        requireWorkspaceContext(context);
        if (assetIds == null || assetIds.isEmpty()) return List.of();
        var ids = assetIds.stream().filter(id -> id != null && id > 0).distinct().toList();
        if (ids.isEmpty()) return List.of();
        return mediaAssetMapper.selectList(new LambdaQueryWrapper<TbMediaAsset>()
                        .eq(TbMediaAsset::getWorkspaceId, context.getWorkspaceId())
                        .eq(TbMediaAsset::getStatus, STATUS_ACTIVE)
                        .in(TbMediaAsset::getId, ids))
                .stream().map(this::toMediaAssetRef).toList();
    }

    /**
     * 上传工作空间素材资产。
     *
     * @param context 工作空间上下文
     * @param file    上传文件
     * @return 素材资产响应
     */
    @Transactional(rollbackFor = Exception.class)
    public MaterialAssetVO uploadMaterialAsset(WorkspaceRequestContext context, MultipartFile file) {
        requireWorkspaceContext(context);
        if (file == null || file.isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        String suffix = materialFileSuffix(file);
        if (suffix.isBlank()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        try {
            byte[] bytes = file.getBytes();
            String fileName = materialUploadFileName(file.getOriginalFilename(), suffix);
            String contentType = TextValues.blankDefault(file.getContentType(), "image/" + suffix.substring(1));
            StoredMedia stored = mediaStorageService.storeMediaBytes(
                    context.getWorkspaceId(),
                    "materialAssetUpload",
                    fileName,
                    bytes,
                    contentType
            );
            ImageSize imageSize = readImageSize(bytes);
            TbMediaAsset asset = upsertMediaAsset(
                    context,
                    null,
                    "image",
                    "uploadedMaterialAsset",
                    fileName,
                    TextValues.blankDefault(stored.contentType(), contentType),
                    stored.sizeBytes(),
                    "",
                    TextValues.blankDefault(stored.storageKind(), ObjectStorageService.STORAGE_KIND),
                    stored.storageKey(),
                    TextValues.nullToEmpty(stored.checksum()),
                    imageSize.width(),
                    imageSize.height()
            );
            return toMaterialAssetVO(asset);
        } catch (IOException ex) {
            throw new BusinessException(Code.FILE_UPLOAD_INVALID);
        }
    }

    /**
     * 查询工作空间素材资产详情。
     *
     * @param context         工作空间上下文
     * @param materialAssetId 素材资产 ID
     * @return 素材资产响应
     */
    public MaterialAssetVO materialAssetDetail(WorkspaceRequestContext context, Long materialAssetId) {
        requireWorkspaceContext(context);
        if (materialAssetId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        TbMediaAsset asset = mediaAssetMapper.selectOne(new LambdaQueryWrapper<TbMediaAsset>()
                .eq(TbMediaAsset::getWorkspaceId, context.getWorkspaceId())
                .eq(TbMediaAsset::getId, materialAssetId)
                .last("limit 1"));
        if (asset == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        if (Boolean.TRUE.equals(asset.getImmutable()) || objectStorageService.isImmutableImageReference(asset.getStorageKey())) {
            throw new BusinessException(Code.MATERIAL_IMAGE_IMMUTABLE, "请通过创作图片接口读取该资产");
        }
        return toMaterialAssetVO(asset);
    }

    /**
     * 写入或更新媒体资产。
     *
     * @param context       工作空间上下文
     * @param contentItemId 内容资产 ID
     * @param assetType     资产类型
     * @param sourceType    来源类型
     * @param fileName      文件名
     * @param contentType   内容类型
     * @param sizeBytes     字节大小
     * @param prompt        生成提示词
     * @param storageKind   存储类型
     * @param storageKey    存储 Key
     * @param checksum      校验和
     * @param width         图片宽度
     * @param height        图片高度
     * @return 媒体资产
     */
    @Transactional(rollbackFor = Exception.class)
    public TbMediaAsset upsertMediaAsset(
            WorkspaceRequestContext context,
            Long contentItemId,
            String assetType,
            String sourceType,
            String fileName,
            String contentType,
            Long sizeBytes,
            String prompt,
            String storageKind,
            String storageKey,
            String checksum,
            Integer width,
            Integer height
    ) {
        requireWorkspaceContext(context);
        String safeStorageKind = normalizedStorageKind(storageKind);
        String safeStorageKey = normalizedStorageKey(context, safeStorageKind, storageKey);
        objectStorageService.requireNonImmutableImage(safeStorageKey);
        TbMediaAsset asset = findMediaAsset(context.getWorkspaceId(), contentItemId, safeStorageKey, sourceType);
        if (asset != null && Boolean.TRUE.equals(asset.getImmutable())) {
            throw new BusinessException(Code.MATERIAL_IMAGE_IMMUTABLE);
        }
        if (asset == null) {
            asset = new TbMediaAsset();
            asset.setWorkspaceId(context.getWorkspaceId());
            asset.setContentItemId(contentItemId);
            asset.setPlatformAccountId(context.getActivePlatformAccountId());
            asset.setAssetType(blankDefault(assetType, "image"));
            asset.setSourceType(blankDefault(sourceType, "unknown"));
            asset.setCreateUserId(context.getOperatorUserId());
        }
        asset.setStorageKind(safeStorageKind);
        asset.setStorageKey(safeStorageKey);
        asset.setFileName(blank(fileName));
        asset.setContentType(blank(contentType));
        asset.setSizeBytes(sizeBytes == null ? 0L : sizeBytes);
        asset.setChecksum(blank(checksum));
        asset.setWidth(width == null ? 0 : width);
        asset.setHeight(height == null ? 0 : height);
        asset.setPrompt(blank(prompt));
        asset.setStatus(STATUS_ACTIVE);
        asset.setMetaJson(mediaAssetMetaJson(context, asset));
        asset.setUpdateUserId(context.getOperatorUserId());
        if (asset.getId() == null) {
            mediaAssetMapper.insert(asset);
        } else {
            mediaAssetMapper.updateById(asset);
        }
        return asset;
    }

    private String normalizedStorageKey(
            WorkspaceRequestContext context,
            String storageKind,
            String storageKey
    ) {
        String value = blank(storageKey);
        if (value.isBlank()) {
            throw new BusinessException(Code.MEDIA_ASSET_INVALID);
        }
        if (isObjectStorageKind(storageKind)) {
            return objectStorageService.storageKey(context.getWorkspaceId(), value);
        }
        return value;
    }

    /**
     * 写入或更新媒体资产并返回跨模块引用快照。
     *
     * @param context       工作空间上下文
     * @param contentItemId 内容资产 ID
     * @param assetType     资产类型
     * @param sourceType    来源类型
     * @param fileName      文件名
     * @param contentType   内容类型
     * @param sizeBytes     字节大小
     * @param prompt        生成提示词
     * @param storageKind   存储类型
     * @param storageKey    存储 Key
     * @param checksum      校验和
     * @param width         图片宽度
     * @param height        图片高度
     * @return 媒体资产引用快照
     */
    @Transactional(rollbackFor = Exception.class)
    public MediaAssetRefDTO upsertMediaAssetRef(
            WorkspaceRequestContext context,
            Long contentItemId,
            String assetType,
            String sourceType,
            String fileName,
            String contentType,
            Long sizeBytes,
            String prompt,
            String storageKind,
            String storageKey,
            String checksum,
            Integer width,
            Integer height
    ) {
        return toMediaAssetRef(upsertMediaAsset(context, contentItemId, assetType, sourceType, fileName, contentType, sizeBytes, prompt, storageKind, storageKey, checksum, width, height));
    }

    /**
     * 写入视频/音频成品资产及其时长、编码证据。媒体元数据属于 material Owner，content 只保存快照。
     */
    @Transactional(rollbackFor = Exception.class)
    public MediaAssetRefDTO upsertGeneratedMediaAssetRef(
            WorkspaceRequestContext context, Long contentItemId, String sourceType, String fileName,
            String contentType, long sizeBytes, String storageKind, String storageKey, String checksum,
            int width, int height, long durationMillis, String codec) {
        var asset = upsertMediaAsset(context, contentItemId, "video".equals(mediaKind(contentType)) ? "video" : "audio",
                sourceType, fileName, contentType, sizeBytes, "", storageKind, storageKey, checksum, width, height);
        ObjectNode meta = parseJsonObject(asset.getMetaJson());
        ObjectNode derivative = objectField(meta, "derivative");
        derivative.put("durationMillis", durationMillis);
        derivative.put("codec", blank(codec));
        meta.set("derivative", derivative);
        asset.setMetaJson(meta.toString());
        mediaAssetMapper.updateById(asset);
        return toMediaAssetRef(asset);
    }

    private MediaAssetRefDTO toMediaAssetRef(TbMediaAsset asset) {
        if (asset == null || asset.getId() == null) {
            return null;
        }
        return new MediaAssetRefDTO(
                asset.getId(),
                asset.getContentItemId(),
                asset.getPlatformAccountId(),
                asset.getAssetType(),
                asset.getSourceType(),
                asset.getStorageKind(),
                asset.getStorageKey(),
                publicUrl(asset),
                asset.getFileName(),
                asset.getContentType(),
                asset.getSizeBytes(),
                asset.getWidth(),
                asset.getHeight(),
                asset.getStatus(),
                asset.getMetaJson(),
                asset.getChecksum()
        );
    }

    private TbMediaAsset findMediaAsset(Long workspaceId, Long contentItemId, String storageKey, String sourceType) {
        LambdaQueryWrapper<TbMediaAsset> wrapper = new LambdaQueryWrapper<TbMediaAsset>()
                .eq(TbMediaAsset::getWorkspaceId, workspaceId)
                .eq(TbMediaAsset::getStorageKey, storageKey)
                .eq(TbMediaAsset::getSourceType, sourceType);
        if (contentItemId == null) {
            wrapper.isNull(TbMediaAsset::getContentItemId);
        } else {
            wrapper.eq(TbMediaAsset::getContentItemId, contentItemId);
        }
        return mediaAssetMapper.selectOne(wrapper.last("limit 1"));
    }

    private TbMediaAsset findWorkspaceAsset(Long workspaceId, Long materialAssetId) {
        if (materialAssetId == null) {
            return null;
        }
        LambdaQueryWrapper<TbMediaAsset> wrapper = new LambdaQueryWrapper<TbMediaAsset>()
                .eq(TbMediaAsset::getWorkspaceId, workspaceId)
                .eq(TbMediaAsset::getStatus, STATUS_ACTIVE)
                .eq(TbMediaAsset::getId, materialAssetId);
        return mediaAssetMapper.selectOne(wrapper.last("limit 1"));
    }

    private MaterialAssetVO toMaterialAssetVO(TbMediaAsset asset) {
        if (asset == null) {
            return null;
        }
        return MaterialAssetVO.builder()
                .materialAssetId(asset.getId())
                .workspaceId(asset.getWorkspaceId())
                .contentItemId(asset.getContentItemId())
                .assetType(asset.getAssetType())
                .sourceType(asset.getSourceType())
                .publicUrl(publicUrl(asset))
                .fileName(asset.getFileName())
                .contentType(asset.getContentType())
                .sizeBytes(asset.getSizeBytes())
                .width(asset.getWidth())
                .height(asset.getHeight())
                .status(asset.getStatus())
                .build();
    }

    private String publicUrl(TbMediaAsset asset) {
        if (asset == null) {
            return "";
        }
        if (Boolean.TRUE.equals(asset.getImmutable()) || objectStorageService.isImmutableImageReference(asset.getStorageKey())) {
            return "";
        }
        String storageKey = blank(asset.getStorageKey());
        if (storageKey.isBlank()) {
            return "";
        }
        if (isObjectStorageKind(asset.getStorageKind())) {
            return objectStorageService.previewUrl(asset.getWorkspaceId(), storageKey);
        }
        return storageKey;
    }

    private boolean isObjectStorageKind(String storageKind) {
        return ObjectStorageService.STORAGE_KIND.equals(storageKind)
                || STORAGE_KIND_LEGACY_MINIO.equals(storageKind);
    }

    private String normalizedStorageKind(String storageKind) {
        String normalized = blankDefault(storageKind, STORAGE_KIND_EXTERNAL);
        return STORAGE_KIND_LEGACY_MINIO.equals(normalized)
                ? ObjectStorageService.STORAGE_KIND
                : normalized;
    }

    private String mediaKind(String contentType) {
        if (contentType == null) return "";
        if (contentType.startsWith("video/")) return "video";
        if (contentType.startsWith("audio/")) return "audio";
        return "";
    }

    private void requireWorkspaceContext(WorkspaceRequestContext context) {
        if (context == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (context.getWorkspaceId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    private String materialUploadFileName(String originalFilename, String suffix) {
        return MATERIAL_UPLOAD_TIME_FORMATTER.format(LocalDateTime.now())
                + "-"
                + safeFileStem(originalFilename)
                + "-"
                + UUID.randomUUID().toString().substring(0, 8)
                + suffix;
    }

    private String materialFileSuffix(MultipartFile file) {
        String name = TextValues.nullToEmpty(file.getOriginalFilename()).toLowerCase(Locale.ROOT);
        for (String suffix : List.of(".png", ".jpg", ".jpeg", ".webp", ".gif")) {
            if (name.endsWith(suffix)) {
                return suffix;
            }
        }
        String contentType = TextValues.nullToEmpty(file.getContentType()).toLowerCase(Locale.ROOT);
        return switch (contentType) {
            case "image/png" -> ".png";
            case "image/jpeg" -> ".jpg";
            case "image/webp" -> ".webp";
            case "image/gif" -> ".gif";
            default -> "";
        };
    }

    private String safeFileStem(String fileName) {
        String clean = TextValues.nullToEmpty(fileName)
                .replaceAll("\\.[A-Za-z0-9]{1,8}$", "")
                .replaceAll("[^A-Za-z0-9._-]", "-")
                .replaceAll("-+", "-")
                .replaceAll("^-|-$", "");
        return clean.isBlank() ? "asset" : clean.substring(0, Math.min(clean.length(), 48));
    }

    private ImageSize readImageSize(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return new ImageSize(0, 0);
        }
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null) {
                return new ImageSize(0, 0);
            }
            return new ImageSize(image.getWidth(), image.getHeight());
        } catch (Exception ignored) {
            return new ImageSize(0, 0);
        }
    }

    private String mediaAssetMetaJson(WorkspaceRequestContext context, TbMediaAsset asset) {
        ObjectNode meta = parseJsonObject(asset.getMetaJson());
        ObjectNode source = objectField(meta, "source");
        source.put("sourceType", blankDefault(asset.getSourceType(), "unknown"));
        source.put("sourceCategory", mediaSourceCategory(asset.getSourceType()));
        source.put("requestSource", context == null ? "" : blank(context.getRequestSource()));
        source.put("traceId", context == null ? "" : blank(context.getTraceId()));
        meta.set("source", source);

        ObjectNode storage = objectField(meta, "storage");
        storage.put("storageKind", blankDefault(asset.getStorageKind(), STORAGE_KIND_EXTERNAL));
        storage.put("storageKey", blank(asset.getStorageKey()));
        storage.remove("publicUrl");
        storage.put("checksum", blank(asset.getChecksum()));
        storage.put("sizeBytes", asset.getSizeBytes() == null ? 0L : asset.getSizeBytes());
        meta.set("storage", storage);

        ObjectNode derivative = objectField(meta, "derivative");
        derivative.put("assetType", blankDefault(asset.getAssetType(), "image"));
        derivative.put("variant", mediaVariant(asset.getSourceType()));
        derivative.put("contentType", blank(asset.getContentType()));
        derivative.put("width", asset.getWidth() == null ? 0 : asset.getWidth());
        derivative.put("height", asset.getHeight() == null ? 0 : asset.getHeight());
        meta.set("derivative", derivative);

        ObjectNode rights = objectField(meta, "rights");
        rights.put("copyrightStatus", defaultCopyrightStatus(asset.getSourceType()));
        rights.put("license", blankDefault(nodeText(rights, "license"), "workspaceInternal"));
        rights.put("sourceAttribution", blankDefault(nodeText(rights, "sourceAttribution"), sourceAttribution(asset.getSourceType())));
        rights.put("usageScope", blankDefault(nodeText(rights, "usageScope"), "workspaceContent"));
        meta.set("rights", rights);
        return meta.toString();
    }

    private ObjectNode parseJsonObject(String json) {
        try {
            JsonNode parsed = OBJECT_MAPPER.readTree(blankDefault(json, "{}"));
            if (parsed != null && parsed.isObject()) {
                return (ObjectNode) parsed;
            }
        } catch (Exception ignored) {
        }
        return OBJECT_MAPPER.createObjectNode();
    }

    private ObjectNode objectField(JsonNode root, String key) {
        JsonNode value = root == null ? null : root.get(key);
        return value != null && value.isObject() ? ((ObjectNode) value).deepCopy() : OBJECT_MAPPER.createObjectNode();
    }

    private String nodeText(JsonNode root, String key) {
        JsonNode value = root == null ? null : root.get(key);
        return value == null || value.isNull() ? "" : value.asText("");
    }

    private String mediaSourceCategory(String sourceType) {
        String value = blank(sourceType);
        if (value.startsWith("generated") || value.contains("Generate")) {
            return "generated";
        }
        if (value.startsWith("uploaded") || value.contains("Upload")) {
            return "uploaded";
        }
        if (value.contains("template")) {
            return "template";
        }
        return value.isBlank() ? "unknown" : "derived";
    }

    private String mediaVariant(String sourceType) {
        String value = blank(sourceType);
        if (value.toLowerCase().contains("cover")) {
            return "cover";
        }
        if (value.toLowerCase().contains("inline")) {
            return "inlineImage";
        }
        if (value.toLowerCase().contains("sticker")) {
            return "stickerImage";
        }
        return value.isBlank() ? "original" : value;
    }

    private String defaultCopyrightStatus(String sourceType) {
        String category = mediaSourceCategory(sourceType);
        return switch (category) {
            case "generated" -> "aiGenerated";
            case "uploaded" -> "userProvided";
            case "template" -> "templateAsset";
            default -> "unknown";
        };
    }

    private String sourceAttribution(String sourceType) {
        String category = mediaSourceCategory(sourceType);
        return switch (category) {
            case "generated" -> "workspace ai generation";
            case "uploaded" -> "workspace user upload";
            case "template" -> "template asset library";
            default -> "";
        };
    }

    private String blank(CharSequence value) {
        return TextValues.trimToEmpty(value);
    }

    private String blankDefault(CharSequence value, String fallback) {
        return TextValues.blankDefault(value, fallback);
    }

    private record ImageSize(Integer width, Integer height) {
    }
}
