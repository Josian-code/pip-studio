package com.pip.studio.module.user.model.dto;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 用户模型和个人资料归一化只读快照。
 *
 * @param payload 归一化后的用户资料树
 */
public record UserProfileSnapshot(JsonNode payload) {

    /**
     * 返回快照 JSON 文本，供仍在迁移期的内部 payload 边界解析。
     *
     * @return JSON 文本
     */
    public String toJsonString() {
        return payload == null || payload.isNull() ? "{}" : payload.toString();
    }
}
