package com.pip.studio.module.external.ai.model.dto;

import com.pip.studio.common.code.Code;

/**
 * 托管单次调用的内部结果，失败同样交付观测；不抛出含供应商响应体或秘密的异常。
 *
 * @param reply 可消费文本，失败为空；不代表作品已经保存
 * @param evidence 原响应边界证据，缺失不是零费用
 * @param failure 空表示有文本，非空为固定系统错误；不包括供应商错误原文
 */
public record ManagedTextCallResultDTO(String reply, TextModelCallEvidenceDTO evidence, Code failure) {
    @Override
    public String toString() {
        return "ManagedTextCallResultDTO[failure=" + (failure == null ? "none" : failure.name()) + "]";
    }
}
