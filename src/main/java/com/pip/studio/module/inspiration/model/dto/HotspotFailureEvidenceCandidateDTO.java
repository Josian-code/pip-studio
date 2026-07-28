package com.pip.studio.module.inspiration.model.dto;

import com.pip.studio.common.util.JsonPayloads;

/**
 * 灵感采集失败证据候选，只在单次执行内传递，禁止直接写入数据库或日志。
 *
 * @param payloadBytes 原始响应字节
 * @param contentType  响应内容类型
 */
public record HotspotFailureEvidenceCandidateDTO(
        byte[] payloadBytes,
        String contentType
) {

    public HotspotFailureEvidenceCandidateDTO {
        payloadBytes = payloadBytes == null ? new byte[0] : payloadBytes.clone();
        contentType = JsonPayloads.valueOrEmpty(contentType).strip();
    }

    @Override
    public byte[] payloadBytes() {
        return payloadBytes.clone();
    }

    /**
     * 判断当前候选是否包含响应字节。
     *
     * @return 是否可用于受控证据处理
     */
    public boolean available() {
        return payloadBytes.length > 0;
    }
}
