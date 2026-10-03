package com.pip.studio.module.external.publish.model.dto;

/**
 * 平台动态字典刷新请求；只携带已登记的稳定标识，不携带任意 URL、脚本或秘密。
 *
 * @param platformKey 发布平台稳定键
 * @param sceneKey 可选发布场景
 * @param dictionaryKey 字典稳定键
 * @param externalVersion 当前已知外部版本
 */
public record PlatformDictionaryFetchRequestDTO(
        String platformKey,
        String sceneKey,
        String dictionaryKey,
        String externalVersion
) {
}
