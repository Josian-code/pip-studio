package com.pip.studio.module.material.model.dto;

/**
 * 跨模块使用的媒体资产引用快照。
 *
 * @param mediaAssetId      媒体资产 ID
 * @param contentItemId     内容资产 ID
 * @param platformAccountId 平台账号 ID
 * @param assetType         资产类型
 * @param sourceType        来源类型
 * @param storageKind       存储类型
 * @param storageKey        存储 Key
 * @param publicUrl         同源访问路径
 * @param fileName          文件名
 * @param contentType       内容类型
 * @param sizeBytes         字节大小
 * @param width             宽度
 * @param height            高度
 * @param status            记录状态
 * @param metaJson          扩展元数据 JSON
 */
public record MediaAssetRefDTO(
        Long mediaAssetId,
        Long contentItemId,
        Long platformAccountId,
        String assetType,
        String sourceType,
        String storageKind,
        String storageKey,
        String publicUrl,
        String fileName,
        String contentType,
        Long sizeBytes,
        Integer width,
        Integer height,
        String status,
        String metaJson,
        String checksum
) {
    public MediaAssetRefDTO(Long mediaAssetId, Long contentItemId, Long platformAccountId, String assetType,
            String sourceType, String storageKind, String storageKey, String publicUrl, String fileName,
            String contentType, Long sizeBytes, Integer width, Integer height, String status, String metaJson) {
        this(mediaAssetId, contentItemId, platformAccountId, assetType, sourceType, storageKind, storageKey,
                publicUrl, fileName, contentType, sizeBytes, width, height, status, metaJson, "");
    }
}
