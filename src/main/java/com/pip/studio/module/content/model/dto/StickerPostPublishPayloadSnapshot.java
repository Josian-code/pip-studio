package com.pip.studio.module.content.model.dto;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 公众号贴图发布事实写入快照。
 *
 * @param requestPayload 发布请求快照
 * @param publishResult  发布结果快照
 */
public record StickerPostPublishPayloadSnapshot(JsonNode requestPayload, JsonNode publishResult) {
}
