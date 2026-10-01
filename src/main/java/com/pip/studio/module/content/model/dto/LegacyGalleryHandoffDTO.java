package com.pip.studio.module.content.model.dto;

import java.util.List;

/** 仅作短期交接的有序图片组，永久事实仍由 material/content Owner 保存。 */
public record LegacyGalleryHandoffDTO(
        String id, Long workspaceId, Long operatorUserId, Long contentItemId,
        Long sourceBodyId, String sourceHash,
        String title, String caption, List<Image> images, long expiresAtEpochMillis) {
    public record Image(Long assetId, String reference, String name) {}
}
