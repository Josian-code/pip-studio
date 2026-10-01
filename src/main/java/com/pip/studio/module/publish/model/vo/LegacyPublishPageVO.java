package com.pip.studio.module.publish.model.vo;

import java.util.List;

/** 分页有界目录；每种历史记录独立 ID 游标，避免跨表 ID 碰撞漏项。 */
public record LegacyPublishPageVO<T>(List<T> items, boolean hasMore, String nextCursor) {
}
