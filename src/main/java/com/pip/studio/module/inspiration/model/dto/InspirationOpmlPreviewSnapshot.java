package com.pip.studio.module.inspiration.model.dto;

import java.util.List;

/**
 * Redis 中短期保存的 OPML 预览快照。
 */
public record InspirationOpmlPreviewSnapshot(
        Long workspaceId,
        Long userId,
        String token,
        List<InspirationOpmlPreviewEntry> items
) {

    public InspirationOpmlPreviewSnapshot {
        items = items == null ? List.of() : List.copyOf(items);
    }
}
