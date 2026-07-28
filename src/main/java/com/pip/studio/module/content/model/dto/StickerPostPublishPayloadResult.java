package com.pip.studio.module.content.model.dto;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 公众号贴图发布事实写入结果。
 *
 * @param contentItemId  内容资产 ID
 * @param requestPayload 写入关系后的请求快照
 */
public record StickerPostPublishPayloadResult(Long contentItemId, JsonNode requestPayload) {
}
