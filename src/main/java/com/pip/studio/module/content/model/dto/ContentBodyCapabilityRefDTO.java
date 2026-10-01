package com.pip.studio.module.content.model.dto;

/**
 * 当前可变正文的只读身份与版本投影，不含正文、媒体、来源或冻结承诺。
 *
 * @param contentItemId 作品 ID
 * @param contentBodyId 正文 ID
 * @param contentType 规范化形式；历史 stickerPost 映射为 image，未知值保留以拒绝匹配
 * @param itemVersion 当前作品行 CAS
 * @param bodyVersion 当前正文行 CAS
 * @param versionNo 正文业务版本，可空
 */
public record ContentBodyCapabilityRefDTO(Long contentItemId, Long contentBodyId, String contentType,
        Long itemVersion, Long bodyVersion, Integer versionNo) {
}
