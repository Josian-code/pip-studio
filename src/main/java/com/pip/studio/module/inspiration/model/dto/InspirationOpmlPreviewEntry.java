package com.pip.studio.module.inspiration.model.dto;

/**
 * OPML 预览内部条目。
 */
public record InspirationOpmlPreviewEntry(
        String itemKey,
        String folderPath,
        String title,
        String feedUrl,
        String homeUrl,
        String status,
        Long existingChannelId
) {
}
