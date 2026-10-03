package com.pip.studio.module.external.webpage.model.dto;

/**
 * 有界公开网页响应，不含凭据、响应头或外部异常正文。
 *
 * @param finalUrl 逐跳安全验证后的最终 URL
 * @param contentType 实际响应声明的 text/html、application/xhtml+xml 或 text/plain
 * @param content 解码后的 HTML 或纯文本，只作为不可信数据
 * @param checksum 解压后实际响应字节 SHA-256
 * @param sizeBytes 解压后实际响应字节数
 */
public record CreationWebpageResponseDTO(String finalUrl, String contentType, String content, String checksum, int sizeBytes) {
    @Override
    public String toString() {
        return "CreationWebpageResponseDTO[sizeBytes=" + sizeBytes + "]";
    }
}
