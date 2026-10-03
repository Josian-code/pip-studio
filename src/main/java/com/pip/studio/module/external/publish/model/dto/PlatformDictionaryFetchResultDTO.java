package com.pip.studio.module.external.publish.model.dto;

import java.time.LocalDateTime;

/**
 * 平台动态字典受控刷新结果；valuesJson 必须是规范化 JSON 数组或对象。
 *
 * @param externalVersion 平台返回的字典版本
 * @param valuesJson 规范化字典值 JSON
 * @param expiresAt 新快照失效时间，必须晚于当前 UTC 时间
 */
public record PlatformDictionaryFetchResultDTO(
        String externalVersion,
        String valuesJson,
        LocalDateTime expiresAt
) {
}
