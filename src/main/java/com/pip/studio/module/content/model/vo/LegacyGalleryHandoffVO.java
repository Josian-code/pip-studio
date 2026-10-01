package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.LegacyGalleryHandoffDTO;
import java.util.List;

/** 只读短期快照；页面 URL 只保存随机 ID，不保存正文或图片引用。 */
public record LegacyGalleryHandoffVO(
        String id, String workspaceId, String contentItemId,
        String sourceBodyId, String sourceHash,
        String title, String caption, List<Image> images) {
    public record Image(String assetId, String reference, String name) {}

    public static LegacyGalleryHandoffVO from(LegacyGalleryHandoffDTO value) {
        return new LegacyGalleryHandoffVO(value.id(), value.workspaceId().toString(),
                value.contentItemId() == null ? null : value.contentItemId().toString(),
                value.sourceBodyId() == null ? null : value.sourceBodyId().toString(), value.sourceHash(),
                value.title(), value.caption(), value.images().stream()
                    .map(image -> new Image(image.assetId().toString(), image.reference(), image.name()))
                    .toList());
    }
}
