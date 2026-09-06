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
        Long existingChannelId,
        String inspirationType,
        Boolean isPrivate,
        Boolean hideFromTimeline
) {
    public InspirationOpmlPreviewEntry(String itemKey, String folderPath, String title, String feedUrl,
            String homeUrl, String status, Long existingChannelId) {
        this(itemKey, folderPath, title, feedUrl, homeUrl, status, existingChannelId, null, null, null);
    }
}
