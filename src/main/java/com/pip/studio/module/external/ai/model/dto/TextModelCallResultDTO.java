package com.pip.studio.module.external.ai.model.dto;

/**
 * 文本模型外部调用结果。
 *
 * @param protocol 实际调用协议
 * @param reply    模型回复文本
 */
public record TextModelCallResultDTO(String protocol, String reply) {
}
