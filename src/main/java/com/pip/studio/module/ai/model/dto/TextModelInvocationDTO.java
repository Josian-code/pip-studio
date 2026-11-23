package com.pip.studio.module.ai.model.dto;

import com.pip.studio.module.external.ai.model.dto.TextModelCallEvidenceDTO;

/**
 * AI 模块的文本调用结果，供业务 Owner 消费；不包含模型秘密，也不是已保存作品或费用流水。
 *
 * @param protocol 实际文本协议
 * @param reply 模型正文；由业务 Owner 验证和保存
 * @param evidence 原调用的无正文用量证据；缺失和中断不能按零费用处理
 */
public record TextModelInvocationDTO(String protocol, String reply, TextModelCallEvidenceDTO evidence,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        com.pip.studio.module.external.ai.model.dto.TextModelWebSearchDTO webSearch) {
    public TextModelInvocationDTO(String protocol, String reply, TextModelCallEvidenceDTO evidence) {
        this(protocol, reply, evidence, null);
    }
}
