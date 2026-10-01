package com.pip.studio.module.material.model.dto;

import com.pip.studio.common.enums.CreativeSourceScopeEnum;

import java.util.List;

/**
 * 素材 Owner 已校验的读取证据；图片只提供字节摘要，不声称完成视觉理解。
 *
 * @param assetId 可空素材 ID；直接上传文件没有资产行
 * @param assetVersion 可空素材行版本
 * @param originalStorageKey 已校验的原对象 Key，不是任意远端 URL
 * @param storageKey 图片的独立快照对象 Key，文本为空
 * @param fileName 存储端文件名
 * @param contentType 已匹配实际内容的 MIME
 * @param sizeBytes 实际读取字节数
 * @param checksum 实际字节 SHA-256
 * @param scope 实际读取范围
 * @param text UTF-8 文件文字，图片为空
 * @param widthPx 图片宽度，文本为空
 * @param heightPx 图片高度，文本为空
 * @param parserKey 实际使用的解析器
 * @param parseStatus 解析状态
 * @param detectedContentType 服务端按字节识别的 MIME
 * @param metadataJson 结构化元数据 JSON
 * @param pageCount 文档页数
 * @param durationMs 音视频时长，单位毫秒
 * @param transcriptProvider 音视频或 OCR 文本提供方
 * @param warnings 解析边界提示
 * @param sourceVerified 是否完成服务端字节和格式核验
 */
public record MaterialSourceContentDTO(Long assetId, Long assetVersion, String originalStorageKey, String storageKey, String fileName,
        String contentType, long sizeBytes, String checksum, CreativeSourceScopeEnum scope, String text,
        Integer widthPx, Integer heightPx, String parserKey, String parseStatus, String detectedContentType,
        String metadataJson, Integer pageCount, Long durationMs, String transcriptProvider, List<String> warnings,
        boolean sourceVerified) {

    /**
     * 兼容已有内容读取器的最小构造方式；新字段使用保守默认值。
     */
    public MaterialSourceContentDTO(Long assetId, Long assetVersion, String originalStorageKey, String storageKey,
                                    String fileName, String contentType, long sizeBytes, String checksum,
                                    CreativeSourceScopeEnum scope, String text, Integer widthPx, Integer heightPx) {
        this(assetId, assetVersion, originalStorageKey, storageKey, fileName, contentType, sizeBytes, checksum,
                scope, text, widthPx, heightPx, "legacy", text == null || text.isBlank() ? "empty" : "ready",
                contentType, "{}", null, null, "", List.of(), true);
    }

    public MaterialSourceContentDTO {
        parserKey = parserKey == null ? "" : parserKey;
        parseStatus = parseStatus == null ? "" : parseStatus;
        detectedContentType = detectedContentType == null ? "" : detectedContentType;
        metadataJson = metadataJson == null || metadataJson.isBlank() ? "{}" : metadataJson;
        transcriptProvider = transcriptProvider == null ? "" : transcriptProvider;
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    @Override
    public String toString() {
        return "MaterialSourceContentDTO[assetId=" + assetId + ", scope=" + scope + "]";
    }
}
