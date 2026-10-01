package com.pip.studio.module.content.model.form;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/** 旧编辑器当前有序完成稿；外部链接和未登记图片仍由素材 Owner 拒绝。 */
public record LegacyGalleryHandoffForm(
        @NotNull Long workspaceId, Long contentItemId, String title, String caption,
        @Valid List<Image> images) {
    public record Image(Long assetId, String reference, String name) {}
}
