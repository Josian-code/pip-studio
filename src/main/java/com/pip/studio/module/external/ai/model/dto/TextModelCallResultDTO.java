package com.pip.studio.module.external.ai.model.dto;

/**
 * 文本模型外部调用结果。
 *
 * @param protocol 实际调用协议
 * @param reply    模型回复文本
 * @param evidence 单次调用的无秘密响应证据；不等于计费结果
 */
public record TextModelCallResultDTO(String protocol, String reply, TextModelCallEvidenceDTO evidence) {
}
