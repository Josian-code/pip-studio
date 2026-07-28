package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.util.JsonPayloads;

/**
 * 热点失败证据候选，只在抓取线程内短暂承载原始响应字节，不直接持久化。
 *
 * @param payloadBytes 原始响应字节
 * @param contentType  响应内容类型
 */
public record HotspotFailureEvidencePayload(
        byte[] payloadBytes,
        String contentType
) {

    public HotspotFailureEvidencePayload {
        payloadBytes = payloadBytes == null ? new byte[0] : payloadBytes.clone();
        contentType = JsonPayloads.valueOrEmpty(contentType).strip();
    }

    @Override
    public byte[] payloadBytes() {
        return payloadBytes.clone();
    }

    /**
     * 判断当前候选是否包含可处理的响应体。
     *
     * @return 是否有响应字节
     */
    public boolean available() {
        return payloadBytes.length > 0;
    }
}
